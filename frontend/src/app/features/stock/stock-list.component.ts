import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ProjectService } from '@app/core/services/project.service';
import { StockService } from '@app/core/services/stock.service';
import { qty } from '@app/features/field/site-day-words';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent, StatusLook } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StockListApi, StockPage, StockRow } from './list/stock-list.api';

const LOOKS: Record<string, StatusLook> = {
  OK: { label: 'En stock', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  LOW: { label: 'Faible', icon: 'pi-exclamation-triangle', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  NEGATIVE: { label: 'Négatif', icon: 'pi-times-circle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
};

/** /stock/stocks « En stock »: what is in each store. A row opens what can be done with it: receive, take out, move. */
@Component({
  selector: 'app-stock-list',
  imports: [ButtonComponent, FilterBarComponent, GridComponent, PageComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="En stock" sub="Ce qu'il y a dans chaque dépôt. Touchez une ligne pour réceptionner, sortir ou déplacer.">
      <div action class="tools">@if (writes) { <hydra-button icon="export" label="Importer Excel" link="/importer/stock" /> <hydra-button kind="main" icon="add" label="Nouveau mouvement" link="/stock/mouvements/new" /> }</div>
      <section class="stack">
        <hydra-filter-bar listKey="stock-balances" [query]="query()" [filters]="filters()" [total]="page()?.total ?? 0" searchPlaceholder="Article, code, dépôt, chantier…" [exporting]="exporting()"
                          (queryChange)="go($event)" (exportClick)="exportExcel()" />
        @if (page(); as p) { @if (p.total) { <p>Dans les lignes trouvées : <strong>{{ p.articles }} {{ p.articles > 1 ? 'articles' : 'article' }}</strong> dans <strong>{{ p.places }} {{ p.places > 1 ? 'dépôts' : 'dépôt' }}</strong>.</p> } }
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="page()?.total ?? 0" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()" [filtered]="filtered()"
                    [statusVisual]="look" (clearFilters)="go(clear())" emptyText="Rien en stock. Une réception ou une entrée remplit cette liste." (rowClick)="show($event)"
                    (pageChange)="go({ ...query(), page: $event })" (retry)="load()" />
      </section>
    </hydra-page>
    <hydra-panel kind="sheet" [title]="one()?.item ?? 'Article'" [(open)]="open">
      @if (one(); as r) {
        <p>Il y a <strong>{{ num(r.quantity) }} {{ r.unit }}</strong> dans « {{ r.location }} ».</p>
        <div class="acts">
          @if (writes) {
            <hydra-button icon="receive" label="Faire une entrée" link="/stock/mouvements/new" [params]="{ type: 'IN', itemId: r.itemId, toLocationId: r.locationId }" />
            <hydra-button icon="pay" label="Sortir du matériel" link="/stock/sorties/new" [params]="{ depot: r.locationId, materiel: r.itemId }" />
            <hydra-button icon="transfer" label="Déplacer vers un autre dépôt" link="/stock/mouvements/new" [params]="{ type: 'TRANSFER', itemId: r.itemId, fromLocationId: r.locationId }" />
          }
          <hydra-button icon="history" kind="quiet" label="Voir ses mouvements" link="/stock/mouvements" [params]="{ itemId: r.itemId, locationId: r.locationId }" />
        </div>
      }
    </hydra-panel>
  `,
  styles: `
    .stack, .acts { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    p { margin: 0; color: var(--hy-ink-2); }
    strong { color: var(--hy-ink); }
    .acts { margin-top: var(--hy-4); }
    .tools { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
  `,
})
export class StockListComponent {
  private readonly api = inject(StockListApi);
  private readonly stock = inject(StockService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private request: Subscription | null = null;
  protected readonly writes = inject(AuthService).can(PERM.STOCK_MOVE);

  protected readonly columns: GridColumn[] = [
    { key: 'item', label: 'Article', sub: 'code', card: 'title' }, { key: 'location', label: 'Dépôt', card: 'place' }, { key: 'place', label: 'Chantier' },
    { key: 'much', label: 'Quantité', kind: 'num', card: 'amount' }, { key: 'level', label: 'État', kind: 'status' },
  ];
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly page = signal<StockPage | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  protected readonly open = signal(false);
  protected readonly one = signal<StockRow | null>(null);
  private readonly sites = signal<{ value: string; label: string }[]>([]);
  protected readonly num = qty;
  protected readonly look = (s: string): StatusLook => LOOKS[s];
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly rows = computed(() => (this.page()?.items ?? []).map(r => ({ ...r, much: `${qty(r.quantity)} ${r.unit}`, place: r.projectName ?? (r.central ? 'Central' : '—') }) as unknown as Record<string, unknown>));
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'level', label: 'État', icon: 'pi-flag', kind: 'select', options: Object.entries(LOOKS).map(([value, l]) => ({ value, label: l.label })) },
    { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: this.sites() },
    { key: 'locationId', label: 'Dépôt', icon: 'pi-box', kind: 'select', options: this.stock.locations().map(l => ({ value: l.id, label: l.name })) },
  ]);

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.query.set(fromParams(p, ['level', 'projectId', 'locationId']));
      this.load();
    });
    this.stock.loadLocations().pipe(takeUntilDestroyed()).subscribe();
    inject(ProjectService).options().pipe(takeUntilDestroyed()).subscribe({ next: o => this.sites.set((o ?? []).map(p => ({ value: p.id, label: p.name }))), error: () => this.sites.set([]) });
  }

  protected load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.request = this.api.stock(toApiParams(this.query())).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: () => { this.page.set(null); this.loading.set(false); this.error.set(true); },
    });
  }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) }); }
  protected clear(): ListQuery { return cleared(this.query()); }
  protected show(r: Record<string, unknown>): void {
    this.one.set(this.page()!.items.find(x => x.itemId === r['itemId'] && x.locationId === r['locationId']) ?? null);
    this.open.set(true);
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.excel('stock', toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'stock.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
