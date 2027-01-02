import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { PartyService } from '@app/core/services/party.service';
import { PayableService } from '@app/core/services/payable.service';
import { ProjectService } from '@app/core/services/project.service';
import { PAYABLE_KINDS, PayableKind, PayableRow, dueLook, localDay } from '@app/core/models/payable.model';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams, isFiltered, cleared } from '@app/shared/list/list-query';
import { IconComponent } from '@app/shared/ui/icon.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { LineProofComponent } from '@app/features/subcontract/line-proof.component';
import { moneyProofs } from '../proof/money-proofs';
import { OperationStart } from '../operation/operation.state';
import { PayFrom, PayPanelComponent } from '../operation/pay-panel.component';
import { PayableTabsComponent } from './payable-tabs.component';

const DUE_OPTIONS = ['LATE', 'WEEK', 'LATER', 'NONE'].map(value => ({ value, label: dueLook(value).label }));
const KIND_OPTIONS = Object.entries(PAYABLE_KINDS).map(([value, label]) => ({ value, label }));

/**
 * V1.3 (R7, D143), T149 (D275) — « À payer », side « On doit »: validated invoices with something left, and validated work of a subcontractor whose
 * invoice has not come. The oldest due date first. A click opens the payment request, filled, with where its amount comes from.
 */
