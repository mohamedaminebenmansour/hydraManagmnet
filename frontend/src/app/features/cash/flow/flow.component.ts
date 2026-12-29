import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Observable, Subject, catchError, map, of, takeUntil } from 'rxjs';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { CashService } from '@app/core/services/cash.service';
import { ProjectService } from '@app/core/services/project.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toParams, withFilter } from '@app/shared/list/list-query';
import { TreeGridComponent, TreeRow } from '@app/shared/list/tree-grid.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { FlowApi, FlowLine, FlowParams, LinePage, Summary } from './flow.api';
import { sourceLook } from '../source/source-words';
import { FlowPathComponent } from './flow-path.component';
import { Below, NOTHING, PERIODS, accountText, day, proofLook, range, rowsOf } from './flow-rows';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const KEYS = ['period', 'from', 'to', 'branch', 'projectId', 'potId', 'todo'];
const WAYS = { IN: 'Entrée', OUT: 'Sortie', TRANSFER: 'Transfert' };
/** The filters of T57: they are about payments only. */
const SOURCES = ['source', 'unsourced'];
const FIRST_OPEN = ['OUT', 'OUT/REAL'];
const NOTES = {
  FILTER: '', PART: "Vous voyez l'argent de vos chantiers : les soldes de la société ne sont pas affichés.",
  COUNT_FIRST: "Comptez d'abord votre caisse : les soldes s'affichent après.",
} as const;

