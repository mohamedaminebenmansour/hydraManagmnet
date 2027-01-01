import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { Party } from '@app/core/models/cash.model';
import { PERM } from '@app/core/permissions';
import { serverMessage } from '@app/core/services/bank.service';
import { PartyService } from '@app/core/services/party.service';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { SupplierNewComponent } from './supplier-new.component';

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
  imports: [ButtonComponent, IconComponent, PickComponent, SupplierNewComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-pick [inputId]="inputId()" [options]="options()" [chosen]="name()" [invalid]="invalid()" placeholder="Choisir le fournisseur" [addWord]="rights().creates ? 'Nouveau fournisseur' : ''"
                (picked)="picked.emit($event)" (add)="fresh.start($event)" />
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

    <app-supplier-new #fresh [inputId]="inputId()" said="Fournisseur créé et choisi" makes="Créer et choisir" (made)="picked.emit($event)" />
  `,
  styles: `
    .note { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); margin: var(--hy-2) 0 0; font-size: var(--hy-text-s); }
    .note > span { flex: 1; }
    .wait { padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); color: var(--hy-ink); }
    .bad { color: var(--hy-bad); }
    .line { display: flex; flex: 1 1 100%; gap: var(--hy-2); }
    .line input { flex: 1; min-width: 0; }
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

  protected readonly busy = signal(false);
  protected readonly missing = signal('');
  protected readonly refused = signal('');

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
