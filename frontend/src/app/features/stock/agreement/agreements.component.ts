import { ChangeDetectionStrategy, Component, computed, inject, signal, viewChild } from '@angular/core';
import { tap } from 'rxjs';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent, StatusLook } from '@app/shared/list/grid.component';
import { listState } from '@app/shared/list/list-state';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { AGREEMENT_LOOK, Agreement, AgreementApi, AgreementPage, AgreementState } from './agreement.api';
import { AgreementPanelComponent } from './agreement-panel.component';

/** T237 « Agréments » (docs/modules/purchase/agrements.md): which material did the client accept, and what still waits, before it is ordered. */
@Component({
  selector: 'app-agreements',
  imports: [AgreementPanelComponent, ButtonComponent, FilterBarComponent, GridComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Agréments" sub="Le matériel montré au client avant de le commander, et sa réponse.">
      @if (writes().length) { <hydra-button ngProjectAs="[action]" kind="main" icon="add" label="Matériel à faire accepter" (press)="panel().create(writes(), list.query().f['projectId']?.[0] ?? '')" /> }
      <section class="stack">
        <hydra-filter-bar listKey="material-approvals" [query]="list.query()" [filters]="filters()" [total]="list.total()" [defaultViews]="views" searchPlaceholder="Matériel, marque, dossier…"
                          [exporting]="list.exporting()" (queryChange)="list.go($event)" (exportClick)="list.excel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="list.total()" [page]="list.query().page" [size]="list.query().size" [loading]="list.loading()" [error]="list.error()" [filtered]="list.filtered()"
                    [statusVisual]="look" (clearFilters)="list.clear()" emptyText="Aucun matériel à faire accepter. Ajoutez ce que votre marché demande de montrer au client."
                    (rowClick)="show($event)" (pageChange)="list.toPage($event)" (retry)="list.load()" />
      </section>
    </hydra-page>
    <app-agreement-panel (saved)="list.load()" />
  `,
  styles: `.stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }`,
})
export class AgreementsComponent {
  private readonly api = inject(AgreementApi);
  protected readonly panel = viewChild.required(AgreementPanelComponent);
  private readonly last = signal<AgreementPage | null>(null);
  protected readonly writes = computed(() => this.last()?.writes ?? []);
  protected readonly list = listState<Agreement>(['state', 'projectId'], p => this.api.page(p).pipe(tap(r => this.last.set(r))), { read: p => this.api.excel(p), name: 'agrements' });
  protected readonly look = (s: string): StatusLook => AGREEMENT_LOOK[s as AgreementState];
  protected readonly views: ListView[] = [{ name: 'Chez le client', params: { state: 'WAITING' } }, { name: 'À envoyer', params: { state: 'TO_SEND' } }, { name: 'Refusés', params: { state: 'REFUSED' } }];
  protected readonly columns: GridColumn[] = [
    { key: 'item', label: 'Matériel', sub: 'maker', card: 'title' }, { key: 'state', label: 'État', kind: 'status' }, { key: 'wait', label: 'Où ça en est' },
    { key: 'sentOn', label: 'Envoyé le', kind: 'date' }, { key: 'project', label: 'Chantier', card: 'place' },
  ];
  protected readonly rows = computed(() => this.list.items().map(r => ({ ...r, maker: [r.brand, r.reference].filter(Boolean).join(' · '),
    wait: r.state === 'WAITING' ? (r.days ? `Attend depuis ${r.days} jour${r.days > 1 ? 's' : ''}` : 'Envoyé aujourd\'hui') : r.note ?? '' }) as unknown as Record<string, unknown>));
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'state', label: 'État', icon: 'pi-filter', kind: 'select', options: Object.entries(AGREEMENT_LOOK).map(([value, l]) => ({ value, label: l.label })) },
    { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: (this.last()?.sites ?? []).map(s => ({ value: s.id, label: s.name })) },
  ]);
  protected show(r: Record<string, unknown>): void { const row = this.list.items().find(x => x.id === r['id']); if (row) this.panel().show(row); }
}
