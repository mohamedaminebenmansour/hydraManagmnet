import { ChangeDetectionStrategy, Component, DestroyRef, afterNextRender, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { serverMessage } from '@app/core/services/bank.service';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ProjectService } from '@app/core/services/project.service';
import { qty } from '@app/features/field/site-day-words';
import { dateText } from '@app/shared/forms/date-text';
import { ReasonButtonComponent } from '@app/shared/forms/reason-button.component';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent, StatusLook } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { ExitFormComponent } from './exit-form.component';
import { FuelToConfirmComponent } from './fuel-to-confirm.component';
import { ExitChoice, ExitPage, ExitRow, StockExitApi } from './stock-exit.api';

const KEYS = ['projectId', 'kind', 'from', 'to'];
const LOOKS: Record<string, StatusLook> = {
  WORK: { label: 'Pour le travail', icon: 'pi-hammer', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  LOSS: { label: 'Perte', icon: 'pi-exclamation-triangle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  CANCELLED: { label: 'Annulée', icon: 'pi-replay', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
};

/** T117 « Sorties »: what left the stores, for which article, who took it, and the losses. A row opens its photos; a mistake is taken back with a reason, never erased. */
@Component({
  selector: 'app-exits',
  imports: [ButtonComponent, ExitFormComponent, FuelToConfirmComponent, FilterBarComponent, GridComponent, PageComponent, PanelComponent, ReasonButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Sorties de matériel" sub="Ce qui est sorti du dépôt, pour quel article, et qui l'a pris.">
      <div action>@if (writes) { <hydra-button kind="main" icon="add" label="Sortir du matériel" (press)="form().show()" /> }</div>
      @if (writes) { <app-fuel-to-confirm (done)="load()" /> }
      <section class="stack">
        <hydra-filter-bar listKey="stock-exits" [query]="query()" [filters]="filters()" [total]="page()?.total ?? 0" searchPlaceholder="Matériel, personne, chantier, cause…" [exporting]="exporting()"
                          (queryChange)="go($event)" (exportClick)="exportExcel()" />
        @if (page()?.losses; as n) { <p class="total">Dans les lignes trouvées : <strong>{{ n }} {{ n > 1 ? 'pertes' : 'perte' }}</strong>.</p> }
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="page()?.total ?? 0" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()" [filtered]="filtered()"
                    [statusVisual]="look" (clearFilters)="go(clear())" emptyText="Aucune sortie ici." (rowClick)="show($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load()" />
      </section>
    </hydra-page>
    @if (writes) { <app-exit-form (saved)="saved()" /> }
    <hydra-panel [title]="one()?.item ?? 'Sortie'" [(open)]="open">
      @if (one(); as r) {
        <dl>
          <dt>Quantité</dt><dd>{{ num(r.quantity) }} {{ r.unit }}</dd>
          <dt>Jour</dt><dd>{{ date(r.day) }}</dd>
          <dt>Dépôt</dt><dd>{{ r.location }}</dd>
          <dt>Chantier</dt><dd>{{ r.projectName }}</dd>
          @if (r.kind === 'LOSS') { <dt>Cause de la perte</dt><dd>{{ r.cause }}</dd> } @else { <dt>Pris par</dt><dd>{{ r.receiver }}</dd> }
          <dt>Article</dt><dd>{{ r.article ?? (r.kind === 'LOSS' ? 'Aucun' : 'Tout le chantier') }}</dd>
          @if (r.note) { <dt>Note</dt><dd>{{ r.note }}</dd> }
          <dt>Écrite par</dt><dd>{{ r.author }}</dd>
        </dl>
        <div class="photos">@for (p of r.photos; track p) { <a [href]="photo(p)" target="_blank" rel="noopener"><img [src]="photo(p)" alt="Photo de la sortie" loading="lazy" /></a> }</div>
        @if (r.cancelled) { <p class="total">Cette sortie est annulée : le matériel est revenu au dépôt.</p> }
        @else if (writes) { <hydra-reason-button inputId="exit-why" label="Annuler cette ligne" ask="Pourquoi ? Le matériel revient au dépôt." icon="redo" [busy]="busy()" (confirmed)="cancel(r, $event)" /> }
      }
    </hydra-panel>
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    p, dl, dd { margin: 0; }
    .total, dt { color: var(--hy-ink-2); }
    dl { display: grid; grid-template-columns: auto minmax(0, 1fr); gap: var(--hy-2) var(--hy-4); }
    dd { font-weight: 600; overflow-wrap: anywhere; }
    .photos { display: grid; grid-template-columns: repeat(auto-fill, minmax(130px, 1fr)); gap: var(--hy-2); margin: var(--hy-4) 0; }
    img { width: 100%; aspect-ratio: 4 / 3; object-fit: cover; border-radius: var(--hy-r); }
  `,
})
export class ExitsComponent {
  private readonly api = inject(StockExitApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private request: Subscription | null = null;
  protected readonly writes = inject(AuthService).can(PERM.STOCK_MOVE);
  protected readonly form = viewChild.required(ExitFormComponent);

  protected readonly columns: GridColumn[] = [
    { key: 'day', label: 'Jour', kind: 'date' }, { key: 'item', label: 'Matériel', card: 'title' }, { key: 'much', label: 'Quantité', kind: 'num', card: 'amount' }, { key: 'state', label: 'Type', kind: 'status' },
    { key: 'who', label: 'Pris par / cause' }, { key: 'articleText', label: 'Article' }, { key: 'projectName', label: 'Chantier', sub: 'location' }, { key: 'photoText', label: 'Photos', kind: 'num' }, { key: 'author', label: 'Écrite par' },
  ];
  protected readonly sites = signal<ExitChoice[]>([]);
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly page = signal<ExitPage | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  protected readonly busy = signal(false);
  protected readonly open = signal(false);
  protected readonly one = signal<ExitRow | null>(null);
  protected readonly date = dateText;
  protected readonly num = qty;
  protected readonly look = (s: string): StatusLook => LOOKS[s];
  protected readonly photo = (id: string) => this.api.photo(id);
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly rows = computed(() => (this.page()?.items ?? []).map(r => ({ ...r, much: `${qty(r.quantity)} ${r.unit}`, state: r.cancelled ? 'CANCELLED' : r.kind, who: r.kind === 'LOSS' ? r.cause : r.receiver,
    articleText: r.article ?? (r.kind === 'LOSS' ? '—' : 'Tout le chantier'), photoText: r.photos.length || '—' }) as unknown as Record<string, unknown>));
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: this.sites().map(s => ({ value: s.id, label: s.label })) },
    { key: 'kind', label: 'Type', icon: 'pi-tag', kind: 'select', options: [{ value: 'WORK', label: 'Pour le travail' }, { value: 'LOSS', label: 'Pertes' }] },
    { key: 'from', label: 'Du', icon: 'pi-calendar', kind: 'date' }, { key: 'to', label: 'Au', icon: 'pi-calendar', kind: 'date' },
  ]);

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.query.set(fromParams(p, KEYS));
      this.load();
    });
    // /stock/sorties/new: the form is open on arrival, with the store and the material of the line that was pressed.
    const asked = this.route.snapshot;
    if (asked.data['form']) afterNextRender(() => this.form().show(asked.queryParamMap.get('depot') ?? '', asked.queryParamMap.get('materiel') ?? ''));
    inject(ProjectService).options().pipe(takeUntilDestroyed()).subscribe({ next: o => this.sites.set((o ?? []).map(p => ({ id: p.id, label: p.name }))), error: () => this.sites.set([]) });
  }

  protected load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.request = this.api.list(toApiParams(this.query())).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: () => { this.page.set(null); this.loading.set(false); this.error.set(true); },
    });
  }

  protected go(q: ListQuery, replaceUrl = false): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q), replaceUrl }); }
  protected clear(): ListQuery { return cleared(this.query()); }
  protected show(r: Record<string, unknown>): void { this.one.set(this.page()!.items.find(x => x.moveId === r['moveId']) ?? null); this.open.set(true); }
  protected saved(): void { this.load(); this.msgs.add({ severity: 'success', summary: 'Sortie enregistrée', detail: 'Le stock du dépôt est à jour.' }); }

  protected cancel(r: ExitRow, reason: string): void {
    this.busy.set(true);
    this.api.cancel(r.moveId, reason).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.load(); this.msgs.add({ severity: 'success', summary: 'Sortie annulée', detail: 'Le matériel est revenu au dépôt.' }); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non annulée', detail: serverMessage(e, 'Réessayez dans un instant.'), life: 8000 }); },
    });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'sorties-de-materiel.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
