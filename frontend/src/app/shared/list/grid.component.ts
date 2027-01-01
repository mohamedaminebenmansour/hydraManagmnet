import { ChangeDetectionStrategy, Component, computed, effect, input, output, signal, untracked } from '@angular/core';
import { ButtonComponent } from '@app/shared/ui/button.component';

export type CardPlace = 'title' | 'amount' | 'state' | 'date' | 'place';

/** T434: what a 'door' cell holds: a button that opens something about the row, or only the words (open = false). note: small, under it. */
export interface Door { label: string; open: boolean; note?: string }

/** How a cell is shown. 'status' uses the list's statusVisual (colour + icon + word, DESIGN-RULES §4). 'door' holds a `Door`; a press goes out by `door`, not by `rowClick`. */
export interface GridColumn {
  key: string;
  label: string;
  kind?: 'text' | 'mono' | 'date' | 'num' | 'money' | 'status' | 'door';
  /** Text columns: a second value, small, under the first one. Two facts that belong together use one column. */
  sub?: string;
  /** T70, phone: the place of this column in the card, when the usual one is wrong (see `cardOf`). */
  card?: CardPlace;
  /** Sort key sent to the server (must be in the server allow-list, FB-07). No key = not sortable. */
  sortKey?: string;
}

const MONEY = new Intl.NumberFormat('fr-FR', { minimumFractionDigits: 3, maximumFractionDigits: 3 });

/** A money cell: always 3 decimals; « — » when there is no value (never 0, which would be a lie). */
export function moneyCell(v: unknown): string {
  return typeof v === 'number' && !isNaN(v) ? MONEY.format(v) : '—';
}

/**
 * T70: what a phone shows of a row, four lines at most: the name and the amount, the state and the date, the site. The rest waits under « Tout voir ».
 * The name is the first text that is not a site; the amount is the last one of the list (what is left), else the first number.
 */
export function cardOf(columns: GridColumn[]): Record<string, CardPlace> {
  const out: Record<string, CardPlace> = {};
  const take = (place: CardPlace, ...choices: (GridColumn | undefined)[]) => {
    const c = columns.find(x => x.card === place) ?? choices.find(x => x && !x.card && !out[x.key]);
    if (c) out[c.key] = place;
  };
  const text = (c: GridColumn) => !c.kind || c.kind === 'text';
  take('state', columns.find(c => c.kind === 'status'));
  take('amount', columns.filter(c => c.kind === 'money').at(-1), columns.find(c => c.kind === 'num'));
  take('date', columns.find(c => c.kind === 'date'));
  take('title', columns.find(c => text(c) && c.key !== 'projectName'), columns.find(c => c.kind === 'mono'), columns.find(text));
  take('place', columns.find(c => c.key === 'projectName'), columns.find(c => text(c) && !out[c.key]), columns.find(c => c.kind === 'mono' && !out[c.key]));
  return out;
}

export interface StatusLook { label: string; icon: string; color: string; soft: string }

/**
 * F6 — the shared table of every « Liste » page (FRONT-FOUNDATION §4 hydra-grid): rows come already filtered,
 * sorted and paged by the server; it shows them, the sort arrows, the pager and the empty / loading / error states.
 */
