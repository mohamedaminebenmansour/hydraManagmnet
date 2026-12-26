import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ProjectService } from '@app/core/services/project.service';
import { nearDay } from '@app/shared/day-words';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PickComponent } from '@app/shared/forms/pick.component';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent, StatusLook, moneyCell } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { PageComponent } from '@app/shared/ui/page.component';
import { PRICE_LOOK, PriceMarginApi, PricePage, PriceRow, PriceState } from './price-margin.api';

/** T39 « Marge par prix »: on which price do we lose money? A line opens the page of the article, or the expenses that have no article. */
@Component({
  selector: 'app-price-margin',
  imports: [FieldComponent, FilterBarComponent, GridComponent, PageComponent, PickComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Marge par prix" sub="Sur quel prix perdons-nous de l'argent ?">
      <section class="stack">
        <hydra-field label="Chantier" for="pm-site"><hydra-pick inputId="pm-site" [options]="sites()" [chosen]="site()" [clearable]="false" placeholder="Choisir un chantier" (picked)="$event && choose($event.id)" /></hydra-field>
        @if (page(); as p) {
          @if (!p.market) {
            <p class="sum">Ce chantier n'a pas de marché client : il n'y a pas encore de prix de vente à comparer. <a routerLink="/marches">Voir les marchés clients</a></p>
          } @else {
            <p class="sum">
              @if (p.losing) { <strong class="bad">{{ p.losing > 1 ? p.losing + ' prix perdent' : '1 prix perd' }} {{ money(p.lost) }} TND.</strong> }
              @else if (p.margin) { <strong>Aucun prix ne perd d'argent.</strong> }
              @else { <strong>Rien n'est encore vendu : ici, seuls les prix se comparent.</strong> <small>Les montants viennent avec le premier décompte émis.</small> }
              @if (p.dearer) {
                <small class="look">Prévision : {{ p.dearer > 1 ? p.dearer + ' prix sont achetés' : '1 prix est acheté' }} au sous-traitant plus cher que vendu. Si tout le travail des contrats se fait : {{ money(p.ahead) }} TND de perte.</small>
              }
              @if (p.margin; as m) {
                <small>Marge du chantier : {{ money(m.amount) }} TND HT, {{ m.since ? 'du ' + day(m.since) + ' ' : '' }}jusqu'au {{ day(m.asOf) }}, dernier jour décompté. C'est la même que sur le tableau de bord.</small>
                @if (m.costAfter) { <small>Pas comptées ici : {{ money(m.costAfter) }} TND de dépenses après ce jour. Leur vente viendra avec le prochain décompte.</small> }
              }
              @if (p.noCost) {
                <small class="look">{{ p.noCost }} prix {{ p.noCost > 1 ? 'vendus' : 'vendu' }} sans aucun coût écrit ({{ money(p.noCostSold) }} TND) : HYDRA ne sait pas ce que cela gagne.</small>
              }
              @if (p.apart > 0) {
                <small class="look">{{ money(p.apart) }} TND de dépenses n'ont pas d'article : la marge de chaque prix est donc plus basse en réalité.
                  @if (p.todo > 0) { <a routerLink="/couts/depenses" [queryParams]="{ projectId: p.projectId, place: 'TODO' }">Imputer {{ money(p.todo) }} TND</a> }</small>
              }
            </p>
            <hydra-filter-bar listKey="price-margin" [query]="query()" [filters]="filters()" [total]="p.total" searchPlaceholder="Prix, numéro, lot…" [exporting]="exporting()" (queryChange)="go($event)"
                              (exportClick)="exportExcel()" />
          }
        }
        @if (project() && page()?.market !== false) {
          <hydra-grid [columns]="columns()" [rows]="rows()" [total]="page()?.total ?? 0" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()" [filtered]="filtered()"
                      [statusVisual]="look" emptyText="Aucun prix pour ce choix." (clearFilters)="go(clear())" (rowClick)="open($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load()" />
          @if (page(); as p) {
            @if (p.margin && p.total) {
              <p class="total">{{ filtered() ? 'Lignes trouvées' : 'Toutes les lignes' }} : vendu {{ money(p.found.sold) }} − sous-traitants {{ money(p.found.sub) }} − nos achats {{ money(p.found.ours) }} =
                <strong>{{ money(p.found.left) }} TND HT</strong></p>
            }
          }
          <p class="note">Montants hors TVA. « Nos achats » : les factures et les paiements imputés à ce prix. Valable quand le client nous paie directement.</p>
        }
      </section>
    </hydra-page>
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    p { margin: 0; }
    .sum { font-size: var(--hy-text-l); }
    .bad { color: var(--hy-bad); }
    .look { color: var(--hy-wait); }
    small { display: block; font-size: var(--hy-text-s); }
    small:not(.look), .note { color: var(--hy-ink-2); }
    .note { font-size: var(--hy-text-s); }
  `,
})
export class PriceMarginComponent {
  private readonly api = inject(PriceMarginApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private request: Subscription | null = null;
  private readonly counted = computed(() => !!this.page()?.margin);
  /** Before the first décompte only the prices compare: no empty money columns. */
  protected readonly columns = computed<GridColumn[]>(() => [
    { key: 'name', label: 'Prix', sub: 'place', card: 'title' }, { key: 'state', label: 'État', kind: 'status' },
    // What is left comes first: on a small screen the last columns are outside.
    ...(this.counted() ? [{ key: 'left', label: 'Reste', kind: 'money' as const, card: 'amount' as const }, { key: 'rate', label: '%', kind: 'num' as const }, { key: 'sold', label: 'Vendu', kind: 'money' as const },
      { key: 'sub', label: 'Sous-traitants', kind: 'money' as const }, { key: 'ours', label: 'Nos achats', kind: 'money' as const }] : []),
    { key: 'price', label: 'Prix client', kind: 'money', card: this.counted() ? undefined : 'amount' }, { key: 'theirs', label: 'Prix sous-traitant', kind: 'num' },
  ]);
  protected readonly projects = signal<{ id: string; name: string }[]>([]);
  protected readonly sites = computed(() => this.projects().map(p => ({ id: p.id, label: p.name })));
  protected readonly site = computed(() => this.projects().find(p => p.id === this.project())?.name ?? '');
  protected readonly project = signal<string | null>(null);
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly page = signal<PricePage | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  protected readonly money = moneyCell;
  protected readonly day = nearDay;
  protected readonly look = (s: string): StatusLook => PRICE_LOOK[s as PriceState];
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly rows = computed(() => (this.page()?.items ?? []).map((r, i) => ({
    ...r, id: `${r.kind}|${r.key ?? r.lot ?? ''}|${i}`, name: [r.articleNo, r.label].filter(x => x).join(' · '), place: r.lot ?? '',
    theirs: r.otherUnit ? 'autre unité' : r.subPrice === null ? '' : moneyCell(r.subPrice) + (r.contracts > 1 ? ` (le plus cher de ${r.contracts})` : ''), rate: r.percent === null ? '' : `${r.percent} %`,
  }) as unknown as Record<string, unknown>));
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'status', label: 'État', icon: 'pi-question-circle', kind: 'select', options: Object.entries(PRICE_LOOK).map(([value, l]) => ({ value, label: l.label })) },
    { key: 'lot', label: 'Lot', icon: 'pi-folder', kind: 'select', options: (this.page()?.lots ?? []).map(l => ({ value: l, label: l })) },
  ]);

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.project.set(p.get('projectId'));
      this.query.set(fromParams(p, ['status', 'lot']));
      this.load();
    });
    inject(ProjectService).options().pipe(takeUntilDestroyed()).subscribe(list => {
      this.projects.set(list);
      if (!this.project() && list.length) this.choose(list[0].id, true);
    });
  }

  protected load(): void {
    this.request?.unsubscribe();
    const project = this.project();
    if (!project) return;
    if (this.page()?.projectId !== project) this.page.set(null);
    this.loading.set(true);
    this.error.set(false);
    this.request = this.api.page(project, toApiParams(this.query())).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: () => { this.page.set(null); this.loading.set(false); this.error.set(true); },
    });
  }

  protected choose(projectId: string, replaceUrl = false): void { void this.router.navigate([], { relativeTo: this.route, queryParams: { projectId }, replaceUrl }); }
  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: { ...toParams(q), projectId: this.project() } }); }
  protected clear(): ListQuery { return cleared(this.query()); }

  protected open(row: Record<string, unknown>): void {
    const r = row as unknown as PriceRow, projectId = this.project();
    if (r.key) void this.router.navigate(['/projects', projectId, 'articles', r.key]);
    else void this.router.navigate(['/couts/depenses'], { queryParams: { projectId, place: r.kind, lot: r.lot } });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(this.project()!, toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'marge-par-prix.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