/** « Où va l'argent » (T28): from the total down to one payment. The address keeps the filter, the reading and what is open. */
@Component({
  selector: 'app-money-flow',
  imports: [LoadingComponent, ChoiceComponent, EmptyComponent, ErrorComponent, FilterBarComponent, FlowPathComponent, GridComponent, IconComponent, MoneyComponent, PageComponent, TreeGridComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './flow.component.html',
  styleUrl: './flow.component.scss',
})
export class MoneyFlowComponent {
  private readonly api = inject(FlowApi);
  private readonly cash = inject(CashService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly readings: ChoiceOption[] = [
    { value: 'PROJECT', label: 'Chantier', icon: 'site' }, { value: 'PARTY', label: 'Tiers', icon: 'person' }, { value: 'ACCOUNT', label: 'Compte', icon: 'bank' },
    { value: 'PERIOD', label: 'Mois', icon: 'month' }, { value: 'LINES', label: 'Comme Excel', icon: 'export' },
  ];
  private readonly base: GridColumn[] = [
    { key: 'proof', label: 'Preuve', kind: 'status' }, { key: 'date', label: 'Date', kind: 'date' }, { key: 'label', label: 'Libellé', sub: 'number' },
    { key: 'partyName', label: 'Tiers, chantier', sub: 'projectName' }, { key: 'nature', label: 'Nature, compte', sub: 'account' },
    { key: 'way', label: 'Sens' }, { key: 'amount', label: 'Montant (TND)', kind: 'money' },
  ];
  /** T57: looking for payments without a document, the reason matters more than the way (always « Sortie »). */
  protected readonly columns = computed(() => !SOURCES.includes(this.one('todo') ?? '') ? this.base
    : this.base.map(c => c.key === 'way' ? { key: 'why', label: 'Document', sub: 'reason' } as GridColumn : c));
  protected readonly views: ListView[] = [{ name: 'À vérifier, ce mois', params: { period: 'MONTH', todo: 'true' } }];
  protected readonly look = proofLook;

  private readonly sites = toSignal(inject(ProjectService).moneyCarriers().pipe(catchError(() => of([]))), { initialValue: [] });
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'period', label: 'Cette année', icon: 'pi-calendar', kind: 'select', options: PERIODS },
    ...(this.one('period') === 'DATES' ? [{ key: 'from', label: 'Du', icon: 'pi-calendar', kind: 'date' as const }, { key: 'to', label: 'Au', icon: 'pi-calendar', kind: 'date' as const }] : []),
    { key: 'branch', label: 'Sens', icon: 'pi-arrow-right-arrow-left', kind: 'select',
      options: [{ value: 'IN', label: 'Entrées' }, { value: 'OUT', label: 'Sorties' }, { value: 'TRANSFER', label: 'Transferts' }] },
    { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: this.sites().map(p => ({ value: p.id, label: p.name })) },
    { key: 'potId', label: 'Compte', icon: 'pi-wallet', kind: 'select', options: this.cash.visiblePots().map(p => ({ value: p.id, label: p.name })) },
    { key: 'todo', label: 'À vérifier', icon: 'pi-exclamation-triangle', kind: 'select', options: [{ value: 'true', label: 'Tout ce qui manque' }, { value: 'paper', label: 'Espèces sans pièce' },
      { value: 'source', label: 'Payé sans document ni raison' }, { value: 'unsourced', label: 'Payé sans document' }] },
  ]);

  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly view = signal('PROJECT');
  private readonly open = signal<ReadonlySet<string>>(new Set(FIRST_OPEN));
  protected readonly summary = signal<Summary | null>(null);
  protected readonly page = signal<LinePage | null>(null);
  private readonly below = signal<ReadonlyMap<string, Below>>(new Map());
  protected readonly loading = signal(true);
  protected readonly failed = signal(false);
  protected readonly exporting = signal(false);
  protected readonly followed = signal<FlowLine | null>(null);
  protected readonly following = signal(false);

  protected readonly rows = computed(() => rowsOf(this.summary()?.roots ?? [], this.below(), this.open()));
  protected readonly operations = computed(() => this.view() === 'LINES' ? this.page()?.total ?? 0 : (this.summary()?.roots ?? []).reduce((n, r) => n + r.operations, 0));
  protected readonly lineRows = computed(() => (this.page()?.items ?? []).map(l => ({ ...l, account: accountText(l), way: WAYS[l.branch], why: l.source ? sourceLook(l.source).label : '' }) as Record<string, unknown>));
  protected readonly firstColumn = computed(() => ({ PROJECT: 'Chantier, nature, tiers', PARTY: 'Tiers, chantier, nature', ACCOUNT: 'Compte, chantier, nature' })[this.view()] ?? 'Mois, chantier, nature');
  /** Entries minus exits says something for a chantier or an account, not for a search or for what is left to check. */
  protected readonly hasResult = computed(() => !this.one('branch') && !this.one('todo') && !this.query().q.trim());
  protected readonly note = computed(() => { const why = this.summary()?.law.why; return why ? NOTES[why] : ''; });

  private readonly dates = computed(() => range(this.one('period'), this.one('from'), this.one('to')));
  protected readonly periodText = computed(() => { const d = this.dates(); return d.from && d.to ? `Du ${day(d.from)} au ${day(d.to)}` : d.from ? `Depuis le ${day(d.from)}` : d.to ? `Jusqu'au ${day(d.to)}` : 'Depuis le début'; });
  protected readonly startText = computed(() => { const d = this.dates().from; return d ? `Au ${day(d)}` : 'Au départ'; });
  /** The end of a period that is not over is today, not a day nobody has lived yet. */
  protected readonly endText = computed(() => { const today = new Date().toLocaleDateString('sv'), to = this.dates().to; return to && to < today ? `Au ${day(to)}` : "Aujourd'hui"; });

  /** Stops the answers of an older filter. */
  private readonly changed = new Subject<void>();
  private asked = '';

  constructor() {
    this.cash.loadPots().pipe(takeUntilDestroyed(), catchError(() => of([]))).subscribe();
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.query.set(fromParams(p, KEYS));
      const view = p.get('view') ?? 'PROJECT';
      this.view.set(this.readings.some(r => r.value === view) ? view : 'PROJECT');
      const open = p.get('open');
      this.open.set(new Set(open == null ? FIRST_OPEN : open.split(',').filter(k => k.includes('/') || k === 'IN' || k === 'OUT')));
      const now = JSON.stringify([this.params(), this.view(), this.view() === 'LINES' ? this.query().page : 0]);
      if (now !== this.asked) { this.asked = now; this.reload(); } else this.fill();
    });
  }

  protected reload(): void {
    this.changed.next();
    this.loading.set(true);
    this.failed.set(false);
    this.below.set(new Map());
    this.ask(this.api.summary(this.params())).subscribe({
      next: s => { this.summary.set(s); if (this.view() !== 'LINES') { this.loading.set(false); this.fill(); } },
      error: () => { this.failed.set(true); this.loading.set(false); },
    });
    if (this.view() !== 'LINES') return;
    this.ask(this.api.lines({ ...this.params(), page: String(this.query().page), size: String(this.query().size) })).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: () => { this.failed.set(true); this.loading.set(false); },
    });
  }

  protected toggle(r: TreeRow): void {
    if (r.kind !== 'node') { this.load(r.key.slice(0, -1)); return; }                   // « Voir plus », or try again
    const open = new Set(this.open());
    if (!open.delete(r.key)) open.add(r.key);
    this.go(this.query(), this.view(), open, true);
  }

  protected pick(r: TreeRow): void {
    const [path, i] = r.key.split('#');
    this.follow(this.below().get(path)?.lines[+i] ?? null);
  }

  protected openLine(row: Record<string, unknown>): void { this.follow(row as unknown as FlowLine); }

  protected onlyTodo(): void { this.filter(withFilter(this.query(), 'todo', ['true'])); }

  protected filter(q: ListQuery): void { this.go(q, this.view(), this.open()); }

  /** Another reading has other levels: only the first two branches stay open. */
  protected read(view: string): void { this.go({ ...this.query(), page: 0 }, view, new Set([...this.open()].filter(k => k.split('/').length < 3))); }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(this.params()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `ou-va-argent-${new Date().toISOString().slice(0, 10)}.xlsx`);
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }

  private follow(line: FlowLine | null): void { if (line) { this.followed.set(line); this.following.set(true); } }

  /** Loads what is open and not loaded yet. */
  private fill(): void {
    const roots = new Set((this.summary()?.roots ?? []).flatMap(r => r.children.length ? r.children.map(c => c.key) : [r.key]));
    for (const key of this.open()) {
      if (key.includes('/') && !this.below().has(key) && roots.has(key.split('/').slice(0, 2).join('/'))) this.load(key);
    }
  }

  private load(path: string): void {
    const had = this.below().get(path) ?? NOTHING;
    if (had !== NOTHING && had.busy) return;
    this.put(path, { ...had, busy: true, failed: false });
    const params = { ...this.params(), view: this.view(), path };
    const size = 50;
    const deep = path.split('/').length - 2 >= (path.startsWith('TRANSFER') && this.view() !== 'PERIOD' ? 2 : 3);
    const next: Observable<Below> = deep
      ? this.api.lines({ ...params, page: String(Math.floor(had.lines.length / size)), size: String(size) }).pipe(map(p => ({ ...had, lines: [...had.lines, ...p.items], total: p.total, busy: false, failed: false })))
      : this.api.tree({ ...params, offset: String(had.nodes.length) }).pipe(map(b => ({ ...had, nodes: [...had.nodes, ...b.nodes], total: b.total, busy: false, failed: false })));
    this.ask(next).subscribe({ next: b => this.put(path, b), error: () => this.put(path, { ...had, busy: false, failed: true }) });
  }

  private put(path: string, b: Below): void { this.below.update(m => new Map(m).set(path, b)); }

  private ask<T>(call: Observable<T>): Observable<T> { return call.pipe(takeUntil(this.changed), takeUntilDestroyed(this.destroyRef)); }

  private go(q: ListQuery, view: string, open: ReadonlySet<string>, quiet = false): void {
    const same = open.size === FIRST_OPEN.length && FIRST_OPEN.every(k => open.has(k));
    void this.router.navigate([], { relativeTo: this.route, replaceUrl: quiet,
      queryParams: { ...toParams(q), ...(view === 'PROJECT' ? {} : { view }), ...(same ? {} : { open: [...open].join(',') || 'none' }) } });
  }

  private one(key: string): string | undefined { return this.query().f[key]?.[0]; }

  private params(): FlowParams {
    const p: FlowParams = { ...this.dates() };
    for (const k of ['branch', 'projectId', 'potId', 'todo']) { const v = this.one(k); if (v) p[k] = v; }
    if (this.query().q.trim()) p['q'] = this.query().q.trim();
    return p;
  }
}
