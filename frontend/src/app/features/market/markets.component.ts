import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { plain } from '@app/shared/forms/pick.component';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { MarketFormComponent } from './market-form.component';
import { MarketApi, MarketRow } from './market.api';
import { clockText } from './delay/delay-words';
import { STATES, stateLook } from './market-words';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const KEYS = ['project', 'party', 'state'];

/**
 * T27 « Marchés clients » (spec §7): one row per chantier market with what the client owes, calculated by the server. Filters, total of the
 * filtered rows, « Exporter Excel ». A click opens the market.
 */
@Component({
  selector: 'app-markets',
  imports: [LoadingComponent, ButtonComponent, EmptyComponent, ErrorComponent, FilterBarComponent, GridComponent, MarketFormComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Marchés clients" sub="Ce que chaque client doit : travaux décomptés, retenues, avance, argent reçu, reste à encaisser.">
      <hydra-button action icon="compare" label="Égal ou pas ?" link="/egal" />
      @if (canWrite()) { <hydra-button action icon="document" label="Papiers du mois" link="/papiers-du-mois" /> }
      @if (canWrite()) { <hydra-button action kind="main" icon="add" label="Nouveau marché" (press)="form().show(null)" /> }
      @if (failed()) { <hydra-error text="Impossible de lire les marchés clients." (retry)="load()" /> }
      @else if (rows(); as all) {
        @if (all.length === 0) {
          <hydra-empty icon="work" text="Aucun marché client. Un marché : un chantier avec son bordereau de prix, un client, ses taux."
                       [action]="canWrite() ? 'Nouveau marché' : ''" (press)="form().show(null)" />
        } @else {
          <section class="stack">
            <hydra-filter-bar listKey="markets" [query]="query()" [filters]="filters()" [total]="found().length" searchPlaceholder="Marché, chantier, client…"
                              [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" />
            <hydra-grid [columns]="columns" [rows]="page()" [total]="found().length" [page]="query().page" [size]="query().size" [totals]="totals()"
                        [filtered]="filtered()" (clearFilters)="go(clear())" [statusVisual]="look" emptyText="Aucun marché pour ces filtres."
                        (rowClick)="open($event)" (pageChange)="go({ ...query(), page: $event })" />
          </section>
        }
      } @else { <hydra-loading shape="page" /> }
    </hydra-page>
    <app-market-form (saved)="open({ id: $event })" />
  `,
  styles: `.stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }`,
})
export class MarketsComponent {
  private readonly api = inject(MarketApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly form = viewChild.required(MarketFormComponent);

  protected readonly rows = signal<MarketRow[] | null>(null);
  protected readonly canWrite = signal(false);
  protected readonly failed = signal(false);
  protected readonly exporting = signal(false);
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly look = stateLook;

  protected readonly columns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' }, { key: 'projectName', label: 'Chantier', sub: 'delayText' }, { key: 'partyName', label: 'Client', sub: 'reference' },
    { key: 'marketHt', label: 'Marché HT', kind: 'money' }, { key: 'worksHt', label: 'Travaux cumulés HT', kind: 'money' },
    { key: 'due', label: 'Dû par le client', kind: 'money' }, { key: 'received', label: 'Encaissé', kind: 'money' },
    { key: 'left', label: 'Reste à encaisser', kind: 'money' },
  ];

  protected readonly filters = computed<FilterDef[]>(() => {
    const all = this.rows() ?? [];
    const options = (key: 'projectName' | 'partyName') => [...new Set(all.map(r => r[key]))].sort().map(v => ({ value: v, label: v }));
    return [
      { key: 'project', label: 'Chantier', icon: 'pi-building', kind: 'multi', options: options('projectName') },
      { key: 'party', label: 'Client', icon: 'pi-users', kind: 'multi', options: options('partyName') },
      { key: 'state', label: 'État', icon: 'pi-filter', kind: 'multi', options: Object.entries(STATES).map(([value, s]) => ({ value, label: s.label })) },
    ];
  });
  protected readonly found = computed(() => {
    const q = this.query(), words = plain(q.q.trim()).split(/\s+/).filter(Boolean);
    const p = q.f['project'] ?? [], t = q.f['party'] ?? [], s = q.f['state'] ?? [];
    return (this.rows() ?? []).filter(r => (!p.length || p.includes(r.projectName)) && (!t.length || t.includes(r.partyName)) && (!s.length || s.includes(r.state))
      && words.every(w => plain(`${r.reference} ${r.partyName} ${r.projectName}`).includes(w)));
  });
  protected readonly page = computed(() => {
    const { page, size } = this.query();
    return this.found().slice(page * size, (page + 1) * size)
      .map(r => ({ ...r, delayText: r.delay ? clockText(r.delay.state, r.delay.daysLeft) : '', reference: r.reference + (r.draft ? ' · décompte en brouillon' : '')
        + (r.toCheck ? ` · ${r.toCheck} ${r.toCheck === 1 ? 'point' : 'points'} à vérifier` : '') }) as Record<string, unknown>);
  });
  /** Total of the filtered rows (FE-04), never of the page only. */
  protected readonly totals = computed(() => {
    const sum = (k: keyof MarketRow) => this.found().reduce((n, r) => n + (r[k] as number), 0);
    return { marketHt: sum('marketHt'), worksHt: sum('worksHt'), due: sum('due'), received: sum('received'), left: sum('left') };
  });
  protected readonly filtered = computed(() => isFiltered(this.query()));

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => this.query.set(fromParams(p, KEYS)));
    this.load();
  }

  load(): void {
    this.failed.set(false);
    this.api.list().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: r => { this.rows.set(r.rows); this.canWrite.set(r.canWrite); },
      error: () => { this.rows.set(null); this.failed.set(true); },
    });
  }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) }); }

  protected clear(): ListQuery { return cleared(this.query()); }

  protected open(r: Record<string, unknown>): void { void this.router.navigate(['/marches', r['id']]); }

  protected exportExcel(): void {
    this.exporting.set(true);
    const q = this.query();
    this.api.export({ project: q.f['project'] ?? [], party: q.f['party'] ?? [], state: q.f['state'] ?? [], q: q.q.trim() }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'marches-clients.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
