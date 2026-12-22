import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription, combineLatest } from 'rxjs';
import { BlockedItem, BlockedItemPage, BlockersService } from '@app/core/services/blockers.service';
import { ProjectService } from '@app/core/services/project.service';
import { FilterBarComponent } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { BLOCKER_FILTER_KEYS, BLOCKER_TYPES, blockedLink, blockerFilters, blockerLook, days, reminder, saveBlockers } from './blockers-words';

/** T60 (D196): what waits for one person. A click opens the page that already exists for the item. */
@Component({
  selector: 'app-blocked-items',
  imports: [ButtonComponent, FilterBarComponent, GridComponent, PageComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a class="back" routerLink="/qui-bloque" [queryParams]="backParams()"><i class="pi pi-arrow-left" aria-hidden="true"></i> Qui bloque quoi</a>
    <hydra-page [title]="title()" [sub]="sub()">
      @if (canRemind()) { <hydra-button action kind="main" icon="document" label="Copier le message" (press)="copy()" /> }
      <div class="list">
        <hydra-filter-bar listKey="blocked-items" [query]="query()" [filters]="filters()" [total]="page()?.total ?? 0"
                          searchPlaceholder="Document ou chantier…" [exporting]="exporting()"
                          (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [totals]="{ amount: page()?.group?.amount ?? null }" [total]="page()?.total ?? 0" [page]="query().page" [size]="query().size"
                    [loading]="loading()" [error]="error()" [statusVisual]="look" [filtered]="filtered()" emptyText="Plus rien n'attend ici."
                    (clearFilters)="go(cleared(query()))" (rowClick)="open($event)" (pageChange)="go({ ...query(), page: $event })"
                    (retry)="load(who(), query())" />
      </div>
    </hydra-page>
  `,
  styles: `
    .back { display: inline-flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); color: var(--hy-ink-2); font-weight: 600; text-decoration: none; }
    .list { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
  `,
})
export class BlockedItemsComponent {
  private readonly api = inject(BlockersService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly look = blockerLook;
  protected readonly cleared = cleared;
  protected readonly columns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' },
    { key: 'typeLabel', label: 'À faire', sub: 'stepName' },
    { key: 'subjectLabel', label: 'Document', sub: 'why' },
    { key: 'projectName', label: 'Chantier' },
    { key: 'since', label: 'Depuis', kind: 'mono' },
    { key: 'amount', label: 'Montant (TND)', kind: 'money' },
  ];
  private readonly projects = signal<{ value: string; label: string }[]>([]);
  protected readonly filters = computed(() => blockerFilters(this.projects()));

  protected readonly who = signal('');
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly page = signal<BlockedItemPage | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly backParams = computed(() => toParams({ ...this.query(), page: 0 }));
  private readonly nobody = computed(() => this.who() === 'NOBODY');
  protected readonly title = computed(() => this.page()?.group?.name ?? (this.nobody() ? 'Personne ne peut agir' : 'Qui bloque quoi'));
  protected readonly sub = computed(() => {
    const g = this.page()?.group;
    if (!g) return '';
    return [g.note, `${g.count} en attente`, ...(g.late ? [`${g.late} en retard`] : [])].filter(Boolean).join(' · ');
  });
  protected readonly canRemind = computed(() => ['PERSON', 'SHARED'].includes(this.page()?.group?.kind ?? ''));
  protected readonly rows = computed(() => (this.page()?.items ?? []).map(i => ({
    ...i, state: this.nobody() ? 'NOBODY' : i.late ? 'LATE' : 'WAIT', typeLabel: BLOCKER_TYPES[i.subjectType] ?? 'Demande',
    stepName: i.stepName === BLOCKER_TYPES[i.subjectType] ? null : i.stepName,
    since: days(i.startedAt), amount: i.subjectAmount,
  }) as Record<string, unknown>));

  private pending: Subscription | null = null;

  constructor() {
    combineLatest([this.route.paramMap, this.route.queryParamMap]).pipe(takeUntilDestroyed()).subscribe(([p, q]) => {
      this.who.set(p.get('who') ?? '');
      this.query.set(fromParams(q, BLOCKER_FILTER_KEYS));
      this.load(this.who(), this.query());
    });
    inject(ProjectService).carriers().pipe(takeUntilDestroyed()).subscribe({
      next: list => this.projects.set(list.map(p => ({ value: p.id, label: p.name }))),
      error: () => this.projects.set([]),
    });
  }

  protected go(q: ListQuery): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) });
  }

  protected load(who: string, q: ListQuery): void {
    this.pending?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.pending = this.api.items(who, toApiParams(q)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: () => { this.page.set(null); this.error.set(true); this.loading.set(false); },
    });
  }

  protected open(row: Record<string, unknown>): void {
    const to = blockedLink(row as unknown as BlockedItem, this.nobody());
    void this.router.navigate(to.link, { queryParams: to.params });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export({ ...toApiParams(this.query(), false), who: this.who() }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => { saveBlockers(blob); this.exporting.set(false); },
      error: () => {
        this.exporting.set(false);
        this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' });
      },
    });
  }

  /** Nothing leaves HYDRA: the text goes to the clipboard, the gérant pastes it where they want. */
  protected copy(): void {
    const p = this.page();
    if (!p?.group) return;
    navigator.clipboard.writeText(reminder(p.group, p.items)).then(
      () => this.msgs.add({ severity: 'success', summary: 'Message copié', detail: 'Collez-le dans WhatsApp ou dans un e-mail. HYDRA n\'envoie rien.' }),
      () => this.msgs.add({ severity: 'error', summary: 'Copie impossible', detail: 'Le navigateur a refusé. Réessayez.' }));
  }
}
