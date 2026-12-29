import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { formatAmount } from '@app/core/models/cash.model';
import { localDay } from '@app/core/models/payable.model';
import { missingLabel, voucherLook } from '@app/core/models/voucher.model';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { PartyService } from '@app/core/services/party.service';
import { ProjectService } from '@app/core/services/project.service';
import { VoucherService } from '@app/core/services/voucher.service';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams } from '@app/shared/list/list-query';
import { PageComponent } from '@app/shared/ui/page.component';
import { TabsComponent } from '@app/shared/ui/tabs.component';
import { ButtonComponent } from '@app/shared/ui/button.component';

/** V1.9 (D150) — « Bons pour paiement »: every number, what a paid bon still misses, and the payments without any bon. */
@Component({
    selector: 'app-vouchers',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [ButtonComponent, TabsComponent, PageComponent, FilterBarComponent, GridComponent],
    template: `
    <hydra-page class="page" title="Bons pour paiement" sub="HYDRA crée et numérote le bon quand vous envoyez un paiement. Cliquez sur une ligne pour l'ouvrir.">
        <ng-container ngProjectAs="[action]">
          @if (canSet) {
          <hydra-button label="Modes et modèle du bon" icon="settings" link="/tresorerie/reglages-paiement" />
        }
        </ng-container>
      <hydra-tabs label="Bons pour paiement" [tabs]="tabs" [current]="tab()" />

      <hydra-filter-bar listKey="vouchers" [query]="query()" [filters]="filters()" [total]="total()"
                        searchPlaceholder="N° HYDRA, bénéficiaire ou désignation…" [exporting]="exporting()"
                        (queryChange)="go($event)" (exportClick)="exportExcel()" />
      <p class="sum">Total des lignes filtrées, hors refusés et annulés : <strong>{{ fmt(totalAmount()) }}</strong></p>

      <hydra-grid [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size"
                  [loading]="loading()" [error]="error()" [statusVisual]="look" [emptyText]="empty()"
                  (rowClick)="open($event)" (pageChange)="toPage($event)" (retry)="load(query())" />
    </hydra-page>
  `,
    styles: [`
    .page { display: flex; flex-direction: column; gap: var(--hy-3); }
    .sum { margin: 0; color: var(--hy-ink-2); }
  `]
})
export class VouchersComponent {
  private svc = inject(VoucherService);
  private parties = inject(PartyService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private msgs = inject(MessageService);
  private destroyRef = inject(DestroyRef);

  readonly canSet = inject(AuthService).can(PERM.ORG_SETTINGS);
  readonly look = voucherLook;
  readonly tabs = [
    { key: 'ALL', label: 'Tous', link: '/tresorerie/bons' },
    { key: 'TODO', label: 'À compléter', link: '/tresorerie/bons', params: { tab: 'TODO' } },
    { key: 'NONE', label: 'Payés sans bon', link: '/tresorerie/bons', params: { tab: 'NONE' } },
  ];
  readonly columns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' },
    { key: 'number', label: 'N° HYDRA', kind: 'mono' },
    { key: 'date', label: 'Date', kind: 'date' },
    { key: 'beneficiary', label: 'Bénéficiaire' },
    { key: 'projectName', label: 'Chantier' },
    { key: 'label', label: 'Désignation' },
    { key: 'mode', label: 'Mode' },
    { key: 'amount', label: 'Montant', kind: 'money' },
    { key: 'missingLabel', label: 'Il manque' },
  ];

  private projectOptions = signal<{ value: string; label: string }[]>([]);
  query = signal<ListQuery>(emptyQuery());
  tab = signal('ALL');
  filters = computed<FilterDef[]>(() => [
    ...(this.tab() === 'ALL' ? [{ key: 'state', label: 'État', icon: 'pi-flag', kind: 'select' as const,
      options: ['PENDING', 'PAID', 'REFUSED', 'CANCELLED'].map(v => ({ value: v, label: voucherLook(v).label })) }] : []),
    { key: 'projectId', label: 'Chantier', icon: 'pi-briefcase', kind: 'select', options: this.projectOptions() },
    { key: 'partyId', label: 'Bénéficiaire', icon: 'pi-user', kind: 'select',
      options: this.parties.parties().map(p => ({ value: p.id, label: p.name })) },
    { key: 'from', label: 'Du', icon: 'pi-calendar', kind: 'date' },
    { key: 'to', label: 'Au', icon: 'pi-calendar', kind: 'date' },
  ]);
  empty = computed(() => this.tab() === 'TODO' ? 'Tous les bons payés ont leur justificatif.'
    : this.tab() === 'NONE' ? 'Aucun paiement sans bon.' : 'Aucun bon pour ces filtres. Le bon se crée quand vous envoyez un paiement.');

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
      const wanted = p.get('tab') ?? 'ALL';
      this.tab.set(this.tabs.some(t => t.key === wanted) ? wanted : 'ALL');
      const q = fromParams(p, ['state', 'projectId', 'partyId', 'from', 'to']);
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
    const tab = this.tab() === 'ALL' ? {} : { tab: this.tab() };
    void this.router.navigate([], { relativeTo: this.route, queryParams: { ...toParams(q), ...tab } });
  }

  toPage(page: number): void {
    this.go({ ...this.query(), page });
  }

  open(row: Record<string, unknown>): void {
    void this.router.navigate(['/tresorerie/operations', row['movementId']]);
  }

  load(q: ListQuery): void {
    this.pending?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.pending = this.svc.list({ ...toApiParams(q), tab: this.tab() }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: page => {
        this.rows.set(page.items.map(r => ({ ...r, missingLabel: missingLabel(r.missing) }) as unknown as Record<string, unknown>));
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

  exportExcel(): void {
    this.exporting.set(true);
    this.svc.export({ ...toApiParams(this.query(), false), tab: this.tab() }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `bons-pour-paiement-${localDay(new Date())}.xlsx`);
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
