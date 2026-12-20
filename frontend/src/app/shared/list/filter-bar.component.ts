import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, output, signal } from '@angular/core';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FormsModule } from '@angular/forms';
import { Params, convertToParamMap } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { InputTextModule } from 'primeng/inputtext';
import { MultiSelectModule } from 'primeng/multiselect';
import { SelectModule } from 'primeng/select';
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

/**
 * F6 — the one filter bar of every list (FRONT-FOUNDATION §3, FB-01…07).
 * Search + promoted filters, a removable chip per active filter, « Tout effacer », count per status (FB-03),
 * saved views (personal, kept in this browser), total of filtered rows and « Exporter Excel ».
 * It only emits a new query: the page puts it in the URL (FB-05) and the server filters (FB-07).
 */
@Component({
    selector: 'hydra-filter-bar',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [DateInputComponent, FormsModule, ButtonModule, InputTextModule, MultiSelectModule, SelectModule],
    template: `
    <div class="bar" role="search" [class.open]="open()">
      <div class="row">
        <span class="search">
          <i class="pi pi-search" aria-hidden="true"></i>
          <input pInputText type="search" [placeholder]="searchPlaceholder()" aria-label="Rechercher"
                 [ngModel]="query().q" (ngModelChange)="typed($event)" />
        </span>
        <!-- Phone: the search stays, the filters fold under one button (a site phone has no room for five lists). -->
        <button type="button" class="fold-btn" [attr.aria-expanded]="open()" (click)="open.set(!open())">
          <i class="pi pi-sliders-h" aria-hidden="true"></i> Filtres@if (chosen() > 0) { <span class="n">{{ chosen() }}</span> }
        </button>

        @for (fd of filters(); track fd.key) {
          @switch (fd.kind) {
            @case ('multi') {
              <p-multiselect [options]="optionsWithCount(fd)" optionLabel="label" optionValue="value"
                             [ngModel]="values(fd.key)" (ngModelChange)="set(fd.key, $event ?? [])"
                             [placeholder]="fd.label" [ariaLabel]="fd.label" display="comma"
                             [showToggleAll]="false" [filter]="false" styleClass="flt" />
            }
            @case ('select') {
              <p-select [options]="fd.options ?? []" optionLabel="label" optionValue="value"
                        [ngModel]="values(fd.key)[0] ?? null" (ngModelChange)="set(fd.key, $event ? [$event] : [])"
                        [placeholder]="fd.label" [ariaLabel]="fd.label" [showClear]="true" styleClass="flt" />
            }
            @case ('date') {
              <label class="date">
                <span><i class="pi" [class]="fd.icon" aria-hidden="true"></i> {{ fd.label }}</span>
                <hydra-date-input [inputId]="'fb-' + fd.key" [label]="fd.label" [value]="values(fd.key)[0] ?? ''" (valueChange)="set(fd.key, $event ? [$event] : [])" />
              </label>
            }
          }
        }

        <span class="spacer"></span>

        <p-select [options]="views()" optionLabel="name" [ngModel]="null" (ngModelChange)="applyView($event)"
                  placeholder="Vues" ariaLabel="Vues enregistrées" styleClass="views" />
      </div>

      <div class="row chips-row">
        @for (c of chips(); track c.key + c.value) {
          <span class="chip">
            {{ c.label }}
            <button type="button" class="chip-x" [attr.aria-label]="'Retirer le filtre ' + c.label"
                    (click)="removeChip(c.key, c.value)"><i class="pi pi-times" aria-hidden="true"></i></button>
          </span>
        }
        @if (chips().length > 0) {
          <button type="button" class="clear" (click)="clearAll()">
            <i class="pi pi-filter-slash" aria-hidden="true"></i> Tout effacer
          </button>
        }
        @if (personalViews().length > 0) {
          <span class="my-views">
            @for (v of personalViews(); track v.name) {
              <button type="button" class="view-x" [attr.aria-label]="'Supprimer la vue ' + v.name"
                      (click)="deleteView(v.name)"><i class="pi pi-trash" aria-hidden="true"></i> {{ v.name }}</button>
            }
          </span>
        }
        @if (naming()) {
          <span class="name-view">
            <input pInputText [(ngModel)]="viewName" placeholder="Nom de la vue" aria-label="Nom de la vue"
                   (keydown.enter)="saveView()" />
            <button pButton type="button" label="Enregistrer" icon="pi pi-check" size="small"
                    [disabled]="!viewName.trim()" (click)="saveView()"></button>
            <button pButton type="button" label="Annuler" icon="pi pi-times" size="small" [text]="true"
                    (click)="naming.set(false)"></button>
          </span>
        } @else {
          <button pButton type="button" class="act" label="Enregistrer la vue" icon="pi pi-bookmark" size="small"
                  [text]="true" (click)="naming.set(true)"></button>
        }
        <span class="spacer"></span>
        <span class="total" aria-live="polite"><strong>{{ total() }}</strong> {{ total() > 1 ? 'lignes' : 'ligne' }}</span>
        <button pButton type="button" class="act" label="Exporter Excel" icon="pi pi-file-excel" size="small"
                severity="secondary" [loading]="exporting()" [disabled]="total() === 0"
                (click)="exportClick.emit()"></button>
      </div>
    </div>
  `,
    styles: [`
    .bar { background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); padding: 10px 12px;
           display: flex; flex-direction: column; gap: 8px; }
    .row { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
    .spacer { flex: 1; }
    .search { position: relative; display: inline-flex; align-items: center; }
    .search i { position: absolute; inset-inline-start: 10px; color: var(--hy-ink-2); }
    .search { flex: 1 1 200px; max-width: 320px; }
    .search input { width: 100%; padding-inline-start: 32px; }
    :host ::ng-deep .flt { min-width: 170px; }
    :host ::ng-deep .views { min-width: 150px; }
    .date { display: inline-flex; align-items: center; gap: 6px; font-size: 13px; color: var(--hy-ink-2); }
    .date input { border: 1px solid var(--hy-field-line); border-radius: 6px; padding: 6px 8px; font: inherit; }
    .name-view { display: inline-flex; gap: 6px; align-items: center; }
    .chips-row { min-height: 30px; font-size: 13px; }
    .chip { display: inline-flex; align-items: center; gap: 4px; background: var(--hy-brand-soft); color: var(--hy-brand-strong);
            border-radius: 999px; padding-block: 3px; padding-inline: 10px 4px; font-weight: 600; }
    .chip-x, .clear, .view-x { border: 0; background: transparent; cursor: pointer; color: inherit; font: inherit; }
    .chip-x { border-radius: 999px; padding: 2px 4px; }
    .chip-x:hover { background: var(--hy-surface); }
    .clear { color: var(--hy-bad); font-weight: 600; }
    .my-views { display: inline-flex; gap: 4px; }
    .fold-btn { display: none; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); padding: 0 var(--hy-3);
                border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: inherit; font-weight: 600; }
    .fold-btn .n { background: var(--hy-brand); color: var(--hy-on-brand); border-radius: 999px; padding: 0 var(--hy-2); font-size: var(--hy-text-s); }
    @media (max-width: 640px) {
      .fold-btn { display: inline-flex; }
      .search { max-width: none; }
      .bar:not(.open) .row:first-child > :not(.search):not(.fold-btn) { display: none; }
      .bar:not(.open) .act, .bar:not(.open) .my-views { display: none; }
      .bar.open .row:first-child > :not(.search):not(.fold-btn):not(.spacer) { flex: 1 1 100%; }
    }
    .view-x { color: var(--hy-ink-2); font-size: 12px; }
    .total { color: var(--hy-ink); }
    @media (max-width: 640px) { .search { flex: 1 1 100%; max-width: none; } :host ::ng-deep .flt, :host ::ng-deep .views { flex: 1 1 40%; min-width: 0; } .row > .spacer { display: none; } .total { margin-inline-start: auto; } }
  `]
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
  /** Phone only: the filters are shown. */
  open = signal(false);
  /** Filters chosen (the search apart): the number on the « Filtres » button of a phone. */
  chosen = computed(() => Object.values(this.query().f).filter(v => v.length > 0).length);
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
