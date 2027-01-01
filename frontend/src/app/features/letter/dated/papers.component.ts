import { ChangeDetectionStrategy, Component, computed, inject, signal, viewChild } from '@angular/core';
import { tap } from 'rxjs';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent, StatusLook } from '@app/shared/list/grid.component';
import { listState } from '@app/shared/list/list-state';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { PaperPanelComponent } from './paper-panel.component';
import { ALL_KINDS, DatedPaper, PAPER_LOOK, PaperApi, PaperPage, PaperState, leftText } from './papers.api';

/** T238 « Papiers à renouveler » (docs/modules/letter/papiers.md): what ends first is first. */
@Component({
  selector: 'app-dated-papers',
  imports: [ButtonComponent, FilterBarComponent, GridComponent, PageComponent, PaperPanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Papiers à renouveler" sub="Assurances, attestations, cautions, visites d'engins : HYDRA prévient avant la fin.">
      @if (last()?.canAdd) { <hydra-button ngProjectAs="[action]" kind="main" icon="add" label="Ajouter un papier" (press)="panel().show(null, last()!.writes, last()!.names)" /> }
      <section class="stack">
        @if (last(); as p) { @if (p.ended || p.soon) { <p class="sum">@if (p.ended) { <strong class="bad">{{ p.ended }} fini{{ p.ended > 1 ? 's' : '' }}</strong> } @if (p.ended && p.soon) { · }
          @if (p.soon) { <strong>{{ p.soon }} à renouveler bientôt</strong> }</p> } }
        <hydra-filter-bar listKey="dated-papers" [query]="list.query()" [filters]="filters()" [total]="list.total()" searchPlaceholder="De qui, numéro, chantier…" [exporting]="list.exporting()"
                          (queryChange)="list.go($event)" (exportClick)="list.excel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="list.total()" [page]="list.query().page" [size]="list.query().size" [loading]="list.loading()" [error]="list.error()" [filtered]="list.filtered()"
                    [statusVisual]="look" (clearFilters)="list.clear()" emptyText="Aucun papier suivi. Commencez par votre assurance et vos attestations."
                    (rowClick)="show($event)" (pageChange)="list.toPage($event)" (retry)="list.load()" />
      </section>
    </hydra-page>
    <app-paper-panel (saved)="list.load()" />
  `,
  styles: `.stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); } .sum { margin: 0; } .bad { color: var(--hy-bad); }`,
})
export class DatedPapersComponent {
  private readonly api = inject(PaperApi);
  protected readonly panel = viewChild.required(PaperPanelComponent);
  protected readonly last = signal<PaperPage | null>(null);
  protected readonly list = listState<DatedPaper>(['state', 'kind', 'projectId'], p => this.api.page(p).pipe(tap(r => this.last.set(r))), { read: p => this.api.excel(p), name: 'papiers-a-renouveler' });
  protected readonly look = (s: string): StatusLook => PAPER_LOOK[s as PaperState];
  protected readonly columns: GridColumn[] = [
    { key: 'name', label: 'Papier', sub: 'about', card: 'title' }, { key: 'state', label: 'État', kind: 'status' }, { key: 'left', label: 'Reste' }, { key: 'endsOn', label: 'Finit le', kind: 'date', card: 'date' },
    { key: 'place', label: 'Chantier', card: 'place' },
  ];
  protected readonly rows = computed(() => this.list.items().map(r => ({ ...r, name: ALL_KINDS[r.kind], about: [r.who, r.reference].filter(Boolean).join(' · '), left: leftText(r.days),
    place: r.project ?? 'Toute l\'entreprise' }) as unknown as Record<string, unknown>));
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'state', label: 'État', icon: 'pi-filter', kind: 'select', options: Object.entries(PAPER_LOOK).map(([value, l]) => ({ value, label: l.label })) },
    { key: 'kind', label: 'Papier', icon: 'pi-file', kind: 'select', options: Object.entries(ALL_KINDS).map(([value, label]) => ({ value, label })) },
    { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: (this.last()?.sites ?? []).map(s => ({ value: s.id, label: s.name })) },
  ]);
  protected show(r: Record<string, unknown>): void { const row = this.list.items().find(x => x.id === r['id']); if (row) this.panel().show(row, this.last()?.writes ?? [], this.last()?.names); }
}
