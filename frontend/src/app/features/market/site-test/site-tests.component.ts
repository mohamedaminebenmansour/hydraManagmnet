import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { qty } from '@app/features/field/site-day-words';
import { dateText } from '@app/shared/forms/date-text';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { SiteTest, SiteTestApi, SiteTestPage, TestOptions } from './site-test.api';
import { SiteTestFormComponent } from './site-test-form.component';
import { SiteTestPanelComponent } from './site-test-panel.component';
import { SiteTestRulesComponent } from './site-test-rules.component';
import { STATES, resultText, testLook } from './site-test-words';

const KEYS = ['project', 'state', 'test', 'result'];

/** T123 « Essais du chantier »: noted with the phone, checked by another person, then a test report. `?essai=` opens one; `?nouveau=<chantier>&jour=` opens the form from the sheet of a day. */
@Component({
  selector: 'app-site-tests',
  imports: [ButtonComponent, FilterBarComponent, GridComponent, PageComponent, SiteTestFormComponent, SiteTestPanelComponent, SiteTestRulesComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Essais du chantier" sub="Pression, béton, compactage : noté sur place avec la photo, vérifié, puis compté comme PV.">
      <div action class="acts">
        @if (reports) { <hydra-button icon="document" label="PV et essais demandés" link="/essais" /> }
        @if (rules && options(); as o) { <hydra-button icon="settings" label="Règles" (press)="settings().show(o)" /> }
        @if (options()?.projects?.length) { <hydra-button kind="main" icon="add" label="Noter un essai" (press)="write()" /> }
      </div>
      <section class="stack">
        <hydra-filter-bar listKey="site-tests" [query]="query()" [filters]="filters()" [total]="total()" [defaultViews]="views" searchPlaceholder="Essai, article, lieu, n° de PV…" [exporting]="exporting()"
                          (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()" [filtered]="filtered()" [statusVisual]="look"
                    emptyText="Aucun essai. Notez-le sur place, avec la photo de l'appareil." (clearFilters)="go(clear())" (rowClick)="show($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load()" />
      </section>
    </hydra-page>
    <app-site-test-form (saved)="done($event)" />
    <app-site-test-panel (changed)="load()" (edit)="panel().close(); form().edit($event)" />
    <app-site-test-rules (saved)="readOptions(); load()" />
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
  `,
})
export class SiteTestsComponent {
  private readonly api = inject(SiteTestApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private readonly auth = inject(AuthService);
  private request: Subscription | null = null;
  /** Asked by the address before the options are read. */
  private asked: { site: string; day: string } | null = null;
  protected readonly rules = this.auth.can(PERM.ORG_SETTINGS);
  protected readonly reports = this.auth.can(PERM.QUALITY_WRITE);
  protected readonly form = viewChild.required(SiteTestFormComponent);
  protected readonly panel = viewChild.required(SiteTestPanelComponent);
  protected readonly settings = viewChild.required(SiteTestRulesComponent);

  protected readonly look = testLook;
  protected readonly views: ListView[] = [{ name: 'À vérifier', params: { state: 'TO_CHECK' } }, { name: 'À corriger', params: { state: 'BACK' } }, { name: 'Résultats en retard', params: { state: 'LATE' } }, { name: 'Non conformes', params: { result: 'no' } }];
  protected readonly columns: GridColumn[] = [
    { key: 'day', label: 'Jour', kind: 'date' }, { key: 'test', label: 'Essai', sub: 'article', card: 'title' }, { key: 'state', label: 'État', kind: 'status' }, { key: 'what', label: 'Résultat', sub: 'measured' },
    { key: 'projectName', label: 'Chantier', sub: 'place' }, { key: 'much', label: 'Quantité couverte', kind: 'num' }, { key: 'author', label: 'Noté par' },
  ];
  protected readonly options = signal<TestOptions | null>(null);
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly page = signal<SiteTestPage | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  protected readonly total = computed(() => this.page()?.total ?? 0);
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly rows = computed(() => (this.page()?.items ?? []).map(t => ({ ...t, much: t.quantity === null ? 'Tout' : `${qty(t.quantity)} ${t.unit ?? ''}`,
    what: t.conform === null ? `${t.late ? 'En retard, attendu' : 'Attendu'} le ${dateText(t.due!)}` : resultText(t.conform),
    measured: t.values.map(v => `${v.label} ${qty(v.value)} ${v.unit ?? ''}${v.outside ? ' (hors limite)' : ''}`.trim()).join(' · ') }) as Record<string, unknown>));
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'state', label: 'État', icon: 'pi-filter', kind: 'multi', options: [...Object.entries(STATES).map(([value, s]) => ({ value, label: s.label })), { value: 'LATE', label: 'Résultat en retard' }] },
    { key: 'project', label: 'Chantier', icon: 'pi-building', kind: 'multi', options: (this.options()?.projects ?? []).map(p => ({ value: p.label, label: p.label })) },
    { key: 'test', label: 'Essai', icon: 'pi-verified', kind: 'multi', options: (this.options()?.kinds ?? []).map(k => ({ value: k.label, label: k.label })) },
    { key: 'result', label: 'Résultat', icon: 'pi-check-circle', kind: 'multi', options: [{ value: 'yes', label: 'Conforme' }, { value: 'no', label: 'Non conforme' }] },
  ]);

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.query.set(fromParams(p, KEYS));
      this.load();
      const id = p.get('essai'), site = p.get('nouveau');
      if (id) this.api.one(id).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: t => this.panel().show(t), error: () => {} });
      if (site) { this.asked = { site, day: p.get('jour') ?? '' }; this.openAsked(); }
      if (id || site) this.go(this.query(), true);
    });
    this.readOptions();
  }

  protected readOptions(): void {
    this.api.options().pipe(takeUntilDestroyed(this.gone)).subscribe({ next: o => { this.options.set(o); this.openAsked(); }, error: () => {} });
  }

  private openAsked(): void {
    if (!this.asked || !this.options()) return;
    const { site, day } = this.asked;
    this.asked = null;
    this.write(site, day);
  }

  protected write(site = '', day = ''): void { const o = this.options()!; this.form().show(o.projects, o.settings.needPhoto, site, day); }

  protected load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.request = this.api.list(toApiParams(this.query())).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: () => { this.page.set(null); this.loading.set(false); this.error.set(true); },
    });
  }

  protected go(q: ListQuery, replaceUrl = false): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q), replaceUrl }); }
  protected clear(): ListQuery { return cleared(this.query()); }
  protected show(r: Record<string, unknown>): void { const t = this.page()?.items.find(x => x.id === r['id']); if (t) this.panel().show(t); }
  protected done(t: SiteTest): void {
    this.load();
    this.msgs.add({ severity: 'success', summary: 'Essai enregistré', detail: t.state === 'TO_CHECK' ? 'Une autre personne va le vérifier.' : undefined });
    this.panel().show(t);
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'essais-du-chantier.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
