import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { plain } from '@app/shared/forms/pick.component';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent, StatusLook } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, isFiltered, cleared, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { DashFigureComponent } from '../dashboard/figure.component';
import { statementText } from '../dashboard/dashboard-words';
import { Forecast, ForecastApi, ForecastLine } from './forecast.api';
import { LOW_LOOK, SOURCES, lowLook, day, lineLink, lineNote, lowNote, matches, weekState, weekText } from './forecast-words';
import { ForecastItemComponent } from './item-dialog.component';
import { TaxCalendarComponent } from './tax-dialog.component';

const KEYS = ['week', 'source', 'direction'];
const NONE: StatusLook = { label: '—', icon: 'pi-minus', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' };

/**
 * T31 « Prévision » (docs/modules/cash/prevision-13-semaines.md §4.1): the money of the next 13 weeks. One request; every figure is calculated
 * by the server. The weeks first (where it gets short), then every line with where it comes from.
 */
@Component({
  selector: 'app-forecast',
  imports: [ButtonComponent, DashFigureComponent, ErrorComponent, FilterBarComponent, ForecastItemComponent, GridComponent, IconComponent, PageComponent,
    TaxCalendarComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Prévision" [sub]="sub()">
      @if (data()?.canTaxes) { <hydra-button action icon="taxes" label="Échéances fiscales" (press)="taxes().show()" /> }
      @if (data()?.canEdit) { <hydra-button action kind="main" icon="add" label="Ajouter une prévision" (press)="item().show(null, data()!.today)" /> }
      @if (failed()) { <hydra-error text="Impossible de lire la prévision." (retry)="load()" /> }
      @else if (data(); as f) {
        <div class="stack">
          <section class="sentence" aria-label="En une phrase">
            @for (w of f.sentence; track $index) { <p>{{ w }}</p> }
            @if (f.part) { <p class="part"><hydra-icon name="info" /> Vous voyez une partie des comptes seulement : cette prévision est celle de votre partie.</p> }
          </section>

          <section class="figures" aria-label="Les chiffres">
            <app-dash-figure label="Aujourd'hui" icon="money" [value]="f.plan.start" [words]="f.plan.countFirst ? 'Comptez d\\'abord' : null"
                             [note]="statement()" link="/tresorerie/etat-comptes" />
            <app-dash-figure label="Point bas sur 13 semaines" icon="forecast" [value]="f.plan.low?.amount"
                             [words]="f.plan.countFirst ? 'Comptez d\\'abord' : null" [note]="lowText()" />
            <app-dash-figure label="Dans 13 semaines" icon="month" [value]="last()" [words]="f.plan.countFirst ? 'Comptez d\\'abord' : null" [note]="flows()" />
          </section>
          @if (f.plan.low; as l) {
            <p class="state" [style.color]="look(l.state).color" [style.background]="look(l.state).soft">
              <i class="pi" [class]="look(l.state).icon" aria-hidden="true"></i> {{ look(l.state).label }}
            </p>
          }

          <section aria-labelledby="pv-w">
            <h2 id="pv-w">Les 13 semaines</h2>
            <p class="hint">Fin de semaine = aujourd'hui + entrées − sorties. Un clic sur une semaine montre ses lignes.</p>
            <hydra-grid [columns]="weekColumns" [rows]="weekRows()" [total]="f.plan.weeks.length" [size]="13" [statusVisual]="weekLook"
                        [totals]="weekTotals()" emptyText="Aucune semaine." (rowClick)="openWeek($event)" />
          </section>

          <section aria-labelledby="pv-l">
            <h2 id="pv-l">Les lignes</h2>
            <hydra-filter-bar listKey="forecast-lines" [query]="query()" [filters]="filters" [total]="found().length" searchPlaceholder="Libellé, tiers, chantier…"
                              [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" />
            <hydra-grid [columns]="lineColumns" [rows]="rows()" [total]="found().length" [page]="query().page" [size]="query().size" [totals]="lineTotals()"
                        [filtered]="filtered()" (clearFilters)="go(clear())" [selectable]="true"
                        emptyText="Aucune ligne pour ces filtres." (rowClick)="openLine($event)" (pageChange)="go({ ...query(), page: $event })" />
          </section>
        </div>
      } @else { <p role="status">Chargement…</p> }
    </hydra-page>
    <app-forecast-item (done)="load()" />
    <app-tax-calendar (done)="load()" />
  `,
  styles: `
    .stack, section { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .stack { gap: var(--hy-6); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    .sentence { gap: var(--hy-1); padding: var(--hy-4); border-inline-start: 4px solid var(--hy-brand); border-radius: var(--hy-r-l); background: var(--hy-brand-soft); }
    .sentence p { margin: 0; font-size: var(--hy-text-l); line-height: 1.45; }
    .sentence p:first-child { font-weight: 700; }
    .sentence .part { display: flex; gap: var(--hy-2); align-items: center; font-size: var(--hy-text); color: var(--hy-info); }
    .figures { grid-template-columns: repeat(3, minmax(0, 1fr)); }
    .state { display: flex; gap: var(--hy-2); align-items: center; justify-self: start; margin: calc(-1 * var(--hy-4)) 0 0; padding: 4px 10px;
      border-radius: var(--hy-r-s); font-weight: 600; }
    .hint { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    @media (max-width: 860px) { .figures { grid-template-columns: minmax(0, 1fr); } .sentence p { font-size: var(--hy-text); } }
  `,
})
export class ForecastComponent {
  private readonly api = inject(ForecastApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly item = viewChild.required(ForecastItemComponent);
  protected readonly taxes = viewChild.required(TaxCalendarComponent);

  protected readonly data = signal<Forecast | null>(null);
  protected readonly failed = signal(false);
  protected readonly exporting = signal(false);
  protected readonly query = signal<ListQuery>(emptyQuery());

  protected readonly filters: FilterDef[] = [
    { key: 'week', label: 'Semaine', icon: 'pi-calendar', kind: 'select',
      options: Array.from({ length: 13 }, (_, i) => ({ value: String(i + 1), label: `Semaine ${i + 1}` })) },
    { key: 'source', label: 'Source', icon: 'pi-filter', kind: 'multi', options: Object.entries(SOURCES).map(([value, label]) => ({ value, label })) },
    { key: 'direction', label: 'Sens', icon: 'pi-arrows-v', kind: 'select', options: [{ value: 'IN', label: 'Entrées' }, { value: 'OUT', label: 'Sorties' }] },
  ];
  protected readonly weekColumns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' }, { key: 'name', label: 'Semaine', sub: 'dates' },
    { key: 'in', label: 'Entrées', kind: 'money' }, { key: 'out', label: 'Sorties', kind: 'money' }, { key: 'end', label: 'Fin de semaine', kind: 'money' },
  ];
  protected readonly lineColumns: GridColumn[] = [
    { key: 'date', label: 'Date', kind: 'date' }, { key: 'sourceText', label: 'Source', sub: 'weekText' }, { key: 'label', label: 'Libellé', sub: 'who' },
    { key: 'in', label: 'Entrée', kind: 'money' }, { key: 'out', label: 'Sortie', kind: 'money' }, { key: 'note', label: 'Note' },
  ];

  protected readonly sub = computed(() => {
    const f = this.data();
    return f ? `Calculée le ${day(f.today)}, du ${day(f.plan.weeks[0].from)} au ${day(f.plan.weeks[12].to)}` : "L'argent des 13 prochaines semaines";
  });
  protected readonly statement = computed(() => { const p = this.data()!.plan; return statementText(p.oldestBank, p.oldestStatement, p.today); });
  protected readonly lowText = computed(() => { const l = this.data()!.plan.low; return l ? lowNote(l) : 'Sans point de départ, pas de point bas'; });
  protected readonly last = computed(() => this.data()!.plan.weeks.at(-1)?.end ?? null);
  protected readonly flows = computed(() => { const w = this.data()!.plan.weeks; const s = (k: 'in' | 'out') => w.reduce((n, x) => n + x[k], 0);
    return `Entrées ${moneyText(s('in'))} · sorties ${moneyText(s('out'))}`; });
  protected readonly weekRows = computed(() => {
    const p = this.data()!.plan;
    return p.weeks.map(w => ({ ...w, name: `Semaine ${w.n}` + (p.low?.week === w.n ? ' · point bas' : ''), dates: weekText(w.from, w.to),
      state: weekState(w.end, p.low) ?? '' } as Record<string, unknown>));
  });
  protected readonly weekTotals = computed(() => { const w = this.data()!.plan.weeks;
    return { in: w.reduce((n, x) => n + x.in, 0), out: w.reduce((n, x) => n + x.out, 0), end: null }; });
  protected readonly found = computed(() => {
    const q = this.query(), words = plain(q.q.trim());
    return (this.data()?.plan.lines ?? []).filter(l => matches(l, q.f['week']?.[0], q.f['source'] ?? [], q.f['direction']?.[0], words, plain))
      .map(l => ({ ...l, sourceText: SOURCES[l.source], weekText: `Semaine ${l.week}`, note: lineNote(l) } as Record<string, unknown> & ForecastLine));
  });
  protected readonly rows = computed(() => { const { page, size } = this.query(); return this.found().slice(page * size, (page + 1) * size); });
  /** Total of the filtered lines (FE-04), never of the page only. */
  protected readonly lineTotals = computed(() => ({
    in: this.found().reduce((n, l) => n + (l.in ?? 0), 0), out: this.found().reduce((n, l) => n + (l.out ?? 0), 0),
  }));
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly look = (s: string) => s in LOW_LOOK ? lowLook(s as keyof typeof LOW_LOOK, this.data()?.plan.minimum ?? 0) : NONE;
  protected readonly weekLook = this.look;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => this.query.set(fromParams(p, KEYS)));
    this.load();
  }

  load(): void {
    this.failed.set(false);
    this.api.read().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: f => this.data.set(f), error: () => { this.data.set(null); this.failed.set(true); } });
  }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) }); }

  protected clear(): ListQuery { return cleared(this.query()); }

  protected openWeek(r: Record<string, unknown>): void {
    this.go({ ...this.query(), page: 0, f: { ...this.query().f, week: [String(r['n'])] } });
    setTimeout(() => document.getElementById('pv-l')?.scrollIntoView({ behavior: 'smooth', block: 'start' }));
  }

  protected openLine(r: Record<string, unknown>): void {
    const l = r as unknown as ForecastLine, f = this.data()!;
    if (l.source === 'TYPED') {
      const it = f.items.find(i => i.id === l.refId);
      if (it && f.canEdit) this.item().show(it, f.today);
      return;
    }
    if (l.source === 'TAX') { if (f.canTaxes) this.taxes().show(); return; }
    const to = lineLink(l);
    if (to) void this.router.navigate([to.link], { queryParams: to.params });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `prevision-13-semaines-${this.data()?.today ?? ''}.xlsx`);
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
