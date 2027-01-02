import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { PartyCandidate } from '@app/core/models/cash.model';
import { PartyService } from '@app/core/services/party.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PickOption } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';

/** T92, T437: a supplier made with its name only. One panel, opened from the order, the invoice and « Nos fournisseurs ». HYDRA looks for the same company first. */
@Component({
  selector: 'app-supplier-new',
  imports: [ButtonComponent, FieldComponent, IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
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
      <div foot><hydra-button [label]="found().length ? 'Créer quand même' : makes()" icon="add" kind="main" [busy]="busy()" [disabled]="found().length > 0 && (sameTaxId() || !why().trim())" (press)="save()" /></div>
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-5); }
    section { display: grid; gap: var(--hy-2); padding: var(--hy-4); border-radius: var(--hy-r-l); background: var(--hy-wait-soft); }
    h3 { margin: 0; color: var(--hy-wait); font-size: var(--hy-text); }
    section p { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-2); margin: 0; }
    small { margin-inline-start: var(--hy-1); color: var(--hy-ink-2); font-size: var(--hy-text-s); }
  `,
})
export class SupplierNewComponent {
  private readonly parties = inject(PartyService);
  private readonly msgs = inject(MessageService);

  readonly inputId = input('supplier');
  /** The words once it exists: « créé », or « créé et choisi » when a page behind takes it. */
  readonly said = input('Fournisseur créé');
  readonly makes = input('Créer');
  readonly made = output<PickOption>();

  protected readonly creating = signal(false);
  protected readonly newName = signal('');
  protected readonly phone = signal('');
  protected readonly taxId = signal('');
  protected readonly why = signal('');
  protected readonly nameless = signal(false);
  protected readonly found = signal<PartyCandidate[]>([]);
  protected readonly sameTaxId = computed(() => this.found().some(c => c.reason === 'Même matricule fiscal'));
  protected readonly busy = signal(false);

  start(name: string): void {
    this.newName.set(name);
    for (const s of [this.phone, this.taxId, this.why]) s.set('');
    this.found.set([]);
    this.nameless.set(false);
    this.creating.set(true);
  }

  protected use(c: PartyCandidate): void {
    this.creating.set(false);
    this.made.emit({ id: c.id, label: c.name });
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
      this.msgs.add({ severity: 'success', summary: this.said(), detail: p.name });
      this.made.emit({ id: p.id, label: p.name });
    });
  }
}
