import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { OrderLookComponent } from '@app/features/stock/order/order-look.component';
import { DecisionsComponent } from '@app/shared/approval/decisions.component';
import { GridColumn, GridComponent, StatusLook } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams } from '@app/shared/list/list-query';
import {
  ACTION_TYPE_LABELS, ActionFamily, MyAction, MyActionTab, MyActionsService, actionTarget,
} from '@app/core/services/my-actions.service';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { IconComponent } from '@app/shared/ui/icon.component';
import type { IconName } from '@app/shared/ui/icons';
import { PageComponent } from '@app/shared/ui/page.component';

const TABS: { key: MyActionTab; label: string; icon: string }[] = [
  { key: 'TODO', label: 'À faire', icon: 'pi-inbox' },
  { key: 'LATE', label: 'En retard', icon: 'pi-clock' },
  { key: 'DONE', label: 'Fait', icon: 'pi-check' },
];

const STATE_LOOK: Record<string, StatusLook> = {
  TODO: { label: 'À faire', icon: 'pi-hourglass', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  LATE: { label: 'En retard', icon: 'pi-clock', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  DONE: { label: 'Visé', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  REJECTED: { label: 'Refusé', icon: 'pi-times-circle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  SKIPPED: { label: 'Annulé', icon: 'pi-ban', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
};

/** Line state shown in the « État » column. */
export function actionState(a: Pick<MyAction, 'stepStatus' | 'late'>): string {
  if (a.stepStatus === 'PENDING') return a.late ? 'LATE' : 'TODO';
  return a.stepStatus === 'REJECTED' ? 'REJECTED' : a.stepStatus === 'SKIPPED' ? 'SKIPPED' : 'DONE';
}

export function tabFrom(raw: string | null): MyActionTab {
  return raw === 'LATE' || raw === 'DONE' ? raw : 'TODO';
}

/** T289: the words above the list; the numbers come from the server. */
const FAMILIES: Record<string, { label: string; icon: IconName }> = {
  PROBLEM: { label: 'Problèmes', icon: 'problem' }, VOICE: { label: 'Voix', icon: 'voice' }, NEED: { label: 'Demandes', icon: 'stock' }, ENTRY: { label: 'Saisies', icon: 'photo' },
  ORDER: { label: 'Commandes', icon: 'buy' }, MONEY: { label: 'Argent', icon: 'money' },
};

/** The approvals decided above the list, by family. */
const DECIDED_IN: Record<string, string> = { MONEY: 'CASH_MOVEMENT', ORDER: 'PURCHASE_ORDER' };

const DECIDED = ['CASH_MOVEMENT', 'PURCHASE_ORDER'];

const AMOUNT = new Intl.NumberFormat('fr-FR', { minimumFractionDigits: 3, maximumFractionDigits: 3 });

/**
 * F7 « Mes actions » (doc 36 NOT-B, FRONT-FOUNDATION §2): everyone's worklist — what waits for my visa, what is
 * late, what I did. An action leaves the list as soon as anyone authorised does it (NOT-D). 1 click on a line opens
 * the document's visa page (Viser / Rejeter).
 */
@Component({
    selector: 'app-my-actions',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [PageComponent, DecisionsComponent, OrderLookComponent, FilterBarComponent, GridComponent, IconComponent],
    template: `
    <hydra-page class="my-actions" title="Mes actions" sub="Ce qui attend votre décision : problèmes, voix, demandes, saisies, commandes et argent. Le reste de votre journée est sur l'Accueil. Une action disparaît dès qu'une personne autorisée l'a faite.">

      <div class="tabs" role="tablist" aria-label="Onglets de Mes actions">
        @for (t of tabs; track t.key) {
          <button type="button" role="tab" class="tab" [class.on]="tab() === t.key"
                  [attr.aria-selected]="tab() === t.key" (click)="toTab(t.key)">
            <i class="pi" [class]="t.icon" aria-hidden="true"></i> {{ t.label }}
            <span class="n" [class.warn]="t.key === 'LATE' && shown()[t.key] > 0">{{ shown()[t.key] }}</span>
          </button>
        }
      </div>

      @if (families().length > 1 || family()) {
        <div class="tabs" role="group" aria-label="Montrer seulement">
          <button type="button" class="tab" [class.on]="!family()" [attr.aria-pressed]="!family()" (click)="toFamily('')">Tout</button>
          @for (f of families(); track f.code) {
            <button type="button" class="tab" [class.on]="family() === f.code" [attr.aria-pressed]="family() === f.code" (click)="toFamily(f.code)">
              <hydra-icon [name]="f.icon" /> {{ f.label }} <span class="n" [class.warn]="f.late > 0">{{ f.count }}</span>&ngsp;
              @if (f.late) { <span class="late">dont {{ f.late }} en retard</span> }
            </button>
          }
        </div>
      }

      <hydra-filter-bar listKey="my-actions" [query]="query()" [filters]="filters" [total]="total() + above().total"
                        searchPlaceholder="Document, chantier ou étape…" [exporting]="exporting()" (exportClick)="exportExcel()" (queryChange)="go($event)" />

      @if (decides()) { <app-decisions [type]="decisionType()" (waiting)="decided.set($event)"><ng-template let-id><app-order-look [id]="id" /></ng-template></app-decisions> }

      @if (lists()) {
        @if (above().total) { <h2>Le reste</h2> }
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page"
                    [size]="query().size" [loading]="loading()" [error]="error()" [statusVisual]="look"
                    [emptyText]="emptyText()" (rowClick)="open($event)" (pageChange)="toPage($event)"
                    (retry)="load(query(), tab())" />
      }
    </hydra-page>
  `,
    styles: [`
    .my-actions { display: flex; flex-direction: column; gap: var(--hy-4); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    .head h1 i { color: var(--hy-wait); }
    .tabs { display: flex; gap: var(--hy-2); flex-wrap: wrap; }
    .tab { display: inline-flex; align-items: center; gap: var(--hy-2); padding: var(--hy-2) 14px; border-radius: 999px;
           border: 1px solid var(--hy-line); background: var(--hy-surface); color: var(--hy-ink); font: inherit; font-weight: 600; cursor: pointer; }
    .tab.on { background: var(--hy-ink); color: var(--hy-on-brand); border-color: var(--hy-ink); }
    .tab:focus-visible { outline: 2px solid var(--hy-brand); outline-offset: 2px; }
    .n { min-width: 22px; padding: 0 6px; border-radius: 999px; background: var(--hy-line); color: var(--hy-ink); font-size: var(--hy-text-s); text-align: center; }
    .tab.on .n { background: var(--hy-surface); }
    .late { font-size: var(--hy-text-s); font-weight: 400; }
    .n.warn { background: var(--hy-bad); color: var(--hy-on-brand); }
  `]
})
export class MyActionsComponent {
  private svc = inject(MyActionsService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private auth = inject(AuthService);
  private destroyRef = inject(DestroyRef);

  readonly tabs = TABS;
  readonly look = (s: string): StatusLook => STATE_LOOK[s] ?? STATE_LOOK['TODO'];
  readonly columns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' },
    { key: 'subjectLabel', label: 'De quoi' },
    { key: 'typeLabel', label: 'Type' },
    { key: 'amountText', label: 'Montant (TND)', kind: 'mono' },
    { key: 'projectName', label: 'Chantier' },
    { key: 'stepName', label: 'Étape' },
    { key: 'since', label: 'Depuis le', kind: 'date' },
  ];
  readonly filters: FilterDef[] = [
    { key: 'type', label: 'Type', icon: 'pi-tag', kind: 'select',
      options: Object.entries(ACTION_TYPE_LABELS).map(([value, label]) => ({ value, label })) },
  ];

  tab = signal<MyActionTab>('TODO');
  query = signal<ListQuery>(emptyQuery());
  rows = signal<Record<string, unknown>[]>([]);
  total = signal(0);
  counts = signal<Record<MyActionTab, number>>({ TODO: 0, LATE: 0, DONE: 0 });
  /** T69: payments and orders are decided above the list. With a search, or on another tab, the list shows everything as before. */
  readonly decided = signal<{ total: number; late: number } | null>(null);
  readonly kind = computed(() => this.query().f['type']?.[0] ?? '');
  readonly family = computed(() => this.query().f['family']?.[0] ?? '');
  readonly decisionType = computed(() => this.kind() || DECIDED_IN[this.family()] || '');
  readonly decides = computed(() => this.tab() === 'TODO' && !this.query().q && (!this.kind() || DECIDED.includes(this.kind())) && (!this.family() || !!DECIDED_IN[this.family()]));
  private readonly found = signal<ActionFamily[]>([]);
  /** The families that have a line, and the one that is open even when it is empty now. */
  readonly families = computed(() => Object.entries(FAMILIES).map(([code, w]) => ({ ...w, ...(this.found().find(f => f.code === code) ?? { code, count: 0, late: 0 }) }))
    .filter(f => f.count > 0 || f.code === this.family()));
  readonly exporting = signal(false);
  readonly above = computed(() => (this.decides() ? this.decided() : null) ?? { total: 0, late: 0 });
  readonly shown = computed(() => {
    const c = this.counts(), d = this.above();
    return { TODO: c.TODO + d.total, LATE: c.LATE + d.late, DONE: c.DONE };
  });
  /** The list below: always when it has lines; empty, only when nothing is above either, never beside a failure or before the answer. */
  readonly lists = computed(() => !this.decides() || this.total() > 0 || this.error() || this.decided()?.total === 0);
  loading = signal(true);
  error = signal(false);

  private pending: Subscription | null = null;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const q = fromParams(p, ['type', 'family']);
      const t = tabFrom(p.get('tab'));
      this.query.set(q);
      this.tab.set(t);
      this.load(q, t);
    });
  }

  emptyText(): string {
    return this.tab() === 'DONE' ? 'Aucune action faite pour le moment.' : 'Rien à faire. Tout est à jour.';
  }

  go(q: ListQuery, tab: MyActionTab = this.tab()): void {
    const params = toParams(q);
    if (tab !== 'TODO') params['tab'] = tab;
    void this.router.navigate([], { relativeTo: this.route, queryParams: params });
  }

  toTab(tab: MyActionTab): void {
    this.go({ ...this.query(), page: 0 }, tab);
  }

  /** One family at a time; the kind chosen before would leave the list empty. */
  toFamily(code: string): void {
    const f = { ...this.query().f };
    delete f['type'];
    delete f['family'];
    this.go({ ...this.query(), page: 0, f: code ? { ...f, family: [code] } : f });
  }

  exportExcel(): void {
    this.exporting.set(true);
    this.svc.export({ ...toApiParams(this.query(), false), tab: this.tab() }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'mes-actions.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => this.exporting.set(false),
    });
  }

  toPage(page: number): void {
    this.go({ ...this.query(), page });
  }

  load(q: ListQuery, tab: MyActionTab): void {
    this.pending?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    const params = toApiParams(q);
    params['tab'] = tab;
    if (this.decides()) params['others'] = 'true';
    this.pending = this.svc.list(params).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: page => {
        this.rows.set(page.items.map(a => ({
          ...a,
          state: actionState(a),
          typeLabel: ACTION_TYPE_LABELS[a.subjectType] ?? a.templateName,
          subjectLabel: a.subjectLabel || a.templateName,
          amountText: a.subjectAmount == null ? '—' : AMOUNT.format(a.subjectAmount),
          since: tab === 'DONE' ? a.completedAt : a.startedAt,
        }) as unknown as Record<string, unknown>));
        this.found.set(page.families ?? []);
        this.total.set(page.total);
        this.counts.set({ TODO: page.todo, LATE: page.late, DONE: page.done });
        this.loading.set(false);
      },
      error: () => {
        this.rows.set([]);
        this.total.set(0);
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  open(row: Record<string, unknown>): void {
    const a = row as unknown as MyAction;
    const [link, queryParams] = actionTarget(a, p => this.auth.can(p));
    void this.router.navigate(link, { queryParams });
  }
}
