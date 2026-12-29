import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription, catchError, of } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { PartyService } from '@app/core/services/party.service';
import { ProjectService } from '@app/core/services/project.service';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { LINE_CODES, LinePage, LineState, MatchApi, lineLook, qtyText } from './invoice/match.api';
import { MatchRuleComponent } from './invoice/match-rule.component';

const KEYS = ['status', 'projectId', 'supplierId'];

/** « Rapprochement » (T23): each line of an order, what was received and invoiced. What needs someone comes first. */
@Component({
  selector: 'app-match-overview',
  imports: [ButtonComponent, FilterBarComponent, GridComponent, MatchRuleComponent, MoneyComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Rapprochement" sub="Commandé, reçu et facturé, ligne par ligne.">
      @if (maySet) { <hydra-button action icon="settings" label="Règle de contrôle" (press)="rule.show()" /> }
      <div class="stack">
        <div class="sums">
          <button type="button" [class.on]="status() === 'MISSING_FACTURE'" [attr.aria-pressed]="status() === 'MISSING_FACTURE'" (click)="only('MISSING_FACTURE')">
            <span>Reçu, pas encore facturé</span><strong><hydra-money [value]="page()?.toInvoiceValue" [unit]="true" /></strong>
          </button>
          <button type="button" [class.on]="status() === 'OVER_INVOICE'" [class.bad]="(page()?.overValue ?? 0) > 0" [attr.aria-pressed]="status() === 'OVER_INVOICE'" (click)="only('OVER_INVOICE')">
            <span>Facturé plus que reçu</span><strong><hydra-money [value]="page()?.overValue" [unit]="true" /></strong>
          </button>
        </div>
        <hydra-filter-bar listKey="match" [query]="query()" [filters]="filters()" [counts]="counts()" [total]="page()?.total ?? 0" [defaultViews]="views"
                          searchPlaceholder="Article, commande ou fournisseur…" [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="page()?.total ?? 0" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()"
                    [statusVisual]="look" emptyText="Aucune ligne pour ces filtres." (rowClick)="open($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load(query())" />
      </div>
    </hydra-page>
    <app-match-rule #rule />
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); }
    .sums { display: flex; flex-wrap: wrap; gap: var(--hy-3); }
    .sums button { display: grid; gap: var(--hy-1); flex: 0 1 280px; padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l);
      background: var(--hy-surface); color: var(--hy-ink); font: inherit; text-align: left; cursor: pointer; }
    .sums button:hover { border-color: var(--hy-field-line); }
    .sums button:focus-visible { outline: 3px solid var(--hy-focus); }
    .sums .on { border-color: var(--hy-brand); background: var(--hy-brand-soft); }
    .sums span { color: var(--hy-ink-2); }
    .sums strong { font-size: var(--hy-title); line-height: 1.2; }
    .sums .bad strong { color: var(--hy-bad); }
    @media (max-width: 640px) { .sums button { flex: 1 1 100%; } }
  `,
})
export class MatchOverviewComponent {
  private readonly api = inject(MatchApi);
  private readonly parties = inject(PartyService);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly maySet = this.auth.can(PERM.ORG_SETTINGS);
  private readonly seesParties = this.auth.can(PERM.CASH_READ) || this.auth.can(PERM.INVOICE_WRITE);
  protected readonly look = lineLook;
  protected readonly views: ListView[] = [
    { name: 'À facturer', params: { status: 'MISSING_FACTURE' } }, { name: 'Facturé plus que reçu', params: { status: 'OVER_INVOICE' } },
  ];
  protected readonly columns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' }, { key: 'itemName', label: 'Article, commande', sub: 'order' }, { key: 'supplierName', label: 'Fournisseur, chantier', sub: 'projectName' },
    { key: 'orderedText', label: 'Commandé', kind: 'num' },
    { key: 'receivedText', label: 'Reçu', kind: 'num' }, { key: 'invoicedText', label: 'Facturé', kind: 'num' }, { key: 'toInvoiceValue', label: 'À facturer', kind: 'money' },
  ];

  private readonly sites = toSignal(inject(ProjectService).moneyCarriers().pipe(catchError(() => of([]))), { initialValue: [] });
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'status', label: 'État', icon: 'pi-tag', kind: 'select', options: LINE_CODES.map(c => ({ value: c, label: lineLook(c).label })) },
    { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: this.sites().map(p => ({ value: p.id, label: p.name })) },
    ...(this.seesParties ? [{ key: 'supplierId', label: 'Fournisseur', icon: 'pi-user', kind: 'select' as const,
      options: this.parties.parties().filter(p => p.type !== 'OTHER').map(p => ({ value: p.id, label: p.name })) }] : []),
  ]);

  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly status = computed(() => this.query().f['status']?.[0] ?? null);
  protected readonly page = signal<LinePage | null>(null);
  protected readonly rows = computed(() => (this.page()?.items ?? []).map(l => ({
    ...l, orderedText: `${qtyText(l.ordered)} ${l.uom}`, receivedText: qtyText(l.received), invoicedText: qtyText(l.invoiced),
  }) as Record<string, unknown>));
  protected readonly counts = computed(() => ({ status: this.page()?.statusCounts ?? {} }));
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  private pending: Subscription | null = null;

  constructor() {
    if (this.seesParties) this.parties.loadParties().pipe(takeUntilDestroyed()).subscribe();
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const q = fromParams(p, KEYS);
      this.query.set(q);
      this.load(q);
    });
  }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) }); }

  /** A total is also a filter; a second click takes it away. */
  protected only(status: string): void {
    const f = { ...this.query().f, status: this.status() === status ? [] : [status] };
    this.go({ ...this.query(), f, page: 0 });
  }

  protected load(q: ListQuery): void {
    this.pending?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.pending = this.api.list(toApiParams(q)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: () => { this.page.set(null); this.error.set(true); this.loading.set(false); },
    });
  }

  protected open(row: Record<string, unknown>): void { void this.router.navigate(['/stock/commandes', (row as unknown as LineState).bcId]); }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `rapprochement-${new Date().toISOString().slice(0, 10)}.xlsx`);
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
