import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription, catchError, of } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { PartyService } from '@app/core/services/party.service';
import { ProjectService } from '@app/core/services/project.service';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams } from '@app/shared/list/list-query';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { qtyText } from '../invoice/match.api';
import { PricePanelComponent } from './price-panel.component';
import { PriceState, ToPriceApi, ToPriceLine, ToPricePage, priceLook } from './to-price.api';

const KEYS = ['status', 'projectId', 'supplierId'];

/** « À valoriser » (T37 A8): delivered, no ordered price, not invoiced yet. Without this list it comes back later as a surprise. */
@Component({
  selector: 'app-to-price',
  imports: [FilterBarComponent, GridComponent, MoneyComponent, PageComponent, PricePanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="À valoriser" sub="Livré sans prix de commande et pas encore facturé.">
      <div class="stack">
        <div class="sums">
          <button type="button" [class.on]="status() === 'NO_PRICE'" [attr.aria-pressed]="status() === 'NO_PRICE'" (click)="only('NO_PRICE')">
            <span>Livraisons sans prix</span><strong>{{ page()?.noPrice ?? '—' }}</strong>
          </button>
          <button type="button" [class.on]="status() === 'PRICED'" [attr.aria-pressed]="status() === 'PRICED'" (click)="only('PRICED')">
            <span>Prix noté, facture attendue</span><strong>{{ page()?.priced ?? '—' }}</strong>
          </button>
          <p><span>Valeur HT des prix notés</span><strong><hydra-money [value]="page()?.pricedValue" [unit]="true" /></strong></p>
        </div>
        <hydra-filter-bar listKey="to-price" [query]="query()" [filters]="filters()" [counts]="counts()" [total]="page()?.total ?? 0"
                          searchPlaceholder="Article, réception, commande ou fournisseur…" [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="page()?.total ?? 0" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()"
                    [statusVisual]="look" emptyText="Aucune livraison n'attend de prix." (rowClick)="open($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load(query())" />
      </div>
    </hydra-page>
    <app-price-panel [mayPrice]="mayPrice" [seesDelivery]="seesDelivery" (saved)="load(query())" />
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); }
    .sums { display: flex; flex-wrap: wrap; gap: var(--hy-3); }
    .sums > * { display: grid; gap: var(--hy-1); flex: 0 1 280px; margin: 0; padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l);
      background: var(--hy-surface); color: var(--hy-ink); font: inherit; text-align: left; }
    .sums button { cursor: pointer; }
    .sums button:hover { border-color: var(--hy-field-line); }
    .sums button:focus-visible { outline: 3px solid var(--hy-focus); }
    .sums .on { border-color: var(--hy-brand); background: var(--hy-brand-soft); }
    .sums span { color: var(--hy-ink-2); }
    .sums strong { font-size: var(--hy-title); line-height: 1.2; }
    @media (max-width: 640px) { .sums > * { flex: 1 1 100%; } }
  `,
})
export class ToPriceComponent {
  private readonly api = inject(ToPriceApi);
  private readonly parties = inject(PartyService);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly mayPrice = this.auth.can(PERM.PURCHASE_WRITE);
  protected readonly seesDelivery = this.auth.can(PERM.STOCK_VIEW);
  private readonly seesParties = this.auth.can(PERM.CASH_READ) || this.auth.can(PERM.INVOICE_WRITE);
  protected readonly look = priceLook;
  protected readonly columns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' }, { key: 'itemName', label: 'Article, réception', sub: 'delivery' },
    { key: 'supplierName', label: 'Fournisseur, chantier', sub: 'projectName' }, { key: 'receivedOn', label: 'Reçu le', kind: 'date' },
    { key: 'quantityText', label: 'Reste à facturer', kind: 'num' }, { key: 'knownPrice', label: 'Dernier prix connu', kind: 'money' },
    { key: 'unitPrice', label: 'Prix noté', kind: 'money' }, { key: 'value', label: 'Valeur HT', kind: 'money' },
  ];

  private readonly sites = toSignal(inject(ProjectService).carriers().pipe(catchError(() => of([]))), { initialValue: [] });
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'status', label: 'État', icon: 'pi-tag', kind: 'select', options: (['NO_PRICE', 'PRICED'] as const).map(c => ({ value: c, label: priceLook(c).label })) },
    { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: this.sites().map(p => ({ value: p.id, label: p.name })) },
    ...(this.seesParties ? [{ key: 'supplierId', label: 'Fournisseur', icon: 'pi-user', kind: 'select' as const,
      options: this.parties.parties().filter(p => p.type !== 'OTHER').map(p => ({ value: p.id, label: p.name })) }] : []),
  ]);

  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly status = computed(() => this.query().f['status']?.[0] ?? null);
  protected readonly page = signal<ToPricePage | null>(null);
  protected readonly rows = computed(() => (this.page()?.items ?? []).map(l => ({ ...l, quantityText: `${qtyText(l.quantity)} ${l.uom}` }) as Record<string, unknown>));
  protected readonly counts = computed(() => ({ status: { NO_PRICE: this.page()?.noPrice ?? 0, PRICED: this.page()?.priced ?? 0 } }));
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  private readonly panel = viewChild.required(PricePanelComponent);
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

  /** A number is also a filter; a second click takes it away. */
  protected only(status: PriceState): void {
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

  protected open(row: Record<string, unknown>): void { this.panel().show(row as unknown as ToPriceLine); }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `a-valoriser-${new Date().toISOString().slice(0, 10)}.xlsx`);
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
