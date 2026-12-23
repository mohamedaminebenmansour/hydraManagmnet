import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MessageService } from 'primeng/api';
import { ButtonModule } from 'primeng/button';
import { DialogModule } from 'primeng/dialog';
import { InputTextModule } from 'primeng/inputtext';
import { seen } from '@app/core/edition';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { serverMessage } from '@app/core/services/bank.service';

/** Mirrors tn.hydra.cash.PartyAddressService.Address. */
export interface PartyAddress { address: string | null; city: string | null; rne: string | null; taxId: string | null; edition?: string | null }

/** T35 S1 (docs/modules/sales/spec.md IF7): what an invoice says about this third party, on its page. */
@Component({
  selector: 'app-party-address-card',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, ButtonModule, DialogModule, InputTextModule],
  template: `
    @if (data(); as d) {
      <section class="card" aria-label="Adresse et identité">
        <div class="head">
          <h2><i class="pi pi-map-marker" aria-hidden="true"></i> Adresse et identité</h2>
          @if (canEdit && !readOnly()) {
            <button pButton [label]="empty(d) ? 'Compléter' : 'Modifier'" icon="pi pi-pencil" size="small" [outlined]="true" (click)="open(d)"></button>
          }
        </div>
        <dl>
          @for (f of fields(d); track f.label) {
            <div><dt>{{ f.label }}</dt><dd [class.none]="!f.value">{{ f.value || 'Non renseigné' }}</dd></div>
          }
        </dl>
        <p class="note">Pour un client : ces informations seront imprimées sur les factures que vous lui envoyez.</p>
      </section>
    }

    <p-dialog header="Adresse et identité" [(visible)]="visible" [modal]="true" [style]="{ width: 'min(480px, 96vw)' }">
      <div class="field"><label for="pa-address">Adresse (rue et numéro)</label>
        <input id="pa-address" pInputText [(ngModel)]="form.address" maxlength="250" autocomplete="off" /></div>
      <div class="field"><label for="pa-city">Ville</label>
        <input id="pa-city" pInputText [(ngModel)]="form.city" maxlength="80" autocomplete="off" /></div>
      <div class="field"><label for="pa-tax">Matricule fiscal</label>
        <input id="pa-tax" pInputText [(ngModel)]="form.taxId" maxlength="30" placeholder="1234567/A/B/M/000" autocomplete="off" /></div>
      <div class="field"><label for="pa-rne">Numéro RNE (facultatif)</label>
        <input id="pa-rne" pInputText [(ngModel)]="form.rne" maxlength="40" autocomplete="off" /></div>
      @if (error()) { <p class="bad" role="alert"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> {{ error() }}</p> }
      <div class="actions">
        <p-button label="Fermer" severity="secondary" [text]="true" (onClick)="visible.set(false)" />
        <p-button label="Enregistrer" icon="pi pi-check" [loading]="busy()" (onClick)="save()" />
      </div>
    </p-dialog>
  `,
  styles: [`
    .card { background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); padding: var(--hy-3) var(--hy-4); margin: var(--hy-3) 0; }
    .head { display: flex; justify-content: space-between; align-items: center; gap: var(--hy-2); }
    .head h2 { margin: 0; font-size: 16px; display: flex; gap: var(--hy-2); align-items: center; }
    dl { display: grid; grid-template-columns: repeat(auto-fit, minmax(190px, 1fr)); gap: var(--hy-3); margin: var(--hy-3) 0 var(--hy-2); }
    dt { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    dd { margin: 2px 0 0; font-weight: 600; overflow-wrap: anywhere; }
    dd.none { color: var(--hy-ink-2); font-weight: 400; }
    .note { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .field { display: flex; flex-direction: column; gap: var(--hy-1); margin: var(--hy-3) 0; }
    .field label { font-size: var(--hy-text-s); font-weight: 600; color: var(--hy-ink-2); }
    .bad { color: var(--hy-bad); }
    .actions { display: flex; justify-content: flex-end; gap: var(--hy-2); }
  `],
})
export class PartyAddressCardComponent {
  private readonly http = inject(HttpClient);
  private readonly msgs = inject(MessageService);
  protected readonly canEdit = inject(AuthService).can(PERM.PARTY_MANAGE);

  readonly partyId = input.required<string>();
  /** A merged record is an alias: it is read, not completed. */
  readonly readOnly = input(false);

  protected readonly data = signal<PartyAddress | null>(null);
  protected readonly visible = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected form = { address: '', city: '', rne: '', taxId: '' };

  constructor() {
    effect(() => {
      const url = this.url(this.partyId());
      untracked(() => this.http.get<PartyAddress>(url).subscribe({ next: d => this.data.set(d), error: () => this.data.set(null) }));
    });
  }

  protected fields(d: PartyAddress) {
    return [{ label: 'Adresse', value: d.address }, { label: 'Ville', value: d.city }, { label: 'Matricule fiscal', value: d.taxId }, { label: 'Numéro RNE', value: d.rne }];
  }

  protected empty(d: PartyAddress): boolean { return !d.address || !d.city || !d.taxId; }

  protected open(d: PartyAddress): void {
    this.form = { address: d.address ?? '', city: d.city ?? '', rne: d.rne ?? '', taxId: d.taxId ?? '' };
    this.error.set('');
    this.visible.set(true);
  }

  protected save(): void {
    this.busy.set(true);
    this.error.set('');
    this.http.put<PartyAddress>(this.url(this.partyId()), this.form, seen(this.data()?.edition)).subscribe({
      next: d => {
        this.busy.set(false);
        this.data.set(d);
        this.visible.set(false);
        this.msgs.add({ severity: 'success', summary: 'Adresse enregistrée' });
      },
      error: err => { this.busy.set(false); this.error.set(serverMessage(err, 'Réessayez.')); },
    });
  }

  private url(id: string): string { return `/api/parties/${id}/address`; }
}
