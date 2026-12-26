import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { CostService } from '@app/core/services/cost.service';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ProjectService } from '@app/core/services/project.service';
import { localDay } from '@app/core/models/payable.model';
import {
  COST_KINDS, COST_NATURES, COST_PLACES, CostKeyState, CostPart, costDocLink, costStateLook, natureLabel, placeLabel,
} from '@app/core/models/cost.model';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent, moneyCell } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams } from '@app/shared/list/list-query';
import { CostKeyDialogComponent } from './cost-key-dialog.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { ButtonComponent } from '@app/shared/ui/button.component';

/**
 * V1.7 (D147) — the expenses behind « Coûts par lot ». A click on a line opens « Imputer » (or the document itself for a
 * person who only reads). Filters in the URL, totals of the filtered rows, Excel export.
 */
@Component({
    selector: 'app-cost-parts',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [ButtonComponent, PageComponent, FilterBarComponent, GridComponent, CostKeyDialogComponent],
    template: `
    <hydra-page class="parts" [title]="'Dépenses' + (query().f['lot']?.[0] ? ' — ' + query().f['lot'][0] : '')" [sub]="canAssign ? 'Cliquez sur une ligne pour choisir son lot et sa nature.' : 'Cliquez sur une ligne pour ouvrir le document.'">
        <ng-container ngProjectAs="[action]">
          <hydra-button label="Coûts par lot" icon="back" kind="quiet" link="/couts" [params]="{ projectId: query().f['projectId']?.[0] ?? null }" />
        </ng-container>
      <hydra-filter-bar listKey="cost-parts" [query]="query()" [filters]="filters()" [total]="total()" [defaultViews]="views"
                        searchPlaceholder="N°, tiers ou article…" [exporting]="exporting()"
                        (queryChange)="go($event)" (exportClick)="exportExcel()" />
      <p class="sum">Lignes filtrées : engagé <strong>{{ money(sums().committed) }}</strong> · réalisé <strong>{{ money(sums().cost) }}</strong>
        · payé <strong>{{ money(sums().paid) }}</strong></p>
      <hydra-grid [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size" [loading]="loading()"
                  [error]="error()" [statusVisual]="look" emptyText="Aucune dépense pour ces filtres."
                  (rowClick)="open($event)" (pageChange)="toPage($event)" (retry)="load(query())" />
      <app-cost-key-dialog [state]="key()" [(visible)]="keyVisible" (saved)="load(query())" />
    </hydra-page>
  `,
    styles: [`
    .parts { display: flex; flex-direction: column; gap: var(--hy-3); }
    header a { color: var(--hy-ink-2); text-decoration: none; font-weight: 600; font-size: var(--hy-text); }
    .sum { margin: 0; color: var(--hy-ink-2); }
  `]
})
export class CostPartsComponent {
  private costs = inject(CostService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private msgs = inject(MessageService);
  private destroyRef = inject(DestroyRef);

  readonly canAssign = inject(AuthService).can(PERM.COST_ASSIGN);
  readonly look = costStateLook;
  readonly money = moneyCell;
  readonly views: ListView[] = [{ name: 'À imputer', params: { place: 'TODO' } }];
  readonly columns: GridColumn[] = [
    { key: 'date', label: 'Date', kind: 'date' },
    { key: 'state', label: 'État', kind: 'status' },
    { key: 'kindLabel', label: 'Document' },
    { key: 'reference', label: 'N°', kind: 'mono' },
    { key: 'partyName', label: 'Tiers' },
    { key: 'where', label: 'Lot et article' },
    { key: 'natureLabel', label: 'Nature' },
    { key: 'committed', label: 'Engagé', kind: 'money' },
    { key: 'cost', label: 'Réalisé', kind: 'money' },
    { key: 'paid', label: 'Payé', kind: 'money' },
  ];

  private projectOptions = signal<{ value: string; label: string }[]>([]);
  filters = computed<FilterDef[]>(() => {
    const lot = this.query().f['lot']?.[0];
    return [
      { key: 'projectId', label: 'Chantier', icon: 'pi-briefcase', kind: 'select', options: this.projectOptions() },
      { key: 'place', label: 'Imputation', icon: 'pi-sitemap', kind: 'select', options: COST_PLACES },
      { key: 'nature', label: 'Nature', icon: 'pi-tag', kind: 'select', options: COST_NATURES },
      { key: 'kind', label: 'Document', icon: 'pi-file', kind: 'select', options: COST_KINDS },
      ...(lot ? [{ key: 'lot', label: 'Lot', icon: 'pi-list', kind: 'select' as const, options: [{ value: lot, label: lot }] }] : []),
    ];
  });

  query = signal<ListQuery>(emptyQuery());
  rows = signal<Record<string, unknown>[]>([]);
  total = signal(0);
  sums = signal({ committed: 0, cost: 0, paid: 0 });
  loading = signal(true);
  error = signal(false);
  exporting = signal(false);
  key = signal<CostKeyState | null>(null);
  keyVisible = signal(false);
  private pending: Subscription | null = null;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const q = fromParams(p, ['projectId', 'place', 'nature', 'kind']);
      const lot = p.get('lot');                       // a lot title may contain a comma
      this.query.set(lot ? { ...q, f: { ...q.f, lot: [lot] } } : q);
      this.load(this.query());
    });
    inject(ProjectService).carriers().pipe(takeUntilDestroyed()).subscribe({
      next: list => this.projectOptions.set(list.map(p => ({ value: p.id, label: p.name }))),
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
    this.pending?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.pending = this.costs.parts(toApiParams(q)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: page => {
        this.rows.set(page.items.map(r => ({
          ...r, state: r.place === 'TODO' ? 'TODO' : 'OK', kindLabel: COST_KINDS.find(k => k.value === r.kind)?.label,
          where: r.place === 'TODO' ? '—' : placeLabel(r.place, r.lot) + (r.article ? ` · ${r.article}` : '')
            + (r.percent < 100 ? ` (${r.percent.toLocaleString('fr-FR', { maximumFractionDigits: 2 })} %)` : ''),
          natureLabel: natureLabel(r.nature),
        })));
        this.total.set(page.total);
        this.sums.set({ committed: page.totalCommitted, cost: page.totalCost, paid: page.totalPaid });
        this.loading.set(false);
      },
      error: () => {
        this.rows.set([]);
        this.total.set(0);
        this.sums.set({ committed: 0, cost: 0, paid: 0 });
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  open(row: Record<string, unknown>): void {
    const r = row as unknown as CostPart;
    if (!this.canAssign || r.kind === 'SUBCONTRACT') {      // its lot is the article chosen on the line of the contract
      void this.router.navigateByUrl(costDocLink(r.kind, r.id));
      return;
    }
    this.costs.key(r.kind, r.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: s => { this.key.set(s); this.keyVisible.set(true); },
      error: () => this.msgs.add({ severity: 'error', summary: 'Dépense non accessible',
        detail: 'Elle appartient à un chantier que vous ne suivez pas.' }),
    });
  }

  exportExcel(): void {
    this.exporting.set(true);
    this.costs.exportParts(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `depenses-${localDay(new Date())}.xlsx`);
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
