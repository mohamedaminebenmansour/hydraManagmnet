import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { plain } from '@app/shared/forms/pick.component';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { ListQuery, emptyQuery } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { moneyText } from '@app/shared/ui/money.component';
import { ArticleGapsComponent, QuantitiesApi, QuantityPage, QuantityRow } from './article-gaps.component';
import { qtyText } from './article-hand.api';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const PAGE = 40;

/** What a row says, for the filter « Écart ». A row only not compared is not a gap. */
export function rowStates(r: QuantityRow): string[] {
  const kinds = r.gaps.map(g => g.kind), has = (...k: string[]) => k.some(x => kinds.includes(x));
  return [has('DUE_NOT_BILLED', 'DUE_SHARED') ? 'DUE' : '', has('DONE_NOT_BILLED') ? 'BILL' : '', has('HIS_NOT_DUE', 'DUE_NOT_SEEN') ? 'SITE' : '',
    has('BILLED_NOT_SEEN', 'OVER') ? 'OVER' : ''].filter(Boolean);
}

/** T158 (docs/modules/project/quantites.md) « Quantités »: bordereau, done, due to the subcontractors and billed to the client, with each gap in words. It only reads. */
@Component({
  selector: 'app-quantities',
  imports: [LoadingComponent, ArticleGapsComponent, ButtonComponent, ErrorComponent, FilterBarComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error [text]="failed()" (retry)="load()" /> }
    @else if (page(); as p) {
      @if (!p.rows.length) { <p class="say">Le bordereau est vide. Les quantités apparaissent quand il est importé.</p> }
      @else {
        <p class="say">{{ sentence() }}
          @if (p.seesBilled && !p.market) { Aucun marché client n'est créé : la colonne « Facturé » est vide. }
          @if (p.withVat.length) { Prix TTC dans le contrat de {{ p.withVat.join(', ') }}. }</p>
        <hydra-filter-bar listKey="quantities" [query]="query()" [filters]="filters" [counts]="counts()" [total]="found().length" searchPlaceholder="N° ou article…" [exporting]="exporting()"
                          (queryChange)="go($event)" (exportClick)="excel()" />
        <ul>
          @for (r of shown(); track $index) {
            <li>
              <div class="what"><strong>@if (r.articleId) { <a [routerLink]="['/projects', projectId(), 'articles', r.articleId]">{{ r.articleNo ? r.articleNo + ' — ' : '' }}{{ r.designation }}</a> }
                @else { {{ r.designation }} }</strong><small>{{ r.lot ?? (r.articleId ? '' : 'Contrat, sans article') }}</small></div>
              <dl>
                <div><dt>Bordereau</dt><dd>{{ num(r.planned) }} <small>{{ r.unit.toLowerCase() }}</small></dd>@if (r.plannedAmount !== null) { <small>{{ money(r.plannedAmount) }}</small> }</div>
                @if (p.seesDone) { <div><dt>Fait et accepté</dt><dd>{{ num(r.done) }}</dd></div> }
                @if (p.seesDue) { <div><dt>Dû aux sous-traitants</dt><dd>{{ num(r.due) }}</dd>@if (r.dueAmount !== null) { <small>{{ money(r.dueAmount) }}</small> }</div> }
                @if (p.seesBilled) { <div><dt>Facturé au client</dt><dd>{{ num(r.billed) }}</dd>@if (r.billedAmount !== null) { <small>{{ money(r.billedAmount) }}</small> }</div> }
              </dl>
              @if (r.gaps.length) { <app-article-gaps [gaps]="r.gaps" /> }
            </li>
          } @empty { <li class="none">Aucun article pour ces filtres.</li> }
        </ul>
        @if (found().length > shown().length) { <hydra-button icon="open" [label]="'Voir la suite (' + (found().length - shown().length) + ')'" (press)="more()" /> }
        @if (p.totals.planned !== null || p.totals.due !== null) {
          <dl class="totals" aria-label="Totaux du chantier">
            @if (p.totals.planned !== null) { <div><dt>Total du bordereau, HT</dt><dd>{{ money(p.totals.planned) }} <small>TND</small></dd></div> }
            @if (p.totals.due !== null) { <div><dt>Dû aux sous-traitants, prix des contrats</dt><dd>{{ money(p.totals.due) }} <small>TND</small></dd></div> }
            @if (p.totals.billed !== null) { <div><dt>Facturé au client, HT</dt><dd>{{ money(p.totals.billed) }} <small>TND</small></dd></div> }
          </dl>
        }
      }
    } @else { <hydra-loading shape="small" /> }
  `,
  styles: `
    :host { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); }
    .say { margin: 0; }
    small, dt { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; }
    ul { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); margin: 0; padding: 0; list-style: none; }
    li, .totals { padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    li { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 2fr); gap: var(--hy-2) var(--hy-5); }
    li app-article-gaps { grid-column: 1 / -1; }
    .none { display: block; color: var(--hy-ink-2); }
    .what { min-width: 0; overflow-wrap: anywhere; }
    .what small { display: block; }
    a { color: var(--hy-brand); }
    dl { display: grid; grid-template-columns: repeat(auto-fit, minmax(130px, 1fr)); gap: var(--hy-2) var(--hy-4); margin: 0; }
    dl small { font-variant-numeric: tabular-nums; }
    dd { margin: 0; font-weight: 700; font-variant-numeric: tabular-nums; }
    .totals dd { font-size: var(--hy-text-l); }
    @media (max-width: 760px) { li { grid-template-columns: minmax(0, 1fr); } dl { grid-template-columns: repeat(2, minmax(0, 1fr)); } .totals { grid-template-columns: minmax(0, 1fr); } }
  `,
})
export class QuantitiesComponent {
  readonly projectId = input.required<string>();
  private readonly api = inject(QuantitiesApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  protected readonly page = signal<QuantityPage | null>(null);
  protected readonly failed = signal('');
  protected readonly exporting = signal(false);
  protected readonly query = signal<ListQuery>(emptyQuery());
  private readonly size = signal(PAGE);
  protected readonly money = moneyText;

  protected readonly filters: FilterDef[] = [{ key: 'state', label: 'Écart', icon: 'pi-filter', kind: 'multi', options: [
    { value: 'DUE', label: 'Dû, pas facturé' }, { value: 'BILL', label: 'Fait, pas facturé' }, { value: 'SITE', label: 'Attachement et chantier' }, { value: 'OVER', label: 'Facturé ou fait en trop' }] }];
  protected readonly counts = computed(() => {
    const out: Record<string, number> = {};
    for (const r of this.page()?.rows ?? []) for (const s of rowStates(r)) out[s] = (out[s] ?? 0) + 1;
    return { state: out };
  });
  protected readonly found = computed(() => {
    const q = this.query(), words = plain(q.q).split(/\s+/).filter(Boolean), s = q.f['state'] ?? [];
    return (this.page()?.rows ?? []).filter(r => (!s.length || rowStates(r).some(x => s.includes(x))) && words.every(w => plain(`${r.articleNo ?? ''} ${r.designation} ${r.lot ?? ''}`).includes(w)));
  });
  protected readonly shown = computed(() => this.found().slice(0, this.size()));
  protected readonly sentence = computed(() => {
    const n = (this.page()?.rows ?? []).filter(r => rowStates(r).length).length;
    return n ? `${n} ${n > 1 ? 'articles ont' : 'article a'} un écart à regarder.` : "Aucun écart entre ce qui est fait, dû et facturé.";
  });

  constructor() { effect(() => { this.projectId(); untracked(() => this.load()); }); }

  protected num(v: number | null): string { return v === null ? '—' : qtyText(v); }
  protected go(q: ListQuery): void { this.query.set(q); this.size.set(PAGE); }
  protected more(): void { this.size.update(n => n + PAGE); }

  protected load(): void {
    const id = this.projectId();
    this.failed.set('');
    this.api.read(id).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { if (id === this.projectId()) this.page.set(p); },
      error: (e: HttpErrorResponse) => this.failed.set(e.status === 403 ? "Votre rôle ne voit pas les quantités de ce chantier." : 'Impossible de lire les quantités.'),
    });
  }

  protected excel(): void {
    this.exporting.set(true);
    this.api.export(this.projectId()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: f => { this.exporting.set(false); const url = URL.createObjectURL(f); triggerBrowserDownload(url, 'quantites.xlsx'); setTimeout(() => URL.revokeObjectURL(url), 10_000); },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: "L'export n'a pas marché. Réessayez." }); },
    });
  }
}
