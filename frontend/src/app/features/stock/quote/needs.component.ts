import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription, catchError, of } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { ProjectService } from '@app/core/services/project.service';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { NeedPage, QuoteApi, quoteLook } from './quote.api';
import { saveSheet } from './quotes.component';

/** « À comparer » (T135): what has to be bought, with its quotes. */
@Component({
  selector: 'app-needs',
  imports: [ButtonComponent, FilterBarComponent, GridComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="À comparer" sub="Un besoin, ses quantités, et les devis reçus côte à côte.">
      @if (writes) { <hydra-button action kind="main" icon="add" label="Nouveau besoin" link="/stock/a-comparer/new" /> }
      <div class="stack">
        <hydra-filter-bar listKey="needs" [query]="query()" [filters]="filters()" [total]="page()?.total ?? 0" searchPlaceholder="Besoin, chantier ou article…" [exporting]="exporting()"
                          (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="page()?.total ?? 0" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()" [statusVisual]="look"
                    emptyText="Aucun besoin ici." (rowClick)="open($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load(query())" />
      </div>
    </hydra-page>
  `,
  styles: `.stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); }`,
})
export class NeedsComponent {
  private readonly api = inject(QuoteApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly writes = inject(AuthService).can(PERM.PURCHASE_WRITE);
  protected readonly look = quoteLook;
  protected readonly columns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' }, { key: 'object', label: 'Besoin' }, { key: 'projectName', label: 'Chantier' }, { key: 'neededOn', label: 'Pour le', kind: 'date' },
    { key: 'items', label: 'Articles', kind: 'num' }, { key: 'received', label: 'Devis' },
  ];
  private readonly sites = toSignal(inject(ProjectService).carriers().pipe(catchError(() => of([]))), { initialValue: [] });
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'status', label: 'État', icon: 'pi-tag', kind: 'select', options: ['OPEN', 'CANCELLED'].map(c => ({ value: c, label: quoteLook(c).label })) },
    { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: this.sites().map(p => ({ value: p.id, label: p.name })) },
  ]);
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly page = signal<NeedPage | null>(null);
  protected readonly rows = computed(() => (this.page()?.items ?? []).map(r => ({ ...r,
    received: [`${r.quotes} vérifié${r.quotes > 1 ? 's' : ''}`, r.drafts ? `${r.drafts} en brouillon` : ''].filter(Boolean).join(', ') }) as Record<string, unknown>));
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  private pending: Subscription | null = null;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => { const q = fromParams(p, ['status', 'projectId']); this.query.set(q); this.load(q); });
  }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) }); }
  protected open(row: Record<string, unknown>): void { void this.router.navigate(['/stock/a-comparer', row['id']]); }

  protected load(q: ListQuery): void {
    this.pending?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.pending = this.api.needs(toApiParams(q)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: () => { this.page.set(null); this.error.set(true); this.loading.set(false); },
    });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.exportNeeds(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => { saveSheet(blob, 'besoins'); this.exporting.set(false); },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
