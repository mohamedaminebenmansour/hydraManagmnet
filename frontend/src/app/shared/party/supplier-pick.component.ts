import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { Party, PartyCandidate } from '@app/core/models/cash.model';
import { PERM } from '@app/core/permissions';
import { serverMessage } from '@app/core/services/bank.service';
import { PartyService } from '@app/core/services/party.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';

/** The day an invoice is due with the usual terms of its supplier: the days, then the end of that month when it is counted so. Days as « 2026-12-23 »; '' without terms. */
export function dueDay(invoiceDay: string, party: Pick<Party, 'paymentDays' | 'paymentEndOfMonth'> | undefined): string {
  if (!invoiceDay || party?.paymentDays == null) return '';
  const [y, m, d] = invoiceDay.split('-').map(Number);
  const due = new Date(Date.UTC(y, m - 1, d + party.paymentDays));
  return (party.paymentEndOfMonth ? new Date(Date.UTC(due.getUTCFullYear(), due.getUTCMonth() + 1, 0)) : due).toISOString().slice(0, 10);
}

/**
 * T92 (docs/modules/cash/fournisseur-rapide.md): the supplier of an order or an invoice. Not in the list: it is created here with its name only, and the page behind keeps
 * everything typed. HYDRA looks for the same company first; choosing the one found is one click. With `asksTaxId` (an invoice) a missing tax id is asked, never required.
 */
