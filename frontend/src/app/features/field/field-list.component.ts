import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ProjectService } from '@app/core/services/project.service';
import { SiteEntryService } from '@app/core/services/site-entry.service';
import { localDay } from '@app/core/models/payable.model';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { ENTRY_KINDS, PAPERS, STATUS_FILTER, EntryKind, SiteEntry, entryLook, kindOf, resultOf, stateOf, warningLabel } from '@app/core/models/site-entry.model';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent, moneyCell } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams, isFiltered, cleared, outsideParams } from '@app/shared/list/list-query';
import { FieldEntryDialogComponent } from './field-entry-dialog.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';

/** V1.8 (D148) — the inbox of what happens on site. Filters in the URL, total of the filtered rows, Excel export. */
@Component({
    selector: 'app-field-list',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [PageComponent, ButtonComponent, FilterBarComponent, GridComponent, FieldEntryDialogComponent],
    template: `
    <hydra-page class="field" [title]="onlyPapers ? 'Mes papiers' : 'Saisies de terrain'" [sub]="sub">
        <ng-container ngProjectAs="[action]">
          <hydra-button [label]="onlyPapers ? 'Déposer un papier' : 'Nouvelle saisie'" icon="add" kind="main" (press)="startWith.set(null); adding.set(true)" />
        </ng-container>
      <hydra-filter-bar listKey="field-entries" [query]="query()" [filters]="filters()" [total]="total()" [defaultViews]="views"
                        searchPlaceholder="Tiers, n° ou note…" [exporting]="exporting()"
                        (queryChange)="go($event)" (exportClick)="exportExcel()" />
      @if (!onlyPapers) { <p class="sum">Lignes filtrées : <strong>{{ pending() }}</strong> à vérifier · bons de caisse <strong>{{ money(amount()) }}</strong></p> }
      <hydra-grid [filtered]="filtered()" [outside]="outside()" (clearFilters)="go(clearedQuery())" [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size" [loading]="loading()"
                  [error]="error()" [statusVisual]="look" emptyText="Aucune saisie pour ces filtres."
                  (rowClick)="open($event)" (pageChange)="toPage($event)" (retry)="load(query())" />
      <app-field-entry-dialog [(visible)]="adding" [startWith]="startWith()" [projectId]="query().f['projectId']?.[0] ?? null" (saved)="created($event.entry.id)" />
    </hydra-page>
  `,
    styles: [`
    .field { display: flex; flex-direction: column; gap: var(--hy-3); }
    header { display: flex; justify-content: space-between; align-items: flex-start; gap: var(--hy-3); flex-wrap: wrap; }
    .sum { margin: 0; color: var(--hy-ink-2); }
  `]
})
export class FieldListComponent {
  private entries = inject(SiteEntryService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private msgs = inject(MessageService);
  private destroyRef = inject(DestroyRef);

  readonly look = entryLook;
  readonly money = moneyCell;
  /** T148: who hands in papers and nothing else. */
  readonly onlyPapers = !inject(AuthService).can(PERM.FIELD_CREATE);
  readonly sub = this.onlyPapers ? 'Les papiers que vous avez envoyés, et ce qu\'ils sont devenus.'
    : 'Livraisons, travaux, dépenses et papiers du chantier. Rien n\'est compté avant la vérification du bureau.';
  readonly views: ListView[] = [{ name: 'À vérifier', params: { status: 'PENDING' } }, { name: 'Papiers à classer', params: { status: 'PENDING', kind: 'PAPER' } }, { name: 'Refusées', params: { status: 'REFUSED' } }];
  readonly columns: GridColumn[] = [
    { key: 'capturedAt', label: 'Date', kind: 'date' },
    { key: 'status', label: 'État', kind: 'status' },
    { key: 'kindLabel', label: 'Type' },
    { key: 'projectName', label: 'Chantier' },
    { key: 'what', label: 'Détail' },
    { key: 'from', label: 'Envoyé par' },
    { key: 'amount', label: 'Montant', kind: 'money' },
    { key: 'signals', label: 'À regarder' },
  ];

  private projectOptions = signal<{ value: string; label: string }[]>([]);
  filters = computed<FilterDef[]>(() => [
    { key: 'status', label: 'État', icon: 'pi-check-square', kind: 'select', options: STATUS_FILTER },
    { key: 'projectId', label: 'Chantier', icon: 'pi-briefcase', kind: 'select', options: this.projectOptions() },
    { key: 'kind', label: 'Type', icon: 'pi-tag', kind: 'select', options: ENTRY_KINDS },
    { key: 'source', label: 'Source', icon: 'pi-mobile', kind: 'select',
      options: [{ value: 'mine', label: 'Mes saisies' }, { value: 'web', label: 'Importée par le bureau' }, { value: 'mobile', label: 'Téléphone' }] },
  ]);

  query = signal<ListQuery>(emptyQuery());

  protected readonly filtered = computed(() => isFiltered(this.query()));

  protected readonly clearedQuery = () => cleared(this.query());
  rows = signal<Record<string, unknown>[]>([]);
  total = signal(0);
  outside = signal<number | null>(null);
  pending = signal(0);
  amount = signal(0);
  loading = signal(true);
  error = signal(false);
  exporting = signal(false);
  adding = signal(false);
  startWith = signal<EntryKind | null>(null);
  private request: Subscription | null = null;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.query.set(fromParams(p, ['status', 'projectId', 'kind', 'source']));
      this.load(this.query());
      const wanted = ENTRY_KINDS.find(k => k.value === p.get('nouveau'));
      if (wanted) { // the form opens at once; a reload of the list does not open it again
        this.startWith.set(wanted.value);
        this.adding.set(true);
        void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(this.query()), replaceUrl: true });
      }
    });
    inject(ProjectService).carriers().pipe(takeUntilDestroyed()).subscribe({
      next: list => this.projectOptions.set(list.filter(p => p.kind !== 'SIEGE').map(p => ({ value: p.id, label: p.name }))),
      error: () => this.projectOptions.set([]),
    });
  }

  go(q: ListQuery): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) });
  }

  toPage(page: number): void {
    this.go({ ...this.query(), page });
  }

  load(q: ListQuery): void {
    this.request?.unsubscribe();
    this.outside.set(null);
    this.loading.set(true);
    this.error.set(false);
    this.request = this.entries.list(toApiParams(q)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: page => {
        this.rows.set(page.items.map(e => ({
          ...e, status: stateOf(e), kindLabel: e.paperKind ? PAPERS[e.paperKind] + ' (papier)' : kindOf(e.kind).label, from: e.reportedBy ?? e.authorName, signals: e.warnings.map(warningLabel).join(' · ') || '—',
          what: resultOf(e)?.label ?? ([e.refuseReason ? `Refusée : ${e.refuseReason}` : null, e.paperRef, e.partyName, e.quantity ? `${e.quantity.toLocaleString('fr-FR')} ${e.uom ?? ''}`.trim() : null, e.note]
            .filter(Boolean).join(' · ') || 'Photo seule'),
        })));
        this.total.set(page.total);
        this.pending.set(page.pending);
        this.amount.set(page.totalAmount);
        this.loading.set(false);
        const all = outsideParams(q, page.total);
        if (all) this.request = this.entries.list(all).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: r => this.outside.set(r.total), error: () => this.outside.set(null) });
      },
      error: () => {
        this.rows.set([]);
        this.total.set(0);
        this.pending.set(0);
        this.amount.set(0);
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  open(row: Record<string, unknown>): void {
    void this.router.navigate(['/terrain', (row as unknown as SiteEntry).id]);
  }

  created(id: string): void {
    void this.router.navigate(['/terrain', id]);
  }

  exportExcel(): void {
    this.exporting.set(true);
    this.entries.export(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `saisies-terrain-${localDay(new Date())}.xlsx`);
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
