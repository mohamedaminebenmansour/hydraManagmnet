import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { catchError, of } from 'rxjs';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { Facture } from '@app/core/models/stock.model';
import { PurchaseService } from '@app/core/services/purchase.service';
import { SiteEntryService } from '@app/core/services/site-entry.service';
import { taxValueText } from '@app/core/services/purchase-tax.service';
import { BankSeenMarkComponent } from '@app/features/cash/bank/bank-seen.component';
import { PayPanelComponent } from '@app/features/cash/operation/pay-panel.component';
import { CostKeyCardComponent } from '@app/features/costs/cost-key-card.component';
import { HistoryComponent } from '@app/shared/history/history.component';
import { DocumentFileActionsComponent } from '@app/shared/document-file-actions.component';
import { RecordChainComponent } from '@app/shared/chain/record-chain.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { StatusComponent, Tone } from '@app/shared/ui/status.component';
import { CreditNoteComponent } from './invoice/credit-note.component';
import { InvoicePaperComponent } from './invoice-paper.component';
import { DocumentPickerDialogComponent } from './document-picker-dialog.component';
import { TAX_GAP } from './invoice/invoice-taxes';
import { ControlPoint } from '@app/core/services/control.service';
import { SubQuestion } from './invoice/sub-answer.api';
import { MachinePaperCardComponent } from '@app/features/machine/machine-paper-card.component';
import { SubInvoiceCardComponent } from './invoice/sub-invoice-card.component';
import { InvoiceMatchComponent } from './invoice/invoice-match.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const STATES: Record<Facture['status'], { tone: Tone; label: string }> = {
  DRAFT: { tone: 'wait', label: 'À valider' }, VALIDATED: { tone: 'ok', label: 'Validée' }, CANCELLED: { tone: 'off', label: 'Annulée' },
};
const PAYMENTS = {
  PAID: { tone: 'ok' as Tone, label: 'Payé' }, IN_PROGRESS: { tone: 'wait' as Tone, label: 'En validation' }, NONE: { tone: 'off' as Tone, label: 'Annulé' },
};

