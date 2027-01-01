import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { SelectModule } from 'primeng/select';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { CostService } from '@app/core/services/cost.service';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ProjectService } from '@app/core/services/project.service';
import { localDay } from '@app/core/models/payable.model';
import { COST_NATURES, CostSummary, LotRow, costStateLook, marketLook, placeLabel } from '@app/core/models/cost.model';
import { LoadErrorComponent } from '@app/shared/load-error.component';
import { moneyCell } from '@app/shared/list/grid.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const LAST_PROJECT = 'hydra.costs.lastProject';

/**
 * V1.7 (D147) — « Coûts par lot »: one chantier, one row per lot: selling price, committed, done, paid. A click on a row
 * opens its expenses. « Marché » is the selling price of the bordereau, never shown as a cost budget.
 */
@Component({
    selector: 'app-costs',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [LoadingComponent, PageComponent, ButtonComponent, FormsModule, SelectModule, LoadErrorComponent],
    template: `
    <hydra-page class="costs" title="Coûts par lot" sub="Ce que chaque lot a déjà coûté. Cliquez sur une ligne pour voir ses dépenses.">
      <div class="bar">
        <p-select [options]="projects()" optionLabel="name" optionValue="id" [ngModel]="projectId()" (ngModelChange)="go($event, nature())"
                  ariaLabel="Chantier" placeholder="Choisir un chantier" [filter]="true" styleClass="flt" />
        <p-select [options]="natures" optionLabel="label" optionValue="value" [ngModel]="nature()" (ngModelChange)="go(projectId(), $event)"
                  ariaLabel="Nature" placeholder="Toutes les natures" [showClear]="true" styleClass="flt" />
        @if (mayMargin && projectId()) { <hydra-button label="Marge par prix" icon="taxes" [params]="{ projectId: projectId() }" link="/couts/marge" /> }
        <hydra-button label="Exporter Excel" icon="export" [busy]="exporting()" [disabled]="!summary()" why="Les coûts ne sont pas encore affichés." (press)="exportExcel()" />
      </div>

      @if (error()) {
        <app-load-error (retry)="load()" />
      } @else if (!projectId()) {
        <p class="empty">Choisissez un chantier pour voir ses coûts.</p>
      } @else {
      @if (summary(); as s) {
        @if (s.toAssign > 0) {
          <div class="todo">
            <span><i class="pi pi-exclamation-circle" aria-hidden="true"></i>
              <strong>{{ s.toAssign }} dépense{{ s.toAssign > 1 ? 's' : '' }} à imputer</strong> ({{ money(s.toAssignAmount) }} TND)</span>
            <hydra-button label="Imputer maintenant" icon="sign" kind="main" [params]="{ projectId: s.projectId, place: 'TODO' }" link="/couts/depenses" />
          </div>
        }
        <dl class="kpis">
          @if (market()) { <div><dt>Marché HT</dt><dd>{{ money(s.total.market) }}</dd><small>prix de vente</small></div> }
          <div><dt>Engagé</dt><dd>{{ money(s.total.committed) }}</dd><small>commandes et achats sans commande</small></div>
          <div><dt>Réalisé</dt><dd>{{ money(s.total.cost) }}</dd><small>factures et paiements sans facture</small></div>
          <div><dt>Payé</dt><dd>{{ money(s.total.paid) }}</dd><small>part du réalisé déjà payée</small></div>
          @if (s.assignedPercent != null) {
            <div><dt>Réalisé imputé</dt><dd>{{ s.assignedPercent }} %</dd>
              @if (market()) { <small>dont {{ s.articlePercent }} % à un article</small> }</div>
          }
        </dl>
        @if (!s.hasBordereau && s.projectKind !== 'SIEGE') {
          <p class="note"><i class="pi pi-info-circle" aria-hidden="true"></i> Ce chantier n'a pas de bordereau actif : les dépenses
            se classent par nature. Les lots apparaissent dès qu'un bordereau est activé.</p>
        }
        @if (s.unpricedOrders > 0) {
          <p class="note"><i class="pi pi-info-circle" aria-hidden="true"></i> {{ s.unpricedOrders }} {{ s.unpricedOrders > 1 ? 'bons' : 'bon' }} de commande sans prix :
            l'engagé est plus bas que la réalité.</p>
        }
        <div class="wrap" [class.busy]="loading()">
          <table>
            <thead><tr><th>Lot</th>
              @if (market()) { <th class="num">Marché HT</th> }
              <th class="num">Engagé</th><th class="num">Réalisé</th><th class="num">Payé</th>
              @if (market()) { <th class="num">Marché − engagé</th><th>Situation</th> }
              <th class="num">Documents</th></tr></thead>
            <tbody>
              @for (r of s.rows; track r.place + r.lot) {
                <tr tabindex="0" (click)="open(s, r)" (keydown.enter)="open(s, r)">
                  <td>
                    @if (r.place === 'TODO') {
                      <span class="chip" [style.--c]="todo.color" [style.--s]="todo.soft"><i class="pi" [class]="todo.icon" aria-hidden="true"></i> {{ todo.label }}</span>
                    } @else { {{ label(r) }} @if (r.place === 'LOT' && r.market == null) { <small>(absent du bordereau actif)</small> } }
                  </td>
                  @if (market()) { <td class="num" data-label="Marché HT">{{ money(r.market) }}</td> }
                  <td class="num" data-label="Engagé">{{ money(r.committed) }}</td><td class="num" data-label="Réalisé">{{ money(r.cost) }}</td><td class="num" data-label="Payé">{{ money(r.paid) }}</td>
                  @if (market()) {
                    <td class="num" data-label="Marché − engagé">{{ money(r.marketLeft) }}</td>
                    <td>
                      @if (look(r.committedPercent); as k) {
                        <span class="chip" [style.--c]="k.color" [style.--s]="k.soft"><i class="pi" [class]="k.icon" aria-hidden="true"></i> {{ r.committedPercent }} % · {{ k.label }}</span>
                      }
                    </td>
                  }
                  <td class="num" data-label="Documents">{{ r.documents }}</td>
                </tr>
              } @empty { <tr><td colspan="8" class="empty">Aucune dépense pour ce choix.</td></tr> }
            </tbody>
            @if (s.rows.length) {
              <tfoot><tr><td>Total</td>
                @if (market()) { <td class="num" data-label="Marché HT">{{ money(s.total.market) }}</td> }
                <td class="num" data-label="Engagé">{{ money(s.total.committed) }}</td><td class="num" data-label="Réalisé">{{ money(s.total.cost) }}</td><td class="num" data-label="Payé">{{ money(s.total.paid) }}</td>
                @if (market()) { <td class="num" data-label="Marché − engagé">{{ money(s.total.marketLeft) }}</td><td></td> }
                <td class="num" data-label="Documents">{{ s.total.documents }}</td></tr></tfoot>
            }
          </table>
        </div>
        <p class="legend">Montants hors TVA. Un paiement sans facture compte pour son montant entier : sa TVA n'est pas connue.</p>
      } @else if (loading()) { <hydra-loading shape="page" /> }
      }
    </hydra-page>
  `,
    styles: [`
    .costs { display: flex; flex-direction: column; gap: 14px; }
    header p, .legend { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text); }
    .legend { font-size: var(--hy-text-s); }
    .bar { display: flex; gap: 10px; flex-wrap: wrap; }
    .bar button { margin-inline-start: auto; }
    :host ::ng-deep .flt { min-width: min(220px, 100%); max-width: 100%; }
    .todo { display: flex; justify-content: space-between; align-items: center; gap: var(--hy-3); flex-wrap: wrap; padding: var(--hy-3) 14px;
            background: var(--hy-wait-soft); border: 1px solid var(--hy-wait); border-radius: var(--hy-r); color: var(--hy-wait); }
    .todo a { text-decoration: none; }
    .kpis { display: flex; flex-wrap: wrap; gap: var(--hy-3); margin: 0; }
    .kpis div { flex: 1 1 min(170px, 42%); min-width: min-content; background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); padding: var(--hy-3) 14px; }
    .kpis dt { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .kpis dd { margin: 2px 0; font-size: var(--hy-title); font-weight: 800; font-variant-numeric: tabular-nums; }
    .kpis small, td small { color: var(--hy-ink-2); }
    .note { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text); }
    .wrap { background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); overflow: auto; }
    .wrap.busy { opacity: .6; }
    table { width: 100%; border-collapse: collapse; font-size: var(--hy-text); }
    th { background: var(--hy-ground); color: var(--hy-ink-2); font-size: var(--hy-text-s); text-transform: uppercase; text-align: start; padding: 10px 14px; white-space: nowrap; }
    td { padding: 11px 14px; border-top: 1px solid var(--hy-line); }
    .num { text-align: end; font-variant-numeric: tabular-nums; white-space: nowrap; }
    tbody tr { cursor: pointer; }
    tbody tr:hover td, tbody tr:focus td { background: var(--hy-ground); }
    tfoot td { font-weight: 800; border-top: 2px solid var(--hy-line); }
    .chip { display: inline-flex; align-items: center; gap: 5px; padding: 3px 10px; border-radius: 999px; font-size: var(--hy-text-s);
            font-weight: 700; background: var(--s); color: var(--c); white-space: nowrap; }
    @media (max-width: 700px) { /* a lot is a card: nothing slides sideways */
      .kpis dd { font-size: var(--hy-text-l); }
      .wrap { overflow: visible; }
      thead { display: none; }
      table, tbody, tfoot, tr, td { display: block; }
      tr { padding: var(--hy-3) var(--hy-4); border-top: 1px solid var(--hy-line); }
      tbody tr:first-child { border-top: 0; }
      td { padding: 0; border: 0; }
      td:first-child { padding-bottom: var(--hy-1); font-weight: 700; }
      td[data-label] { display: flex; flex-wrap: wrap; justify-content: space-between; gap: var(--hy-3); padding: 2px 0; }
      td[data-label]::before { content: attr(data-label); color: var(--hy-ink-2); font-weight: 400; }
      tfoot td { border: 0; }
    }
    .empty { text-align: center; color: var(--hy-ink-2); padding: 32px var(--hy-4); margin: 0; }
  `]
})
export class CostsComponent {
  private costs = inject(CostService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private msgs = inject(MessageService);
  private destroyRef = inject(DestroyRef);

  readonly mayMargin = inject(AuthService).can(PERM.MARKET_READ);
  readonly natures = COST_NATURES;
  readonly money = moneyCell;
  readonly look = marketLook;
  readonly todo = costStateLook('TODO');
  readonly label = (r: LotRow) => placeLabel(r.place, r.lot);

  projects = signal<{ id: string; name: string }[]>([]);
  projectId = signal<string | null>(null);
  nature = signal<string | null>(null);
  summary = signal<CostSummary | null>(null);
  /** One nature against the whole selling price would mislead: the market columns need every nature. */
  market = computed(() => !!this.summary()?.hasBordereau && !this.nature());
  loading = signal(false);
  error = signal(false);
  exporting = signal(false);
  private pending: Subscription | null = null;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.projectId.set(p.get('projectId'));
      this.nature.set(p.get('nature'));
      this.load();
    });
    inject(ProjectService).moneyCarriers().pipe(takeUntilDestroyed()).subscribe({
      next: list => {
        this.projects.set(list);
        if (this.projectId()) return;
        const last = localStorage.getItem(LAST_PROJECT);
        const first = list.find(p => p.id === last) ?? list.find(p => p.kind !== 'SIEGE') ?? list[0];
        if (first) this.go(first.id, null, true);
      },
      error: () => this.error.set(true),
    });
  }

  go(projectId: string | null, nature: string | null, replace = false): void {
    if (projectId) localStorage.setItem(LAST_PROJECT, projectId);
    void this.router.navigate([], { relativeTo: this.route, queryParams: { projectId, nature }, replaceUrl: replace });
  }

  load(): void {
    this.pending?.unsubscribe();
    this.error.set(false);
    if (!this.projectId()) return;
    this.loading.set(true);
    this.pending = this.costs.summary(this.params()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: s => { this.summary.set(s); this.loading.set(false); },
      error: () => { this.summary.set(null); this.error.set(true); this.loading.set(false); },
    });
  }

  open(s: CostSummary, r: LotRow): void {
    void this.router.navigate(['/couts/depenses'], {
      queryParams: { projectId: s.projectId, place: r.place, lot: r.lot, nature: this.nature() },
    });
  }

  exportExcel(): void {
    this.exporting.set(true);
    this.costs.exportSummary(this.params()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `couts-par-lot-${localDay(new Date())}.xlsx`);
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => {
        this.exporting.set(false);
        this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' });
      },
    });
  }

  private params(): Record<string, string> {
    const nature = this.nature();
    return { projectId: this.projectId() ?? '', ...(nature ? { nature } : {}) };
  }
}
