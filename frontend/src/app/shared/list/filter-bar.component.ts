import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, output, signal } from '@angular/core';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FormsModule } from '@angular/forms';
import { FieldComponent } from '@app/shared/forms/field.component';
import { Params, convertToParamMap } from '@angular/router';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { ListQuery, emptyQuery, fromParams, toParams, withFilter } from './list-query';

/** One promoted filter of a list (FB-01). The list chooses 3 to 5. */
export interface FilterDef {
  key: string;
  label: string;
  icon: string;
  kind: 'multi' | 'select' | 'date';
  options?: { value: string; label: string }[];
}

/** A saved view (FB-04): a name and the URL parameters it restores. */
export interface ListView {
  name: string;
  params: Params;
  /** true = shipped by HYDRA, cannot be deleted. */
  builtIn?: boolean;
}

const NONE: string[] = [];

/** T70: the filter people use most is on the line itself, as buttons, when it has few choices. */
const STATE_KEYS = ['status', 'state', 'due'];
const FEW = 6;

/**
 * F6 — the one filter bar of every list (FRONT-FOUNDATION §3, FB-01…07).
 * One line (T70): search, the states as buttons with their count (FB-03), « Filtres » for the rest and the saved views (personal, kept in this
 * browser), total of the filtered rows, « Exporter Excel ». Under it, a removable label per active filter and « Tout effacer ».
 * Native fields: the phone shows its own list. Each choice acts at once, there is no « Appliquer ».
 * It only emits a new query: the page puts it in the URL (FB-05) and the server filters (FB-07).
 */
