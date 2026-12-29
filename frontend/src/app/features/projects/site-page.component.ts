import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute } from '@angular/router';
import { AuthService } from '@app/core/auth.service';
import { Project } from '@app/core/models/project.model';
import { PERM } from '@app/core/permissions';
import { ProjectService } from '@app/core/services/project.service';
import { SiteDashboardComponent } from '@app/features/cash/dashboard/site.component';
import { HistoryComponent } from '@app/shared/history/history.component';
import { dateText } from '@app/shared/forms/date-text';
import { statusVisual, typeVisual } from '@app/shared/hydra-design';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { Tab, TabsComponent } from '@app/shared/ui/tabs.component';
import { BordereauTabComponent } from './bordereau-tab.component';
import { OuvragesTabComponent } from './ouvrages-tab.component';
import { QuantitiesComponent } from './quantities.component';
import { ProjectRulesTabComponent } from './project-rules-tab.component';
import { SiteCashComponent } from './site-cash.component';
import { SiteEndComponent } from './site-end.component';
import { SiteFoldersComponent } from './site-folders.component';
import { SiteFormComponent } from './site-form.component';
import { SiteProcessesComponent } from './site-processes.component';
import { SiteStartComponent } from './site-start.component';
import { SiteTeamComponent } from './site-team.component';

/** `onglet` of the address → name of the tab. « equipe » is used by « Qui bloque »: do not rename. */
const TABS = { tableau: 'Tableau de bord', dossiers: 'Dossiers', ouvrages: 'Ouvrages', bordereau: 'Bordereau', quantites: 'Quantités', equipe: 'Équipe' } as const;
const MORE = { processus: 'Processus', regles: 'Règles de validation' } as const;
type TabKey = keyof typeof TABS | keyof typeof MORE;

/**
 * T72 (docs/modules/project/page-du-chantier.md): the page of a chantier opens on its progress, its problems and its money; the folders are a tab.
 * This file only draws the title and the tabs. Each tab reads its own data, when it opens.
 */
