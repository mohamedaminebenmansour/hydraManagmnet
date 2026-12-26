import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { NATURE_LABEL, MovementNature } from '@app/core/models/cash.model';
import { readMoney } from '@app/shared/forms/money-text';
import { IconComponent } from '@app/shared/ui/icon.component';
import { MoneyComponent, moneyText } from '@app/shared/ui/money.component';
import { BatchLine, Change, Mark } from './batch.api';
import { MARK_BAD, MARK_TEXT, day, hasDelivery, lineProblem, lineWho, natureText } from './batch-words';

/**
 * T25 (CB3): the tickets of a relevé, checked line by line. A change is sent at once (the page saves it); the server answers the whole relevé,
 * so the totals and the checks are never computed here. A table on a computer, one card per ticket on a phone.
 */
@Component({
  selector: 'app-batch-lines',
  imports: [IconComponent, MoneyComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="lines" role="table" aria-label="Tickets du relevé">
      <div class="row head" role="row">
        <span role="columnheader">Retenu</span><span role="columnheader">Ticket</span><span role="columnheader">Nature</span>
        <span role="columnheader" class="num">Montant</span><span role="columnheader" class="num">Retenu</span><span role="columnheader">Motif</span>
        <span role="columnheader"><span class="sr">Actions</span></span>
      </div>
      @for (l of lines(); track l.id) {
        <div class="row" role="row" [class.off]="!l.retained" [class.bad]="edit() && !!problem(l)">
          <span role="cell" class="tick">
            @if (edit()) {
              <input type="checkbox" [id]="'rl-' + l.id" [checked]="l.retained" [attr.aria-label]="'Retenir ' + l.label"
                     (change)="send(l, { retained: !l.retained })" />
            } @else {
              <hydra-icon [name]="l.retained ? 'ok' : 'refused'" [class]="l.retained ? 'ok' : 'no'" />
            }
          </span>
          <span role="cell" class="ticket">
            @if (l.mediaId && l.entryId) {
              <a class="thumb" [href]="'/api/field-entries/' + l.entryId + '/media/' + l.mediaId" target="_blank" rel="noopener" aria-label="Voir la photo du ticket">
                <img [src]="'/api/field-entries/' + l.entryId + '/media/' + l.mediaId" alt="" loading="lazy" />
              </a>
            } @else {
              <span class="thumb none" aria-hidden="true"><hydra-icon [name]="l.typed ? 'document' : 'photo'" /></span>
            }
            <span class="what">
              <strong>{{ l.label }}</strong>
              <small>{{ dayText(l.date) }}@if (who(l)) { · {{ who(l) }} }</small>
              @if (l.marks.length) {
                <span class="marks">
                  @for (m of l.marks; track m) { <span class="mark" [class.warn]="bad(m)">{{ markText(m) }}</span> }
                </span>
              }
              @if (l.entryId) { <a class="entry" [routerLink]="['/terrain', l.entryId]">Saisie du terrain</a> }
              @if (l.movementNumber) { <a class="entry" [routerLink]="['/tresorerie/operations', l.movementId]">{{ l.movementNumber }}</a> }
            </span>
          </span>
          <span role="cell" class="nature">
            @if (edit() && l.retained) {
              <label class="sr" [for]="'rn-' + l.id">Nature de {{ l.label }}</label>
              <select [id]="'rn-' + l.id" class="hy-input" [class.missing]="!l.nature" (change)="send(l, { nature: $any($event.target).value || null })">
                <option value="" [selected]="!l.nature">Nature à choisir</option>
                @for (n of natures(); track n) { <option [value]="n" [selected]="n === l.nature">{{ label(n) }}</option> }
              </select>
              @if (hasDelivery(l.nature) || l.deliveryRefs) {
                <input class="hy-input bl" autocomplete="off" placeholder="N° de BL" [attr.aria-label]="'N° du bon de livraison de ' + l.label" [value]="l.deliveryRefs ?? ''"
                       (change)="send(l, { deliveryRefs: $any($event.target).value.trim() })" />
              }
            } @else { {{ l.retained ? natureText(l.nature) : '—' }}@if (l.deliveryRefs) { <small class="bln">Bon de livraison {{ l.deliveryRefs }}</small> } }
          </span>
          <span role="cell" class="num"><span class="cap">Montant du ticket</span><hydra-money [value]="l.amount" /></span>
          <span role="cell" class="num kept">
            <span class="cap">Retenu</span>
            @if (edit() && l.retained) {
              <label class="sr" [for]="'ra-' + l.id">Montant retenu pour {{ l.label }}</label>
              <input [id]="'ra-' + l.id" class="hy-input amount" type="text" inputmode="decimal" autocomplete="off" placeholder="0,000"
                     [value]="l.counted == null ? '' : moneyText(l.counted)" [attr.aria-invalid]="l.counted == null || null"
                     (focus)="$any($event.target).select()" (change)="kept(l, $any($event.target))" />
            } @else if (l.retained) { <hydra-money [value]="l.counted" /> } @else { <span class="no">Refusé</span> }
          </span>
          <span role="cell" class="reason">
            @if (edit() && (!l.retained || reduced(l))) {
              <label class="sr" [for]="'rr-' + l.id">Motif pour {{ l.label }}</label>
              <input [id]="'rr-' + l.id" class="hy-input" maxlength="300" [value]="l.reason ?? ''" [placeholder]="l.retained ? 'Pourquoi réduit ?' : 'Pourquoi refusé ?'"
                     [attr.aria-invalid]="!l.reason || null" (change)="send(l, { reason: $any($event.target).value })" />
            } @else { {{ l.reason ?? '' }} }
            @for (w of deliveries()[l.id] ?? []; track w) { <small class="problem"><hydra-icon name="late" /> <span>{{ w }}</span></small> }
            @if (edit() && problem(l); as p) { <small class="problem"><hydra-icon name="late" /> {{ p }}</small> }
          </span>
          <span role="cell" class="act">
            @if (edit()) {
              <button type="button" class="icon" [attr.aria-label]="(l.typed ? 'Supprimer ' : 'Rendre au terrain ') + l.label"
                      [title]="l.typed ? 'Supprimer ce ticket' : 'Rendre ce ticket aux saisies de terrain'" (click)="removed.emit(l)">
                <hydra-icon name="remove" />
              </button>
            }
          </span>
        </div>
      } @empty { <p class="empty">Aucun ticket dans ce relevé.</p> }
    </div>
  `,
  styles: `
    .lines { display: grid; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    .row { display: grid; grid-template-columns: 64px minmax(220px, 2.2fr) minmax(150px, 1fr) 110px 140px minmax(150px, 1.2fr) 48px;
      gap: var(--hy-3); align-items: center; padding: var(--hy-2) var(--hy-3); border-top: 1px solid var(--hy-line); }
    .row.head { border-top: 0; background: var(--hy-ground); font-size: var(--hy-text-s); font-weight: 700; color: var(--hy-ink-2); }
    .row.off { background: var(--hy-ground); }
    .row.off .what strong { text-decoration: line-through; color: var(--hy-ink-2); }
    .row.bad { box-shadow: inset 4px 0 0 var(--hy-wait); }
    .tick { display: flex; justify-content: center; }
    .tick input { width: 22px; height: 22px; }
    .ok { color: var(--hy-ok); } .no { color: var(--hy-bad); font-weight: 600; }
    .ticket { display: flex; gap: var(--hy-3); align-items: center; min-width: 0; }
    .thumb { flex: none; width: 48px; height: 48px; border-radius: var(--hy-r-s); overflow: hidden; border: 1px solid var(--hy-line); display: grid; place-items: center; }
    .thumb img { width: 100%; height: 100%; object-fit: cover; }
    .thumb.none { background: var(--hy-ground); color: var(--hy-ink-2); }
    .what { display: grid; gap: 2px; min-width: 0; }
    .what strong { overflow-wrap: anywhere; }
    .what small, .entry { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .marks { display: flex; flex-wrap: wrap; gap: var(--hy-1); }
    .mark { padding: 1px var(--hy-2); border-radius: 999px; font-size: var(--hy-text-s); background: var(--hy-ground); color: var(--hy-ink-2); }
    .mark.warn { background: var(--hy-wait-soft); color: var(--hy-wait); font-weight: 600; }
    .num { text-align: end; font-variant-numeric: tabular-nums; }
    .cap { display: none; }
    .reason { display: grid; gap: var(--hy-1); }
    .nature { display: grid; gap: var(--hy-1); min-width: 0; }
    .bln { color: var(--hy-ink-2); overflow-wrap: anywhere; }
    .amount { text-align: end; font-variant-numeric: tabular-nums; }
    .problem { display: flex; gap: var(--hy-1); align-items: center; color: var(--hy-wait); font-size: var(--hy-text-s); }
    select.missing { border-color: var(--hy-wait); }
    .icon { width: 40px; height: 40px; border: 0; border-radius: var(--hy-r-s); background: transparent; color: var(--hy-ink-2); cursor: pointer; }
    .icon:hover { background: var(--hy-bad-soft); color: var(--hy-bad); }
    .empty { margin: 0; padding: var(--hy-5); text-align: center; color: var(--hy-ink-2); }
    .sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
    @media (max-width: 860px) {
      .lines { border: 0; background: transparent; gap: var(--hy-3); }
      .row.head { display: none; }
      .row { grid-template-columns: 40px minmax(0, 1fr) minmax(0, 1fr) 44px;
        grid-template-areas: 'tick ticket ticket act' 'tick nature nature nature' 'tick num kept kept' 'tick reason reason reason';
        border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); padding: var(--hy-3); gap: var(--hy-2); }
      .tick { grid-area: tick; align-self: start; padding-top: 12px; } .ticket { grid-area: ticket; } .nature { grid-area: nature; }
      .num { grid-area: num; text-align: start; } .kept { grid-area: kept; } .reason { grid-area: reason; } .act { grid-area: act; align-self: start; }
      .cap { display: block; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    }
  `,
})
export class BatchLinesComponent {
  readonly lines = input.required<BatchLine[]>();
  readonly natures = input<string[]>([]);
  /** False once the relevé is validated: everything is read only. */
  readonly edit = input(false);
  /** Ticket → what its delivery number says (BL7, BL8). */
  readonly deliveries = input<Record<string, string[]>>({});
  readonly changed = output<{ line: BatchLine; change: Change }>();
  readonly removed = output<BatchLine>();

  protected readonly dayText = day;
  protected readonly moneyText = moneyText;
  protected readonly natureText = natureText;
  protected readonly who = lineWho;
  protected readonly problem = lineProblem;
  protected readonly hasDelivery = hasDelivery;
  protected readonly markText = (m: Mark) => MARK_TEXT[m];
  protected readonly bad = (m: Mark) => MARK_BAD.has(m);
  protected readonly label = (n: string) => NATURE_LABEL[n as MovementNature] ?? n;
  protected readonly any = computed(() => this.lines().length > 0);

  protected reduced(l: BatchLine): boolean {
    return l.amount != null && l.retainedAmount != null && l.retainedAmount < l.amount;
  }

  /** The whole decision of the line is sent, with the part that changed. */
  protected send(l: BatchLine, part: Partial<Change>): void {
    const change: Change = { retained: l.retained, retainedAmount: l.retainedAmount, nature: l.nature, reason: l.reason, ...part };
    if (change.reason !== null && change.reason !== undefined) change.reason = change.reason.trim() || null;
    this.changed.emit({ line: l, change });
  }

  /** Sent when the person leaves the field; an amount that cannot be read goes back to the last one. */
  protected kept(l: BatchLine, field: HTMLInputElement): void {
    const value = readMoney(field.value);
    if (value === undefined || value === null || value <= 0) { field.value = l.counted == null ? '' : moneyText(l.counted); return; }
    if (value === l.counted) { field.value = moneyText(value); return; }
    this.send(l, { retainedAmount: value });
  }
}