@Component({
  selector: 'hydra-filter-bar',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ButtonComponent, DateInputComponent, FieldComponent, FormsModule, IconComponent, PanelComponent],
  template: `
    <div role="search">
      <div class="row">
        <span class="search">
          <hydra-icon name="search" />
          <input class="hy-input" type="search" [placeholder]="searchPlaceholder()" aria-label="Rechercher" [ngModel]="query().q" (ngModelChange)="typed($event)" />
        </span>
        @if (shownStates().length ? states() : null; as st) {
          <div class="states" role="group" [attr.aria-label]="st.label">
            <button type="button" [class.on]="!values(st.key).length" [attr.aria-pressed]="!values(st.key).length" (click)="set(st.key, [])">Tout</button>
            @for (o of shownStates(); track o.value) {
              <button type="button" [class.on]="values(st.key).includes(o.value)" [attr.aria-pressed]="values(st.key).includes(o.value)" (click)="toggle(st, o.value)">
                {{ o.label + ' ' }}@if (counts()[st.key]; as c) { <b>{{ c[o.value] ?? 0 }}</b> }</button>
            }
          </div>
        }
        <button type="button" class="more" aria-haspopup="dialog" [attr.aria-expanded]="open()" (click)="show()">
          <hydra-icon name="filter" /> Filtres @if (chosen() > 0) { <b>{{ chosen() }}</b> }</button>
        <span class="end">
          <span class="total" aria-live="polite"><strong>{{ total() }}</strong> {{ total() > 1 ? 'lignes' : 'ligne' }}</span>
          <hydra-button class="excel" icon="export" label="Exporter Excel" [busy]="exporting()" [disabled]="total() === 0" (press)="exportClick.emit()" />
        </span>
      </div>
      @if (chips().length) {
        <div class="chips">
          @for (c of chips(); track c.key + c.value) {
            <span class="chip">{{ c.label }}
              <button type="button" [attr.aria-label]="'Retirer le filtre ' + c.label" (click)="removeChip(c.key, c.value)"><hydra-icon name="close" /></button></span>
          }
          <button type="button" class="clear" (click)="clearAll()">Tout effacer</button>
        </div>
      }
    </div>
    @if (used()) {
    <hydra-panel kind="sheet" title="Filtres" [(open)]="open">
      @if (open()) {
        <div class="fields">
          @for (fd of others(); track fd.key) {
            @switch (fd.kind) {
              @case ('multi') {
                <fieldset><legend>{{ fd.label }}</legend>
                  @for (o of optionsWithCount(fd); track o.value) {
                    <label class="box"><input type="checkbox" [checked]="values(fd.key).includes(o.value)" (change)="toggle(fd, o.value)" /> {{ o.label }}</label>
                  } @empty { <span class="none">Aucun choix pour le moment.</span> }
                </fieldset>
              }
              @case ('select') {
                <hydra-field [label]="fd.label" [for]="'fb-' + listKey() + fd.key">
                  <select class="hy-input" [id]="'fb-' + listKey() + fd.key" (change)="set(fd.key, $any($event.target).value ? [$any($event.target).value] : [])">
                    <option value="" [selected]="!values(fd.key).length">Tous</option>
                    @for (o of optionsWithCount(fd); track o.value) { <option [value]="o.value" [selected]="values(fd.key)[0] === o.value">{{ o.label }}</option> }
                  </select>
                </hydra-field>
              }
              @case ('date') {
                <hydra-field [label]="fd.label" [for]="'fb-' + fd.key">
                  <hydra-date-input [inputId]="'fb-' + fd.key" [label]="fd.label" [value]="values(fd.key)[0] ?? ''" (valueChange)="set(fd.key, $event ? [$event] : [])" />
                </hydra-field>
              }
            }
          }
          <section>
            <h3>Vues</h3>
            <div class="views">
              @for (v of views(); track v.name) {
                <span class="view"><hydra-button [label]="v.name" (press)="applyView(v)" />
                  @if (!v.builtIn) { <button type="button" [attr.aria-label]="'Supprimer la vue ' + v.name" (click)="deleteView(v.name)"><hydra-icon name="remove" /></button> }</span>
              }
            </div>
            @if (naming()) {
              <div class="name"><input class="hy-input" [(ngModel)]="viewName" placeholder="Nom de la vue" aria-label="Nom de la vue" (keydown.enter)="saveView()" />
                <hydra-button icon="ok" label="Enregistrer" (press)="saveView()" /></div>
            } @else { <hydra-button kind="quiet" icon="add" label="Garder ces filtres comme une vue" (press)="naming.set(true)" /> }
          </section>
          <hydra-button class="excel-phone" icon="export" label="Exporter Excel" [busy]="exporting()" [disabled]="total() === 0" (press)="exportClick.emit()" />
        </div>
      }
      <div foot class="foot">
        @if (chips().length) { <hydra-button label="Tout effacer" (press)="clearAll()" /> }
        <hydra-button kind="main" [label]="total() > 1 ? 'Voir ' + total() + ' lignes' : total() ? 'Voir 1 ligne' : 'Aucune ligne : fermer'" (press)="open.set(false)" />
      </div>
    </hydra-panel>
    }
  `,
  styles: `
    .row { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); }
    .search { position: relative; flex: 1 1 200px; max-width: 320px; }
    .search hydra-icon { position: absolute; inset-block: 0; inset-inline-start: var(--hy-3); align-items: center; color: var(--hy-ink-2); }
    .search input { padding-inline-start: var(--hy-6); }
    .states { display: flex; max-width: 100%; overflow-x: auto; border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); scrollbar-width: thin; }
    .states button, .more { display: inline-flex; flex: none; align-items: center; gap: var(--hy-2); min-height: calc(var(--hy-touch) - 2px); padding: 0 var(--hy-3); border: 0; background: none;
      color: var(--hy-ink-2); font: 600 var(--hy-text)/1.2 var(--hy-font); white-space: nowrap; cursor: pointer; }
    .states button:hover { background: var(--hy-ground); }
    .states .on, .states .on:hover { background: var(--hy-brand-soft); color: var(--hy-brand-strong); }
    .states b, .more b { padding: 0 var(--hy-2); border-radius: 99px; background: var(--hy-ground); font-size: var(--hy-text-s); }
    .more { min-height: var(--hy-touch); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); }
    .more:hover { border-color: var(--hy-field-line); }
    .more b { background: var(--hy-brand); color: var(--hy-on-brand); }
    button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: -3px; }
    .end { display: flex; align-items: center; gap: var(--hy-3); margin-inline-start: auto; white-space: nowrap; }
    .chips { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); margin-top: var(--hy-2); }
    .chip { display: inline-flex; align-items: center; padding-inline-start: var(--hy-3); border-radius: 99px; background: var(--hy-brand-soft); color: var(--hy-brand-strong);
      font-size: var(--hy-text-s); font-weight: 600; }
    .chip button, .view > button { display: grid; place-items: center; min-width: var(--hy-5); min-height: var(--hy-5); padding: var(--hy-2); border: 0; background: none; color: inherit; cursor: pointer; }
    .clear { min-height: var(--hy-5); border: 0; background: none; color: var(--hy-bad); font: 600 var(--hy-text-s)/1.2 var(--hy-font); cursor: pointer; }
    .fields { display: grid; gap: var(--hy-4); }
    fieldset { display: grid; max-height: 240px; margin: 0; padding: 0; overflow: auto; border: 0; }
    legend, h3 { margin: 0 0 var(--hy-1); padding: 0; font-size: var(--hy-text); font-weight: 600; }
    .box { display: flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); }
    .box input { width: 20px; height: 20px; accent-color: var(--hy-brand); }
    .none { color: var(--hy-ink-2); }
    section { padding-top: var(--hy-4); border-top: 1px solid var(--hy-line); }
    .views, .name, .foot { display: flex; flex-wrap: wrap; gap: var(--hy-2); margin-bottom: var(--hy-2); }
    .view { display: inline-flex; color: var(--hy-ink-2); }
    .name input { flex: 1 1 160px; }
    .foot { margin: 0; }
    .foot hydra-button { flex: 1 1 auto; }
    .excel-phone { display: none; }
    @media (max-width: 640px) {
      .search { flex: 1 1 100%; max-width: none; }
      .states { flex: 1 1 100%; }
      .excel { display: none; }
      .excel-phone { display: flex; }
    }
  `,
})
export class FilterBarComponent {
  query = input.required<ListQuery>();
  filters = input<FilterDef[]>([]);
  /** Filter key → value → number of rows (FB-03). */
  counts = input<Record<string, Record<string, number>>>({});
  total = input(0);
  /** Key of the list for its saved views, e.g. 'bc'. */
  listKey = input.required<string>();
  defaultViews = input<ListView[]>([]);
  defaultSort = input('');
  searchPlaceholder = input('Rechercher…');
  exporting = input(false);

