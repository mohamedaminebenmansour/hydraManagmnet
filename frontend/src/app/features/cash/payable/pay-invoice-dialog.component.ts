import { ChangeDetectionStrategy, Component, computed, effect, inject, input, model, output, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MessageService } from 'primeng/api';
import { ButtonModule } from 'primeng/button';
import { DialogModule } from 'primeng/dialog';
import { InputNumberModule } from 'primeng/inputnumber';
import { InputTextModule } from 'primeng/inputtext';
import { SelectModule } from 'primeng/select';
import { serverMessage } from '@app/core/services/bank.service';
import { CashService } from '@app/core/services/cash.service';
import { PayableService } from '@app/core/services/payable.service';
import { PAYMENT_MODE_OPTIONS, formatAmount } from '@app/core/models/cash.model';
import { InvoiceToPay, localDay, payProblem } from '@app/core/models/payable.model';

const LAST_POT = 'hydra.pay.lastPot';

/**
 * V1.3 (T12): « Payer » an invoice. Everything is pre-filled (what is left, today, the last account used), so the usual
 * case is one click on « Envoyer ». The payment then goes through the normal visa in « Mes actions ».
 */
@Component({
  selector: 'app-pay-invoice-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, ButtonModule, DialogModule, InputNumberModule, InputTextModule, SelectModule],
  template: `
    <p-dialog header="Payer la facture" [(visible)]="visible" [modal]="true" [style]="{ width: 'min(520px, 96vw)' }">
      @if (invoice(); as f) {
        <p class="who"><strong>{{ f.supplierName || 'Fournisseur' }}</strong> — facture {{ f.reference || 'sans numéro' }}<br>
          Reste à payer : <strong>{{ fmt(f.leftToPay) }}</strong></p>
        <div class="field">
          <label for="pay-pot">Payé depuis <span class="req">*</span></label>
          <p-select inputId="pay-pot" [options]="pots()" optionLabel="name" optionValue="id" [ngModel]="potId()"
                    (ngModelChange)="potId.set($event)" placeholder="Compte ou caisse" [filter]="true"
                    appendTo="body" styleClass="w-100" />
        </div>
        <div class="row">
          <div class="field">
            <label for="pay-amount">Montant (TND) <span class="req">*</span></label>
            <p-inputnumber inputId="pay-amount" [ngModel]="amount()" (ngModelChange)="amount.set($event)" mode="decimal"
                           [minFractionDigits]="3" [maxFractionDigits]="3" [min]="0" styleClass="w-100" />
          </div>
          <div class="field">
            <label for="pay-date">Date</label>
            <input id="pay-date" type="date" pInputText [ngModel]="day()" (ngModelChange)="day.set($event)" />
          </div>
        </div>
        <div class="row">
          <div class="field">
            <label for="pay-mode">Mode de règlement</label>
            <p-select inputId="pay-mode" [options]="modes" optionLabel="label" optionValue="value" [ngModel]="mode()"
                      (ngModelChange)="mode.set($event)" appendTo="body" styleClass="w-100" />
          </div>
          <div class="field">
            <label for="pay-ref">Référence <small>(n° chèque, virement)</small></label>
            <input id="pay-ref" pInputText [ngModel]="ref()" (ngModelChange)="ref.set($event)" maxlength="100" />
          </div>
        </div>
        @if (problem(); as p) { <p class="warn"><i class="pi pi-info-circle" aria-hidden="true"></i> {{ p }}</p> }
        <div class="actions">
          <p-button label="Fermer" severity="secondary" [text]="true" (onClick)="visible.set(false)" />
          <p-button label="Envoyer pour validation" icon="pi pi-send" severity="success" [loading]="busy()"
                    [disabled]="!!problem()" (onClick)="send(f)" />
        </div>
      }
    </p-dialog>
  `,
  styles: [`
    .who { margin: 0 0 12px; }
    .row { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; }
    .field { display: flex; flex-direction: column; gap: 4px; margin-bottom: 10px; }
    .field label { font-size: 13px; font-weight: 600; color: #475569; }
    .req { color: #dc2626; }
    .warn { color: #b45309; margin: 0 0 8px; }
    .actions { display: flex; justify-content: flex-end; gap: 8px; }
    :host ::ng-deep .w-100 { width: 100%; }
    @media (max-width: 560px) { .row { grid-template-columns: 1fr; gap: 0; } }
  `],
})
export class PayInvoiceDialogComponent {
  private cash = inject(CashService);
  private payables = inject(PayableService);
  private msgs = inject(MessageService);

  invoice = input<InvoiceToPay | null>(null);
  visible = model(false);
  paid = output<void>();

  readonly modes = PAYMENT_MODE_OPTIONS;
  readonly fmt = (a: number) => formatAmount(a);
  pots = computed(() => this.cash.pots().filter(p => p.active !== false));
  potId = signal<string | null>(null);
  amount = signal<number | null>(null);
  day = signal(localDay(new Date()));
  mode = signal<string>('VIREMENT');
  ref = signal('');
  busy = signal(false);
  problem = computed(() => payProblem(this.amount(), this.invoice()?.leftToPay ?? 0, this.potId()));

  constructor() {
    // Opening the dialog fills it again: an amount left from another invoice must never be sent.
    effect(() => {
      const f = this.invoice();
      if (!this.visible() || !f) return;
      untracked(() => {
        this.amount.set(f.leftToPay);
        this.day.set(localDay(new Date()));
        this.ref.set('');
        this.cash.loadPots(true).subscribe(list => {
          const usable = list.filter(p => p.active !== false);
          const last = localStorage.getItem(LAST_POT);
          this.potId.set(usable.find(p => p.id === last)?.id ?? (usable.length === 1 ? usable[0].id : null));
        });
      });
    }, { allowSignalWrites: true });
  }

  send(f: InvoiceToPay): void {
    const potId = this.potId();
    const amount = this.amount();
    if (!potId || amount == null || this.problem()) return;
    this.busy.set(true);
    this.payables.pay(f.id, {
      fromPotId: potId, amount, movementDate: this.day() || localDay(new Date()), paymentMode: this.mode(),
      paymentRef: this.ref().trim() || null, note: null,
    }).subscribe({
      next: r => {
        localStorage.setItem(LAST_POT, potId);
        this.busy.set(false);
        this.visible.set(false);
        this.msgs.add({ severity: 'success', summary: 'Paiement envoyé', detail: 'Il attend la validation dans « Mes actions ».' });
        for (const w of r.warnings ?? []) this.msgs.add({ severity: 'warn', summary: 'À noter', detail: w, life: 8000 });
        this.paid.emit();
      },
      error: err => {
        this.busy.set(false);
        this.msgs.add({ severity: 'error', summary: 'Paiement impossible', detail: serverMessage(err, 'Réessayez.') });
      },
    });
  }
}