@Component({
  selector: 'app-site-page',
  imports: [HistoryComponent, BordereauTabComponent, ButtonComponent, ErrorComponent, IconComponent, OuvragesTabComponent, PageComponent, ProjectRulesTabComponent, QuantitiesComponent, SiteCashComponent,
    SiteDashboardComponent, SiteEndComponent, SiteFoldersComponent, SiteFormComponent, SiteProcessesComponent, SiteStartComponent, SiteTeamComponent, StatusComponent, TabsComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page [title]="site()?.name ?? 'Chantier'" [sub]="sub()">
      @if (site() && canWrite()) { <hydra-button action label="Modifier" icon="sign" (press)="edit()" /> }
      @if (site()?.status === 'ACTIF' && canWrite()) { <hydra-button action kind="quiet" label="Fin du chantier" icon="private" (press)="ending.set(true)" /> }
      @if (failed()) { <hydra-error [text]="failed()" (retry)="load()" /> }
      @else {
        @if (site(); as s) {
          <p class="facts">
            <hydra-status [tone]="s.status === 'ACTIF' ? 'ok' : 'off'" [label]="status()" />
            @if (place()) { <span><hydra-icon name="site" /> {{ place() }}</span> }
            @if (dates()) { <span><hydra-icon name="month" /> {{ dates() }}</span> }
          </p>
        }
        @if (site(); as s) { <app-site-end [site]="s" [(open)]="ending" (changed)="load()" /> }
        <hydra-tabs label="Pages du chantier" [tabs]="tabs()" [more]="more()" [current]="tab()" />
        <div class="content">
          @for (one of [id()]; track one) {
            @switch (tab()) {
              @case ('dossiers') { <app-site-folders [siteId]="one" /> }
              @case ('ouvrages') { <app-ouvrages-tab [projectId]="one" (changed)="load()" /> }
              @case ('bordereau') { <div class="wide"><app-bordereau-tab [projectId]="one" (changed)="load()" /></div> }
              @case ('quantites') { <app-quantities [projectId]="one" /> }
              @case ('equipe') { <app-site-team [siteId]="one" /> }
              @case ('processus') { <app-site-processes [siteId]="one" /> }
              @case ('regles') { <div class="wide"><app-project-rules-tab [projectId]="one" /></div> }
              @default {
                @if (site(); as s) { <app-site-start [site]="s" (edit)="edit()" /> }
                <app-site-dashboard [editable]="canWrite()"><app-site-cash [siteId]="one" /></app-site-dashboard>
              }
            }
          }
        </div>
      }
      @if (site(); as s) { <hydra-history kind="PROJECT" [id]="s.id" [mark]="s" /> }
      @defer (when used()) { <app-site-form (saved)="load()" /> }
    </hydra-page>
  `,
  styles: `
    .facts { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2) var(--hy-4); margin: 0 0 var(--hy-3); color: var(--hy-ink-2); }
    .content { padding-top: var(--hy-5); }
    .wide { overflow-x: auto; } /* the old tables slide inside, not the page */
  `,
})
export class SitePageComponent {
  private readonly projects = inject(ProjectService);
  private readonly route = inject(ActivatedRoute);
  private readonly auth = inject(AuthService);
  protected readonly canWrite = computed(() => this.auth.can(PERM.PROJECT_WRITE));

  protected readonly id = signal('');
  protected readonly tab = signal<TabKey>('tableau');
  protected readonly site = signal<Project | null>(null);
  protected readonly failed = signal('');
  protected readonly used = signal(false);
  protected readonly ending = signal(false);
  private readonly form = viewChild(SiteFormComponent);

  protected readonly status = computed(() => statusVisual(this.site()?.status).label);
  protected readonly sub = computed(() => {
    const s = this.site();
    return s ? [s.code, s.projectType ? typeVisual(s.projectType).label : '', s.clientName].filter(Boolean).join(' · ') : '';
  });
  protected readonly place = computed(() => [this.site()?.location, this.site()?.governorate].filter(Boolean).join(', '));
  protected readonly dates = computed(() => {
    const { startDate: from, endDate: to } = this.site() ?? {};
    return from && to ? `${dateText(from)} → ${dateText(to)}` : from ? `Depuis le ${dateText(from)}` : to ? `Jusqu'au ${dateText(to)}` : '';
  });
  /** « Quantités » compares works, contracts and bills: without one of these rights there is nothing to compare (TQ2). */
  private readonly compares = computed(() => [PERM.MARKET_READ, PERM.SUBCONTRACT_READ, PERM.SITE_DAY_READ, PERM.COST_READ].some(p => this.auth.can(p)));
  protected readonly tabs = computed(() => this.links(TABS).filter(t => t.key !== 'quantites' || this.compares()));
  protected readonly more = computed(() => this.links(MORE));

  constructor() {
    effect(() => { const f = this.form(); if (f) untracked(() => f.openEdit(this.site()!)); });
    this.route.paramMap.pipe(takeUntilDestroyed()).subscribe(p => { this.id.set(p.get('id') ?? ''); this.site.set(null); this.load(); });
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const t = p.get('onglet') ?? '';
      this.tab.set(t in TABS || t in MORE ? t as TabKey : 'tableau');
    });
  }

  /** The form is loaded the first time it is asked for. */
  protected edit(): void {
    this.used.set(true);
    this.form()?.openEdit(this.site()!);
  }

  protected load(): void {
    const id = this.id();
    this.failed.set('');
    this.projects.get(id).subscribe({
      next: s => { if (id === this.id()) this.site.set(s); },
      error: (e: HttpErrorResponse) => {
        if (id === this.id()) this.failed.set(e.status === 404 || e.status === 403 ? 'Chantier introuvable, ou vous ne le voyez pas.' : 'Impossible de lire ce chantier.');
      },
    });
  }

  private links(names: Record<string, string>): Tab[] {
    return Object.entries(names).map(([key, label]) => ({ key, label, link: '/projects/' + this.id(), params: key === 'tableau' ? undefined : { onglet: key } }));
  }
}
