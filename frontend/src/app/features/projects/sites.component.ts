import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PROJECT_TYPE_LABELS } from '@app/core/models/project.model';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ProjectService } from '@app/core/services/project.service';
import { ProblemCode } from '@app/features/cash/dashboard/dashboard.api';
import { statusVisual } from '@app/shared/hydra-design';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent, StatusLook } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { SiteFormComponent } from './site-form.component';

/** Mirrors tn.hydra.cash.dashboard.SiteListQuery. */
export interface SiteRow {
  id: string; name: string; code: string | null; client: string | null; status: string; type: string | null; place: string; start: string | null; end: string | null; problems: ProblemCode[];
}
interface SitePage { items: SiteRow[]; total: number; page: number; size: number; statuses: Record<string, number> }

const PROBLEMS: Record<ProblemCode, string> = { DELAY: 'Fin dépassée', MONEY: 'Payé plus qu\'encaissé', OVER: 'Quantité dépassée', TICKETS: 'Signalements ouverts', ENTRIES: 'Saisies à vérifier' };
const KEYS = ['status', 'problem', 'type'];
const API = '/api/sites';

/** The problems of a chantier in one status: colour, icon and words. « — » is not written: it would say « no problem » to who may not read them all. */
export function problemLook(codes: string): StatusLook {
  const words = codes.split(',').map(c => PROBLEMS[c as ProblemCode]);
  const label = words.length > 1 ? `${words[0]} + ${words.length - 1}` : words[0];
  return codes.includes('DELAY') || codes.includes('MONEY') || codes.includes('OVER')
    ? { label, icon: 'pi-exclamation-triangle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' }
    : { label, icon: 'pi-clock', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' };
}

/** T73 (docs/modules/project/page-du-chantier.md, PC7): the chantiers, the ones with a problem first. A click opens the page of the chantier. */
@Component({
  selector: 'app-sites',
  imports: [ButtonComponent, FilterBarComponent, GridComponent, PageComponent, SiteFormComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Chantiers" sub="Ceux qui ont un problème d'abord.">
      @if (canWrite()) { <hydra-button action label="Nouveau chantier" icon="add" kind="main" (press)="form().openCreate()" /> }
      <div class="stack">
        <hydra-filter-bar listKey="sites" [query]="query()" [filters]="filters" [counts]="{ status: statuses() }" [total]="total()" searchPlaceholder="Nom, code, client, lieu"
                          [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()" [filtered]="filtered()"
                    [statusVisual]="look" [emptyText]="filtered() ? 'Aucun chantier pour ces filtres.' : 'Aucun chantier pour le moment.'"
                    (rowClick)="open($any($event).id)" (pageChange)="go({ ...query(), page: $event })" (retry)="load()" (clearFilters)="go(clear())" />
      </div>
      <app-site-form (saved)="open($event.id)" />
    </hydra-page>
  `,
  styles: `.stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }`,
})
export class SitesComponent implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly projects = inject(ProjectService);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly form = viewChild.required(SiteFormComponent);

  protected readonly columns: GridColumn[] = [
    { key: 'name', label: 'Chantier', sub: 'about' }, { key: 'problem', label: 'Problèmes', kind: 'status', card: 'state' }, { key: 'place', label: 'Lieu' },
    { key: 'typeText', label: 'Type' }, { key: 'end', label: 'Fin prévue', kind: 'date' }, { key: 'status', label: 'État', kind: 'status' },
  ];
  protected readonly filters: FilterDef[] = [
    { key: 'status', label: 'État', icon: 'pi-flag', kind: 'select', options: [{ value: 'ACTIF', label: 'En cours' }, { value: 'CLOTURE', label: 'Clôturés' }] },
    { key: 'problem', label: 'Problème', icon: 'pi-exclamation-triangle', kind: 'select',
      options: [{ value: 'ANY', label: 'Avec un problème' }, ...Object.entries(PROBLEMS).map(([value, label]) => ({ value, label }))] },
    { key: 'type', label: 'Type', icon: 'pi-tag', kind: 'select', options: Object.entries(PROJECT_TYPE_LABELS).map(([value, label]) => ({ value, label })) },
  ];
  protected readonly canWrite = computed(() => this.auth.can(PERM.PROJECT_WRITE));
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly clear = () => cleared(this.query());
  protected readonly rows = signal<Record<string, unknown>[]>([]);
  protected readonly statuses = signal<Record<string, number>>({});
  protected readonly total = signal(0);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  private pending: Subscription | null = null;

  protected readonly look = (s: string): StatusLook => {
    if (s !== 'ACTIF' && s !== 'CLOTURE') return problemLook(s);
    const v = statusVisual(s);
    return s === 'ACTIF' ? { label: v.label, icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' } : { label: v.label, icon: 'pi-history', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' };
  };

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => { this.query.set(fromParams(p, KEYS)); this.load(); });
  }

  /** « /projects?edit=<id> » opens the form of this chantier (old links). */
  ngOnInit(): void {
    if (this.route.snapshot.queryParamMap.has('creer') && this.canWrite()) setTimeout(() => this.form().openCreate());   // « Mise en route » (T454)
    const id = this.route.snapshot.queryParamMap.get('edit');
    if (id && this.canWrite()) this.projects.get(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: p => this.form().openEdit(p), error: () => undefined });
  }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) }); }

  protected open(id: string): void { void this.router.navigate(['/projects', id]); }

  protected load(): void {
    this.pending?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.pending = this.http.get<SitePage>(API, { params: toApiParams(this.query()) }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: p => {
        this.rows.set(p.items.map(s => ({ ...s, about: [s.code, s.client].filter(Boolean).join(' · '), typeText: s.type ? PROJECT_TYPE_LABELS[s.type] ?? 'Autre' : '', problem: s.problems.join(',') })));
        this.statuses.set(p.statuses); this.total.set(p.total); this.loading.set(false);
      },
      error: () => { this.rows.set([]); this.total.set(0); this.error.set(true); this.loading.set(false); },
    });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.http.get(API + '/export', { params: toApiParams(this.query(), false), responseType: 'blob' }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'chantiers.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
