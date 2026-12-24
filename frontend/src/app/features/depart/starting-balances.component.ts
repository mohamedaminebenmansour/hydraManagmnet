import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent, StatusLook } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { PageComponent } from '@app/shared/ui/page.component';
import { StartCheckPanelComponent } from './start-check-panel.component';
import { StartingBalanceApi, StartingPage } from './starting-balance.api';
import { FACT_KINDS, StartKind } from './starting-balance-words';

const LOOKS: Record<string, StatusLook> = {
  TODO: { label: 'Non vérifié', icon: 'pi-exclamation-triangle', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  DONE: { label: 'Vérifié', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
};

/** T118 « Soldes de départ »: every balance copied from before HYDRA, those nobody verified first. A row opens the amounts and the question « quel papier ? ». */
@Component({
  selector: 'app-starting-balances',
  imports: [FilterBarComponent, GridComponent, PageComponent, StartCheckPanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Soldes de départ" sub="Les montants copiés d'avant HYDRA. Comparez chacun avec son papier.">
      <section class="stack">
        @if (page()?.all; as all) {
          <div class="bar" role="progressbar" [attr.aria-valuenow]="all - page()!.unchecked" aria-valuemin="0" [attr.aria-valuemax]="all" aria-label="Soldes vérifiés"><i [style.width.%]="(all - page()!.unchecked) * 100 / all"></i></div>
          <p><strong>{{ all - page()!.unchecked }} sur {{ all }}</strong> {{ all > 1 ? 'soldes vérifiés' : 'solde vérifié' }}.</p>
        }
        <hydra-filter-bar listKey="starting-balances" [query]="query()" [filters]="filters" [total]="page()?.total ?? 0" searchPlaceholder="Nom, chantier, personne, papier…" [exporting]="exporting()"
                          (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="page()?.total ?? 0" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()" [filtered]="filtered()" [statusVisual]="look"
                    (clearFilters)="go(clear())" emptyText="Aucun solde de départ ici." (rowClick)="show($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load()" />
      </section>
    </hydra-page>
    <app-start-check-panel (changed)="load()" />
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    p { margin: 0; color: var(--hy-ink-2); }
    .bar { height: 8px; border-radius: var(--hy-r-s); background: var(--hy-line); overflow: hidden; }
    .bar i { display: block; height: 100%; background: var(--hy-ok); }
  `,
})
export class StartingBalancesComponent {
  private readonly api = inject(StartingBalanceApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private request: Subscription | null = null;
  protected readonly panel = viewChild.required(StartCheckPanelComponent);

  protected readonly columns: GridColumn[] = [
    { key: 'name', label: 'Solde', sub: 'kindText', card: 'title' }, { key: 'project', label: 'Chantier', card: 'place' }, { key: 'asOf', label: 'Situation au', kind: 'date' },
    { key: 'amount', label: 'Montant TND', kind: 'money', card: 'amount' }, { key: 'factText', label: 'C\'est' }, { key: 'state', label: 'État', kind: 'status' }, { key: 'typedBy', label: 'Saisi par' }, { key: 'checkedBy', label: 'Vérifié par', sub: 'proof' },
  ];
  protected readonly filters: FilterDef[] = [
    { key: 'state', label: 'État', icon: 'pi-tag', kind: 'select', options: [{ value: 'TODO', label: 'Non vérifiés' }, { value: 'DONE', label: 'Vérifiés' }] },
    { key: 'kind', label: 'Type', icon: 'pi-folder', kind: 'select', options: (Object.keys(FACT_KINDS) as StartKind[]).map(k => ({ value: k, label: FACT_KINDS[k].label })) },
  ];
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly page = signal<StartingPage | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  protected readonly look = (s: string): StatusLook => LOOKS[s];
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly rows = computed(() => (this.page()?.items ?? []).map(b => ({ ...b, kindText: FACT_KINDS[b.kind].label, amount: b.facts[0].amount, factText: b.facts[0].label, state: b.checked ? 'DONE' : 'TODO' }) as unknown as Record<string, unknown>));

  constructor() { this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => { this.query.set(fromParams(p, ['state', 'kind'])); this.load(); }); }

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
  protected show(r: Record<string, unknown>): void { const b = this.page()!.items.find(x => x.refId === r['refId']); if (b) this.panel().show(b); }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'soldes-de-depart.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
