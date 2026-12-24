import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild, afterNextRender, Injector } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { DelayRulesComponent } from './delay-rules.component';
import { DelayApi, Stop, StopOptions } from './delay.api';
import { STOP_STATES, days, stopLook } from './delay-words';
import { OrderFormComponent } from './order-form.component';
import { StopFormComponent } from './stop-form.component';
import { StopPanelComponent } from './stop-panel.component';

const KEYS = ['project', 'state', 'cause'];

/** T94 « Arrêts »: the stops of the chantiers this person sees. The site declares; who follows the market asks the client. No amount here. */
@Component({
  selector: 'app-stops',
  imports: [ButtonComponent, DelayRulesComponent, FilterBarComponent, GridComponent, OrderFormComponent, PageComponent, StopFormComponent, StopPanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Arrêts de chantier" sub="Chaque jour perdu avec sa preuve : c'est ce qui donne droit à des jours de plus.">
      <div action class="acts">
        @if (rules) { <hydra-button icon="settings" label="Règles" (press)="settings().show()" /> }
        @if (options()?.projects?.length) { <hydra-button kind="main" icon="add" label="Déclarer un arrêt" (press)="form().show(options()!, null)" /> }
      </div>
      <section class="stack">
        <hydra-filter-bar listKey="stops" [query]="query()" [filters]="filters()" [total]="total()" [defaultViews]="views" searchPlaceholder="Chantier, cause, lieu…"
                          [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()" [filtered]="filtered()"
                    (clearFilters)="go(clear())" [statusVisual]="look" emptyText="Aucun arrêt ici." (rowClick)="show($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load()" />
      </section>
    </hydra-page>
    <app-stop-form (saved)="opened($event)" />
    <app-stop-panel (changed)="load()" (edit)="form().show(options()!, $event)" (accepted)="order().show($event.marketId!, 'EXTENSION', [$event], $event.id)" />
    <app-order-form (saved)="load()" />
    <app-delay-rules (saved)="readOptions()" />
  `,
  styles: `.stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); } .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }`,
})
export class StopsComponent {
  private readonly api = inject(DelayApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly rules = inject(AuthService).can(PERM.ORG_SETTINGS);
  protected readonly form = viewChild.required(StopFormComponent);
  protected readonly panel = viewChild.required(StopPanelComponent);
  protected readonly order = viewChild.required(OrderFormComponent);
  protected readonly settings = viewChild.required(DelayRulesComponent);
  private request: Subscription | null = null;
  private readonly injector = inject(Injector);
  private asked: string | null = null;

  protected readonly look = stopLook;
  protected readonly views: ListView[] = [{ name: 'À demander', params: { state: 'TO_REQUEST' } }, { name: 'Sans réponse', params: { state: 'WAITING' } }, { name: 'Encore arrêtés', params: { state: 'OPEN' } }];
  protected readonly columns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' }, { key: 'cause', label: 'Cause', sub: 'place' }, { key: 'projectName', label: 'Chantier' }, { key: 'startedOn', label: 'Premier jour', kind: 'date' },
    { key: 'endedOn', label: 'Dernier jour', kind: 'date' }, { key: 'daysText', label: 'Durée', sub: 'still' }, { key: 'due', label: 'À faire avant le', kind: 'date' }, { key: 'missing', label: 'À regarder' },
  ];
  protected readonly options = signal<StopOptions | null>(null);
  protected readonly query = signal<ListQuery>(emptyQuery());
  private readonly stops = signal<Stop[]>([]);
  protected readonly total = signal(0);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly rows = computed(() => this.stops().map(s => ({ ...s, daysText: days(s.days), still: s.open ? 'encore arrêté' : '', missing: [s.late ? 'En retard' : '', s.proof ?? ''].filter(Boolean).join(' · ') || '—' }) as Record<string, unknown>));
  protected readonly filters = computed<FilterDef[]>(() => {
    const o = this.options(), names = new Set([...(o?.projects ?? []).map(p => p.label), ...this.stops().map(s => s.projectName)]);
    return [
      { key: 'state', label: 'État', icon: 'pi-filter', kind: 'multi', options: [...Object.entries(STOP_STATES).map(([value, s]) => ({ value, label: s.label })), { value: 'OPEN', label: 'Encore arrêté' }] },
      { key: 'project', label: 'Chantier', icon: 'pi-building', kind: 'multi', options: [...names].sort().map(v => ({ value: v, label: v })) },
      { key: 'cause', label: 'Cause', icon: 'pi-tag', kind: 'multi', options: (o?.causes ?? []).map(c => ({ value: c.label, label: c.label })) },
    ];
  });

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.query.set(fromParams(p, KEYS));
      this.load();
      const id = p.get('arret');
      if (id) { this.api.stop(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: s => this.panel().show(s), error: () => {} }); this.go(this.query(), true); }
      if (p.has('nouveau')) { this.asked = p.get('nouveau') ?? ''; this.openAsked(); this.go(this.query(), true); }
    });
    this.readOptions();
  }

  /** T127: `?nouveau=1` (or a chantier) opens the form once its choices are read, like the other pages of the site. */
  private openAsked(): void {
    const o = this.options(), site = this.asked;
    if (site == null || !o?.projects.length) return;
    this.asked = null;
    afterNextRender(() => this.form().show(o, null, o.projects.some(p => p.id === site) ? site : ''), { injector: this.injector });
  }

  protected readOptions(): void { this.api.options().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: o => { this.options.set(o); this.openAsked(); }, error: () => this.options.set(null) }); }

  protected load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.request = this.api.list(toApiParams(this.query())).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: p => { this.stops.set(p.items); this.total.set(p.total); this.loading.set(false); },
      error: () => { this.stops.set([]); this.total.set(0); this.loading.set(false); this.error.set(true); },
    });
  }

  protected go(q: ListQuery, replaceUrl = false): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q), replaceUrl }); }
  protected clear(): ListQuery { return cleared(this.query()); }
  protected show(r: Record<string, unknown>): void { const s = this.stops().find(x => x.id === r['id']); if (s) this.panel().show(s); }
  protected opened(s: Stop): void { this.load(); this.panel().show(s); }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'arrets-de-chantier.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