@Component({
    selector: 'hydra-grid',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [ButtonComponent],
    template: `
    @if (error()) {
      <div class="blank error" role="alert">
        <i class="pi pi-exclamation-triangle" aria-hidden="true"></i>
        <p>Impossible de charger la liste.</p>
        <hydra-button label="Réessayer" icon="retry" kind="main" (press)="retry.emit()" />
      </div>
    } @else if (loading() && rows().length === 0) {
      <!-- The shape of the list while it loads: the page does not jump when the rows arrive. -->
      <div class="wrap skeleton" role="status" aria-label="Chargement de la liste">
        @for (i of [1, 2, 3, 4, 5]; track i) { <div class="bar"><span></span><span></span><span></span></div> }
      </div>
    } @else if (rows().length === 0) {
      <div class="blank">
        <i class="pi pi-inbox" aria-hidden="true"></i>
        <p>{{ emptyText() }}</p>
        @if (filtered()) {
          @if (outside(); as n) {
            <p class="outside" role="status">{{ n > 1 ? n + ' lignes existent' : '1 ligne existe' }} sans ces filtres.</p>
          }
          <hydra-button [label]="outside() ? 'Tout afficher' : 'Effacer les filtres'" icon="close" (press)="clearFilters.emit()" />
        }
        <ng-content select="[empty]" />
      </div>
    } @else {
      <div class="wrap" [class.busy]="loading()" [class.dense]="columns().length > 6">
        <table>
          <thead>
            <tr>
              @if (selectable()) {
                <th class="pick"><input type="checkbox" aria-label="Choisir toutes les lignes de la page" [checked]="allPicked()"
                       [indeterminate]="picked().size > 0 && !allPicked()" (change)="pickAll($any($event.target).checked)" /></th>
              }
              @for (c of columns(); track c.key) {
                <th [class.num]="c.kind === 'num' || c.kind === 'money'" [attr.aria-sort]="ariaSort(c)">
                  @if (c.sortKey) {
                    <button type="button" class="sort" (click)="sortBy(c)">
                      {{ c.label }}
                      <i class="pi" [class]="sortIcon(c)" aria-hidden="true"></i>
                    </button>
                  } @else {
                    {{ c.label }}
                  }
                </th>
              }
            </tr>
          </thead>
          <tbody>
            @for (r of rows(); track $index; let i = $index) {
              <tr tabindex="0" [class.on]="picked().has(i)" [class.full]="full().has(i)" (click)="rowClick.emit(r)" (keydown.enter)="rowClick.emit(r)">
                @if (selectable()) {
                  <td class="pick" (click)="$event.stopPropagation()"><input type="checkbox" [attr.aria-label]="'Choisir la ligne ' + (i + 1)"
                      [checked]="picked().has(i)" (change)="pick(i, $any($event.target).checked)" /></td>
                }
                @for (c of columns(); track c.key) {
                  @switch (c.kind) {
                    @case ('status') {
                      <td class="state-cell" [class]="card()[c.key] ?? 'rest'" [attr.data-label]="card()[c.key] ? null : c.label">
                        @if (look(r[c.key]); as s) {
                          <span class="chip" [style.--c]="s.color" [style.--s]="s.soft">
                            <i class="pi" [class]="s.icon" aria-hidden="true"></i> {{ s.label }}
                          </span>
                        }
                      </td>
                    }
                    @case ('date') { <td [class]="card()[c.key] ?? 'rest'" [attr.data-label]="c.label">{{ frDate(r[c.key]) }}</td> }
                    @case ('money') { <td class="num" [class]="card()[c.key] ?? 'rest'" [attr.data-label]="c.label">{{ money(r[c.key]) }}</td> }
                    @case ('num') { <td class="num" [class]="card()[c.key] ?? 'rest'" [attr.data-label]="c.label">{{ r[c.key] ?? 0 }}</td> }
                    @case ('door') {
                      <td class="door" [attr.data-label]="c.label" (click)="$event.stopPropagation()" (keydown.enter)="$event.stopPropagation()">
                        @if (doorOf(r[c.key]); as d) {
                          @if (d.open) { <button type="button" (click)="door.emit(r)">{{ d.label }}</button> } @else { <span>{{ d.label }}</span> }
                          @if (d.note) { <small>{{ d.note }}</small> }
                        }</td>
                    }
                    @case ('mono') { <td class="mono" [class]="card()[c.key] ?? 'rest'" [attr.data-label]="c.label">{{ r[c.key] || '—' }}</td> }
                    @default { <td [class]="card()[c.key] ?? 'rest'" [class.two]="c.sub" [attr.data-label]="c.label"><span><bdi>{{ r[c.key] || '—' }}</bdi>@if (c.sub && r[c.sub]) { <small>{{ r[c.sub] }}</small> }</span></td> }
                  }
                }
                @if (foldable()) {
                  <td class="see" (click)="$event.stopPropagation()" (keydown.enter)="$event.stopPropagation()">
                    <button type="button" [attr.aria-expanded]="full().has(i)" (click)="unfold(i)">{{ full().has(i) ? 'Voir moins' : 'Tout voir' }}</button></td>
                }
              </tr>
            }
          </tbody>
          @if (footer()) {
            <!-- Like Excel: the total of the filtered rows (from the server, exact), and the sum of the chosen rows (here, in millimes). -->
            <tfoot>
              @if (totals(); as t) {
                <tr>
                  @if (selectable()) { <td></td> }
                  @for (c of columns(); track c.key; let first = $first) {
                    @if (c.kind === 'money' && t[c.key] != null) { <td class="num" [attr.data-label]="c.label">{{ money(t[c.key]) }}</td> }
                    @else if (first) { <th scope="row">Total des {{ total() }} lignes filtrées</th> }
                    @else { <td></td> }
                  }
                </tr>
              }
              @if (picked().size > 0) {
                <tr class="chosen">
                  @if (selectable()) { <td></td> }
                  @for (c of columns(); track c.key; let first = $first) {
                    @if (c.kind === 'money') { <td class="num" [attr.data-label]="c.label">{{ money(pickedSum()[c.key]) }}</td> }
                    @else if (first) { <th scope="row">Sélection : {{ picked().size }} {{ picked().size > 1 ? 'lignes' : 'ligne' }}</th> }
                    @else { <td></td> }
                  }
                </tr>
              }
            </tfoot>
          }
        </table>
      </div>
      <nav class="pager" aria-label="Pages">
        <span>Lignes {{ firstRow() }}–{{ lastRow() }} sur {{ total() }}</span>
        <hydra-button label="Précédent" icon="back" kind="quiet" [disabled]="page() === 0" (press)="pageChange.emit(page() - 1)" />
        <span>Page {{ page() + 1 }} / {{ pageCount() }}</span>
        <hydra-button label="Suivant" icon="open" kind="quiet" [disabled]="page() + 1 >= pageCount()" (press)="pageChange.emit(page() + 1)" />
      </nav>
    }
  `,
    styles: [`
    .wrap { background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); overflow: auto; }
    .wrap.busy { opacity: .6; }
    table { width: 100%; border-collapse: collapse; }
    th { color: var(--hy-ink-2); font-weight: 600; font-size: var(--hy-text-s); text-align: start; padding: 10px var(--hy-4);
         border-bottom: 1px solid var(--hy-line); white-space: nowrap; }
    td { padding: 11px var(--hy-4); border-bottom: 1px solid var(--hy-line); }
    .num { text-align: end; font-variant-numeric: tabular-nums; white-space: nowrap; }
    .mono { font-weight: 600; font-variant-numeric: tabular-nums; white-space: nowrap; }
    .two { min-width: 170px; }
    /* T203: many columns: less space between them, so that the last amount is seen at 1280 px without pushing the table. */
    @media (min-width: 641px) { .dense th, .dense td { padding-inline: var(--hy-2); } .dense .two { min-width: 120px; } .dense th.num { white-space: normal; } }
    small { display: block; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    tbody tr { cursor: pointer; }
    tbody tr:hover td { background: var(--hy-ground); }
    tbody tr:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: -3px; }
    tbody tr:last-child td { border-bottom: none; }
    tbody tr.on td { background: var(--hy-brand-soft); }
    .pick { width: 40px; text-align: center; }
    .pick input { width: 18px; height: 18px; cursor: pointer; }
    tfoot th, tfoot td { padding: 10px var(--hy-4); border-top: 1px solid var(--hy-line); font-weight: 700; text-align: start; }
    tfoot th { white-space: normal; } /* on one line it widened the first column and pushed the last amount out */
    tfoot td.num { text-align: end; }
    tfoot .chosen th, tfoot .chosen td { background: var(--hy-brand-soft); }
    .sort { border: 0; background: transparent; font: inherit; color: inherit; cursor: pointer; display: inline-flex; gap: var(--hy-1); align-items: center; padding: 0; }
    .chip { display: inline-flex; white-space: nowrap; align-items: center; gap: 6px; padding: 3px var(--hy-2); border-radius: var(--hy-r-s);
            font-size: var(--hy-text-s); font-weight: 600; background: var(--s); color: var(--c); }
    .blank { background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); padding: var(--hy-6) var(--hy-4); text-align: center;
             color: var(--hy-ink-2); display: flex; flex-direction: column; align-items: center; gap: var(--hy-3); }
    .blank i { font-size: var(--hy-title-l); }
    .blank.error i { color: var(--hy-bad); }
    .skeleton { display: grid; gap: 0; }
    .bar { display: grid; grid-template-columns: 2fr 1fr 1fr; gap: var(--hy-4); padding: 14px var(--hy-4); border-bottom: 1px solid var(--hy-line); }
    .bar:last-child { border-bottom: 0; }
    .bar span { height: 12px; border-radius: var(--hy-r-s); background: var(--hy-ground); animation: pulse 1.2s ease-in-out infinite alternate; }
    @keyframes pulse { from { opacity: 1; } to { opacity: .45; } }
    @media (prefers-reduced-motion: reduce) { .bar span { animation: none; } }
    .blank p { margin: 0; }
    .blank .outside { font-weight: 600; color: var(--hy-ink); }
    .pager { display: flex; flex-wrap: wrap; justify-content: flex-end; align-items: center; gap: var(--hy-2); margin-top: var(--hy-2); font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .see { display: none; }
    .door button { min-height: var(--hy-touch); padding: 0; border: 0; background: none; color: var(--hy-brand-strong); font: inherit; text-align: start; text-decoration: underline; cursor: pointer; }
    .door button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    /* On a phone each row is a card of four lines at most (T70): name and amount, state and date, site and « Tout voir », which opens the rest. */
    @media (max-width: 640px) {
      thead { display: none; }
      table, tbody, tfoot { display: block; }
      tfoot tr { display: grid; gap: 2px; padding: var(--hy-3) var(--hy-4); border-top: 1px solid var(--hy-line); }
      tfoot th, tfoot td { border: 0; padding: 2px 0; }
      tfoot td:empty { display: none; }
      tfoot td, .rest { display: flex; justify-content: space-between; gap: var(--hy-4); text-align: end; overflow-wrap: anywhere; }
      tfoot td[data-label]::before, .rest[data-label]::before { content: attr(data-label); flex: none; max-width: 45%; color: var(--hy-ink-2); text-align: start; font-weight: 400; white-space: normal; }
      tbody tr { display: grid; grid-template-columns: auto minmax(0, 1fr) auto; align-items: center; row-gap: 2px; padding: var(--hy-3) var(--hy-4); border-bottom: 1px solid var(--hy-line); }
      tbody tr:last-child { border-bottom: 0; }
      tbody tr:hover td { background: none; }
      tbody td { padding: 0; border: 0; }
      tbody td.pick { grid-area: 1 / 1 / 3 / 2; width: auto; padding-inline-end: var(--hy-3); }
      td.title { grid-area: 1 / 2; min-width: 0; font-weight: 700; overflow-wrap: anywhere; }
      td.title small { font-weight: 400; }
      tbody td.amount { grid-area: 1 / 3; padding-inline-start: var(--hy-3); align-self: start; font-weight: 700; }
      td.amount::before { content: attr(data-label); display: block; font-size: var(--hy-text-s); font-weight: 400; color: var(--hy-ink-2); }
      td.state { grid-area: 2 / 2; }
      td.date { grid-area: 2 / 3; text-align: end; color: var(--hy-ink-2); }
      td.place { grid-area: 3 / 2; min-width: 0; color: var(--hy-ink-2); overflow-wrap: anywhere; }
      tbody td.see { display: block; grid-area: 3 / 3; padding-inline-start: var(--hy-3); text-align: end; }
      .see button { min-height: var(--hy-touch); margin: calc(-1 * var(--hy-2)) 0; padding: 0; border: 0; background: none; color: var(--hy-brand); font: 600 var(--hy-text-s)/1.2 var(--hy-font); }
      .see button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
      tbody .rest { display: none; }
      tbody td.door { grid-column: 1 / -1; }
      tbody .full .rest { display: flex; grid-column: 1 / -1; }
      .two { min-width: 0; }
      .pager { justify-content: center; }
    }
  `]
})
export class GridComponent {
  columns = input.required<GridColumn[]>();
  rows = input.required<Record<string, unknown>[]>();
  total = input(0);
  /** Total of the filtered rows per money column, computed by the server (BigDecimal). Null: no total line. */
  totals = input<Record<string, number | null> | null>(null);
  /** Rows can be chosen: their sum per money column is shown, labelled « Sélection ». */
  selectable = input(false);
  /** A search or a filter is on: the empty state offers « Effacer les filtres » (isFiltered in list-query.ts). */
  filtered = input(false);
  /** Lines of the same list without any filter, when the filtered list is empty: an empty screen never hides that records exist. */
  outside = input<number | null>(null);
  clearFilters = output<void>();
  page = input(0);
  size = input(50);
  sort = input('');
  loading = input(false);
  error = input(false);
  emptyText = input('Aucune ligne ne correspond aux filtres.');
  statusVisual = input<(status: string) => StatusLook>(s => ({ label: s, icon: 'pi-circle', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' }));

  rowClick = output<Record<string, unknown>>();
  door = output<Record<string, unknown>>();
  sortChange = output<string>();
  pageChange = output<number>();
  retry = output<void>();

  money = moneyCell;

  /** Indexes of the chosen rows on this page. New rows (page, filter, reload) = nothing chosen. */
  readonly picked = signal<ReadonlySet<number>>(new Set());
  readonly allPicked = computed(() => this.rows().length > 0 && this.picked().size === this.rows().length);
  readonly footer = computed(() => !!this.totals() || this.picked().size > 0);
  /** Sum per money column of the chosen rows, in whole millimes so that 0,1 + 0,2 stays 0,300. */
  readonly pickedSum = computed(() => {
    const sums: Record<string, number> = {};
    for (const c of this.columns().filter(c => c.kind === 'money')) {
      let m = 0;
      for (const i of this.picked()) m += Math.round(Number(this.rows()[i]?.[c.key] ?? 0) * 1000);
      sums[c.key] = m / 1000;
    }
    return sums;
  });

  readonly card = computed(() => cardOf(this.columns()));
  readonly cardSize = computed(() => Object.keys(this.card()).length);
  /** A door is always seen on a phone: it does not count among what « Tout voir » opens. */
  readonly foldable = computed(() => this.columns().filter(c => c.kind !== 'door').length > this.cardSize());
  /** Phone: the cards opened with « Tout voir ». */
  readonly full = signal<ReadonlySet<number>>(new Set());

  constructor() {
    effect(() => { this.rows(); untracked(() => { this.picked.set(new Set()); this.full.set(new Set()); }); });
  }

  unfold(i: number): void {
    this.full.update(now => { const next = new Set(now); if (!next.delete(i)) next.add(i); return next; });
  }

  pick(i: number, on: boolean): void {
    const next = new Set(this.picked());
    if (on) next.add(i); else next.delete(i);
    this.picked.set(next);
  }

  pickAll(on: boolean): void {
    this.picked.set(on ? new Set(this.rows().map((_, i) => i)) : new Set());
  }

  pageCount = computed(() => Math.max(1, Math.ceil(this.total() / this.size())));
  firstRow = computed(() => (this.total() === 0 ? 0 : this.page() * this.size() + 1));
  lastRow = computed(() => Math.min(this.total(), (this.page() + 1) * this.size()));

  doorOf(v: unknown): Door | null { return (v as Door | null) ?? null; }

  look(v: unknown): StatusLook | null {
    return typeof v === 'string' && v ? this.statusVisual()(v) : null;
  }

  sortBy(c: GridColumn): void {
    if (!c.sortKey) return;
    // first click: ascending; on the sorted column: flip
    this.sortChange.emit(this.sort() === c.sortKey ? `-${c.sortKey}` : c.sortKey);
  }

  sortIcon(c: GridColumn): string {
    if (this.sort() === c.sortKey) return 'pi-sort-amount-up-alt';
    if (this.sort() === `-${c.sortKey}`) return 'pi-sort-amount-down';
    return 'pi-sort-alt';
  }

  ariaSort(c: GridColumn): string | null {
    if (!c.sortKey) return null;
    if (this.sort() === c.sortKey) return 'ascending';
    if (this.sort() === `-${c.sortKey}`) return 'descending';
    return 'none';
  }

  frDate(v: unknown): string {
    if (typeof v !== 'string' || !v) return '—';
    const [y, m, d] = v.slice(0, 10).split('-');
    return d && m && y ? `${d}/${m}/${y}` : v;
  }
}
