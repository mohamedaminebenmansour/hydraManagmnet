import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { ButtonModule } from 'primeng/button';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { PayableService } from '@app/core/services/payable.service';
import { ProjectService } from '@app/core/services/project.service';
import { formatAmount } from '@app/core/models/cash.model';
import { localDay } from '@app/core/models/payable.model';
import { factureStatusVisual } from '@app/core/models/stock.model';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams, isFiltered, cleared, outsideParams } from '@app/shared/list/list-query';

/** Supplier invoices (V1.3: shared list, what is paid and left, total of the filtered rows, Excel). */
@Component({
    selector: 'app-facture-list',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [RouterLink, ButtonModule, FilterBarComponent, GridComponent],
    template: `
    <section class="fac-list">
      <header class="head">
        <div>
          <h1><i class="pi pi-file" aria-hidden="true"></i> Factures</h1>
          <p>Factures fournisseurs par chantier.</p>
        </div>
        <div class="actions">
          <a class="back" [routerLink]="'/stock'"><i class="pi pi-arrow-left" aria-hidden="true"></i> Stock</a>
          @if (canPay) { <a class="back" [routerLink]="'/tresorerie/a-payer'"><i class="pi pi-money-bill" aria-hidden="true"></i> À payer</a> }
          @if (canMove) { <button pButton label="Nouvelle facture" icon="pi pi-plus" [routerLink]="'/stock/factures/new'"></button> }
        </div>
      </header>

      <hydra-filter-bar listKey="factures" [query]="query()" [filters]="filters()" [total]="total()"
                        [defaultViews]="views" searchPlaceholder="N° facture ou fournisseur…" [exporting]="exporting()"
                        (queryChange)="go($event)" (exportClick)="exportExcel()" />
      <p class="sum">Total TTC des lignes filtrées (sans les annulées) : <strong>{{ fmt(totalAmount()) }}</strong>
        · reste à payer : <strong>{{ fmt(totalLeft()) }}</strong></p>

      <hydra-grid [filtered]="filtered()" [outside]="outside()" (clearFilters)="go(clearedQuery())" [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size"
                  [loading]="loading()" [error]="error()" [statusVisual]="look" emptyText="Aucune facture pour ces filtres."
                  (rowClick)="open($event)" (pageChange)="toPage($event)" (retry)="load(query())" />
    </section>
  `,
    styles: [`
    .fac-list { display: flex; flex-direction: column; gap: 12px; }
    .head { display: flex; justify-content: space-between; align-items: flex-end; gap: 8px; flex-wrap: wrap; }
    .head h1 { margin: 0 0 4px; font-size: 22px; font-weight: 800; display: flex; align-items: center; gap: 10px; }
    .head h1 i { color: #7c3aed; }
    .head p { margin: 0; color: #64748b; font-size: 14px; }
    .actions { display: flex; align-items: center; gap: 12px; }
    .back { color: #475569; text-decoration: none; font-size: 13px; font-weight: 600; display: inline-flex; align-items: center; gap: 6px; }
    .sum { margin: 0; color: #475569; }
  `]
})
export class FactureListComponent {
  private payables = inject(PayableService);
  private auth = inject(AuthService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private msgs = inject(MessageService);
  private destroyRef = inject(DestroyRef);

  canMove = this.auth.can(PERM.INVOICE_WRITE);
  canPay = this.auth.can(PERM.CASH_SUBMIT);
  readonly look = factureStatusVisual;
  readonly views: ListView[] = [
    { name: 'À valider', params: { status: 'DRAFT' } },
    { name: 'Échéance dépassée', params: { status: 'VALIDATED', due: 'LATE' } },
  ];
  readonly columns: GridColumn[] = [
    { key: 'reference', label: 'N° facture', kind: 'mono' },
    { key: 'supplierName', label: 'Fournisseur' },
    { key: 'projectName', label: 'Chantier' },
    { key: 'invoiceDate', label: 'Date', kind: 'date' },
    { key: 'dueDate', label: 'Échéance', kind: 'date' },
    { key: 'status', label: 'Statut', kind: 'status' },
    { key: 'amountTtc', label: 'Montant TTC', kind: 'money' },
    { key: 'leftToPay', label: 'Reste', kind: 'money' },
  ];

  private projectOptions = signal<{ value: string; label: string }[]>([]);
  filters = computed<FilterDef[]>(() => [
    { key: 'status', label: 'Statut', icon: 'pi-tag', kind: 'select',
      options: ['DRAFT', 'VALIDATED', 'CANCELLED'].map(value => ({ value, label: factureStatusVisual(value).label })) },
    { key: 'projectId', label: 'Chantier', icon: 'pi-briefcase', kind: 'select', options: this.projectOptions() },
    { key: 'from', label: 'Du', icon: 'pi-calendar', kind: 'date' },
    { key: 'to', label: 'Au', icon: 'pi-calendar', kind: 'date' },
  ]);

  query = signal<ListQuery>(emptyQuery());

  protected readonly filtered = computed(() => isFiltered(this.query()));

  protected readonly clearedQuery = () => cleared(this.query());
  rows = signal<Record<string, unknown>[]>([]);
  total = signal(0);
  outside = signal<number | null>(null);
  totalAmount = signal(0);
  totalLeft = signal(0);
  loading = signal(true);
  error = signal(false);
  exporting = signal(false);
  fmt = (a: number) => formatAmount(a);

  private pending: Subscription | null = null;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const q = fromParams(p, ['status', 'projectId', 'supplierId', 'due', 'from', 'to']);
      this.query.set(q);
      this.load(q);
    });
    inject(ProjectService).carriers().pipe(takeUntilDestroyed()).subscribe({
      next: list => this.projectOptions.set(list.map(p => ({ value: p.id, label: p.name }))),
      error: () => this.projectOptions.set([]),
    });
  }

  go(q: ListQuery): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) });
  }

  toPage(page: number): void {
    this.go({ ...this.query(), page });
  }

  open(row: Record<string, unknown>): void {
    void this.router.navigate(['/stock/factures', row['id']]);
  }

  load(q: ListQuery): void {
    this.pending?.unsubscribe();
    this.outside.set(null);
    this.loading.set(true);
    this.error.set(false);
    this.pending = this.payables.invoices(toApiParams(q)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: page => {
        this.rows.set(page.items as unknown as Record<string, unknown>[]);
        this.total.set(page.total);
        this.totalAmount.set(page.totalAmount);
        this.totalLeft.set(page.totalLeft);
        this.loading.set(false);
        const all = outsideParams(q, page.total);
        if (all) this.pending = this.payables.invoices(all).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: r => this.outside.set(r.total), error: () => this.outside.set(null) });
      },
      error: () => {
        this.rows.set([]);
        this.total.set(0);
        this.totalAmount.set(0);
        this.totalLeft.set(0);
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  exportExcel(): void {
    this.exporting.set(true);
    this.payables.exportInvoices(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `factures-${localDay(new Date())}.xlsx`);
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
