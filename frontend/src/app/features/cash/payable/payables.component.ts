import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { PartyService } from '@app/core/services/party.service';
import { PayableService } from '@app/core/services/payable.service';
import { ProjectService } from '@app/core/services/project.service';
import { formatAmount } from '@app/core/models/cash.model';
import { dueLook, localDay } from '@app/core/models/payable.model';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams, isFiltered, cleared } from '@app/shared/list/list-query';
import { PayPanelComponent } from '../operation/pay-panel.component';

const DUE_OPTIONS = ['LATE', 'WEEK', 'LATER', 'NONE'].map(value => ({ value, label: dueLook(value).label }));

/**
 * V1.3 (R7, D143) — « À payer »: validated supplier invoices with something left, the oldest due date first.
 * A click on a line opens « Payer », pre-filled. Filters in the URL, total of the filtered rows, Excel export.
 */
@Component({
    selector: 'app-payables',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [RouterLink, FilterBarComponent, GridComponent, PayPanelComponent],
    template: `
    <section class="pay">
      <header class="head">
        <div>
          <h1><i class="pi pi-money-bill" aria-hidden="true"></i> À payer</h1>
          <p>Factures fournisseurs validées qui ne sont pas encore entièrement payées. Cliquez sur une ligne pour payer.</p>
        </div>
      </header>
      <nav class="tabs" aria-label="Paiements fournisseurs">
        <a class="on" aria-current="page" [routerLink]="'/tresorerie/a-payer'"><i class="pi pi-file" aria-hidden="true"></i> Factures à payer</a>
        <a [routerLink]="'/tresorerie/a-payer/sans-facture'"><i class="pi pi-inbox" aria-hidden="true"></i> Sans facture</a>
      </nav>

      <hydra-filter-bar listKey="payables" [query]="query()" [filters]="filters()" [total]="total()"
                        [defaultViews]="views" searchPlaceholder="N° facture ou fournisseur…" [exporting]="exporting()"
                        (queryChange)="go($event)" (exportClick)="exportExcel()" />
      <p class="sum">Reste à payer des lignes filtrées : <strong>{{ fmt(totalLeft()) }}</strong></p>

      <hydra-grid [filtered]="filtered()" (clearFilters)="go(clearedQuery())" [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size"
                  [loading]="loading()" [error]="error()" [statusVisual]="look"
                  emptyText="Aucune facture à payer pour ces filtres."
                  (rowClick)="open($event)" (pageChange)="toPage($event)" (retry)="load(query())" />

      <app-pay-panel [factureId]="invoice()" [(open)]="payVisible" (paid)="load(query())" />
    </section>
  `,
    styles: [`
    .pay { display: flex; flex-direction: column; gap: 12px; }
    .head h1 { margin: 0 0 4px; font-size: 22px; font-weight: 800; display: flex; align-items: center; gap: 10px; }
    .head p { margin: 0; color: #64748b; font-size: 14px; }
    .sum { margin: 0; color: #475569; }
    .tabs { display: flex; gap: 8px; }
    .tabs a { color: #475569; text-decoration: none; font-weight: 600; padding: 6px 12px; border-bottom: 3px solid transparent; }
    .tabs a.on { color: #0f766e; border-color: #0d9488; }
  `]
})
export class PayablesComponent {
  private payables = inject(PayableService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private msgs = inject(MessageService);
  private destroyRef = inject(DestroyRef);
  private parties = inject(PartyService);

  readonly look = dueLook;
  readonly views: ListView[] = [
    { name: 'En retard', params: { due: 'LATE' } },
    { name: 'Sous 7 jours', params: { due: 'WEEK' } },
  ];
  readonly columns: GridColumn[] = [
    { key: 'dueDate', label: 'Échéance', kind: 'date' },
    { key: 'dueBand', label: 'Délai', kind: 'status' },
    { key: 'supplierName', label: 'Fournisseur' },
    { key: 'reference', label: 'N° facture', kind: 'mono' },
    { key: 'projectName', label: 'Chantier' },
    { key: 'netToPay', label: 'Net à payer', kind: 'money' },
    { key: 'paid', label: 'Payé', kind: 'money' },
    { key: 'inProgress', label: 'En validation', kind: 'money' },
    { key: 'leftToPay', label: 'Reste', kind: 'money' },
  ];

  private projectOptions = signal<{ value: string; label: string }[]>([]);
  private supplierOptions = computed(() => this.parties.parties().filter(p => p.type === 'SUPPLIER')
    .map(p => ({ value: p.id, label: p.name })));
  filters = computed<FilterDef[]>(() => [
    { key: 'due', label: 'Échéance', icon: 'pi-clock', kind: 'select', options: DUE_OPTIONS },
    { key: 'supplierId', label: 'Fournisseur', icon: 'pi-truck', kind: 'select', options: this.supplierOptions() },
    { key: 'projectId', label: 'Chantier', icon: 'pi-briefcase', kind: 'select', options: this.projectOptions() },
  ]);

  query = signal<ListQuery>(emptyQuery());

  protected readonly filtered = computed(() => isFiltered(this.query()));

  protected readonly clearedQuery = () => cleared(this.query());
  rows = signal<Record<string, unknown>[]>([]);
  total = signal(0);
  totalLeft = signal(0);
  loading = signal(true);
  error = signal(false);
  exporting = signal(false);
  invoice = signal<string | null>(null);
  payVisible = signal(false);
  fmt = (a: number) => formatAmount(a);

  private pending: Subscription | null = null;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const q = fromParams(p, ['due', 'supplierId', 'projectId']);
      this.query.set(q);
      this.load(q);
    });
    inject(ProjectService).carriers().pipe(takeUntilDestroyed()).subscribe({
      next: list => this.projectOptions.set(list.map(p => ({ value: p.id, label: p.name }))),
      error: () => this.projectOptions.set([]),
    });
    this.parties.loadParties().pipe(takeUntilDestroyed()).subscribe();
  }

  go(q: ListQuery): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) });
  }

  toPage(page: number): void {
    this.go({ ...this.query(), page });
  }

  load(q: ListQuery): void {
    this.pending?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.pending = this.payables.toPay(toApiParams(q)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: page => {
        this.rows.set(page.items as unknown as Record<string, unknown>[]);
        this.total.set(page.total);
        this.totalLeft.set(page.totalLeft);
        this.loading.set(false);
      },
      error: () => {
        this.rows.set([]);
        this.total.set(0);
        this.totalLeft.set(0);
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  open(row: Record<string, unknown>): void {
    this.invoice.set(String(row['id']));
    this.payVisible.set(true);
  }

  exportExcel(): void {
    this.exporting.set(true);
    this.payables.exportToPay(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `factures-a-payer-${localDay(new Date())}.xlsx`);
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
