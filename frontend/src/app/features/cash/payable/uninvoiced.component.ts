import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { DialogModule } from 'primeng/dialog';
import { Subscription } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { PartyService } from '@app/core/services/party.service';
import { PayableService } from '@app/core/services/payable.service';
import { ProjectService } from '@app/core/services/project.service';
import { formatAmount, formatDate } from '@app/core/models/cash.model';
import { PayableRow, UninvoicedRow, localDay, uninvoicedLook } from '@app/core/models/payable.model';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams } from '@app/shared/list/list-query';
import { PageComponent } from '@app/shared/ui/page.component';
import { PayableTabsComponent } from './payable-tabs.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/**
 * V1.3 (T13, D143) — « Sans facture »: suppliers paid (or being paid) before their invoice arrived. A click on a line
 * shows the supplier's open invoices; « Lier » takes the payment off this list and off what is left to pay.
 */
@Component({
    selector: 'app-uninvoiced',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [LoadingComponent, ButtonComponent, RouterLink, DialogModule, FilterBarComponent, GridComponent, PageComponent, PayableTabsComponent],
    template: `
    <hydra-page title="Payé sans facture" sub="Paiements à des fournisseurs dont la facture manque encore. Touchez une ligne pour lier la facture reçue.">
      <section class="stack">
      <app-payable-tabs current="/tresorerie/a-payer/sans-facture" />

      <hydra-filter-bar listKey="uninvoiced" [query]="query()" [filters]="filters()" [total]="total()"
                        searchPlaceholder="Fournisseur, libellé ou n°…" [exporting]="exporting()"
                        (queryChange)="go($event)" (exportClick)="exportExcel()" />
      <p class="sum">Sans facture, lignes filtrées : <strong>{{ fmt(totalAmount()) }}</strong></p>

      <hydra-grid [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size"
                  [loading]="loading()" [error]="error()" [statusVisual]="look"
                  emptyText="Tous les paiements fournisseurs ont leur facture."
                  (rowClick)="open($event)" (pageChange)="toPage($event)" (retry)="load(query())" />

      <p-dialog header="Lier à une facture" [(visible)]="linkVisible" [modal]="true" [style]="{ width: 'min(620px, 96vw)' }">
        @if (payment(); as p) {
          <p><strong>{{ p.supplierName }}</strong> — {{ date(p.date) }} — sans facture : <strong>{{ fmt(p.notInvoiced) }}</strong></p>
          @if (p.reason) { <p class="muted">Motif : {{ p.reason }}</p> }
          @if (invoicesLoading()) {
            <hydra-loading shape="small" text="Recherche des factures…" />
          } @else if (invoices().length === 0) {
            <p class="muted">Aucune facture validée de ce fournisseur n'attend un paiement sur ce chantier.</p>
            @if (p.projectId) { <a class="new" [routerLink]="'/stock/factures/new'"
               [queryParams]="{ projectId: p.projectId, supplierId: p.supplierId }">
              <i class="pi pi-plus" aria-hidden="true"></i> Saisir la facture</a> }
          }
          <ul class="list">
            @for (f of invoices(); track f.id) {
              <li>
                <span>{{ f.reference || 'Sans n°' }} · {{ date(f.invoiceDate) }} · reste {{ fmt(f.leftToPay) }}</span>
                <hydra-button label="Lier" icon="link" kind="main" [busy]="busy()" (press)="link(p, f)" />
              </li>
            }
          </ul>
        }
      </p-dialog>
      </section>
    </hydra-page>
  `,
    styles: [`
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .sum, .muted { margin: 0; color: var(--hy-ink-2); }
    .new { font-weight: 600; color: var(--hy-brand-strong); }
    .list { list-style: none; padding: 0; display: flex; flex-direction: column; gap: 6px; }
    .list li { display: flex; justify-content: space-between; gap: var(--hy-2); align-items: center;
               border: 1px solid var(--hy-line); border-radius: var(--hy-r-s); padding: 6px 10px; }
  `]
})
export class UninvoicedComponent {
  private payables = inject(PayableService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private msgs = inject(MessageService);
  private destroyRef = inject(DestroyRef);
  private parties = inject(PartyService);

  readonly look = uninvoicedLook;
  readonly columns: GridColumn[] = [
    { key: 'date', label: 'Date', kind: 'date' },
    { key: 'supplierName', label: 'Fournisseur' },
    { key: 'projectName', label: 'Chantier' },
    { key: 'potName', label: 'Payé depuis' },
    { key: 'amount', label: 'Montant payé', kind: 'money' },
    { key: 'notInvoiced', label: 'Sans facture', kind: 'money' },
    { key: 'reason', label: 'Motif' },
    { key: 'state', label: 'État', kind: 'status' },
  ];

  private projectOptions = signal<{ value: string; label: string }[]>([]);
  private supplierOptions = computed(() => this.parties.parties().filter(p => p.supplier)
    .map(p => ({ value: p.id, label: p.name })));
  filters = computed<FilterDef[]>(() => [
    { key: 'supplierId', label: 'Fournisseur', icon: 'pi-truck', kind: 'select', options: this.supplierOptions() },
    { key: 'projectId', label: 'Chantier', icon: 'pi-briefcase', kind: 'select', options: this.projectOptions() },
  ]);

  query = signal<ListQuery>(emptyQuery());
  rows = signal<Record<string, unknown>[]>([]);
  total = signal(0);
  totalAmount = signal(0);
  loading = signal(true);
  error = signal(false);
  exporting = signal(false);
  busy = signal(false);
  payment = signal<UninvoicedRow | null>(null);
  invoices = signal<PayableRow[]>([]);
  invoicesLoading = signal(false);
  linkVisible = signal(false);
  fmt = (a: number) => formatAmount(a);
  date = formatDate;

  private pending: Subscription | null = null;
  private search: Subscription | null = null;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const q = fromParams(p, ['supplierId', 'projectId']);
      this.query.set(q);
      this.load(q);
    });
    inject(ProjectService).moneyCarriers().pipe(takeUntilDestroyed()).subscribe({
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
    this.pending = this.payables.withoutInvoice(toApiParams(q)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: page => {
        this.rows.set(page.items as unknown as Record<string, unknown>[]);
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
    const p = row as unknown as UninvoicedRow;
    this.payment.set(p);
    this.invoices.set([]);
    this.invoicesLoading.set(true);
    this.linkVisible.set(true);
    const params: Record<string, string> = { supplierId: p.supplierId, kind: 'INVOICE', size: '200' };
    if (p.projectId) params['projectId'] = p.projectId;
    this.search?.unsubscribe();
    this.search = this.payables.toPay(params).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: page => { this.invoices.set(page.items); this.invoicesLoading.set(false); },
      error: err => {
        this.invoicesLoading.set(false);
        this.msgs.add({ severity: 'error', summary: 'Factures indisponibles', detail: serverMessage(err, 'Réessayez.') });
      },
    });
  }

  link(p: UninvoicedRow, f: PayableRow): void {
    this.busy.set(true);
    this.payables.link(p.movementId, f.id).subscribe({
      next: r => {
        this.busy.set(false);
        this.linkVisible.set(false);
        this.msgs.add({ severity: 'success', summary: 'Paiement lié', detail: `${this.fmt(r.amount)} sur la facture ${f.reference ?? ''}` });
        this.load(this.query());
      },
      error: err => {
        this.busy.set(false);
        this.msgs.add({ severity: 'error', summary: 'Action impossible', detail: serverMessage(err, 'Réessayez.') });
      },
    });
  }

  exportExcel(): void {
    this.exporting.set(true);
    this.payables.exportWithoutInvoice(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `paiements-sans-facture-${localDay(new Date())}.xlsx`);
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
