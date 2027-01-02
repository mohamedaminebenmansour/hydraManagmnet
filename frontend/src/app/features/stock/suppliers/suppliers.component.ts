import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { map, tap } from 'rxjs';
import { PartyService } from '@app/core/services/party.service';
import { SupplierNewComponent } from '@app/shared/party/supplier-new.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ProjectService } from '@app/core/services/project.service';
import { qty, todayInTunis } from '@app/features/field/site-day-words';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListPage, listState } from '@app/shared/list/list-state';
import { dateText } from '@app/shared/forms/date-text';
import { moneyText } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';

/** Mirrors tn.hydra.purchase.supplier.SupplierQuery.Row. */
export interface SupplierRow {
  supplierId: string; supplier: string; phone: string | null; orders: number; ordered: number; judged: number; late: number; lines: number; refused: number; compared: number; up: number; most: number | null; mostItem: string | null;
}
interface Page extends ListPage<SupplierRow> { from: string; to: string; ordered: number }

/** « 2 sur 5 en retard », and never « 0 % » for somebody nobody could judge. */
export function onTime(r: Pick<SupplierRow, 'judged' | 'late'>): string { return !r.judged ? 'Pas de date promise' : r.late ? `${r.late} sur ${r.judged} en retard` : r.judged > 1 ? `Les ${r.judged} à l'heure` : 'À l\'heure'; }
export function refusals(r: Pick<SupplierRow, 'lines' | 'refused'>): string { return !r.lines ? 'Rien reçu' : r.refused ? `${r.refused} ligne${r.refused > 1 ? 's' : ''} sur ${r.lines}` : 'Aucun'; }
export function prices(r: Pick<SupplierRow, 'compared' | 'up' | 'most'>): string { return !r.compared ? 'Rien à comparer' : !r.up ? 'Aucune hausse' : `${r.up} en hausse, jusqu'à +${qty(r.most ?? 0)} %`; }

/** T247 « Nos fournisseurs » (docs/modules/purchase/fournisseurs.md): read before choosing whom to call, or before asking for a better price. */
@Component({
  selector: 'app-suppliers',
  imports: [ButtonComponent, FilterBarComponent, GridComponent, PageComponent, SupplierNewComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Nos fournisseurs" sub="À l'heure ou en retard, refusé, plus cher : ce que disent vos commandes et vos réceptions.">
      @if (creates()) { <hydra-button action label="Nouveau fournisseur" icon="add" kind="main" (press)="fresh.start('')" /> }
      <section class="stack">
        @if (made()) { <p role="status"><strong>{{ made() }}</strong> est créé. Il sera dans cette liste à sa première commande. <hydra-button label="Lui commander" icon="buy" kind="quiet" link="/stock/commandes/new" /></p> }
        <hydra-filter-bar listKey="stock-suppliers" [query]="list.query()" [filters]="filters()" [total]="list.total()" [defaultViews]="views" searchPlaceholder="Fournisseur…"
                          [exporting]="list.exporting()" (queryChange)="list.go($event)" (exportClick)="list.excel()" />
        @if (last(); as p) { <p>Du {{ day(p.from) }} au {{ day(p.to) }} : <strong>{{ money(p.ordered) }} TND HT</strong> commandés.</p> }
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="list.total()" [page]="list.query().page" [size]="list.query().size" [loading]="list.loading()" [error]="list.error()" [filtered]="list.filtered()"
                    (clearFilters)="list.clear()" emptyText="Aucune commande ni réception sur cette période." (rowClick)="orders($event)" (pageChange)="list.toPage($event)" (retry)="list.load()" />
      </section>
      <app-supplier-new #fresh (made)="made.set($event.label)" />
    </hydra-page>
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    p { margin: 0; color: var(--hy-ink-2); }
    strong { color: var(--hy-ink); }
  `,
})
export class SuppliersComponent {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  /** T437: the same right as in the order and the invoice. */
  protected readonly creates = toSignal(inject(PartyService).rights().pipe(map(r => r.creates), takeUntilDestroyed()), { initialValue: false });
  protected readonly made = signal('');
  protected readonly day = dateText;
  protected readonly money = moneyText;
  protected readonly last = signal<Page | null>(null);
  private readonly sites = signal<{ value: string; label: string }[]>([]);
  protected readonly list = listState<SupplierRow>(['from', 'to', 'projectId', 'fact'], params => this.http.get<Page>('/api/purchase-orders/suppliers', { params }).pipe(tap(p => this.last.set(p))),
    { read: params => this.http.get('/api/purchase-orders/suppliers/export', { params, responseType: 'blob' }), name: 'nos-fournisseurs' });
  protected readonly views: ListView[] = [{ name: 'Cette année', params: { from: `${todayInTunis().slice(0, 4)}-01-01` } }, { name: 'En retard', params: { fact: 'LATE' } }, { name: 'Prix en hausse', params: { fact: 'DEARER' } }];
  protected readonly columns: GridColumn[] = [
    { key: 'supplier', label: 'Fournisseur', sub: 'phone', card: 'title' }, { key: 'time', label: 'Livraisons', sub: 'many' }, { key: 'refusal', label: 'Refusé à l\'arrivée' }, { key: 'price', label: 'Prix', sub: 'mostItem' },
    { key: 'ordered', label: 'Commandé HT', kind: 'money', card: 'amount' },
  ];
  protected readonly rows = computed(() => this.list.items().map(r => ({ ...r, time: onTime(r), many: `${r.orders} commande${r.orders > 1 ? 's' : ''}`, refusal: refusals(r), price: prices(r) }) as unknown as Record<string, unknown>));
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'from', label: 'Du', icon: 'pi-calendar', kind: 'date' }, { key: 'to', label: 'Au', icon: 'pi-calendar', kind: 'date' },
    { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: this.sites() },
    { key: 'fact', label: 'À regarder', icon: 'pi-filter', kind: 'select', options: [{ value: 'LATE', label: 'En retard' }, { value: 'REFUSED', label: 'Avec un refus' }, { value: 'DEARER', label: 'Prix en hausse' }] },
  ]);

  constructor() {
    inject(ProjectService).options().pipe(takeUntilDestroyed()).subscribe({ next: o => this.sites.set((o ?? []).map(p => ({ value: p.id, label: p.name }))), error: () => this.sites.set([]) });
  }

  protected orders(r: Record<string, unknown>): void { void this.router.navigate(['/stock/commandes'], { queryParams: { q: r['supplier'] } }); }
}