@Component({
  selector: 'app-supplier-pick',
  imports: [ButtonComponent, FieldComponent, IconComponent, PanelComponent, PickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-pick [inputId]="inputId()" [options]="options()" [chosen]="name()" [invalid]="invalid()" placeholder="Choisir le fournisseur" [addWord]="rights().creates ? 'Nouveau fournisseur' : ''"
                (picked)="picked.emit($event)" (add)="start($event)" />
    @if (party(); as p) {
      @if (p.blockedReason) {
        <p class="note bad" role="alert"><hydra-icon name="refused" /> <span>Bloqué : {{ p.blockedReason }}.{{ asksTaxId() ? ' La facture peut être saisie.' : ' HYDRA refusera la commande.' }}</span></p>
      }
      @if (asksTaxId() && !p.taxId) {
        <div class="note wait">
          <hydra-icon name="info" /> <span>Il manque son matricule fiscal. Il est écrit sur la facture.</span>
          @if (rights().creates) {
            <div class="line">
              <input #tax class="hy-input" aria-label="Matricule fiscal" placeholder="1234567/A/B/M/000" autocomplete="off" [value]="missing()" (input)="missing.set(tax.value)" (keydown.enter)="complete(p)" />
              <hydra-button label="Ajouter" [busy]="busy()" [disabled]="!missing().trim()" (press)="complete(p)" />
            </div>
          }
          @if (refused()) { <span class="bad" role="alert">{{ refused() }}</span> }
        </div>
      }
    }

    <hydra-panel title="Nouveau fournisseur" [(open)]="creating" [dirty]="!!(newName() || phone() || taxId())">
      <div class="form">
        <hydra-field label="Nom" [for]="inputId() + '-name'" [error]="nameless() ? 'Écrivez le nom.' : ''" help="Le nom suffit pour continuer. Le reste peut venir après.">
          <input #n [id]="inputId() + '-name'" class="hy-input" maxlength="200" autocomplete="off" [value]="newName()" [attr.aria-invalid]="nameless() || null" (input)="newName.set(n.value); found.set([])" (keydown.enter)="save()" />
        </hydra-field>
        <hydra-field label="Téléphone" [for]="inputId() + '-phone'" [optional]="true"><input #t [id]="inputId() + '-phone'" class="hy-input" type="tel" maxlength="40" placeholder="+216" [value]="phone()" (input)="phone.set(t.value)" /></hydra-field>
        <hydra-field label="Matricule fiscal" [for]="inputId() + '-tax'" [optional]="true">
          <input #x [id]="inputId() + '-tax'" class="hy-input" maxlength="30" placeholder="1234567/A/B/M/000" autocomplete="off" [value]="taxId()" (input)="taxId.set(x.value); found.set([])" />
        </hydra-field>
        @if (found().length) {
          <section role="alert">
            <h3><hydra-icon name="late" /> Il existe peut-être déjà</h3>
            @for (c of found(); track c.id) {
              <p><span><strong>{{ c.name }}</strong> <small>{{ c.reason }}{{ c.taxId ? ' · ' + c.taxId : '' }}</small></span> <hydra-button label="Choisir celui-ci" icon="ok" (press)="use(c)" /></p>
            }
            @if (!sameTaxId()) {
              <hydra-field label="Motif pour créer quand même" [for]="inputId() + '-why'"><input #w [id]="inputId() + '-why'" class="hy-input" placeholder="Deux sociétés différentes au même nom" [value]="why()" (input)="why.set(w.value)" /></hydra-field>
            }
          </section>
        }
      </div>
      <div foot><hydra-button [label]="found().length ? 'Créer quand même' : 'Créer et choisir'" icon="add" kind="main" [busy]="busy()" [disabled]="found().length > 0 && (sameTaxId() || !why().trim())" (press)="save()" /></div>
    </hydra-panel>
  `,
  styles: `
    .note { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); margin: var(--hy-2) 0 0; font-size: var(--hy-text-s); }
    .note > span { flex: 1; }
    .wait { padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); color: var(--hy-ink); }
    .bad { color: var(--hy-bad); }
    .line { display: flex; flex: 1 1 100%; gap: var(--hy-2); }
    .line input { flex: 1; min-width: 0; }
    .form { display: grid; gap: var(--hy-5); }
    section { display: grid; gap: var(--hy-2); padding: var(--hy-4); border-radius: var(--hy-r-l); background: var(--hy-wait-soft); }
    h3 { margin: 0; color: var(--hy-wait); font-size: var(--hy-text); }
    section p { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-2); margin: 0; }
    small { margin-inline-start: var(--hy-1); color: var(--hy-ink-2); font-size: var(--hy-text-s); }
  `,
})
export class SupplierPickComponent {
  private readonly parties = inject(PartyService);
  private readonly msgs = inject(MessageService);
  private readonly auth = inject(AuthService);

  readonly inputId = input.required<string>();
  readonly value = input<string | null>(null);
  /** Its name when it is not in the list (deactivated since). */
  readonly fallback = input('');
  readonly invalid = input(false);
  readonly asksTaxId = input(false);
  readonly picked = output<PickOption | null>();

  protected readonly rights = toSignal(this.parties.rights().pipe(takeUntilDestroyed()), { initialValue: { creates: this.auth.can(PERM.PARTY_MANAGE), manages: false } });
  protected readonly options = computed<PickOption[]>(() => this.parties.parties().filter(p => p.active !== false && (p.supplier || p.sub))
    .map(p => ({ id: p.id, label: p.name, icon: p.blockedReason ? 'refused' : 'person', ...(p.blockedReason ? { detail: 'Bloqué : ' + p.blockedReason } : {}) })));
  protected readonly party = computed(() => this.parties.parties().find(p => p.id === this.value()));
  protected readonly name = computed(() => this.party()?.name ?? this.fallback());

  protected readonly creating = signal(false);
  protected readonly newName = signal('');
  protected readonly phone = signal('');
  protected readonly taxId = signal('');
  protected readonly why = signal('');
  protected readonly nameless = signal(false);
  protected readonly found = signal<PartyCandidate[]>([]);
  protected readonly sameTaxId = computed(() => this.found().some(c => c.reason === 'Même matricule fiscal'));
  protected readonly busy = signal(false);
  protected readonly missing = signal('');
  protected readonly refused = signal('');

  protected start(name: string): void {
    this.newName.set(name);
    for (const s of [this.phone, this.taxId, this.why]) s.set('');
    this.found.set([]);
    this.nameless.set(false);
    this.creating.set(true);
  }

  protected use(c: PartyCandidate): void {
    this.creating.set(false);
    this.picked.emit({ id: c.id, label: c.name });
  }

  /** First press: look for the same company. Nothing similar: created and chosen at once. */
  protected save(): void {
    if (this.busy()) return;
    this.nameless.set(!this.newName().trim());
    if (this.nameless()) return;
    if (this.found().length) { if (!this.sameTaxId() && this.why().trim()) this.create(this.why().trim()); return; }
    this.busy.set(true);
    this.parties.checkDuplicates(this.newName().trim(), this.taxId().trim() || undefined).subscribe(list => {
      if (list.length) { this.busy.set(false); this.found.set(list); } else this.create();
    });
  }

  private create(forceReason?: string): void {
    this.busy.set(true);
    this.parties.createParty({ name: this.newName().trim(), type: 'SUPPLIER', phone: this.phone().trim() || undefined, taxId: this.taxId().trim() || undefined, forceReason }).subscribe(p => {
      this.busy.set(false);
      if (!p) return;
      this.creating.set(false);
      this.msgs.add({ severity: 'success', summary: 'Fournisseur créé et choisi', detail: p.name });
      this.picked.emit({ id: p.id, label: p.name });
    });
  }

  protected complete(p: Party): void {
    if (!this.missing().trim() || this.busy()) return;
    this.busy.set(true);
    this.refused.set('');
    this.parties.completeParty(p.id, { taxId: this.missing().trim() }).subscribe({
      next: () => { this.busy.set(false); this.missing.set(''); this.msgs.add({ severity: 'success', summary: 'Matricule fiscal ajouté' }); },
      error: err => { this.busy.set(false); this.refused.set(serverMessage(err, 'Réessayez.')); },
    });
  }
}