@Component({
    selector: 'app-payables',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [FilterBarComponent, GridComponent, IconComponent, LineProofComponent, MoneyComponent, PageComponent, PayableTabsComponent, PayPanelComponent],
    template: `
    <hydra-page title="À payer" sub="Tout ce que l'entreprise doit : factures validées, et travail validé d'un sous-traitant. Touchez une ligne pour demander le paiement.">
      <section class="stack">
      <app-payable-tabs current="/tresorerie/a-payer" />

      <hydra-filter-bar listKey="payables" [query]="query()" [filters]="filters()" [total]="total()"
                        [defaultViews]="views" searchPlaceholder="N°, fournisseur ou sous-traitant…" [exporting]="exporting()"
                        (queryChange)="go($event)" (exportClick)="exportExcel()" />

      @if (waiting()) {
        <p class="part"><hydra-icon name="info" /> <span>Dont <hydra-money [value]="waiting()" [unit]="true" /> de travail validé dont la facture n'est pas encore arrivée.</span></p>
      }
      <hydra-grid [filtered]="filtered()" (clearFilters)="go(clearedQuery())" [columns]="columns" [rows]="proved()" [total]="total()" [totals]="{ leftToPay: totalLeft() }" [selectable]="true" [page]="query().page" [size]="query().size"
                  [loading]="loading()" [error]="error()" [statusVisual]="look"
                  emptyText="Rien à payer pour ces filtres."
                  (rowClick)="open($event)" (door)="prove($event)" (pageChange)="toPage($event)" (retry)="load(query())" />

      <app-line-proof #proof />
      <app-pay-panel [factureId]="invoice()" [filled]="work()" [from]="from()" [(open)]="payVisible" (paid)="load(query())" />
      </section>
    </hydra-page>
  `,
    styles: [`
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .part { display: flex; gap: var(--hy-2); margin: 0; color: var(--hy-ink-2); }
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
    { name: 'Facture à recevoir', params: { kind: 'SUBCONTRACT' } },
  ];
  readonly columns: GridColumn[] = [
    { key: 'dueDate', label: 'Échéance', kind: 'date' },
    { key: 'dueBand', label: 'Délai', kind: 'status' },
    { key: 'supplierName', label: 'Fournisseur ou sous-traitant', sub: 'paper' },
    { key: 'projectName', label: 'Chantier' },
    { key: 'netToPay', label: 'Net à payer', kind: 'money' },
    { key: 'given', label: 'Payé ou en circuit', kind: 'money' },
    { key: 'leftToPay', label: 'Reste', kind: 'money' },
    { key: 'proof', label: 'Preuve', kind: 'door' },
  ];

  private projectOptions = signal<{ value: string; label: string }[]>([]);
  private supplierOptions = computed(() => this.parties.parties().filter(p => p.supplier)
    .map(p => ({ value: p.id, label: p.name })));
  filters = computed<FilterDef[]>(() => [
    { key: 'due', label: 'Échéance', icon: 'pi-clock', kind: 'select', options: DUE_OPTIONS },
    { key: 'kind', label: 'Document', icon: 'pi-file', kind: 'select', options: KIND_OPTIONS },
    { key: 'supplierId', label: 'Fournisseur', icon: 'pi-truck', kind: 'select', options: this.supplierOptions() },
    { key: 'projectId', label: 'Chantier', icon: 'pi-briefcase', kind: 'select', options: this.projectOptions() },
  ]);

  query = signal<ListQuery>(emptyQuery());

  protected readonly filtered = computed(() => isFiltered(this.query()));

  protected readonly clearedQuery = () => cleared(this.query());
  rows = signal<Record<string, unknown>[]>([]);
  private readonly proofs = moneyProofs();
  private readonly panel = viewChild(LineProofComponent);
  /** T452: the paper of the invoice; the work of a subcontractor is proved line by line on his account. */
  protected readonly proved = computed(() => this.rows().map(r => ({ ...r, proof: r['kind'] === 'INVOICE' ? this.proofs.door(r['id'] as string) : { label: 'Voir son travail', open: true } })));
  total = signal(0);
  totalLeft = signal(0);
  waiting = signal(0);
  loading = signal(true);
  error = signal(false);
  exporting = signal(false);
  invoice = signal<string | null>(null);
  work = signal<OperationStart | null>(null);
  from = signal<PayFrom | null>(null);
  payVisible = signal(false);

  private pending: Subscription | null = null;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const q = fromParams(p, ['due', 'kind', 'supplierId', 'projectId']);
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
    this.pending = this.payables.toPay(toApiParams(q)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: page => {
        this.rows.set(page.items.map(r => ({ ...r, given: r.paid == null ? null : r.paid + (r.inProgress ?? 0), paper: r.kind === 'INVOICE' ? r.reference ?? 'Facture sans n°' : `${r.reference} · facture à recevoir` + (r.note ? ` · ${r.note.replace(/(\d) (?=\d{3})/g, '$1\u00a0')}` : '') })));
        this.proofs.ask('invoices', page.items.filter(r => r.kind === 'INVOICE').map(r => r.id));
        this.total.set(page.total);
        this.totalLeft.set(page.totalLeft);
        this.waiting.set(page.waiting);
        this.loading.set(false);
      },
      error: () => {
        this.rows.set([]);
        this.total.set(0);
        this.totalLeft.set(0);
        this.waiting.set(0);
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  protected prove(row: Record<string, unknown>): void {
    const r = row as unknown as PayableRow;
    if (r.kind === 'INVOICE') this.panel()?.show('facture ' + (r.reference ?? 'sans numéro'), this.proofs.of(r.id));
    else void this.router.navigate(['/sous-traitants', r.id]);
  }

  open(row: Record<string, unknown>): void {
    const r = row as unknown as PayableRow, invoice = r.kind === ('INVOICE' satisfies PayableKind);
    this.invoice.set(invoice ? r.id : null);
    this.work.set(invoice ? null : { kind: 'OUT', partyId: r.supplierPartyId, projectId: r.projectId, amount: r.leftToPay, label: `Travaux validés — ${r.reference}` });
    this.from.set(invoice ? { label: 'voir la facture', link: '/stock/factures/' + r.id } : { label: 'voir le compte du sous-traitant', link: '/sous-traitants/' + r.id });
    this.payVisible.set(true);
  }

  exportExcel(): void {
    this.exporting.set(true);
    this.payables.exportToPay(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `a-payer-${localDay(new Date())}.xlsx`);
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
