import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { Choice } from '@app/core/models/site-entry.model';
import { PERM } from '@app/core/permissions';
import { serverMessage } from '@app/core/services/bank.service';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { dateText } from '@app/shared/forms/date-text';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { DayFormComponent } from './day-form.component';
import { HisProposalsComponent } from './his-proposals.component';
import { DayPage, SiteDayApi } from './site-day.api';
import { qty } from './site-day-words';
import { SiteResourcesComponent } from './site-resources.component';

const KEYS = ['projectId', 'from', 'to'];

/** T59 « Fiches du jour »: the sheets of the chantiers this person sees, with the total of their hours. A row opens the whole day of the chantier. */
@Component({
  selector: 'app-days',
  imports: [ButtonComponent, DayFormComponent, FilterBarComponent, GridComponent, HisProposalsComponent, IconComponent, PageComponent, SiteResourcesComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Fiches du jour" sub="Qui a travaillé, avec quels engins, et sur quel article.">
      <div action class="acts">
        @if (costs) { <hydra-button icon="settings" label="Métiers et engins" (press)="resources().show()" /> }
        @if (writes && sites().length) { <hydra-button kind="main" icon="add" label="Fiche du jour" (press)="form().show(sites())" /> }
      </div>
      <section class="stack">
        @if (writes && subs) { <app-his-proposals (counted)="load()" /> }
        @if (kept(); as k) {
          <p class="kept" role="status"><hydra-icon name="late" /> <span>Fiche du {{ date(k.sheet.day) }}, {{ k.projectName }} : non envoyée, gardée sur ce téléphone.</span>
            <hydra-button icon="send" label="Envoyer" [busy]="sending()" (press)="sendKept()" />
            <hydra-button kind="quiet" icon="remove" label="Effacer" (press)="dropKept()" /></p>
        }
        <hydra-filter-bar listKey="site-days" [query]="query()" [filters]="filters()" [total]="page()?.total ?? 0" searchPlaceholder="Chantier, personne, note…" [exporting]="exporting()"
                          (queryChange)="go($event)" (exportClick)="exportExcel()" />
        @if (page()?.total) { <p class="total">Total des lignes trouvées : <strong>{{ num(page()!.peopleHours) }} h</strong> de personnes, <strong>{{ num(page()!.machineHours) }} h</strong> d'engins.</p> }
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="page()?.total ?? 0" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()" [filtered]="filtered()"
                    (clearFilters)="go(clear())" emptyText="Aucune fiche ici." (rowClick)="openDay($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load()" />
      </section>
    </hydra-page>
    <app-day-form (saved)="load()" />
    @if (costs) { <app-site-resources /> }
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    p { margin: 0; }
    .total { color: var(--hy-ink-2); }
    .kept { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); color: var(--hy-wait); font-weight: 600; }
    .kept span { flex: 1 1 220px; }
  `,
})
export class DaysComponent {
  private readonly api = inject(SiteDayApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private readonly auth = inject(AuthService);
  private request: Subscription | null = null;
  protected readonly writes = this.auth.can(PERM.FIELD_CREATE);
  /** A company that puts « Sous-traitants » aside has no proposal to read: the page does not ask (T411). */
  protected readonly subs = !this.auth.me()?.offModules?.includes('SUBCONTRACT');
  protected readonly costs = this.auth.can(PERM.COST_READ) && this.auth.can(PERM.COST_ASSIGN);
  protected readonly form = viewChild.required(DayFormComponent);
  protected readonly resources = viewChild.required(SiteResourcesComponent);

  protected readonly columns: GridColumn[] = [
    { key: 'day', label: 'Jour', kind: 'date' }, { key: 'projectName', label: 'Chantier', card: 'title' }, { key: 'team', label: 'Équipe' }, { key: 'who', label: 'Personnes' }, { key: 'peopleHours', label: 'Heures', kind: 'num', card: 'amount' },
    { key: 'machinesText', label: 'Engins', sub: 'idleText' }, { key: 'machineHours', label: 'Heures d\'engin', kind: 'num' }, { key: 'articles', label: 'Articles' }, { key: 'authorName', label: 'Écrite par' },
  ];
  protected readonly sites = signal<Choice[]>([]);
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly page = signal<DayPage | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  protected readonly sending = signal(false);
  protected readonly kept = this.api.kept;
  protected readonly date = dateText;
  protected readonly num = qty;
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly rows = computed(() => (this.page()?.items ?? []).map(d => ({ ...d, team: d.teamName ?? 'Tout le chantier', who: d.people === 1 ? '1 personne' : `${qty(d.people)} personnes`, machinesText: qty(d.machines),
    idleText: d.idle ? `${d.idle} à l'arrêt` : '', articles: d.articles ?? '—' }) as unknown as Record<string, unknown>));
  protected readonly filters = computed<FilterDef[]>(() => {
    const known = new Map([...this.sites().map(s => [s.id, s.label] as const), ...(this.page()?.items ?? []).map(d => [d.projectId, d.projectName] as const)]);
    return [
      { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: [...known].map(([value, label]) => ({ value, label })).sort((a, b) => a.label.localeCompare(b.label)) },
      { key: 'from', label: 'Du', icon: 'pi-calendar', kind: 'date' }, { key: 'to', label: 'Au', icon: 'pi-calendar', kind: 'date' },
    ];
  });

  constructor() {
    this.api.readKept();
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => { this.query.set(fromParams(p, KEYS)); this.load(); });
    if (this.writes) this.api.projects().pipe(takeUntilDestroyed()).subscribe({
      next: list => {
        this.sites.set(list);
        const p = this.route.snapshot.queryParamMap;
        if (p.has('nouveau') && list.length) { this.form().show(list, p.get('chantier') ?? '', p.get('jour') ?? undefined, p.get('equipe') ?? ''); this.go(this.query(), true); }
      },
      error: () => this.sites.set([]),
    });
  }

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
  protected openDay(r: Record<string, unknown>): void { void this.router.navigate(['/fiches', r['projectId'], r['day']]); }

  protected dropKept(): void { this.api.keep(null); }
  protected sendKept(): void {
    this.sending.set(true);
    this.api.save(this.kept()!.sheet, []).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.sending.set(false); this.api.keep(null); this.load(); this.msgs.add({ severity: 'success', summary: 'Fiche envoyée' }); },
      error: e => { this.sending.set(false); this.msgs.add({ severity: 'error', summary: 'Fiche non envoyée', detail: serverMessage(e, 'Pas de réseau. Elle reste sur ce téléphone.'), life: 8000 }); },
    });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'fiches-du-jour.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
