import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { formatAmount } from '@app/core/models/cash.model';
import { BankService } from '@app/core/services/bank.service';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams } from '@app/shared/list/list-query';
import { BankTabsComponent } from './bank-tabs.component';

/**
 * D154 — operations of a bank account that HYDRA has and that the imported statements do not show: a cheque not cashed
 * yet, a transfer never sent, a double entry. To check, never blocking. A click opens the operation.
 */
@Component({
    selector: 'app-bank-unseen',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [FilterBarComponent, GridComponent, BankTabsComponent],
    template: `
    <section class="bu">
      <header>
        <h1><i class="pi pi-eye-slash" aria-hidden="true"></i> Pas encore vues en banque</h1>
        <p>Opérations validées que les relevés importés ne montrent pas : chèque pas encore encaissé, virement non parti,
          saisie en double.</p>
      </header>
      <app-bank-tabs />

      <hydra-filter-bar listKey="bank-unseen" [query]="query()" [filters]="filters()" [total]="total()"
                        searchPlaceholder="N°, libellé, tiers…" [exporting]="exporting()"
                        (queryChange)="go($event)" (exportClick)="exportExcel()" />
      <p class="sum">Total des lignes filtrées : <strong>{{ fmt(totalAmount()) }}</strong></p>

      <hydra-grid [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size"
                  [loading]="loading()" [error]="error()"
                  emptyText="Tout ce que HYDRA a payé ou reçu est sur les relevés importés."
                  (rowClick)="open($event)" (pageChange)="toPage($event)" (retry)="load(query())" />
    </section>
  `,
    styles: [`
    .bu { display: flex; flex-direction: column; gap: 12px; }
    h1 { margin: 0 0 4px; font-size: 22px; font-weight: 800; display: flex; align-items: center; gap: 10px; }
    header p { margin: 0; color: #64748b; font-size: 14px; }
    .sum { margin: 0; color: #475569; }
  `]
})
export class BankUnseenComponent {
  private bank = inject(BankService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private msgs = inject(MessageService);
  private destroyRef = inject(DestroyRef);

  readonly columns: GridColumn[] = [
    { key: 'movementDate', label: 'Date', kind: 'date' },
    { key: 'number', label: 'N°', kind: 'mono' },
    { key: 'potName', label: 'Compte' },
    { key: 'partyName', label: 'Tiers' },
    { key: 'label', label: 'Libellé', card: 'title' },
    { key: 'amount', label: 'Montant', kind: 'money' },
    { key: 'age', label: 'Depuis' },
  ];
  private accountOptions = signal<{ value: string; label: string }[]>([]);
  filters = computed<FilterDef[]>(() => [
    { key: 'potId', label: 'Compte', icon: 'pi-building-columns', kind: 'select', options: this.accountOptions() },
    { key: 'from', label: 'Du', icon: 'pi-calendar', kind: 'date' },
    { key: 'to', label: 'Au', icon: 'pi-calendar', kind: 'date' },
  ]);

  query = signal<ListQuery>(emptyQuery());
  rows = signal<Record<string, unknown>[]>([]);
  total = signal(0);
  totalAmount = signal(0);
  loading = signal(true);
  error = signal(false);
  exporting = signal(false);
  fmt = (a: number) => formatAmount(a);
  private pending: Subscription | null = null;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const q = fromParams(p, ['potId', 'from', 'to']);
      this.query.set(q);
      this.load(q);
    });
    this.bank.accounts().pipe(takeUntilDestroyed()).subscribe({
      next: list => this.accountOptions.set(list.map(a => ({ value: a.potId, label: a.name }))),
      error: () => this.accountOptions.set([]),
    });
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
    this.pending = this.bank.unseen(toApiParams(q)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: page => {
        this.rows.set(page.items.map(r => ({ ...r, age: `${r.ageDays} j` })) as unknown as Record<string, unknown>[]);
        this.total.set(page.total);
        this.totalAmount.set(page.totalAmount);
        this.loading.set(false);
      },
      error: () => {
        this.rows.set([]);
        this.total.set(0);
        this.totalAmount.set(0);
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  open(row: Record<string, unknown>): void {
    void this.router.navigate(['/tresorerie/operations', row['movementId']]);
  }

  exportExcel(): void {
    this.exporting.set(true);
    this.bank.exportUnseen(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `non-vues-en-banque-${new Date().toISOString().slice(0, 10)}.xlsx`);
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