  queryChange = output<ListQuery>();
  exportClick = output<void>();

  naming = signal(false);
  /** The panel « Filtres ». */
  open = signal(false);
  /** The filter shown as buttons on the line, and those of the panel. */
  states = computed(() => this.filters().find(f => f.kind !== 'date' && STATE_KEYS.includes(f.key) && (f.options?.length ?? 0) > 0 && f.options!.length <= FEW) ?? null);
  others = computed(() => this.filters().filter(f => f !== this.states()));
  /** With counts, a state without any line is noise: only those that have some, and the chosen ones. */
  shownStates = computed(() => {
    const st = this.states(), counts = st && this.counts()[st.key];
    return (st?.options ?? []).filter(o => !counts || (counts[o.value] ?? 0) > 0 || this.values(st!.key).includes(o.value));
  });
  /** The panel is made when it is asked for, then kept, so the browser gives the focus back to the button. */
  used = signal(false);
  /** Filters chosen in the panel: the number on its button. */
  chosen = computed(() => this.others().filter(f => (this.query().f[f.key]?.length ?? 0) > 0).length);
  viewName = '';
  private saved = signal<ListView[]>([]);
  private searchTimer: ReturnType<typeof setTimeout> | null = null;

  constructor() {
    inject(DestroyRef).onDestroy(() => { if (this.searchTimer) clearTimeout(this.searchTimer); });
    queueMicrotask(() => this.saved.set(this.readViews()));
  }

  personalViews = computed(() => this.saved());
  views = computed<ListView[]>(() => [
    { name: 'Toutes les lignes', params: {}, builtIn: true },
    ...this.defaultViews().map(v => ({ ...v, builtIn: true })),
    ...this.saved(),
  ]);

