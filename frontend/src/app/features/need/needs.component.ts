import { ChangeDetectionStrategy, Component, DestroyRef, Injector, afterNextRender, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { Choice } from '@app/core/models/site-entry.model';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { SiteEntryService } from '@app/core/services/site-entry.service';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { dateText } from '@app/shared/forms/date-text';
import { moneyText } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { NeedAskComponent } from './need-ask.component';
import { NeedPanelComponent } from './need-panel.component';
import { NeedApi, NeedRow } from './need.api';
import { NEED_KINDS, NEED_STATES, needLook, needTitle } from './need-words';

const KEYS = ['state', 'kind', 'view', 'projectId'];

const isOpen = (r: NeedRow) => r.state === 'DECIDE' || r.state === 'SERVE';
/** T178: by the contract of the subcontractor, our last day has passed. */
const tooLate = (r: NeedRow) => isOpen(r) && r.clock?.tone === 'bad';

/** T164 (DM7) « Demandes du chantier »: what I asked, decide or serve, one line each with where it is. `?nouveau=1` opens the form, `?demande=` one request. */
@Component({
  selector: 'app-needs',
  imports: [ButtonComponent, FilterBarComponent, GridComponent, NeedAskComponent, NeedPanelComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Demandes du chantier" sub="Matériel, engin, personnes, argent : chaque demande dit chez qui elle est.">
      @if (asks) { <hydra-button action kind="main" icon="add" label="J'ai besoin de…" (press)="ask()" /> }
      <section class="stack">
        <hydra-filter-bar listKey="site-requests" [query]="query()" [filters]="filters()" [total]="total()" [defaultViews]="views" searchPlaceholder="Matériel, chantier ou personne…"
                          [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size" [filtered]="filtered()" (clearFilters)="go(clear())"
                    [loading]="loading()" [error]="error()" [statusVisual]="look" emptyText="Aucune demande. « J'ai besoin de… » en envoie une."
                    (rowClick)="show($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load()" />
      </section>
    </hydra-page>
    <app-need-ask (sent)="load()" />
    <app-need-panel (changed)="load()" />
  `,
  styles: `.stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }`,
})
export class NeedsComponent {
  private readonly api = inject(NeedApi);
  private readonly entries = inject(SiteEntryService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly injector = inject(Injector);
  private readonly gone = inject(DestroyRef);
  protected readonly asks = inject(AuthService).can(PERM.FIELD_CREATE);
  private readonly form = viewChild.required(NeedAskComponent);
  private readonly panel = viewChild.required(NeedPanelComponent);

  protected readonly look = needLook;
  protected readonly views: ListView[] = [{ name: 'Mes demandes', params: { view: 'mine' } }, { name: 'À servir par moi', params: { view: 'todo' } }, { name: 'En cours', params: { state: 'OPEN' } }, { name: 'En retard', params: { state: 'LATE' } }];
  protected readonly columns: GridColumn[] = [
    { key: 'look', label: 'État', kind: 'status' }, { key: 'title', label: 'Demande, et où elle en est', sub: 'where' }, { key: 'more', label: 'Précision' }, { key: 'neededOn', label: 'Pour le', kind: 'date' },
    { key: 'projectName', label: 'Chantier', sub: 'askedBy' },
  ];
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly filtered = computed(() => isFiltered(this.query()));
  private readonly list = signal<NeedRow[]>([]);
  protected readonly rows = computed(() => this.list().map(r => ({ ...r, look: r.late || tooLate(r) ? 'LATE' : r.stage ?? r.state, title: (r.urgent ? 'Urgent : ' : '') + (r.kind === 'MONEY' ? `${moneyText(r.amount)} TND` : needTitle(r)),
    more: [r.explain ? 'À expliquer' : '', r.kind === 'MONEY' ? r.what : '', r.forWhom ? 'pour ' + r.forWhom : '', r.clock?.due && isOpen(r) ? 'à apporter au plus tard le ' + dateText(r.clock.due) : ''].filter(Boolean).join(' · ') })) as unknown as Record<string, unknown>[]);
  protected readonly total = signal(0);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  private readonly sites = signal<Choice[] | null>(null);
  protected readonly filters = computed<FilterDef[]>(() => {
    const names = new Map([...(this.sites() ?? []).map(s => [s.id, s.label] as const), ...this.list().map(r => [r.projectId, r.projectName] as const)]);
    return [
      { key: 'state', label: 'État', icon: 'pi-filter', kind: 'select', options: [{ value: 'OPEN', label: 'En cours' }, ...Object.entries(NEED_STATES).map(([value, s]) => ({ value, label: s.label }))] },
      { key: 'view', label: 'Les miennes', icon: 'pi-user', kind: 'select', options: [{ value: 'mine', label: 'Demandées par moi' }, { value: 'todo', label: 'À servir par moi' }] },
      { key: 'kind', label: 'Type', icon: 'pi-tag', kind: 'select', options: NEED_KINDS.map(k => ({ value: k.value, label: k.label })) },
      { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: [...names].map(([value, label]) => ({ value, label })) },
    ];
  });
  private request: Subscription | null = null;
  private asked: string | null = null;
  private askedItem: string | null = null;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.query.set(fromParams(p, KEYS));
      this.load();
      const id = p.get('demande');
      if (id) { afterNextRender(() => this.panel().show(id), { injector: this.injector }); this.go(this.query(), true); }
      if (p.has('nouveau') && this.asks) { this.asked = p.get('nouveau') ?? ''; this.askedItem = p.get('article'); this.openAsked(); this.go(this.query(), true); }
    });
    if (this.asks) this.entries.projects().pipe(takeUntilDestroyed()).subscribe({ next: s => { this.sites.set(s); this.openAsked(); }, error: () => { this.sites.set([]); this.openAsked(); } });
  }

  /** `?nouveau=1`, or the id of a chantier (and `article`, T385), opens the form once the chantiers are read. */
  private openAsked(): void {
    const sites = this.sites(), site = this.asked;
    if (site == null || !sites) return;
    this.asked = null;
    afterNextRender(() => this.form().show(sites, site, this.askedItem ? { kind: 'MATERIAL', itemId: this.askedItem } : {}), { injector: this.injector });
  }

  protected ask(): void { this.form().show(this.sites() ?? [], this.query().f['projectId']?.[0] ?? ''); }
  protected show(r: Record<string, unknown>): void { const row = this.list().find(x => x.id === r['id']); if (row) this.panel().show(row.id, row); }
  protected go(q: ListQuery, replaceUrl = false): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q), replaceUrl }); }
  protected clear(): ListQuery { return cleared(this.query()); }

  protected load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.request = this.api.list(toApiParams(this.query())).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { this.list.set(p.items); this.total.set(p.total); this.loading.set(false); },
      error: () => { this.list.set([]); this.total.set(0); this.error.set(true); this.loading.set(false); },
    });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'demandes-du-chantier.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
