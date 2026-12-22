import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { switchMap } from 'rxjs';
import { PurchaseOrder } from '@app/core/models/stock.model';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { qtyText } from '../invoice/match.api';
import { KnownPriceApi } from './known-price.api';
import { KnownPrice, amountOf, priceNote, totalOf } from './order-line';

/** The lines of an order, with their prices. Who confirms it reads the other price of the same supplier first (T37 A9). */
@Component({
  selector: 'app-order-table',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <table>
      <thead><tr><th>Article</th><th class="num">Quantité</th><th class="num">Prix unitaire HT</th><th class="num">Montant HT</th></tr></thead>
      <tbody>
        @for (l of rows(); track l.id) {
          <tr>
            <td data-label="Article"><span>{{ l.itemName || '—' }}@if (l.note) { <em><hydra-icon name="late" /> {{ l.note }}</em> }</span></td>
            <td class="num" data-label="Quantité">{{ qty(l.qtyOrdered) }} {{ l.uom }}</td>
            <td class="num" data-label="Prix unitaire HT">{{ l.unitPrice == null ? 'Sans prix' : money(l.unitPrice) }}</td>
            <td class="num" data-label="Montant HT">{{ l.amount == null ? '—' : money(l.amount) }}</td>
          </tr>
        }
      </tbody>
      <tfoot><tr><td colspan="3">Total HT</td><td class="num"><strong>{{ total() == null ? '—' : money(total()) }}</strong></td></tr></tfoot>
    </table>
    @if (total() == null && rows().length) { <p>Une ligne n'a pas de prix : le total n'est pas connu.</p> }
  `,
  styles: `
    table { width: 100%; border-collapse: collapse; }
    th { padding: var(--hy-2) var(--hy-3); border-bottom: 1px solid var(--hy-line); color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 600; text-align: left; }
    td { padding: var(--hy-3); border-bottom: 1px solid var(--hy-line); vertical-align: top; }
    .num { text-align: right; font-variant-numeric: tabular-nums; white-space: nowrap; }
    em { display: flex; gap: var(--hy-2); margin-top: var(--hy-1); color: var(--hy-wait); font-size: var(--hy-text-s); font-style: normal; font-weight: 600; }
    p { margin: var(--hy-2) 0 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    @media (max-width: 640px) {
      thead { display: none; }
      table, tbody, tfoot { display: block; }
      tfoot tr { display: flex; justify-content: space-between; }
      tbody tr { display: grid; padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
      tbody td { display: flex; justify-content: space-between; gap: var(--hy-3); padding: var(--hy-1) 0; border: 0; text-align: right; white-space: normal; }
      tbody td::before { content: attr(data-label); color: var(--hy-ink-2); text-align: left; }
      tbody td em { text-align: left; }
      tfoot td { padding: var(--hy-3) 0; border: 0; }
    }
  `,
})
export class OrderTableComponent {
  readonly order = input.required<PurchaseOrder>();
  private readonly api = inject(KnownPriceApi);
  protected readonly qty = qtyText;
  protected readonly money = moneyText;
  private readonly known = toSignal(toObservable(this.order).pipe(
    switchMap(o => this.api.of(o.supplierPartyId, (o.lines ?? []).filter(l => l.unitPrice != null).map(l => l.itemId), o.orderedAt?.slice(0, 10), o.id))), { initialValue: [] as KnownPrice[] });
  protected readonly rows = computed(() => (this.order().lines ?? []).map(l => {
    const note = l.unitPrice == null ? null : priceNote(l.itemId, l.uom, l.unitPrice, this.known());
    return { ...l, amount: amountOf(l.qtyOrdered, l.unitPrice), note: note?.text ?? '' };
  }));
  protected readonly total = computed(() => totalOf((this.order().lines ?? []).map(l => ({ qty: l.qtyOrdered, price: l.unitPrice ?? null }))));
}
