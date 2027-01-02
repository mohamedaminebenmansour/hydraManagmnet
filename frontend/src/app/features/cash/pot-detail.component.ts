import { LoadErrorComponent } from '@app/shared/load-error.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { OperationList } from './operation-list';
import { Component, OnInit, computed, effect, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { DatePickerModule } from 'primeng/datepicker';
import { TooltipModule } from 'primeng/tooltip';
import { CashService } from '@app/core/services/cash.service';
import { PartyService } from '@app/core/services/party.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { ViewModeService } from '@app/core/view-mode.service';
import { LineProofComponent } from '@app/features/subcontract/line-proof.component';
import { moneyProofs } from './proof/money-proofs';
import { PotLedgerPanelComponent } from './pot-ledger-panel.component';
import { CashBoxCardComponent } from './count/cash-box-card.component';
import { BankAccountCardComponent } from './bank/bank-account-card.component';
import { balanceText,
  CashMovement, CashPot,
  PaymentMode, PAYMENT_MODE_LABEL, NATURE_LABEL,
  formatAmount, formatDate,
  movementTypeVisual, movementStatusVisual, movementPending, potDirection, potTypeVisual, isBox } from '@app/core/models/cash.model';
import { HistoryComponent } from '@app/shared/history/history.component';
import { StartMarkComponent } from '@app/features/depart/start-mark.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/**
 * PotDetailComponent — /tresorerie/caisses/:potId
 *
 * T319: one balance and one list, as a table or as cards, between two dates.
 * The rest of the calculation is behind « Voir le calcul ».
 */
@Component({
    selector: 'app-pot-detail',
    imports: [LoadingComponent, LineProofComponent, ButtonComponent, LoadErrorComponent, StartMarkComponent, HistoryComponent, RouterLink, FormsModule, DatePickerModule, TooltipModule, PotLedgerPanelComponent, CashBoxCardComponent, BankAccountCardComponent],
    styleUrl: './pot-detail.component.scss',
    templateUrl: './pot-detail.component.html'
})
export class PotDetailComponent implements OnInit {
  protected readonly isBox = isBox;
  protected readonly size = Math.abs;
  private route = inject(ActivatedRoute);
  private cashService = inject(CashService);
  private partyService = inject(PartyService);
  private auth = inject(AuthService);
  viewModeService = inject(ViewModeService);

  // Route only requires CASH_READ — creating operations needs CASH_DRAFT
  canDraft = this.auth.can(PERM.CASH_DRAFT);

  pot = signal<CashPot | null>(null);
  loading = signal(true);
  balance = signal<number | null | undefined>(undefined);
  readonly balanceText = balanceText;

  readonly operations = new OperationList((size, skip) => this.cashService.listMovements({ potId: this.potId, size, skip, from: this.ymd(this.from), to: this.ymd(this.to) }));

  /** T452: the paper behind each operation, or the words that say there is none. */
  protected readonly proofs = moneyProofs();
  private readonly asks = effect(() => this.proofs.ask('operations', this.operations.rows().map(m => m.id)));

  // Dual view toggle — defaults to 'table' (Excel mental model for BTP users)
  mvViewMode = this.viewModeService.forPage('movements', matchMedia('(max-width: 600px)').matches ? 'cards' : 'table'); // on a phone the table hides the amounts

  from: Date | null = null;
  to: Date | null = null;

  potId = '';

  // Template helpers
  pv = potTypeVisual;
  tv = movementTypeVisual;
  sv = movementStatusVisual;
  pd = movementPending;
  fmt = (a: number) => formatAmount(a);
  formatDate = formatDate;

  ngOnInit(): void {
    this.potId = this.route.snapshot.paramMap.get('potId') ?? '';
    if (!this.potId) {
      this.loading.set(false);
      return;
    }

    // Load pot + balance + movements + parties (for party names)
    this.cashService.loadPots().subscribe(pots => {
      const found = pots.find(p => p.id === this.potId);
      this.pot.set(found ?? null);
      this.loading.set(false);
      if (found) {
        this.cashService.getBalance(found.id).subscribe(b => {
          this.balance.set(b);
        });
      }
    });

    this.partyService.loadParties().subscribe();
    this.operations.load();
  }

  counted = signal(0);

  /** V1.4: a count may post a small gap, so the balance and the statement are read again. */
  afterCount(): void {
    this.counted.update(n => n + 1);
    this.cashService.getBalance(this.potId).subscribe(b => this.balance.set(b));
    this.operations.load();
  }

  /** T319: what this box received or gave. A transfer counted short on arrival entered for what arrived. */
  here(m: CashMovement): number {
    return m.movementType === 'TRANSFER' && this.incoming(m) && m.status === 'POSTED' && m.receivedAmount != null ? m.receivedAmount : m.amount;
  }

  /** Seen from this box: a transfer that arrives here is money in. */
  incoming(m: { movementType: string; toPotId?: string | null }): boolean {
    return potDirection(m, this.potId) === 'IN';
  }
  mvSign(m: { movementType: string; toPotId?: string | null }): string {
    return this.incoming(m) ? '+' : '−';
  }

  // V26 label helpers
  modeLabel(m: string | null | undefined): string {
    if (!m) return '';
    return PAYMENT_MODE_LABEL[m as PaymentMode] ?? m;
  }
  natureLabel(n: string | null | undefined): string {
    if (!n) return '';
    return (NATURE_LABEL as any)[n] ?? n;
  }

  partyName(id: string | null | undefined): string {
    if (!id) return '';
    return this.partyService.partyById(id)?.name ?? '';
  }

  potName(id: string | null | undefined): string {
    if (!id) return '';
    return this.cashService.potById(id)?.name ?? '';
  }

  private ymd(d: Date | null): string | undefined {
    if (!d) return undefined;
    const y = d.getFullYear();
    const m = String(d.getMonth() + 1).padStart(2, '0');
    const day = String(d.getDate()).padStart(2, '0');
    return `${y}-${m}-${day}`;
  }
}
