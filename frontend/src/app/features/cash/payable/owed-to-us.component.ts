import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { OWED_KINDS, localDay, owedLook } from '@app/core/models/payable.model';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { PayableService } from '@app/core/services/payable.service';
import { ProjectService } from '@app/core/services/project.service';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { PageComponent } from '@app/shared/ui/page.component';
import { PayableTabsComponent } from './payable-tabs.component';

/**
 * T149 (D275) — « À payer », side « On nous doit »: the client money still to come of every market this person sees, what is late first. The same lines
 * as « À recevoir » of a market; a click opens it, where the date and its reason can be changed and a letter written.
 */
@Component({
  selector: 'app-owed-to-us',
  imports: [FilterBarComponent, GridComponent, PageComponent, PayableTabsComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="On nous doit" sub="Décomptes, avances, retenues et cautions que les clients n'ont pas encore payés ou rendus. Touchez une ligne pour ouvrir le marché.">
      <section class="stack">
        <app-payable-tabs current="/tresorerie/a-payer/on-nous-doit" />
        <hydra-filter-bar listKey="owed-to-us" [query]="query()" [filters]="filters()" [total]="total()" [defaultViews]="views" searchPlaceholder="Décompte, client ou chantier…"
                          [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="total()" [totals]="{ amount: totalAmount() }" [page]="query().page" [size]="query().size"
                    [filtered]="filtered()" (clearFilters)="go(clear())" [loading]="loading()" [error]="error()" [statusVisual]="look"
                    emptyText="Aucun argent attendu." (rowClick)="open($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load(query())" />
      </section>
    </hydra-page>
  `,
  styles: `.stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }`,
})
export class OwedToUsComponent {
  private readonly api = inject(PayableService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly look = owedLook;
  protected readonly views: ListView[] = [{ name: 'Date passée', params: { state: 'LATE' } }, { name: 'Sans date', params: { state: 'UNDATED' } }];
  protected readonly columns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' }, { key: 'date', label: 'Date', kind: 'date' }, { key: 'label', label: 'Argent attendu', sub: 'who' },
    { key: 'why', label: 'Pourquoi cette date' }, { key: 'amount', label: 'Montant', kind: 'money' },
  ];
  private readonly projects = signal<{ value: string; label: string }[]>([]);
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'state', label: 'État', icon: 'pi-clock', kind: 'select', options: ['LATE', 'DATED', 'UNDATED'].map(value => ({ value, label: owedLook(value).label })) },
    { key: 'kind', label: 'Nature', icon: 'pi-file', kind: 'select', options: Object.entries(OWED_KINDS).map(([value, label]) => ({ value, label })) },
    { key: 'projectId', label: 'Chantier', icon: 'pi-briefcase', kind: 'select', options: this.projects() },
  ]);

  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly rows = signal<Record<string, unknown>[]>([]);
  protected readonly total = signal(0);
  protected readonly totalAmount = signal(0);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  private pending: Subscription | null = null;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.query.set(fromParams(p, ['state', 'kind', 'projectId']));
      this.load(this.query());
    });
    inject(ProjectService).moneyCarriers().pipe(takeUntilDestroyed()).subscribe({
      next: list => this.projects.set(list.filter(p => p.kind !== 'SIEGE').map(p => ({ value: p.id, label: p.name }))),
      error: () => this.projects.set([]),
    });
  }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) }); }
  protected clear(): ListQuery { return cleared(this.query()); }
  /** T191: a late décompte opens where « Relancer » is; the rest where its date is changed. The last part of the row's id is the décompte. */
  protected open(r: Record<string, unknown>): void {
    const remind = r['kind'] === 'BILL' && r['state'] === 'LATE';
    void this.router.navigate(['/marches', r['marketId']], { queryParams: remind ? { onglet: 'decomptes', voir: String(r['id']).split(':').at(-1) } : { onglet: 'attendu' } });
  }

  protected load(q: ListQuery): void {
    this.pending?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.pending = this.api.owed(toApiParams(q)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: p => { this.rows.set(p.items as unknown as Record<string, unknown>[]); this.total.set(p.total); this.totalAmount.set(p.totalAmount); this.loading.set(false); },
      error: () => { this.rows.set([]); this.total.set(0); this.totalAmount.set(0); this.error.set(true); this.loading.set(false); },
    });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.exportOwed(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `on-nous-doit-${localDay(new Date())}.xlsx`);
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
