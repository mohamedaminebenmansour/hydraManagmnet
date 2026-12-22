import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { ButtonModule } from 'primeng/button';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { bcStatusVisual } from '@app/core/models/stock.model';
import { BcRow, PurchaseService } from '@app/core/services/purchase.service';
import { ProjectService } from '@app/core/services/project.service';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams, isFiltered, cleared, outsideParams } from '@app/shared/list/list-query';

const DEFAULT_SORT = '-date';
const STATUS_OPTIONS = [
  { value: 'DRAFT', label: 'Brouillon' },
  { value: 'PENDING_APPROVAL', label: 'En visa' },
  { value: 'CONFIRMED', label: 'Confirmé' },
  { value: 'CANCELLED', label: 'Annulé' },
  { value: 'CLOSED', label: 'Clôturé' },
];

/**
 * F6 — « Commandes » (type Liste, FRONT-FOUNDATION §2) on the shared filter bar and grid.
 * Daily task « find a BC and open it »: 1 click on the row (filters stay in the URL, FB-05).
 */
@Component({
    selector: 'app-bc-list',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [RouterLink, ButtonModule, FilterBarComponent, GridComponent],
    template: `
    <section class="bc-list">
      <header class="head">
        <div>
          <h1><i class="pi pi-shopping-cart" aria-hidden="true"></i> Commandes</h1>
          <p>Bons de commande (BC) par chantier.</p>
        </div>
        <div class="actions">
          @if (canMove()) {
            <button pButton label="Nouveau BC" icon="pi pi-plus"
                    [routerLink]="'/stock/commandes/new'"></button>
          }
        </div>
      </header>

      <hydra-filter-bar listKey="bc" [query]="query()" [filters]="filters()" [counts]="counts()"
                        [total]="total()" [defaultViews]="views" [defaultSort]="defaultSort"
                        searchPlaceholder="N°, référence, fournisseur ou chantier…" [exporting]="exporting()"
                        (queryChange)="go($event)" (exportClick)="exportExcel()" />

      <hydra-grid [filtered]="filtered()" [outside]="outside()" (clearFilters)="go(clearedQuery())" [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page"
                  [size]="query().size" [sort]="query().sort" [loading]="loading()" [error]="error()"
                  [statusVisual]="sv" emptyText="Aucune commande ne correspond aux filtres."
                  (rowClick)="open($event)" (sortChange)="sortBy($event)"
                  (pageChange)="toPage($event)" (retry)="load(query())">
        @if (canMove()) {
          <button empty pButton label="Nouveau BC" icon="pi pi-plus"
                  [routerLink]="'/stock/commandes/new'"></button>
        }
      </hydra-grid>
    </section>
  `,
    styles: [`
    .bc-list { display: flex; flex-direction: column; gap: 16px; }
    .head { display: flex; justify-content: space-between; align-items: flex-end; }
    .head h1 { margin: 0 0 4px; font-size: 22px; font-weight: 800; display: flex; align-items: center; gap: 10px; }
    .head h1 i { color: #2563eb; }
    .head p { margin: 0; color: #64748b; font-size: 14px; }
    .actions { display: flex; align-items: center; gap: 12px; }
    .back { color: #475569; text-decoration: none; font-size: 13px; font-weight: 600; display: inline-flex; align-items: center; gap: 6px; }
    .back:hover { color: #2563eb; }
  `]
})
export class BcListComponent {
  private purchase = inject(PurchaseService);
  private projects = inject(ProjectService);
  private auth = inject(AuthService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private msgs = inject(MessageService);
  private destroyRef = inject(DestroyRef);

  readonly defaultSort = DEFAULT_SORT;
  readonly sv = bcStatusVisual;
  readonly views: ListView[] = [
    { name: 'Brouillons à confirmer', params: { status: 'DRAFT' } },
    { name: 'En attente de visa', params: { status: 'PENDING_APPROVAL' } },
    { name: 'Commandes en cours', params: { status: 'CONFIRMED' } },
    { name: 'Livraisons attendues', params: { toReceive: 'true' } },
  ];
  readonly columns: GridColumn[] = [
    { key: 'number', label: 'N°', kind: 'mono', sortKey: 'number' },
    { key: 'reference', label: 'Réf. fournisseur', kind: 'mono', sortKey: 'reference' },
    { key: 'supplierName', label: 'Fournisseur', sortKey: 'supplier' },
    { key: 'projectName', label: 'Chantier', sortKey: 'project' },
    { key: 'status', label: 'Statut', kind: 'status', sortKey: 'status' },
    { key: 'lineCount', label: 'Lignes', kind: 'num' },
    { key: 'orderedAt', label: 'Date', kind: 'date', sortKey: 'date' },
    { key: 'expectedAt', label: 'Livraison prévue', kind: 'date', sortKey: 'expected' },
  ];

  private projectOptions = signal<{ value: string; label: string }[]>([]);
  filters = computed<FilterDef[]>(() => [
    { key: 'status', label: 'Statut', icon: 'pi-tag', kind: 'multi', options: STATUS_OPTIONS },
    { key: 'projectId', label: 'Chantier', icon: 'pi-briefcase', kind: 'select', options: this.projectOptions() },
    { key: 'toReceive', label: 'Livraison', icon: 'pi-truck', kind: 'select', options: [{ value: 'true', label: 'Attendue aujourd\'hui ou avant' }] },
    { key: 'from', label: 'Du', icon: 'pi-calendar', kind: 'date' },
    { key: 'to', label: 'Au', icon: 'pi-calendar', kind: 'date' },
  ]);

  query = signal<ListQuery>(emptyQuery(DEFAULT_SORT));

  protected readonly filtered = computed(() => isFiltered(this.query()));

  protected readonly clearedQuery = () => cleared(this.query());
  rows = signal<Record<string, unknown>[]>([]);
  total = signal(0);
  outside = signal<number | null>(null);
  counts = signal<Record<string, Record<string, number>>>({});
  loading = signal(true);
  error = signal(false);
  exporting = signal(false);
  canMove = computed(() => this.auth.can(PERM.PURCHASE_WRITE));

  private pending: Subscription | null = null;

  constructor() {
    const keys = ['status', 'projectId', 'toReceive', 'from', 'to'];
    // FB-05: the URL is the source of truth; a reload or a copied link gives the same list.
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const q = fromParams(p, keys, DEFAULT_SORT);
      this.query.set(q);
      this.load(q);
    });
    this.projects.carriers().pipe(takeUntilDestroyed()).subscribe({
      next: list => this.projectOptions.set(list.map(p => ({ value: p.id, label: p.name }))),
      error: () => this.projectOptions.set([]),
    });
  }

  go(q: ListQuery): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q, DEFAULT_SORT) });
  }

  sortBy(sort: string): void {
    this.go({ ...this.query(), sort, page: 0 });
  }

  toPage(page: number): void {
    this.go({ ...this.query(), page });
  }

  load(q: ListQuery): void {
    this.pending?.unsubscribe();
    this.outside.set(null);
    this.loading.set(true);
    this.error.set(false);
    this.pending = this.purchase.searchBcs(toApiParams(q)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: page => {
        this.rows.set(page.items as unknown as Record<string, unknown>[]);
        this.total.set(page.total);
        this.counts.set({ status: page.statusCounts });
        this.loading.set(false);
        const all = outsideParams(q, page.total);
        if (all) this.pending = this.purchase.searchBcs(all).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: r => this.outside.set(r.total), error: () => this.outside.set(null) });
      },
      error: () => {
        this.rows.set([]);
        this.total.set(0);
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  open(row: Record<string, unknown>): void {
    void this.router.navigate(['/stock/commandes', (row as unknown as BcRow).id]);
  }

  exportExcel(): void {
    this.exporting.set(true);
    this.purchase.exportBcs(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `commandes-${new Date().toISOString().slice(0, 10)}.xlsx`);
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => {
        this.exporting.set(false);
        this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' });
      },
    });
  }
}
