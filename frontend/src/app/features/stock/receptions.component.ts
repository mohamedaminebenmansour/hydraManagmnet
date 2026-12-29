import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { blStatusVisual } from '@app/core/models/stock.model';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ProjectService } from '@app/core/services/project.service';
import { dateText } from '@app/shared/forms/date-text';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { PageComponent } from '@app/shared/ui/page.component';

/** Mirrors tn.hydra.purchase.ReceptionQuery. */
interface ReceptionPage { items: Record<string, unknown>[]; total: number; statuses: Record<string, number> }
export interface ExpectedOrder { id: string; order: string | null; supplierName: string | null; projectName: string; expectedAt: string; late: number }
interface Waiting { items: ExpectedOrder[]; total: number }

const API = '/api/receptions';
const KEYS = ['status', 'projectId', 'from', 'to', 'todo'];
const TODO: Record<string, string> = { CONFIRM: 'À confirmer', GAP: 'À réclamer', SURPLUS: 'En trop, à décider', BACK: 'À rendre' };

/** « Prévue aujourd'hui », « Prévue le 18/12/2026 » and the late mark. */
export function expectedLine(o: ExpectedOrder): { title: string; detail: string; late: string } {
  return {
    title: [o.supplierName ?? 'Fournisseur non choisi', o.order].filter(Boolean).join(' · '),
    detail: `${o.projectName} · ${o.late ? 'prévue le ' + dateText(o.expectedAt) : 'prévue aujourd\'hui'}`,
    late: o.late ? (o.late === 1 ? '1 jour de retard' : `${o.late} jours de retard`) : '',
  };
}

/** T74 (docs/modules/purchase/receptions.md): what should have arrived first, one press to receive it; then the receptions, on the shared list. */
@Component({
  selector: 'app-receptions',
  imports: [ButtonComponent, FilterBarComponent, GridComponent, ListRowComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Réceptions" sub="Ce qui est arrivé sur les chantiers, et ce qu'on attend.">
      @if (canReceive()) { <hydra-button action label="Nouvelle réception" icon="add" kind="main" link="/stock/receptions/new" /> }
      <div class="stack">
        @if (waiting(); as w) {
          @if (w.items.length) {
            <section aria-labelledby="rc-w">
              <h2 id="rc-w">À recevoir <small>{{ w.total }}</small></h2>
              <div class="card">
                @for (o of w.items; track o.id) {
                  @let l = line(o);
                  <hydra-list-row icon="delivery" [title]="l.title" [detail]="l.detail" [late]="l.late" link="/stock/receptions/new" [params]="{ bcId: o.id }" />
                }
              </div>
              @if (w.total > w.items.length && readsOrders()) {
                <hydra-button label="Voir toutes les livraisons attendues" icon="open" kind="quiet" link="/stock/commandes" [params]="{ toReceive: 'true' }" />
              }
            </section>
          }
        }
        <hydra-filter-bar listKey="receptions" [query]="query()" [filters]="filters()" [counts]="{ status: statuses() }" [total]="total()" searchPlaceholder="N° du bon, commande, fournisseur"
                          [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()" [filtered]="filtered()"
                    [statusVisual]="look" [emptyText]="filtered() ? 'Aucune réception pour ces filtres.' : 'Aucune réception pour le moment.'"
                    (rowClick)="open($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load()" (clearFilters)="go(clear())" />
      </div>
    </hydra-page>
  `,
  styles: `
    .stack, section { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); justify-items: stretch; }
    section { margin-bottom: var(--hy-3); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    h2 small { margin-inline-start: var(--hy-1); color: var(--hy-ink-2); font-size: var(--hy-text); }
    .card { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    section > hydra-button { justify-self: start; }
  `,
})
export class ReceptionsComponent {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly columns: GridColumn[] = [
    { key: 'receivedAt', label: 'Date', kind: 'date' }, { key: 'reference', label: 'N° du bon', kind: 'mono' }, { key: 'supplierName', label: 'Fournisseur' },
    { key: 'order', label: 'Commande', kind: 'mono' }, { key: 'projectName', label: 'Chantier', sub: 'locationName' }, { key: 'lines', label: 'Lignes', kind: 'num' },
    { key: 'todo', label: 'À faire' }, { key: 'status', label: 'État', kind: 'status' },
  ];
  protected readonly look = blStatusVisual;
  private readonly sites = signal<{ value: string; label: string }[]>([]);
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'status', label: 'État', icon: 'pi-tag', kind: 'select', options: [{ value: 'DRAFT', label: 'Brouillon' }, { value: 'POSTED', label: 'Réceptionné' }, { value: 'CANCELLED', label: 'Annulé' }] },
    { key: 'projectId', label: 'Chantier', icon: 'pi-briefcase', kind: 'select', options: this.sites() },
    { key: 'todo', label: 'À faire', icon: 'pi-clock', kind: 'select', options: [{ value: 'CONFIRM', label: 'À confirmer par nous' }, { value: 'GAP', label: 'À réclamer au fournisseur' },
      { value: 'SURPLUS', label: 'Livré en trop, à décider' }, { value: 'BACK', label: 'À rendre au fournisseur' }, { value: 'INVOICE', label: 'Sans facture validée' }] },
    { key: 'from', label: 'Du', icon: 'pi-calendar', kind: 'date' }, { key: 'to', label: 'Au', icon: 'pi-calendar', kind: 'date' },
  ]);
  protected readonly canReceive = computed(() => this.auth.can(PERM.STOCK_MOVE));
  protected readonly readsOrders = computed(() => this.auth.can(PERM.PURCHASE_READ));
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly clear = () => cleared(this.query());
  protected readonly waiting = signal<Waiting | null>(null);
  protected readonly rows = signal<Record<string, unknown>[]>([]);
  protected readonly statuses = signal<Record<string, number>>({});
  protected readonly total = signal(0);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  protected readonly line = expectedLine;
  private pending: Subscription | null = null;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => { this.query.set(fromParams(p, KEYS)); this.load(); });
    inject(ProjectService).moneyCarriers().pipe(takeUntilDestroyed()).subscribe({ next: l => this.sites.set(l.map(p => ({ value: p.id, label: p.name }))), error: () => this.sites.set([]) });
    // The list stays useful without it: an error here is silent, the home page counts the same deliveries.
    if (this.canReceive()) this.http.get<Waiting>(API + '/expected').pipe(takeUntilDestroyed()).subscribe({ next: w => this.waiting.set(w), error: () => this.waiting.set(null) });
  }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) }); }

  protected open(r: Record<string, unknown>): void { void this.router.navigate(['/stock/receptions', r['id']]); }

  protected load(): void {
    this.pending?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.pending = this.http.get<ReceptionPage>(API, { params: toApiParams(this.query()) }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: p => { this.rows.set(p.items.map(r => ({ ...r, todo: String(r['todo'] ?? '').split(',').map(t => TODO[t]).filter(Boolean).join(', ') || null }))); this.statuses.set(p.statuses); this.total.set(p.total); this.loading.set(false); },
      error: () => { this.rows.set([]); this.total.set(0); this.error.set(true); this.loading.set(false); },
    });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.http.get(API + '/export', { params: toApiParams(this.query(), false), responseType: 'blob' }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'receptions.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
