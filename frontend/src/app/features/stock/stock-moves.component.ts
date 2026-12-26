import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { LinkedDocument } from '@app/core/models/stock.model';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ProjectService } from '@app/core/services/project.service';
import { StockService } from '@app/core/services/stock.service';
import { qty } from '@app/features/field/site-day-words';
import { dateText } from '@app/shared/forms/date-text';
import { ReasonButtonComponent } from '@app/shared/forms/reason-button.component';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent, StatusLook } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { DocumentPickerDialogComponent } from './document-picker-dialog.component';
import { MoveList, MoveRow, StockListApi } from './list/stock-list.api';

const LOOKS: Record<string, StatusLook> = {
  IN: { label: 'Entrée', icon: 'pi-arrow-circle-down', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  OUT: { label: 'Sortie', icon: 'pi-arrow-circle-up', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  TRANSFER: { label: 'Transfert', icon: 'pi-arrow-right-arrow-left', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' },
  ADJUST: { label: 'Ajustement', icon: 'pi-sliders-h', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' },
  DIRECT_USE: { label: 'Utilisé sur place', icon: 'pi-bolt', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  CANCELLED: { label: 'Annulé', icon: 'pi-replay', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
};

/** /stock/mouvements: every entry, exit, transfer and correction. A row opens its papers; a mistake is taken back by an opposite move, never erased. */
@Component({
  selector: 'app-stock-moves',
  imports: [ButtonComponent, DocumentPickerDialogComponent, FilterBarComponent, GridComponent, PageComponent, PanelComponent, ReasonButtonComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Mouvements" sub="Tout ce qui est entré, sorti ou déplacé. Une erreur s'annule avec un mouvement contraire, elle ne s'efface pas.">
      <div action>@if (writes) { <hydra-button kind="main" icon="add" label="Nouveau mouvement" link="/stock/mouvements/new" /> }</div>
      <section class="stack">
        <hydra-filter-bar listKey="stock-moves" [query]="query()" [filters]="filters()" [total]="page()?.total ?? 0" searchPlaceholder="Article, dépôt, personne, note…" [exporting]="exporting()"
                          (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="page()?.total ?? 0" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()" [filtered]="filtered()"
                    [statusVisual]="look" (clearFilters)="go(clear())" emptyText="Aucun mouvement ici." (rowClick)="show($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load()" />
      </section>
    </hydra-page>
    <hydra-panel [title]="one()?.item ?? 'Mouvement'" [(open)]="open">
      @if (one(); as r) {
        <dl>
          <dt>Type</dt><dd>{{ look(r.kind).label }}{{ r.delivery ? ', par une réception' : '' }}</dd>
          <dt>Quantité</dt><dd>{{ num(r.quantity) }} {{ r.unit }}</dd>
          <dt>Jour</dt><dd>{{ date(r.day) }}</dd>
          @if (r.fromPlace) { <dt>De</dt><dd>{{ r.fromPlace }}</dd> }
          @if (r.toPlace) { <dt>Vers</dt><dd>{{ r.toPlace }}</dd> }
          @if (r.projectName) { <dt>Chantier</dt><dd>{{ r.projectName }}</dd> }
          @if (r.note) { <dt>Note</dt><dd>{{ r.note }}</dd> }
          <dt>Écrit par</dt><dd>{{ r.author ?? '—' }}</dd>
        </dl>
        <h3>Papiers</h3>
        @for (d of papers(); track d.id) { <a class="paper" [routerLink]="'/documents/' + d.id">{{ d.title ?? d.reference ?? 'Document' }}</a> }
        @empty { <p>{{ reading() ? 'Lecture…' : 'Aucun papier.' }}</p> }
        @if (writes) {
          <div class="acts">
            @if (r.projectId) { <hydra-button icon="document" label="Lier un papier" (press)="picking.set(true)" /> }
            @if (r.cancelled) { <p>Ce mouvement est annulé : la quantité est revenue.</p> }
            @else { <hydra-reason-button inputId="move-why" label="Annuler ce mouvement" ask="Pourquoi ? Un mouvement contraire est écrit." icon="redo" [busy]="busy()" (confirmed)="cancel(r, $event)" /> }
          </div>
        }
      }
    </hydra-panel>
    @if (picking() && one(); as r) { <app-document-picker-dialog [projectId]="r.projectId ?? ''" [visible]="true" (visibleChange)="picking.set($event)" (picked)="link(r, $event)" /> }
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    p, dl, dd { margin: 0; }
    p, dt { color: var(--hy-ink-2); }
    dl { display: grid; grid-template-columns: auto minmax(0, 1fr); gap: var(--hy-2) var(--hy-4); }
    dd { font-weight: 600; overflow-wrap: anywhere; }
    h3 { margin: var(--hy-5) 0 var(--hy-2); font-size: var(--hy-text); }
    .paper { display: flex; align-items: center; min-height: var(--hy-touch); color: var(--hy-brand); font-weight: 600; }
    .acts { display: grid; justify-items: start; gap: var(--hy-3); margin-top: var(--hy-4); }
  `,
})
export class StockMovesComponent {
  private readonly api = inject(StockListApi);
  private readonly stock = inject(StockService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private request: Subscription | null = null;
  protected readonly writes = inject(AuthService).can(PERM.STOCK_MOVE);

  protected readonly columns: GridColumn[] = [
    { key: 'day', label: 'Jour', kind: 'date' }, { key: 'item', label: 'Article', card: 'title' }, { key: 'much', label: 'Quantité', kind: 'num', card: 'amount' }, { key: 'state', label: 'Type', kind: 'status' },
    { key: 'way', label: 'De, vers', card: 'place' }, { key: 'author', label: 'Écrit par', sub: 'note' }, { key: 'paperText', label: 'Papiers', kind: 'num' },
  ];
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly page = signal<MoveList | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  protected readonly busy = signal(false);
  protected readonly open = signal(false);
  protected readonly picking = signal(false);
  protected readonly reading = signal(false);
  protected readonly one = signal<MoveRow | null>(null);
  protected readonly papers = signal<LinkedDocument[]>([]);
  private readonly sites = signal<{ value: string; label: string }[]>([]);
  protected readonly date = dateText;
  protected readonly num = qty;
  protected readonly look = (s: string): StatusLook => LOOKS[s];
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly rows = computed(() => (this.page()?.items ?? []).map(r => ({ ...r, much: `${qty(r.quantity)} ${r.unit}`, state: r.cancelled ? 'CANCELLED' : r.kind,
    way: [r.fromPlace, r.toPlace].filter(Boolean).join(' → '), paperText: r.papers || '—' }) as unknown as Record<string, unknown>));
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'kind', label: 'Type', icon: 'pi-tag', kind: 'select', options: ['IN', 'OUT', 'TRANSFER', 'ADJUST'].map(value => ({ value, label: LOOKS[value].label })) },
    { key: 'itemId', label: 'Article', icon: 'pi-box', kind: 'select', options: this.stock.items().map(i => ({ value: i.id, label: i.name })) },
    { key: 'locationId', label: 'Dépôt', icon: 'pi-home', kind: 'select', options: this.stock.locations().map(l => ({ value: l.id, label: l.name })) },
    { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: this.sites() },
    { key: 'from', label: 'Du', icon: 'pi-calendar', kind: 'date' }, { key: 'to', label: 'Au', icon: 'pi-calendar', kind: 'date' },
  ]);

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.query.set(fromParams(p, ['kind', 'itemId', 'locationId', 'projectId', 'from', 'to']));
      this.load();
    });
    this.stock.loadItems().pipe(takeUntilDestroyed()).subscribe();
    this.stock.loadLocations().pipe(takeUntilDestroyed()).subscribe();
    inject(ProjectService).options().pipe(takeUntilDestroyed()).subscribe({ next: o => this.sites.set((o ?? []).map(p => ({ value: p.id, label: p.name }))), error: () => this.sites.set([]) });
  }

  protected load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.request = this.api.moves(toApiParams(this.query())).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: () => { this.page.set(null); this.loading.set(false); this.error.set(true); },
    });
  }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) }); }
  protected clear(): ListQuery { return cleared(this.query()); }

  protected show(r: Record<string, unknown>): void {
    const move = this.page()!.items.find(x => x.id === r['id']);
    if (!move) return;
    this.one.set(move);
    this.open.set(true);
    this.readPapers(move);
  }

  private readPapers(move: MoveRow): void {
    this.papers.set([]);
    if (!move.papers) return;
    this.reading.set(true);
    this.stock.documentsOf(move.id).pipe(takeUntilDestroyed(this.gone)).subscribe(d => { this.reading.set(false); if (this.one()?.id === move.id) this.papers.set(d); });
  }

  protected link(move: MoveRow, documentId: string): void {
    this.stock.linkDocument(move.id, { documentId }).pipe(takeUntilDestroyed(this.gone)).subscribe(ok => {
      if (!ok) return;
      this.readPapers({ ...move, papers: move.papers + 1 });
      this.load();
      this.msgs.add({ severity: 'success', summary: 'Papier lié', detail: 'Il se lit avec ce mouvement.' });
    });
  }

  protected cancel(move: MoveRow, reason: string): void {
    this.busy.set(true);
    this.stock.reverse(move.id, { reason }).pipe(takeUntilDestroyed(this.gone)).subscribe(done => {
      this.busy.set(false);
      if (!done) return;
      this.open.set(false);
      this.load();
      this.msgs.add({ severity: 'success', summary: 'Mouvement annulé', detail: 'Un mouvement contraire est écrit.' });
    });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.excel('moves', toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'mouvements-de-stock.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
