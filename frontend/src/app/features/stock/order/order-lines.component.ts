import { ChangeDetectionStrategy, Component, computed, input, model, output } from '@angular/core';
import { StockItem } from '@app/core/models/stock.model';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { NumberInputComponent } from '@app/shared/forms/number-input.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { KnownPrice, OrderDraft, amountOf, emptyLine, priceNote, unitNote } from './order-line';

/** The lines of an order being typed. The unit comes from the article; another price of the same supplier is said beside the price. */
@Component({
  selector: 'app-order-lines',
  imports: [ButtonComponent, IconComponent, MoneyInputComponent, NumberInputComponent, PickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ul>
      @for (l of lines(); track $index; let i = $index) {
        <li>
          <div class="name">
            <label [for]="'o-item-' + i">Article</label>
            <hydra-pick [inputId]="'o-item-' + i" [options]="options()" [chosen]="name(l.itemId)" placeholder="Choisir l'article" emptyText="Aucun article de ce nom."
                        [addWord]="addWord()" (add)="create.emit(i)" (picked)="choose(i, $event)" />
          </div>
          <div>
            <label [for]="'o-qty-' + i">Quantité</label>
            <hydra-number-input [inputId]="'o-qty-' + i" [value]="l.qty" (valueChange)="set(i, { qty: $event })" />
          </div>
          <div>
            <label [for]="'o-uom-' + i">Unité</label>
            <input #u class="hy-input" [id]="'o-uom-' + i" maxlength="20" placeholder="sac, m³…" [value]="l.uom" (input)="set(i, { uom: u.value })" />
          </div>
          <div>
            <label [for]="'o-price-' + i">Prix unitaire HT</label>
            <hydra-money-input [inputId]="'o-price-' + i" [value]="l.price" (valueChange)="set(i, { price: $event })" />
          </div>
          <div class="sum"><span class="as-label">Montant HT</span><strong>{{ money(amount(l.qty, l.price)) }}</strong></div>
          @if (other(l); as t) { <p class="note warn"><hydra-icon name="late" /> <span>{{ t }}</span></p> }
          @if (note(l); as n) {
            <p class="note" [class.warn]="n.different"><hydra-icon [name]="n.different ? 'late' : 'info'" /> <span>{{ n.text }}</span>
              @if (!n.different) { <hydra-button kind="quiet" label="Reprendre ce prix" (press)="set(i, { price: n.price })" /> }</p>
          }
          @if (lines().length > 1) { <hydra-button class="drop" kind="quiet" icon="close" label="Retirer" (press)="drop(i)" /> }
        </li>
      }
    </ul>
    <hydra-button icon="add" label="Ajouter une ligne" (press)="add()" />
  `,
  styles: `
    :host { display: grid; justify-items: start; gap: var(--hy-3); }
    ul { display: grid; gap: var(--hy-3); width: 100%; margin: 0; padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: 110px 90px minmax(150px, 1fr) minmax(110px, auto); gap: var(--hy-2) var(--hy-3); padding: var(--hy-3) var(--hy-4);
      border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    .name, .note { grid-column: 1 / -1; }
    label, .as-label { display: block; margin-bottom: var(--hy-1); font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .sum { text-align: right; font-variant-numeric: tabular-nums; white-space: nowrap; }
    .sum strong { display: flex; align-items: center; justify-content: flex-end; min-height: var(--hy-touch); }
    .note { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); margin: 0; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .note span { flex: 0 1 auto; min-width: 0; }
    .warn { font-weight: 600; color: var(--hy-wait); }
    .drop { grid-column: 1 / -1; justify-self: end; }
    @media (max-width: 640px) { li { grid-template-columns: 1fr 1fr; } .note { align-items: flex-start; } .note span { flex: 1 1 200px; } }
  `,
})
export class OrderLinesComponent {
  readonly lines = model.required<OrderDraft[]>();
  readonly items = input.required<StockItem[]>();
  readonly known = input<KnownPrice[]>([]);
  /** T341: « Créer cet article », for who may; the page opens the form and gives the article to this line. */
  readonly addWord = input('');
  readonly create = output<number>();
  protected readonly money = moneyText;
  protected readonly amount = amountOf;
  protected readonly options = computed<PickOption[]>(() => this.items().filter(i => i.active).map(i => ({ id: i.id, label: i.name, detail: [i.code, i.uom].filter(Boolean).join(' · ') })));

  protected name(id: string | null): string { return this.items().find(i => i.id === id)?.name ?? ''; }
  protected note(l: OrderDraft) { return priceNote(l.itemId, l.uom, l.price, this.known()); }
  protected other(l: OrderDraft) { return unitNote(this.items().find(x => x.id === l.itemId)?.uom, l.uom); }
  protected choose(i: number, o: PickOption | null): void { this.take(i, this.items().find(x => x.id === o?.id) ?? null); }
  /** An article for this line, perhaps created a second ago and not yet in the list. */
  take(i: number, item: StockItem | null): void { this.set(i, { itemId: item?.id ?? null, uom: item?.uom ?? '' }); }
  protected set(i: number, change: Partial<OrderDraft>): void { this.lines.update(all => all.map((l, n) => n === i ? { ...l, ...change } : l)); }
  protected add(): void { this.lines.update(all => [...all, emptyLine()]); }
  protected drop(i: number): void { this.lines.update(all => all.filter((_, n) => n !== i)); }
}
