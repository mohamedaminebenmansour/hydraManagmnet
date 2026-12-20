import { ChangeDetectionStrategy, Component, model } from '@angular/core';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { LineDraft, freeLine, lineAmount, overReceived } from './invoice-line';
import { qtyText } from './match.api';

/** The lines of an invoice being typed. A line of the order says beside it what was ordered and received. */
@Component({
  selector: 'app-invoice-lines',
  imports: [ButtonComponent, IconComponent, MoneyInputComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (lines().length) {
      <ul>
        @for (l of lines(); track $index; let i = $index) {
          <li [class.off]="l.from && !l.qty">
            <div class="name">
              @if (l.from; as o) {
                <strong>{{ o.itemName }}</strong>
                <em>Commandé {{ qty(o.ordered) }}, reçu {{ qty(o.received) }}@if (o.invoiced > 0) {, déjà facturé {{ qty(o.invoiced) }}} {{ o.uom }}</em>
              } @else {
                <label [for]="'l-name-' + i">Désignation</label>
                <input #name class="hy-input" [id]="'l-name-' + i" maxlength="200" autocomplete="off" [value]="l.description" (input)="set(i, { description: name.value })" />
              }
            </div>
            <div class="qty">
              <label [for]="'l-qty-' + i">Quantité</label>
              <input #q class="hy-input num" type="number" inputmode="decimal" min="0" step="any" [id]="'l-qty-' + i" [value]="l.qty ?? ''"
                     (input)="set(i, { qty: q.value === '' ? null : +q.value })" (wheel)="q.blur()" />
            </div>
            <div class="uom">
              @if (l.from) { <span class="as-label">Unité</span><span class="fixed">{{ l.uom }}</span> }
              @else { <label [for]="'l-uom-' + i">Unité</label><input #u class="hy-input" [id]="'l-uom-' + i" maxlength="20" placeholder="sac, m³…" [value]="l.uom" (input)="set(i, { uom: u.value })" /> }
            </div>
            <div class="price">
              <label [for]="'l-price-' + i">Prix unitaire HT</label>
              <hydra-money-input [inputId]="'l-price-' + i" [value]="l.unitPrice" (valueChange)="set(i, { unitPrice: $event })" />
            </div>
            <div class="sum"><span class="as-label">Montant HT</span><strong>{{ money(amount(l)) }}</strong></div>
            @if (over(l); as n) {
              <p class="warn"><hydra-icon name="late" /> {{ qty(n) }} {{ l.uom }} de plus que ce qui a été reçu et n'est pas encore facturé.</p>
            } @else if (dearer(l)) {
              <p class="warn"><hydra-icon name="late" /> Prix commandé : {{ money(l.from!.unitPrice) }} TND.</p>
            }
            @if (!l.from) { <hydra-button class="drop" kind="quiet" icon="close" label="Retirer" (press)="drop(i)" /> }
          </li>
        }
      </ul>
    }
    <hydra-button icon="add" label="Ajouter une ligne" (press)="add()" />
  `,
  styles: `
    :host { display: grid; justify-items: start; gap: var(--hy-3); }
    ul { display: grid; gap: var(--hy-3); width: 100%; margin: 0; padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: 110px 90px minmax(150px, 1fr) minmax(110px, auto); gap: var(--hy-2) var(--hy-3); padding: var(--hy-3) var(--hy-4);
      border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    .off { background: var(--hy-ground); }
    .name, .warn { grid-column: 1 / -1; }
    .name { display: grid; gap: 2px; overflow-wrap: anywhere; }
    em { font-size: var(--hy-text-s); font-style: normal; color: var(--hy-ink-2); }
    label, .as-label { display: block; margin-bottom: var(--hy-1); font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .num { text-align: right; font-variant-numeric: tabular-nums; appearance: textfield; } /* no small arrows, and the wheel never changes a quantity */
    .fixed, .sum strong { display: flex; align-items: center; min-height: var(--hy-touch); overflow-wrap: anywhere; }
    .sum { text-align: right; font-variant-numeric: tabular-nums; white-space: nowrap; }
    .sum strong { justify-content: flex-end; }
    .warn { display: flex; gap: var(--hy-2); margin: 0; font-size: var(--hy-text-s); font-weight: 600; color: var(--hy-wait); }
    .drop { grid-column: 1 / -1; justify-self: end; }
    @media (max-width: 640px) { li { grid-template-columns: 1fr 1fr; } .price, .sum { grid-column: span 1; } }
  `,
})
export class InvoiceLinesComponent {
  readonly lines = model.required<LineDraft[]>();
  protected readonly money = moneyText;
  protected readonly qty = qtyText;
  protected readonly amount = lineAmount;
  protected readonly over = overReceived;
  protected readonly dearer = (l: LineDraft) => !!l.qty && l.from?.unitPrice != null && l.unitPrice != null && l.unitPrice > l.from.unitPrice;

  protected set(i: number, change: Partial<LineDraft>): void { this.lines.update(all => all.map((l, n) => n === i ? { ...l, ...change } : l)); }
  protected add(): void { this.lines.update(all => [...all, freeLine()]); }
  protected drop(i: number): void { this.lines.update(all => all.filter((_, n) => n !== i)); }
}
