import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, convertToParamMap } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subject, catchError, of, switchMap, tap } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { Project } from '@app/core/models/project.model';
import { Ticket, TicketCatalogType, TicketSummary } from '@app/core/models/ticket.model';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ProjectService } from '@app/core/services/project.service';
import { TicketService } from '@app/core/services/ticket.service';
import { FilterBarComponent } from '@app/shared/list/filter-bar.component';
import { GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { COLUMNS, KEYS, countsOf, filtersOf, look, readTab, rowOf, searchOf } from './ticket-list';

/** T203 « Signalements » on the shared list: late first, finished last. « Nouveau signalement » is at the top on every screen: fixed at the bottom of a phone, the bar of the menu hid it. */
@Component({
  selector: 'app-tickets',
  imports: [ButtonComponent, FilterBarComponent, GridComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Signalements" sub="Problèmes, réserves et demandes du chantier. Les retards d'abord.">
      @if (canWrite) { <hydra-button action kind="main" icon="add" label="Nouveau signalement" (press)="create()" /> }
      <section class="stack">
        <hydra-filter-bar listKey="tickets" [query]="query()" [filters]="filters()" [counts]="counts()" [total]="total()" searchPlaceholder="Titre ou lieu…"
                          [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="failed()" (retry)="read()"
                    [filtered]="filtered()" (clearFilters)="go(clear())" [statusVisual]="look" [emptyText]="filtered() ? 'Aucun signalement pour ces filtres.' : 'Aucun signalement. Tout est en ordre.'"
                    (rowClick)="open($event)" (pageChange)="go({ ...query(), page: $event })" />
      </section>
    </hydra-page>
  `,
  styles: `.stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }`,
})
export class TicketsComponent {
  private readonly api = inject(TicketService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);

  protected readonly columns = COLUMNS;
  protected readonly look = look;
  protected readonly canWrite = inject(AuthService).can(PERM.TICKET_WRITE);
  private readonly catalog = signal<TicketCatalogType[]>([]);
  private readonly projects = signal<Project[]>([]);
  private readonly summary = signal<TicketSummary | null>(null);
  private readonly tickets = signal<Ticket[]>([]);
  protected readonly total = signal(0);
  protected readonly loading = signal(true);
  protected readonly failed = signal(false);
  protected readonly exporting = signal(false);
  protected readonly query = signal<ListQuery>({ ...emptyQuery(), size: 50 });

  protected readonly filters = computed(() => filtersOf(this.catalog(), this.projects()));
  protected readonly counts = computed(() => countsOf(this.summary()));
  protected readonly rows = computed(() => this.tickets().map(rowOf));
  protected readonly filtered = computed(() => isFiltered(this.query()));
  private readonly ask = new Subject<void>();
  private countedFor: string | null = null;

  constructor() {
    this.ask.pipe(
      tap(() => { this.loading.set(true); this.failed.set(false); }),
      switchMap(() => this.api.search(searchOf(this.query())).pipe(catchError(() => of(null)))),
      takeUntilDestroyed(),
    ).subscribe(r => {
      this.loading.set(false);
      this.failed.set(!r);
      this.tickets.set(r?.items.map(i => i.ticket) ?? []);
      this.total.set(r?.total ?? 0);
    });
    this.api.catalog().pipe(takeUntilDestroyed()).subscribe({ next: c => this.catalog.set(c ?? []), error: () => this.catalog.set([]) });
    inject(ProjectService).list().pipe(takeUntilDestroyed()).subscribe({ next: l => this.projects.set(l ?? []), error: () => this.projects.set([]) });
    this.route.queryParams.pipe(takeUntilDestroyed()).subscribe(p => {
      const q = fromParams(convertToParamMap(readTab(p)), KEYS);
      this.query.set(q);
      this.count(q.f['projectId']?.[0] ?? '');
      this.read();
    });
  }

  protected read(): void { this.ask.next(); }

  /** The numbers of the buttons follow the chantier, and nothing else. */
  private count(project: string): void {
    if (this.countedFor === project) return;
    this.countedFor = project;
    this.api.summary(project || undefined).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: s => this.summary.set(s), error: () => this.summary.set(null) });
  }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) }); }
  protected clear(): ListQuery { return cleared(this.query()); }
  protected open(r: Record<string, unknown>): void { void this.router.navigate(['/tickets', r['id']]); }

  protected create(): void {
    const projectId = this.query().f['projectId']?.[0];
    void this.router.navigate(['/tickets/new'], { queryParams: projectId ? { projectId } : {} });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(searchOf(this.query())).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'signalements.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
