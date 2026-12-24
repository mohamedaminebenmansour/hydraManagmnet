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
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { QuoteApi, QuotePage, quoteLook } from './quote.api';

const KEYS = ['status', 'projectId', 'supplierId'];

/** « Devis » (T135): every quote received, kept for good. */
@Component({
  selector: 'app-quotes',
  imports: [ButtonComponent, FilterBarComponent, GridComponent, MoneyComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Devis" sub="Chaque prix proposé par un fournisseur est gardé, même refusé.">
      @if (writes) { <hydra-button action kind="main" icon="add" label="Ajouter un devis" link="/stock/devis/new" /> }
      <div class="stack">
        <hydra-filter-bar listKey="quotes" [query]="query()" [filters]="filters()" [total]="page()?.total ?? 0" searchPlaceholder="Numéro, fournisseur, article, référence…" [exporting]="exporting()"
                          (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <p class="sum">Total HT des brouillons et des devis vérifiés : <strong><hydra-money [value]="page()?.totalHt" [unit]="true" /></strong></p>
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="page()?.total ?? 0" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()" [statusVisual]="look"
                    emptyText="Aucun devis ici." (rowClick)="open($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load(query())" />
      </div>
    </hydra-page>
  `,
  styles: `.stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); } .sum { margin: 0; color: var(--hy-ink-2); } .sum strong { color: var(--hy-ink); }`,
})
export class QuotesComponent {
  private readonly api = inject(QuoteApi);
  private readonly parties = inject(PartyService);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly writes = this.auth.can(PERM.PURCHASE_WRITE);
  protected readonly look = quoteLook;
  protected readonly columns: GridColumn[] = [
    { key: 'shown', label: 'État', kind: 'status' }, { key: 'supplierName', label: 'Fournisseur, numéro', sub: 'number' }, { key: 'projectName', label: 'Chantier, besoin', sub: 'requestObject' },
    { key: 'quotedOn', label: 'Date', kind: 'date' }, { key: 'validUntil', label: 'Valable jusqu\'au', kind: 'date' }, { key: 'linked', label: 'Lignes' }, { key: 'totalHt', label: 'Total HT', kind: 'money' },
  ];
  private readonly sites = toSignal(inject(ProjectService).carriers().pipe(catchError(() => of([]))), { initialValue: [] });
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'status', label: 'État', icon: 'pi-tag', kind: 'select', options: ['DRAFT', 'CHECKED', 'EXPIRED', 'REPLACED', 'CANCELLED'].map(c => ({ value: c, label: quoteLook(c).label })) },
    { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: this.sites().map(p => ({ value: p.id, label: p.name })) },
    { key: 'supplierId', label: 'Fournisseur', icon: 'pi-user', kind: 'select', options: this.parties.parties().filter(p => p.type !== 'OTHER').map(p => ({ value: p.id, label: p.name })) },
  ]);
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly page = signal<QuotePage | null>(null);
  protected readonly rows = computed(() => (this.page()?.items ?? []).map(r => ({ ...r, shown: r.expired && r.state === 'CHECKED' ? 'EXPIRED' : r.state,
    linked: r.toLink ? `${r.lines}, dont ${r.toLink} à relier` : `${r.lines}` }) as Record<string, unknown>));
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  private pending: Subscription | null = null;

  constructor() {
    this.parties.loadParties().pipe(takeUntilDestroyed(), catchError(() => of([]))).subscribe();
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => { const q = fromParams(p, KEYS); this.query.set(q); this.load(q); });
  }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) }); }
  protected open(row: Record<string, unknown>): void { void this.router.navigate(['/stock/devis', row['id']]); }

  protected load(q: ListQuery): void {
    this.pending?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.pending = this.api.list(toApiParams(q)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: () => { this.page.set(null); this.error.set(true); this.loading.set(false); },
    });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => { saveSheet(blob, 'devis'); this.exporting.set(false); },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}

/** The Excel file of a list of this folder. */
export function saveSheet(blob: Blob, name: string): void {
  const url = URL.createObjectURL(blob);
  triggerBrowserDownload(url, `${name}-${new Date().toISOString().slice(0, 10)}.xlsx`);
  setTimeout(() => URL.revokeObjectURL(url), 10_000);
}
