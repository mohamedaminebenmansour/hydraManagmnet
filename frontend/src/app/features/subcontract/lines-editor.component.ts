import { ChangeDetectionStrategy, Component, input, model } from '@angular/core';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { moneyText } from '@app/shared/ui/money.component';
import { Article, LineRequest } from './subcontract.api';
import { readNumber } from './subcontract-words';

/** A priced line as typed: the numbers stay text until saved, so « 1 500,5 » is never rewritten under the fingers. */
export interface LineRow extends LineRequest { used: boolean; qtyText: string; priceText: string }

export function blankLine(): LineRow {
  return { id: null, code: '', designation: '', unit: '', quantity: null, unitPrice: null, used: false, qtyText: '', priceText: '' };
}

export function lineRequests(rows: LineRow[]): LineRequest[] {
  return rows.map(r => ({ id: r.id, code: r.code?.trim() || null, designation: r.designation, unit: r.unit, quantity: readNumber(r.qtyText), unitPrice: readNumber(r.priceText), articleId: r.articleId ?? null }));
}

/**
 * T24 / T24b: the priced lines of a contract (« Nouveau contrat », « Modifier le contrat ») or the new lines of an avenant (ST13).
 * A line used by a validated attachement keeps its unit, quantity and price (ST5); `first` numbers the lines after the existing ones.
 */
@Component({
  selector: 'app-lines-editor',
  imports: [ButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ol class="lines" [attr.start]="first()">
      @for (l of rows(); track $index; let i = $index) {
        <li [class.used]="l.used">
          <div class="top">
            <input class="hy-input code" [attr.aria-label]="'N° d\\'article, ligne ' + (i + first())" placeholder="N°" maxlength="20" [value]="l.code ?? ''"
                   (input)="set(i, { code: $any($event.target).value })" />
            <input class="hy-input" [attr.aria-label]="'Désignation, ligne ' + (i + first())" placeholder="Désignation" maxlength="300" [value]="l.designation"
                   [attr.aria-invalid]="!!error(i, 'designation') || null" (input)="set(i, { designation: $any($event.target).value })" />
          </div>
          @if (articles().length) {
            <select #a class="hy-input" [attr.aria-label]="'Article du bordereau, ligne ' + (i + first())" (change)="pick(i, a.value)">
              <option value="" [selected]="!l.articleId">Article du bordereau : à dire plus tard</option>
              @for (o of articles(); track o.id) { <option [value]="o.id" [selected]="o.id === l.articleId">{{ o.articleNo ? o.articleNo + ' — ' : '' }}{{ o.designation }}{{ o.unit ? ' (' + o.unit + ')' : '' }}</option> }
              @if (l.articleId && !known(l.articleId)) { <option [value]="l.articleId" selected>Article d'une ancienne version</option> }
            </select>
          }
          <div class="bottom">
            <input class="hy-input unit" [attr.aria-label]="'Unité, ligne ' + (i + first())" placeholder="Unité" maxlength="12" [value]="l.unit" [disabled]="l.used"
                   [attr.aria-invalid]="!!error(i, 'unit') || null" (input)="set(i, { unit: $any($event.target).value })" />
            <input class="hy-input num" inputmode="decimal" [attr.aria-label]="'Quantité, ligne ' + (i + first())" placeholder="Quantité" [value]="l.qtyText"
                   [disabled]="l.used" [attr.aria-invalid]="!!error(i, 'quantity') || null" (input)="set(i, { qtyText: $any($event.target).value })" />
            <input class="hy-input num" inputmode="decimal" [attr.aria-label]="'Prix unitaire, ligne ' + (i + first())" placeholder="Prix unitaire" [value]="l.priceText"
                   [disabled]="l.used" [attr.aria-invalid]="!!error(i, 'unitPrice') || null" (input)="set(i, { priceText: $any($event.target).value })" />
            <span class="amount">{{ amount(l) }}</span>
            @if (l.used) { <span class="lock">Dans un attachement validé</span> }
            @else if (rows().length > min()) { <hydra-button kind="quiet" icon="remove" label="Retirer" (press)="remove(i)" /> }
          </div>
        </li>
      }
    </ol>
    <hydra-button icon="add" [label]="addLabel()" (press)="add()" />
  `,
  styles: `
    :host { display: grid; gap: var(--hy-2); justify-items: start; }
    .lines { display: grid; gap: var(--hy-2); margin: 0; padding: 0; list-style: none; justify-self: stretch; }
    .lines li { display: grid; gap: var(--hy-2); padding: var(--hy-2); border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    .lines li.used { background: var(--hy-ground); }
    .top { display: grid; grid-template-columns: 72px minmax(0, 1fr); gap: var(--hy-2); }
    .bottom { display: grid; grid-template-columns: 76px 1fr 1fr auto auto; gap: var(--hy-2); align-items: center; }
    .num { text-align: end; font-variant-numeric: tabular-nums; }
    .amount { min-width: 96px; text-align: end; font-variant-numeric: tabular-nums; font-weight: 600; }
    .lock { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    [aria-invalid="true"] { border-color: var(--hy-bad); }
    @media (max-width: 600px) { .bottom { grid-template-columns: 1fr 1fr; } .amount { text-align: start; } }
  `,
})
export class LinesEditorComponent {
  readonly rows = model.required<LineRow[]>();
  /** Errors keyed `line-<i>-<field>` (contractErrors), shown once the person tried to save. */
  readonly errors = input<Partial<Record<string, string>>>({});
  readonly first = input(1);
  /** Lines that must stay: 1 for a contract, 0 for an avenant. */
  readonly min = input(1);
  readonly addLabel = input('Ajouter une ligne');
  /** T87: the articles of the chantier's bordereau; empty = nothing to choose from. */
  readonly articles = input<readonly Article[]>([]);

  protected error(i: number, field: string): string | undefined { return this.errors()[`line-${i}-${field}`]; }

  protected set(i: number, change: Partial<LineRow>): void {
    this.rows.update(rows => rows.map((r, n) => (n === i ? { ...r, ...change } : r)));
  }

  /** The article fills what is still empty; it never changes what the person wrote. */
  protected pick(i: number, id: string): void {
    const a = this.articles().find(x => x.id === id), r = this.rows()[i];
    this.set(i, { articleId: id || null, ...(a ? { code: r.code || a.articleNo?.slice(0, 20) || '', designation: r.designation || a.designation.slice(0, 300), unit: r.unit || a.unit?.slice(0, 12) || '' } : {}) });
  }

  protected known(id: string): boolean { return this.articles().some(a => a.id === id); }

  protected add(): void { this.rows.update(r => [...r, blankLine()]); }

  protected remove(i: number): void { this.rows.update(r => r.filter((_, n) => n !== i)); }

  protected amount(r: LineRow): string {
    const q = readNumber(r.qtyText), p = readNumber(r.priceText);
    return q == null || p == null ? '—' : moneyText(Math.round(q * p * 1000) / 1000);
  }
}
