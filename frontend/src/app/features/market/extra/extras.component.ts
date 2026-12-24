import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { qty } from '@app/features/field/site-day-words';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { Extra, ExtraApi, ExtraOptions, ExtraPage } from './extra.api';
import { ExtraFormComponent } from './extra-form.component';
import { ExtraPanelComponent } from './extra-panel.component';
import { ExtraRulesComponent } from './extra-rules.component';
import { STATES, extraLook, lateNote } from './extra-words';

const KEYS = ['project', 'state', 'cause'];

/** T122 « Travaux en plus »: what the site did that is not in the contract. `?travail=` opens one; `?nouveau=<chantier>&jour=` opens the form from the sheet of a day. */
@Component({
  selector: 'app-extras',
  imports: [ButtonComponent, ExtraFormComponent, ExtraPanelComponent, ExtraRulesComponent, FilterBarComponent, GridComponent, MoneyComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Travaux en plus" sub="Ce qui a été fait et qui n'est pas dans le marché. Noté le jour même, demandé au client ensuite.">
      <div action class="acts">
        @if (rules && options(); as o) { <hydra-button icon="settings" label="Règles" (press)="settings().show(o.settings)" /> }
        @if (options()?.projects?.length) { <hydra-button kind="main" icon="add" label="Noter un travail" (press)="write()" /> }
      </div>
      <section class="stack">
        <hydra-filter-bar listKey="extra-works" [query]="query()" [filters]="filters()" [total]="total()" [defaultViews]="views" searchPlaceholder="Travail, personne, article, lieu…" [exporting]="exporting()"
                          (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns()" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()" [filtered]="filtered()" [statusVisual]="look"
                    emptyText="Aucun travail en plus. Notez-le le jour même, avec une photo." (clearFilters)="go(clear())" (rowClick)="show($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load()" />
        @if (page(); as p) { @if (p.amount !== null && p.rows.total && !loading()) {
          <p class="sum">@if (p.withoutPrice) { <span>{{ p.withoutPrice }} sans prix, pas dans le total</span> }<span>Total hors taxes <strong><hydra-money [value]="p.amount" /></strong></span></p> } }
      </section>
    </hydra-page>
    <app-extra-form (saved)="done($event)" />
    <app-extra-panel (changed)="load()" (edit)="panel().close(); form().edit($event)" />
    <app-extra-rules (saved)="readOptions(); load()" />
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .sum { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: var(--hy-2) var(--hy-5); margin: 0; color: var(--hy-ink-2); }
    .sum strong { color: var(--hy-ink); }
  `,
})
export class ExtrasComponent {
  private readonly api = inject(ExtraApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private readonly auth = inject(AuthService);
  private request: Subscription | null = null;
  /** Asked by the address before the options are read. */
  private asked: { site: string; day: string } | null = null;
  protected readonly rules = this.auth.can(PERM.ORG_SETTINGS);
  protected readonly form = viewChild.required(ExtraFormComponent);
  protected readonly panel = viewChild.required(ExtraPanelComponent);
  protected readonly settings = viewChild.required(ExtraRulesComponent);

  protected readonly look = extraLook;
  protected readonly views: ListView[] = [{ name: 'À demander', params: { state: 'TO_PRICE,TO_ASK,LETTER' } }, { name: 'En retard', params: { state: 'LATE' } }, { name: 'Sans réponse', params: { state: 'WAITING' } }];
  protected readonly options = signal<ExtraOptions | null>(null);
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly page = signal<ExtraPage | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  protected readonly total = computed(() => this.page()?.rows.total ?? 0);
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly columns = computed<GridColumn[]>(() => [
    { key: 'day', label: 'Jour', kind: 'date' }, { key: 'what', label: 'Travail', sub: 'cause', card: 'title' }, { key: 'state', label: 'État', kind: 'status' }, { key: 'projectName', label: 'Chantier', sub: 'place' },
    { key: 'much', label: 'Quantité', kind: 'num' }, { key: 'by', label: 'Demandé par', sub: 'order' }, { key: 'author', label: 'Noté par', sub: 'after' }, { key: 'due', label: 'À demander avant le', kind: 'date' },
    ...(this.auth.can(PERM.CLIENT_PRICE_READ) ? [{ key: 'amount', label: 'Montant HT', kind: 'money' } as GridColumn] : []),
  ]);
  protected readonly rows = computed(() => (this.page()?.rows.items ?? []).map(e => ({ ...e, much: `${qty(e.quantity)} ${e.unit}`, by: e.askedBy ?? '—', order: e.orderRef ? `Ordre ${e.orderRef}` : 'Pas d\'ordre écrit',
    after: [e.late && 'En retard', lateNote(e)].filter(Boolean).join(' · ') }) as Record<string, unknown>));
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'state', label: 'État', icon: 'pi-filter', kind: 'multi', options: [...Object.entries(STATES).map(([value, s]) => ({ value, label: s.label })), { value: 'LATE', label: 'En retard' }] },
    { key: 'project', label: 'Chantier', icon: 'pi-building', kind: 'multi', options: (this.options()?.projects ?? []).map(p => ({ value: p.label, label: p.label })) },
    { key: 'cause', label: 'Pourquoi', icon: 'pi-tag', kind: 'multi', options: (this.options()?.causes ?? []).map(v => ({ value: v, label: v })) },
  ]);

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.query.set(fromParams(p, KEYS));
      this.load();
      const id = p.get('travail'), site = p.get('nouveau');
      if (id) this.api.one(id).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: e => this.panel().show(e), error: () => {} });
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
  protected show(r: Record<string, unknown>): void { const e = this.page()?.rows.items.find(x => x.id === r['id']); if (e) this.panel().show(e); }
  protected done(e: Extra): void { this.load(); this.msgs.add({ severity: 'success', summary: 'Travail enregistré', detail: e.canFollow ? undefined : 'Le bureau le voit maintenant.' }); this.panel().show(e); }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'travaux-en-plus.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
