import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { tap } from 'rxjs';
import { ProjectService } from '@app/core/services/project.service';
import { qty, todayInTunis } from '@app/features/field/site-day-words';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent, StatusLook } from '@app/shared/list/grid.component';
import { ListPage, listState } from '@app/shared/list/list-state';
import { dateText } from '@app/shared/forms/date-text';
import { moneyText } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';

type State = 'FINE' | 'LAID_UNKNOWN' | 'NO_PRICE' | 'NEGATIVE';
interface Row {
  projectId: string | null; project: string | null; itemId: string; item: string; code: string | null; unit: string; inStore: number; withOthers: number; quantity: number; price: number | null; value: number | null; state: State;
}
interface Page extends ListPage<Row> { on: string; seesValue: boolean; value: number | null; noPrice: number }

const LOOKS: Record<State, StatusLook> = {
  FINE: { label: 'En ordre', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  LAID_UNKNOWN: { label: 'Pose non suivie', icon: 'pi-question-circle', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  NO_PRICE: { label: 'Sans prix', icon: 'pi-exclamation-triangle', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  NEGATIVE: { label: 'Négatif', icon: 'pi-times-circle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
};

/** The last 31 December that has come. */
export function lastYearEnd(today: string): string {
  return today.endsWith('-12-31') ? today : `${+today.slice(0, 4) - 1}-12-31`;
}

/** T145 « Matériel non posé » (docs/modules/stock/non-pose.md): the sheet the accountant asks for on 31 December. */
@Component({
  selector: 'app-unlaid',
  imports: [FilterBarComponent, GridComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Matériel non posé" sub="Acheté, et pas encore dans le chantier. Pour l'inventaire du comptable.">
      <section class="stack">
        <hydra-filter-bar listKey="stock-unlaid" [query]="list.query()" [filters]="filters()" [total]="list.total()" [defaultViews]="views" searchPlaceholder="Article, code, chantier…"
                          [exporting]="list.exporting()" (queryChange)="list.go($event)" (exportClick)="list.excel()" />
        @if (last(); as p) {
          <p>Au <strong>{{ day(p.on) }}</strong>@if (p.seesValue) { : <strong>{{ money(p.value) }} TND HT</strong>, au dernier prix d'achat connu ce jour-là. @if (p.noPrice) { {{ p.noPrice }} {{ p.noPrice > 1 ? 'lignes n\\'ont' : 'ligne n\\'a' }} aucun prix et ne {{ p.noPrice > 1 ? 'comptent' : 'compte' }} pas dans ce total. } } @else { . }</p>
        }
        <hydra-grid [columns]="columns()" [rows]="rows()" [total]="list.total()" [page]="list.query().page" [size]="list.query().size" [loading]="list.loading()" [error]="list.error()" [filtered]="list.filtered()"
                    [statusVisual]="look" (clearFilters)="list.clear()" emptyText="Rien en attente de pose ce jour-là." (rowClick)="moves($event)" (pageChange)="list.toPage($event)" (retry)="list.load()" />
      </section>
    </hydra-page>
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    p { margin: 0; color: var(--hy-ink-2); }
    strong { color: var(--hy-ink); }
  `,
})
export class UnlaidComponent {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  protected readonly day = dateText;
  protected readonly money = moneyText;
  protected readonly last = signal<Page | null>(null);
  private readonly sites = signal<{ value: string; label: string }[]>([]);
  protected readonly list = listState<Row>(['on', 'projectId', 'state'], params => this.http.get<Page>('/api/stock/unlaid', { params }).pipe(tap(p => this.last.set(p))),
    { read: params => this.http.get('/api/stock/unlaid/export', { params, responseType: 'blob' }), name: 'materiel-non-pose' });
  protected readonly look = (s: string): StatusLook => LOOKS[s as State];
  private readonly end = lastYearEnd(todayInTunis());
  protected readonly views: ListView[] = [{ name: 'Au ' + dateText(this.end), params: { on: this.end } }, { name: 'Sans prix', params: { state: 'NO_PRICE' } }, { name: 'À corriger', params: { state: 'NEGATIVE' } }];
  protected readonly columns = computed<GridColumn[]>(() => [
    { key: 'item', label: 'Article', sub: 'code', card: 'title' }, { key: 'place', label: 'Chantier', card: 'place' }, { key: 'much', label: 'Non posé', kind: 'num', card: 'amount' }, { key: 'state', label: 'À savoir', kind: 'status' },
    { key: 'inStore', label: 'Dans nos dépôts', kind: 'num' }, { key: 'withOthers', label: 'Chez les sous-traitants', kind: 'num' },
    ...(this.last()?.seesValue ? [{ key: 'price', label: 'Prix HT', kind: 'money' as const }, { key: 'value', label: 'Valeur HT', kind: 'money' as const }] : []),
  ]);
  protected readonly rows = computed(() => this.list.items().map(r => ({ ...r, place: r.project ?? 'Dépôt central', much: `${qty(r.quantity)} ${r.unit}`, inStore: qty(r.inStore), withOthers: qty(r.withOthers) }) as unknown as Record<string, unknown>));
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'on', label: 'Au', icon: 'pi-calendar', kind: 'date' },
    { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: [{ value: 'CENTRAL', label: 'Dépôt central' }, ...this.sites()] },
    { key: 'state', label: 'À savoir', icon: 'pi-filter', kind: 'select', options: Object.entries(LOOKS).map(([value, l]) => ({ value, label: l.label })) },
  ]);

  constructor() {
    inject(ProjectService).options().pipe(takeUntilDestroyed()).subscribe({ next: o => this.sites.set((o ?? []).map(p => ({ value: p.id, label: p.name }))), error: () => this.sites.set([]) });
  }

  protected moves(r: Record<string, unknown>): void { void this.router.navigate(['/stock/mouvements'], { queryParams: { itemId: r['itemId'] } }); }
}
