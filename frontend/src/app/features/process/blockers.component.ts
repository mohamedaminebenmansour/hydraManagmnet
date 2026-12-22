import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { BlockerPage, BlockersService } from '@app/core/services/blockers.service';
import { ProjectService } from '@app/core/services/project.service';
import { FilterBarComponent } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { PageComponent } from '@app/shared/ui/page.component';
import { BLOCKER_FILTER_KEYS, blockerFilters, blockerLook, days, saveBlockers } from './blockers-words';

/**
 * T60 (D196, docs/modules/process/qui-bloque.md) « Qui bloque quoi »: one line per person who must act, the longest wait first,
 * and first of all what nobody can do. A click opens the items of this person. For the gérant only.
 */
@Component({
  selector: 'app-blockers',
  imports: [FilterBarComponent, GridComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Qui bloque quoi" [sub]="sub()">
      <div class="list">
        <hydra-filter-bar listKey="blockers" [query]="query()" [filters]="filters()" [total]="page()?.total ?? 0"
                          searchPlaceholder="Personne, document ou chantier…" [exporting]="exporting()"
                          (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [totals]="{ amount: page()?.amount ?? null }" [total]="page()?.total ?? 0" [page]="query().page" [size]="query().size"
                    [loading]="loading()" [error]="error()" [statusVisual]="look" [filtered]="filtered()"
                    [emptyText]="filtered() ? 'Rien n\\'attend avec ces filtres.' : 'Rien n\\'attend. Tout le monde est à jour.'"
                    (clearFilters)="go(cleared(query()))" (rowClick)="open($event)" (pageChange)="go({ ...query(), page: $event })"
                    (retry)="load(query())" />
      </div>
    </hydra-page>
  `,
  styles: `.list { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }`,
})
export class BlockersComponent {
  private readonly api = inject(BlockersService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly look = blockerLook;
  protected readonly cleared = cleared;
  protected readonly columns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' },
    { key: 'name', label: 'Qui', sub: 'note' },
    { key: 'count', label: 'En attente', kind: 'num' },
    { key: 'late', label: 'En retard', kind: 'num' },
    { key: 'since', label: 'Le plus ancien', kind: 'mono' },
    { key: 'amount', label: 'Argent concerné (TND)', kind: 'money' },
  ];
  private readonly projects = signal<{ value: string; label: string }[]>([]);
  protected readonly filters = computed(() => blockerFilters(this.projects()));

  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly page = signal<BlockerPage | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly rows = computed(() => (this.page()?.items ?? []).map(g => ({
    ...g, state: g.kind === 'NOBODY' ? 'NOBODY' : g.late > 0 ? 'LATE' : 'WAIT', since: days(g.oldest),
  }) as Record<string, unknown>));
  protected readonly sub = computed(() => {
    const p = this.page();
    if (!p || !p.waiting) return 'Ce qui attend, chez qui, et depuis quand.';
    const n = (count: number, one: string, many: string) => `${count} ${count > 1 ? many : one}`;
    return [n(p.waiting, 'élément en attente', 'éléments en attente'), n(p.late, 'en retard', 'en retard'),
      ...(p.nobody ? [`${p.nobody} que personne ne peut traiter`] : [])].join(' · ');
  });

  private pending: Subscription | null = null;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.query.set(fromParams(p, BLOCKER_FILTER_KEYS));
      this.load(this.query());
    });
    inject(ProjectService).carriers().pipe(takeUntilDestroyed()).subscribe({
      next: list => this.projects.set(list.map(p => ({ value: p.id, label: p.name }))),
      error: () => this.projects.set([]),
    });
  }

  protected go(q: ListQuery): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) });
  }

  protected load(q: ListQuery): void {
    this.pending?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.pending = this.api.people(toApiParams(q)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: () => { this.page.set(null); this.error.set(true); this.loading.set(false); },
    });
  }

  /** The filters stay, so the number of the line is the number of rows of the next page. */
  protected open(row: Record<string, unknown>): void {
    void this.router.navigate(['/qui-bloque', row['key']], { queryParams: toParams({ ...this.query(), page: 0 }) });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => { saveBlockers(blob); this.exporting.set(false); },
      error: () => {
        this.exporting.set(false);
        this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' });
      },
    });
  }
}
