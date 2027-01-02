import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription, catchError, of } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ProjectService } from '@app/core/services/project.service';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { CheckApi, CheckLine, CheckPage, CheckSummary, checkLook } from './check.api';
import { CheckPanelComponent } from './check-panel.component';
import { CheckRulesComponent } from './check-rules.component';

const KEYS = ['status', 'projectId', 'period'];

/** « Deux preuves » (T38, D174): one question per control, two independent records side by side, and the gap. */
@Component({
  selector: 'app-checks',
  imports: [ButtonComponent, CheckPanelComponent, CheckRulesComponent, ErrorComponent, FilterBarComponent, GridComponent, MoneyComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Deux preuves" sub="Deux documents différents disent-ils la même chose ?">
      @if (canSettle) { <hydra-button action icon="settings" label="Régler les contrôles" (press)="rules.show()" /> }
      <div class="stack">
        @if (broken()) { <hydra-error text="Les contrôles ne peuvent pas être lus." (retry)="count()" /> }
        <div class="checks">
          @for (s of summaries(); track s.code) {
            <button type="button" [class.on]="s.code === code()" [attr.aria-pressed]="s.code === code()" (click)="choose(s.code)">
              <span>{{ s.question }}</span>
              @if (s.gaps > 0) { <strong class="bad"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> {{ s.gaps }} {{ s.gaps > 1 ? 'écarts' : 'écart' }}, <hydra-money [value]="s.gapTotal" [unit]="true" /></strong> }
              @else if (s.checked === s.noProof && s.checked > 0) { <strong class="wait"><i class="pi pi-question-circle" aria-hidden="true"></i> Pas de preuve</strong> }
              @else if (s.checked > 0) { <strong class="ok"><i class="pi pi-check-circle" aria-hidden="true"></i> D'accord</strong> }
              @else { <strong class="none">Rien à contrôler</strong> }
              <small>{{ s.checked }} {{ s.checked > 1 ? 'lignes regardées' : 'ligne regardée' }}@if (s.noProof > 0) {, {{ s.noProof }} sans preuve}@if (s.accepted > 0) {, {{ s.accepted }} {{ s.accepted > 1 ? 'acceptées' : 'acceptée' }} }</small>
              @if (s.olderGaps > 0) { <small class="bad">{{ s.olderGaps }} {{ s.olderGaps > 1 ? 'écarts plus anciens' : 'écart plus ancien' }} : choisissez « Tout l'historique ».</small> }
            </button>
          }
        </div>
        @if (ready() && !current()) { <p class="soft">Aucun contrôle n'est actif.</p> }
        @if (current(); as s) {
          <hydra-filter-bar listKey="checks" [query]="query()" [filters]="filters()" [counts]="counts()" [total]="page()?.total ?? 0"
                            searchPlaceholder="Livraison, contrat, tiers ou chantier…" [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" />
          <hydra-grid [columns]="columns()" [rows]="rows()" [total]="page()?.total ?? 0" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()"
                      [statusVisual]="look" [totals]="totals()" [emptyText]="emptyText()" (rowClick)="open($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load()" />
          <p class="soft">Règle : {{ s.rule }}</p>
          @if (s.followedBy) { <p class="soft">Suivi par {{ s.followedBy }}.</p> }
          @if (s.leftOut) { <p class="soft">{{ s.leftOut }}</p> }
        }
      </div>
    </hydra-page>
    <app-check-panel (changed)="count()" />
    <app-check-rules #rules (saved)="count()" />
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); }
    .checks { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(300px, 100%), 1fr)); gap: var(--hy-3); }
    .checks button { display: grid; align-content: start; gap: var(--hy-1); padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l);
      background: var(--hy-surface); color: var(--hy-ink); font: inherit; text-align: left; cursor: pointer; }
    .checks button:hover { border-color: var(--hy-field-line); }
    .checks button:focus-visible { outline: 3px solid var(--hy-focus); }
    .checks .on { border-color: var(--hy-brand); background: var(--hy-brand-soft); }
    .checks strong { font-size: var(--hy-text-l); }
    small, .soft, .none { color: var(--hy-ink-2); }
    small { font-size: var(--hy-text-s); }
    .bad { color: var(--hy-bad); }
    .wait { color: var(--hy-wait); }
    .ok i { color: var(--hy-ok); }
    p { margin: 0; }
  `,
})
export class ChecksComponent {
  private readonly api = inject(CheckApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly canSettle = inject(AuthService).can(PERM.ORG_SETTINGS);
  protected readonly look = checkLook;
  protected readonly summaries = signal<CheckSummary[]>([]);
  protected readonly ready = signal(false);
  protected readonly broken = signal(false);
  private readonly asked = signal<string | null>(null);
  /** The control of the address, else the first one with a gap, else the first one. */
  protected readonly current = computed(() => {
    const all = this.summaries();
    return all.find(s => s.code === this.asked()) ?? all.find(s => s.gaps > 0) ?? all[0] ?? null;
  });
  protected readonly code = computed(() => this.current()?.code ?? null);
  protected readonly columns = computed<GridColumn[]>(() => [
    { key: 'state', label: 'État', kind: 'status' }, { key: 'label', label: 'Objet', sub: 'who' }, { key: 'projectName', label: 'Chantier' },
    { key: 'amountA', label: this.current()?.sideA ?? '', kind: 'money' }, { key: 'amountB', label: this.current()?.sideB ?? '', kind: 'money' },
    { key: 'gap', label: 'Écart', kind: 'money' }, { key: 'since', label: 'Dernier paiement', kind: 'date' },
  ]);

  private readonly sites = toSignal(inject(ProjectService).carriers().pipe(catchError(() => of([]))), { initialValue: [] });
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'status', label: 'État', icon: 'pi-tag', kind: 'select', options: (['GAP', 'NO_PROOF', 'ACCEPTED', 'OK'] as const).map(c => ({ value: c, label: checkLook(c).label })) },
    { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: this.sites().map(p => ({ value: p.id, label: p.name })) },
    { key: 'period', label: 'Ce mois-ci', icon: 'pi-calendar', kind: 'select', options: [{ value: 'ALL', label: "Tout l'historique" }] },
  ]);

  protected readonly query = signal<ListQuery>(emptyQuery());
  private readonly all = computed(() => this.query().f['period']?.[0] === 'ALL');
  protected readonly page = signal<CheckPage | null>(null);
  protected readonly rows = computed(() => (this.page()?.items ?? []) as unknown as Record<string, unknown>[]);
  protected readonly counts = computed(() => ({ status: { GAP: this.page()?.gaps ?? 0, NO_PROOF: this.page()?.noProof ?? 0, ACCEPTED: this.page()?.accepted ?? 0, OK: this.page()?.ok ?? 0 } }));
  protected readonly totals = computed(() => this.page()?.gapTotal ? { gap: this.page()!.gapTotal } : null);
  protected readonly emptyText = computed(() => this.all() ? 'Aucune ligne.' : "Aucune ligne ce mois-ci. Choisissez « Tout l'historique » pour voir avant.");
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  private readonly panel = viewChild.required(CheckPanelComponent);
  private pending: Subscription | null = null;
  private counted: boolean | null = null;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.query.set(fromParams(p, KEYS));
      this.asked.set(p.get('controle'));
      // The counts only depend on the period: they are not asked again for each filter.
      if (this.counted === this.all() && this.summaries().length > 0) this.load();
      else this.count();
    });
  }

  protected go(q: ListQuery): void { this.navigate(q, this.code()); }

  protected choose(code: string): void { this.navigate({ ...this.query(), f: { ...this.query().f, status: [] }, page: 0 }, code); }

  private navigate(q: ListQuery, code: string | null): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams: { ...toParams(q), controle: code } });
  }

  protected count(): void {
    const all = this.all();
    this.broken.set(false);
    this.api.summaries(all).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: s => { if (all === this.all()) { this.counted = all; this.ready.set(true); this.summaries.set(s); this.load(); } },
      error: () => this.broken.set(true),
    });
  }

  protected load(): void {
    const code = this.code();
    this.pending?.unsubscribe();
    if (!code) { this.loading.set(false); return; }
    this.loading.set(true);
    this.error.set(false);
    this.pending = this.api.page(code, toApiParams(this.query())).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: () => { this.page.set(null); this.error.set(true); this.loading.set(false); },
    });
  }

  protected open(row: Record<string, unknown>): void { this.panel().show(this.code()!, row as unknown as CheckLine); }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(this.code()!, toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `deux-preuves-${new Date().toISOString().slice(0, 10)}.xlsx`);
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