  chips = computed(() => {
    const q = this.query();
    const out: { key: string; value: string; label: string }[] = [];
    if (q.q.trim()) out.push({ key: 'q', value: q.q, label: `Recherche : ${q.q.trim()}` });
    for (const fd of this.filters()) {
      for (const v of q.f[fd.key] ?? []) {
        const text = fd.options?.find(o => o.value === v)?.label ?? (fd.kind === 'date' ? this.frDate(v) : v);
        out.push({ key: fd.key, value: v, label: `${fd.label} : ${text}` });
      }
    }
    return out;
  });

  // The template reads these at every refresh: they must give the same list until something changes.
  // A new list each time makes PrimeNG 21 ask for another refresh, for ever, and the page freezes.
  private selected = computed<Record<string, string[]>>(() =>
    Object.fromEntries(Object.entries(this.query().f).map(([key, values]) => [key, [...values]])));
  private optionLists = computed(() => new Map(this.filters().map(fd => {
    const counts = this.counts()[fd.key];
    return [fd.key, (fd.options ?? []).map(o => ({
      value: o.value,
      label: counts ? `${o.label} (${counts[o.value] ?? 0})` : o.label,
    }))] as const;
  })));

  values(key: string): string[] {
    return this.selected()[key] ?? NONE;
  }

  optionsWithCount(fd: FilterDef): { value: string; label: string }[] {
    return this.optionLists().get(fd.key) ?? [];
  }

  /** FB-06: live update; the search waits 300 ms after the last key. */
  typed(text: string): void {
    if (this.searchTimer) clearTimeout(this.searchTimer);
    this.searchTimer = setTimeout(() => this.queryChange.emit({ ...this.query(), q: text, page: 0 }), 300);
  }

  show(): void { this.used.set(true); this.open.set(true); }

  /** Several values for a « multi » filter, one for the others; the same choice again removes it. */
  toggle(fd: FilterDef, value: string): void {
    const now = this.values(fd.key);
    this.set(fd.key, now.includes(value) ? now.filter(v => v !== value) : fd.kind === 'multi' ? [...now, value] : [value]);
  }

  set(key: string, values: string[]): void {
    this.queryChange.emit(withFilter(this.query(), key, values));
  }

  removeChip(key: string, value: string): void {
    if (key === 'q') { this.queryChange.emit({ ...this.query(), q: '', page: 0 }); return; }
    this.set(key, this.values(key).filter(v => v !== value));
  }

  clearAll(): void {
    this.queryChange.emit({ ...emptyQuery(this.query().sort), size: this.query().size });
  }

  applyView(view: ListView | null): void {
    if (!view) return;
    const keys = this.filters().map(f => f.key);
    this.queryChange.emit(fromParams(convertToParamMap(view.params), keys, this.defaultSort()));
  }

  saveView(): void {
    const name = this.viewName.trim();
    if (!name) return;
    const params = toParams({ ...this.query(), page: 0 }, this.defaultSort());
    const next = [...this.saved().filter(v => v.name !== name), { name, params }];
    this.writeViews(next);
    this.viewName = '';
    this.naming.set(false);
  }

  deleteView(name: string): void {
    this.writeViews(this.saved().filter(v => v.name !== name));
  }

  private storageKey(): string {
    return `hydra.views.${this.listKey()}`;
  }

  private readViews(): ListView[] {
    try {
      const raw = localStorage.getItem(this.storageKey());
      const parsed: unknown = raw ? JSON.parse(raw) : [];
      return Array.isArray(parsed)
        ? parsed.filter((v): v is ListView => typeof v?.name === 'string' && typeof v?.params === 'object')
        : [];
    } catch {
      return [];
    }
  }

  private writeViews(views: ListView[]): void {
    this.saved.set(views);
    try { localStorage.setItem(this.storageKey(), JSON.stringify(views)); } catch { /* private mode: kept in memory */ }
  }

  private frDate(iso: string): string {
    const [y, m, d] = iso.split('-');
    return d && m && y ? `${d}/${m}/${y}` : iso;
  }
}
