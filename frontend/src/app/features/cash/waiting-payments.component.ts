import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { CashMovement, formatAmount, formatDate } from '@app/core/models/cash.model';
import { CashService } from '@app/core/services/cash.service';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** The payments sent for approval and not decided yet: money that will leave the accounts of the page. A draft nobody sent is not here. */
@Component({
  selector: 'app-waiting-payments',
  imports: [EmptyComponent, ListRowComponent, LoadingComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <header><h2>Paiements en attente de visa @if (waiting()?.length) { ({{ waiting()!.length }}) }</h2> <a routerLink="/mes-actions">Voir Mes actions</a></header>
    <div class="list">
      @if (waiting(); as all) {
        @for (m of all; track m.id) { <hydra-list-row icon="waiting" [title]="m.label || 'Paiement sans libellé'" [detail]="line(m)" [link]="'/tresorerie/operations/' + m.id" /> }
        @empty { <hydra-empty icon="ok" text="Aucun paiement n'attend un visa." /> }
      } @else { <hydra-loading [lines]="2" /> }
    </div>
  `,
  styles: `
    :host { display: block; }
    header { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: baseline; gap: var(--hy-1) var(--hy-3); margin-bottom: var(--hy-2); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    a { color: var(--hy-brand-strong); font-weight: 600; }
    .list { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
  `,
})
export class WaitingPaymentsComponent {
  private readonly drafts = toSignal(inject(CashService).listMovements({ status: 'DRAFT' }));
  protected readonly waiting = computed(() => this.drafts()?.filter(m => !!m.processInstanceId));
  /** « 12/01/2026 · Bon 14 · 1 200,000 »: when, the paper number if there is one, how much. */
  protected readonly line = (m: CashMovement) => [formatDate(m.movementDate), m.voucherNo && `Bon papier ${m.voucherNo}`, formatAmount(m.amount)].filter(Boolean).join(' · ');
}