/** One invoice: what it says, what was received, and the decision. Once validated, what is paid and what is left. */
@Component({
  selector: 'app-facture-detail',
  imports: [CreditNoteComponent, LoadingComponent, HistoryComponent, DatePipe, RouterLink, RecordChainComponent, BankSeenMarkComponent, ButtonComponent, CostKeyCardComponent, DocumentFileActionsComponent, DocumentPickerDialogComponent, InvoicePaperComponent, ErrorComponent,
    InvoiceMatchComponent, MoneyComponent, PageComponent, MachinePaperCardComponent, PayPanelComponent, StatusComponent, SubInvoiceCardComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './facture-detail.component.html',
  styleUrl: './facture-detail.component.scss',
})
export class FactureDetailComponent {
  private readonly purchase = inject(PurchaseService);
  private readonly auth = inject(AuthService);
  private readonly msgs = inject(MessageService);
  private readonly id = inject(ActivatedRoute).snapshot.paramMap.get('id')!;

  protected readonly fac = signal<Facture | null>(null);
  protected readonly failed = signal(false);
  protected readonly cancelling = signal(false);
  protected readonly busy = signal(false);
  protected readonly picking = signal(false);
  protected readonly paying = signal(false);
  private readonly answer = signal<SubQuestion['answer'] | undefined>(undefined);
  /** T155: the checks of the situation it covers, answered with the validation. */
  /** Counts the changes of « Engin »: the checks before the validation are read again. */
  protected readonly machines = signal(0);
  protected readonly workPoints = signal<readonly ControlPoint[]>([]);
  protected readonly state = computed(() => STATES[this.fac()?.status ?? 'DRAFT']);
  /** T93: each tax of the paper; an invoice entered before has one TVA, and the rest up to the TTC. */
  protected readonly taxes = computed(() => {
    const f = this.fac();
    if (!f) return [];
    if (f.taxes?.length) return f.taxes.map(t => ({ name: t.name, amount: t.amount, rate: t.value == null || t.mode === 'AMOUNT' || t.name.includes('%') ? '' : ` (${taxValueText(t.mode, t.value)})`,
      calculated: t.expected != null && Math.abs(t.amount - t.expected) > TAX_GAP ? t.expected : null }));
    const rest = f.amountHt == null || f.amountTtc == null ? 0 : Math.round((f.amountTtc - f.amountHt - (f.amountTva ?? 0)) * 1000) / 1000;
    return [{ name: 'TVA', amount: f.amountTva ?? null, rate: '', calculated: null }, ...(rest > 0 ? [{ name: 'Autres taxes', amount: rest, rate: '', calculated: null }] : [])];
  });
  protected readonly payments = PAYMENTS;
  protected readonly mayWrite = this.auth.can(PERM.INVOICE_WRITE);
  protected readonly seesCash = this.auth.can(PERM.CASH_READ);
  /** T148: who handed in the paper this invoice comes from. */
  protected readonly origins = toSignal(inject(SiteEntryService).ofInvoice(this.id).pipe(catchError(() => of([]))), { initialValue: [] });
  protected readonly seesPapers = this.auth.can(PERM.FIELD_CREATE) || this.auth.can(PERM.PAPER_SEND);
  protected readonly seesOrders = this.auth.can(PERM.PURCHASE_READ);
  protected readonly sub = computed(() => [this.fac()?.supplierName, this.fac()?.projectName].filter(Boolean).join(' · '));
  protected readonly canPay = computed(() => this.fac()?.status === 'VALIDATED' && (this.fac()?.balance?.leftToPay ?? 0) > 0 && this.auth.can(PERM.CASH_SUBMIT));
  /** A draft, or a validated invoice with no payment (the server checks again). */
  protected readonly canCancel = computed(() => this.mayWrite && (this.fac()?.status === 'DRAFT'
    || this.fac()?.status === 'VALIDATED' && !this.fac()?.credits?.length && !(this.fac()?.payments ?? []).some(p => p.state !== 'NONE')));

  /** T459: wrong after a day, after the closing or after the payment. A credit note and a payment that waits come first (the server says it). */
  protected readonly canCorrect = computed(() => { const f = this.fac(); return this.mayWrite && !!f && f.status !== 'CANCELLED' && !f.creditOf && !f.credits?.length && !(f.payments ?? []).some(p => p.state === 'IN_PROGRESS'); });

  /** T155: what the account of the subcontractor already settled or keeps on this invoice, so the figures of the page add up. */
  protected readonly byAccount = computed(() => {
    const b = this.fac()?.balance, answer = this.answer();
    if (!b || answer !== 'SITUATION' && answer !== 'WAITING') return null;
    const amount = Math.round(((b.netToPay ?? 0) - b.paid - b.inProgress - (b.leftToPay ?? 0)) * 1000) / 1000;
    return amount > 0 ? { amount, label: answer === 'WAITING' ? 'Pas encore dû' : 'Réglé ou retenu sur son compte' } : null;
  });

  constructor() { this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.purchase.getFacture(this.id).subscribe(f => f ? this.fac.set(f) : this.failed.set(!this.fac()));
  }

  protected validated(f: Facture): void {
    this.fac.set(f);
    this.msgs.add({ severity: 'success', summary: 'Facture validée', detail: 'Elle peut être payée.' });
    this.load();   // what is left to pay comes with the full invoice
  }

  /** What it is for decides what is left to pay. */
  protected classed(q: SubQuestion): void {
    this.workPoints.set(q.points);
    const before = this.answer();
    this.answer.set(q.answer);
    if (before !== undefined && before !== q.answer) this.load();
  }

  protected link(documentId: string): void {
    this.purchase.linkFactureDocument(this.id, documentId).subscribe(ok => {
      if (ok) { this.msgs.add({ severity: 'success', summary: 'Facture jointe' }); this.load(); }
    });
  }

  protected cancel(): void {
    this.busy.set(true);
    this.purchase.cancelFacture(this.id, 'Annulée', this.fac()?.edition).subscribe(f => {
      this.busy.set(false);
      if (!f) return;
      this.cancelling.set(false);
      this.msgs.add({ severity: 'info', summary: 'Facture annulée' });
      this.load();
    });
  }
}
