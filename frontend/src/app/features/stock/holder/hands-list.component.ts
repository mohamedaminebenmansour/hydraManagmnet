import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ProjectService } from '@app/core/services/project.service';
import { qty } from '@app/features/field/site-day-words';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent, StatusLook } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { PageComponent } from '@app/shared/ui/page.component';
import { HANDS_LOOK, HandsApi, HandsPage, HandsState } from './hands.api';

/** T144 « Chez qui ? »: the followed material that each subcontractor has in his name, what to explain first. */
@Component({
  selector: 'app-hands-list',
  imports: [FilterBarComponent, GridComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Matériel chez les sous-traitants" sub="Reçu, moins rendu, moins posé : ce qui reste à expliquer.">
      <section class="stack">
        <hydra-filter-bar listKey="stock-hands" [query]="query()" [filters]="filters()" [total]="page()?.total ?? 0" searchPlaceholder="Sous-traitant, chantier, matériel…" [exporting]="exporting()"
                          (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="page()?.total ?? 0" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()" [filtered]="filtered()"
                    [statusVisual]="look" (clearFilters)="go(clear())" emptyText="Aucun matériel suivi chez un sous-traitant. Un matériel est suivi quand sa famille est « à compter »."
                    (rowClick)="show($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load()" />
      </section>
    </hydra-page>
  `,
  styles: `.stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }`,
})
export class HandsListComponent {
  private readonly api = inject(HandsApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private request: Subscription | null = null;
  protected readonly columns: GridColumn[] = [
    { key: 'party', label: 'Sous-traitant', card: 'title' }, { key: 'left', label: 'À expliquer', kind: 'num', card: 'amount' }, { key: 'item', label: 'Matériel' }, { key: 'state', label: 'État', kind: 'status' },
    { key: 'got', label: 'Reçu', kind: 'num' }, { key: 'back', label: 'Rendu', kind: 'num' }, { key: 'done', label: 'Posé', kind: 'num' }, { key: 'told', label: 'Expliqué', kind: 'num' }, { key: 'project', label: 'Chantier' },
  ];
  protected readonly sites = signal<{ id: string; label: string }[]>([]);
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly page = signal<HandsPage | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  protected readonly look = (s: string): StatusLook => HANDS_LOOK[s as HandsState];
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly rows = computed(() => (this.page()?.items ?? []).map(r => ({
    ...r, left: r.toExplain == null ? '?' : `${qty(r.toExplain)} ${r.unit}`, got: qty(r.received), back: qty(r.returned), done: r.laid == null ? '?' : qty(r.laid), told: qty(r.explained),
  }) as unknown as Record<string, unknown>));
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'status', label: 'État', icon: 'pi-question-circle', kind: 'select', options: Object.entries(HANDS_LOOK).map(([value, l]) => ({ value, label: l.label })) },
    { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: this.sites().map(s => ({ value: s.id, label: s.label })) },
  ]);

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => { this.query.set(fromParams(p, ['status', 'projectId'])); this.load(); });
    inject(ProjectService).options().pipe(takeUntilDestroyed()).subscribe({ next: o => this.sites.set((o ?? []).map(p => ({ id: p.id, label: p.name }))), error: () => this.sites.set([]) });
  }

  protected load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.request = this.api.list(toApiParams(this.query())).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: () => { this.page.set(null); this.loading.set(false); this.error.set(true); },
    });
  }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) }); }
  protected clear(): ListQuery { return cleared(this.query()); }
  protected show(r: Record<string, unknown>): void { void this.router.navigate(['/stock/chez-qui', r['holderId']]); }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'materiel-chez-qui.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
