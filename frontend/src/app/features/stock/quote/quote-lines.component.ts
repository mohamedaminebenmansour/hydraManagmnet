import { ChangeDetectionStrategy, Component, computed, input, model, signal } from '@angular/core';
import { StockItem } from '@app/core/models/stock.model';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { NumberInputComponent } from '@app/shared/forms/number-input.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { ItemCreateComponent } from '../catalogue/item-create.component';
import { NamedItem } from './quote.api';
import { LineDraft, asksFactor, lineTotal, newLine } from './quote-line';

/** The lines of a quote, in the words of the supplier; under each one, which of our materials it is. */
@Component({
  selector: 'app-quote-lines',
  imports: [ButtonComponent, IconComponent, ItemCreateComponent, MoneyInputComponent, NumberInputComponent, PickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ol>
      @for (l of lines(); track $index; let i = $index) {
        <li>
          <div class="ref"><label [for]="'q-ref-' + i">Réf. du fournisseur</label>
            <input #r class="hy-input" [id]="'q-ref-' + i" maxlength="60" autocomplete="off" [value]="l.reference" (input)="set(i, { reference: r.value })" /></div>
          <div class="words"><label [for]="'q-words-' + i">Désignation écrite sur le devis</label>
            <input #w class="hy-input" [id]="'q-words-' + i" maxlength="300" autocomplete="off" [value]="l.words" (input)="set(i, { words: w.value })" /></div>
          <div><label [for]="'q-qty-' + i">Quantité</label>
            <hydra-number-input [inputId]="'q-qty-' + i" [decimals]="4" [value]="l.quantity" (valueChange)="set(i, { quantity: $event })" /></div>
          <div><label [for]="'q-unit-' + i">Unité</label>
            <input #u class="hy-input" [id]="'q-unit-' + i" maxlength="20" placeholder="U, m, barre…" [value]="l.unit" (input)="set(i, { unit: u.value })" /></div>
          <div><label [for]="'q-price-' + i">Prix unitaire HT</label>
            <hydra-money-input [inputId]="'q-price-' + i" [value]="l.price" (valueChange)="set(i, { price: $event })" /></div>
          <div><label [for]="'q-disc-' + i">Remise %</label>
            <hydra-number-input [inputId]="'q-disc-' + i" [value]="l.discount" (valueChange)="set(i, { discount: $event })" /></div>
          <div><label [for]="'q-printed-' + i">Montant écrit</label>
            <hydra-money-input [inputId]="'q-printed-' + i" placeholder="Facultatif" [value]="l.printed" (valueChange)="set(i, { printed: $event })" /></div>
          <div class="sum"><span class="as-label">Calculé</span><strong [class.warn]="off(l)">{{ money(total(l)) }}</strong></div>

          <div class="item">
            <div class="which"><label [for]="'q-item-' + i">C'est notre article</label>
              <hydra-pick [inputId]="'q-item-' + i" [options]="options()" [chosen]="l.itemName" placeholder="À relier" emptyText="Aucun article de ce nom." [addWord]="create.word" (add)="for.set(i); create.start()" (picked)="choose(i, $event)" /></div>
            @if (l.link === 'taught') { <p class="ok"><hydra-icon name="ok" /> <span>Reconnu : déjà relié pour ce fournisseur.</span></p> }
            @if (!l.itemId && l.proposals.length) {
              <p class="offers"><span>Peut-être :</span>
                @for (p of l.proposals; track p.id) { <hydra-button [label]="p.name" icon="approve" (press)="take(i, p)" /> }</p>
            }
            @if (asks(l)) {
              <div class="factor"><label [for]="'q-factor-' + i">1 {{ l.unit }} = combien de {{ l.itemUnit }} ?</label>
                <hydra-number-input [inputId]="'q-factor-' + i" [decimals]="6" [value]="l.factor" (valueChange)="set(i, { factor: $event })" /></div>
            }
          </div>
          @if (lines().length > 1) { <hydra-button class="drop" kind="quiet" icon="close" [label]="'Retirer la ligne ' + (i + 1)" (press)="drop(i)" /> }
        </li>
      }
    </ol>
    <hydra-button icon="add" label="Ajouter une ligne" (press)="add()" />
    <app-item-create #create (chosen)="take(for(), { id: $event.id, name: $event.name, unit: $event.uom })" />
  `,
  styles: `
    :host { display: grid; justify-items: start; gap: var(--hy-3); min-width: 0; }
    ol { display: grid; gap: var(--hy-3); width: 100%; margin: 0; padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: minmax(0, 4fr) minmax(0, 3fr) minmax(0, 6fr) minmax(0, 3fr) minmax(0, 6fr) minmax(0, 5fr); gap: var(--hy-2) var(--hy-3); padding: var(--hy-3) var(--hy-4);
      border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    .ref { grid-column: span 2; }
    .words { grid-column: span 4; }
    label, .as-label { display: block; margin-bottom: var(--hy-1); font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .hy-input { width: 100%; }
    .sum { text-align: right; font-variant-numeric: tabular-nums; }
    .sum strong { display: flex; align-items: center; justify-content: flex-end; min-height: var(--hy-touch); }
    .item { grid-column: 1 / -1; display: flex; flex-wrap: wrap; align-items: end; gap: var(--hy-2) var(--hy-3); padding-top: var(--hy-2); border-top: 1px solid var(--hy-line); }
    .which { flex: 1 1 280px; min-width: 0; }
    .factor { flex: 0 1 220px; }
    .ok, .offers { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); margin: 0; font-size: var(--hy-text-s); }
    .ok { color: var(--hy-ok); font-weight: 600; }
    .offers { color: var(--hy-ink-2); }
    .warn { color: var(--hy-wait); }
    .drop { grid-column: 1 / -1; justify-self: end; }
    @media (max-width: 760px) { li { grid-template-columns: 1fr 1fr; } .ref, .words { grid-column: 1 / -1; } }
  `,
})
export class QuoteLinesComponent {
  readonly lines = model.required<LineDraft[]>();
  readonly items = input.required<StockItem[]>();
  /** The line that asked for a new article. */
  protected readonly for = signal(0);
  protected readonly money = moneyText;
  protected readonly total = lineTotal;
  protected readonly asks = asksFactor;
  protected readonly options = computed<PickOption[]>(() => this.items().filter(i => i.active).map(i => ({ id: i.id, label: i.name, detail: [i.code, i.uom].filter(Boolean).join(' · ') })));

  protected off(l: LineDraft): boolean { const t = lineTotal(l); return t != null && l.printed != null && Math.abs(t - l.printed) > Math.max(0.005, (l.quantity ?? 0) * 0.0005 + 0.0005); }

  /** Other words are perhaps another material: what HYDRA had recognised is asked again. */
  protected set(i: number, change: Partial<LineDraft>): void {
    const renamed = 'words' in change || 'reference' in change || 'unit' in change;
    this.lines.update(all => all.map((l, n) => n !== i ? l : renamed && l.link === 'taught' ? { ...l, itemId: null, itemName: '', itemUnit: '', factor: null, link: null, ...change } : { ...l, ...change }));
  }
  protected choose(i: number, o: PickOption | null): void {
    const item = this.items().find(x => x.id === o?.id);
    this.put(i, item ? { id: item.id, name: item.name, unit: item.uom } : null);
  }
  protected take(i: number, p: NamedItem): void { this.put(i, p); }
  private put(i: number, p: NamedItem | null): void {
    this.set(i, { itemId: p?.id ?? null, itemName: p?.name ?? '', itemUnit: p?.unit ?? '', factor: null, link: p ? 'person' : null, ...(p && !this.lines()[i].unit.trim() ? { unit: p.unit } : {}) });
  }
  protected add(): void { this.lines.update(all => [...all, newLine()]); }
  protected drop(i: number): void { this.lines.update(all => all.filter((_, n) => n !== i)); }
}
