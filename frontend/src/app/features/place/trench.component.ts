import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal, untracked, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subscription } from 'rxjs';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { qty } from '../field/site-day-words';
import { PlaceApi, PlacePage, Trench, TrenchBook, TrenchRow, TrenchWhat } from './place.api';
import { TrenchSettingsComponent } from './trench-settings.component';

const WHAT: { key: TrenchWhat; label: string }[] = [{ key: 'SAID', label: 'Ce que le chantier a dit' }, { key: 'ACCEPTED', label: 'Ce que le bureau a accepté' }, { key: 'PLAN', label: 'Toute la ligne' }, { key: 'PART', label: 'Entre deux points' }];
const VOLUME = new Intl.NumberFormat('fr-FR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

/** T378 « Tranchée » (docs/modules/line/quantites.md): metres and m³ of a line, the rock apart, each number with its formula. Nothing is saved here and nothing is billed from here. */
@Component({
  selector: 'app-trench',
  imports: [ButtonComponent, EmptyComponent, ErrorComponent, FieldComponent, LoadingComponent, TrenchSettingsComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (page().lines.length) {
      <div class="asks">
        @if (page().lines.length > 1) { <hydra-field label="Ligne" for="tr-line"><select #l id="tr-line" class="hy-input" (change)="choose(l.value)">@for (x of page().lines; track x.id) { <option [value]="x.id" [selected]="x.id === line()?.id">{{ x.name }}</option> }</select></hydra-field> }
        <hydra-field label="Quoi" for="tr-what"><select #w id="tr-what" class="hy-input" (change)="what.set($any(w.value))">@for (x of whats; track x.key) { <option [value]="x.key" [selected]="x.key === what()">{{ x.label }}</option> }</select></hydra-field>
        @if (what() === 'PART') {
          <hydra-field label="Du point" for="tr-from"><select #a id="tr-from" class="hy-input" (change)="from.set(+a.value)">@for (x of line()!.points; track x.label) { <option [value]="x.pk" [selected]="x.pk === from()">{{ x.label }}</option> }</select></hydra-field>
          <hydra-field label="Au point" for="tr-to"><select #b id="tr-to" class="hy-input" (change)="to.set(+b.value)">@for (x of line()!.points; track x.label) { <option [value]="x.pk" [selected]="x.pk === to()">{{ x.label }}</option> }</select></hydra-field>
        }
        @if (books().length > 1) { <hydra-field label="Avec les dimensions de" for="tr-book"><select #k id="tr-book" class="hy-input" (change)="book.set(k.value)">@for (x of books(); track id(x)) { <option [value]="id(x)" [selected]="id(x) === book()">{{ x.name }}</option> }</select></hydra-field> }
      </div>
      @if (wrong()) { <p class="tip">Le deuxième point doit être plus loin que le premier.</p> }
      @else if (failed()) { <hydra-error text="Impossible de calculer cette tranchée." (retry)="load()" /> }
      @else if (data(); as d) {
        @if (!d.cuttings.length) { <hydra-empty icon="line" [text]="what() === 'ACCEPTED' ? 'Rien n\\'est encore accepté sur cette ligne.' : 'Personne n\\'a encore dit de tranchée sur cette ligne.'" /> }
        @else {
          <section>
            <h2>{{ metres(d.metres) }} m de tranchée<small><bdi>{{ d.line }}</bdi> : {{ d.where }}</small></h2>
            @if (d.missing.length) { <div class="lack" role="note"><b>Pas de m³ partout : il manque</b><ul>@for (m of d.missing; track m) { <li>{{ m }}</li> }</ul><p>Les mètres sont justes. Complétez le plan de la ligne pour avoir les m³.</p></div> }
            <table><thead><tr><th scope="col">Travail</th><th scope="col" class="n">Mètres</th><th scope="col" class="n">m³</th><th scope="col">Calcul</th></tr></thead>
              <tbody>@for (r of d.rows; track r.key) { <tr [class.rock]="r.key === 'ROCK'" [class.in]="r.key === 'ROCK_ACCEPTED'"><th scope="row">{{ r.label }}@if (paid(r); as p) { <small>{{ p }}</small> }</th><td class="n" data-t="Mètres">{{ metres(r.metres) }} m</td><td class="n big" data-t="m³">{{ volume(r.volume) }}</td><td class="how">{{ r.formula }}</td></tr> }</tbody></table>
            <p class="tip">Largeur {{ volume(d.sizes.widthMin) }} m ou tuyau + 2 × {{ volume(d.sizes.sideSpace) }} m, lit {{ volume(d.sizes.bed) }} m{{ d.sizes.bedWhere === 'ROCK' ? ' dans le rocher' : '' }}. Dimensions : {{ d.book }}. Ce calcul aide à vérifier : il n'écrit rien sur une facture.</p>
          </section>
          <details><summary>Le détail, morceau par morceau ({{ d.cuttings.length }})</summary>
            <ol>@for (c of d.cuttings; track c.from) { <li><span><b>{{ c.where }}</b><small>{{ c.rock ? 'Rocher' : 'Terrain ordinaire' }}{{ c.sand ? ', avec sable' : '' }}@if (c.digFrom !== null && c.digTo !== null) { · profondeur creusée {{ metres(c.digFrom) }} m puis {{ metres(c.digTo) }} m }</small><small class="how">{{ c.formula ?? 'Pas de profondeur sur le plan' }}</small></span><strong>{{ volume(c.volume) }}{{ c.volume === null ? '' : ' m³' }}</strong></li> }</ol></details>
        }
      } @else { <hydra-loading /> }
      @if (mayChange()) { <hydra-button kind="quiet" icon="settings" label="Dimensions des tranchées" (press)="sizes()?.show(books(), book())" /> }
      <app-trench-settings [projectId]="page().projectId!" (saved)="books.set($event); load()" />
    } @else { <hydra-empty icon="line" text="Aucune ligne sur ce chantier. Ajoutez-la dans « Lignes », avec ses profondeurs." /> }
  `,
  styles: `
    :host, section { display: grid; gap: var(--hy-4); grid-template-columns: minmax(0, 1fr); justify-items: start; } section, details { width: 100%; box-sizing: border-box; padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .asks { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(220px, 100%), 1fr)); gap: var(--hy-3); width: 100%; max-width: 960px; } select { width: 100%; }
    h2, p, ul, ol { margin: 0; } h2 { font-size: var(--hy-text-l); } small, .tip, .how { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; } small { display: block; }
    table { width: 100%; border-collapse: collapse; } th, td { padding: var(--hy-2); border-bottom: 1px solid var(--hy-line); text-align: start; vertical-align: top; } thead th { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .n, strong { text-align: end; white-space: nowrap; font-variant-numeric: tabular-nums; } .big { font-weight: 700; } .how { overflow-wrap: anywhere; } .in th { padding-inline-start: var(--hy-5); font-weight: 400; }
    .rock th { border-inline-start: 4px solid var(--hy-wait); }
    .lack { width: 100%; box-sizing: border-box; padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); } .lack ul { margin: var(--hy-1) 0; padding-inline-start: var(--hy-5); }
    summary { display: flex; align-items: center; min-height: var(--hy-touch); font-weight: 600; cursor: pointer; } summary:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    ol { padding: 0; list-style: none; } li { min-width: 0; } ol li { display: flex; justify-content: space-between; gap: var(--hy-3); padding: var(--hy-2) 0; border-top: 1px solid var(--hy-line); }
    @media (max-width: 720px) {
      thead { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); } table, tbody { display: block; }
      tr { display: grid; grid-template-columns: 1fr 1fr; gap: 0 var(--hy-3); padding: var(--hy-3) 0; border-bottom: 1px solid var(--hy-line); } tbody th, tbody td { padding: 0; border-bottom: 0; } tbody th, .how { grid-column: 1 / -1; }
      .rock th { padding-inline-start: var(--hy-2); } td.n { text-align: start; } td.n::before { content: attr(data-t); display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; }
    }
  `,
})
export class TrenchComponent {
  private readonly api = inject(PlaceApi);
  private readonly gone = inject(DestroyRef);
  private request?: Subscription;
  readonly page = input.required<PlacePage>();
  protected readonly whats = WHAT;
  protected readonly metres = qty;
  protected readonly chosen = signal('');
  protected readonly line = computed(() => this.page().lines.find(l => l.id === this.chosen()) ?? this.page().lines[0]);
  protected readonly what = signal<TrenchWhat>('SAID');
  protected readonly from = signal(0);
  protected readonly to = signal(0);
  protected readonly book = signal('');
  protected readonly books = signal<TrenchBook[]>([]);
  protected readonly data = signal<Trench | null>(null);
  protected readonly failed = signal(false);
  protected readonly wrong = computed(() => this.what() === 'PART' && this.from() >= this.to());
  protected readonly mayChange = computed(() => this.books().some(b => b.canChange));
  protected readonly sizes = viewChild(TrenchSettingsComponent);

  constructor() {
    effect(() => { const l = this.line(); if (l) untracked(() => { this.from.set(l.from); this.to.set(l.to); }); });
    effect(() => { this.line(); this.what(); this.book(); this.from(); this.to(); untracked(() => this.load()); });
    effect(() => { const site = this.page().projectId; if (site) untracked(() => this.api.trenchBooks(site).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: b => this.books.set(b), error: () => this.books.set([]) })); });
  }

  protected id(b: TrenchBook): string { return b.marketId ?? b.contractId ?? ''; }
  protected choose(id: string): void { this.chosen.set(id); }
  /** A volume that the plan does not give is never a zero. */
  protected volume(v: number | null): string { return v === null ? 'pas connu' : VOLUME.format(v); }
  protected paid(r: TrenchRow): string { return !this.data()?.bookId || !r.unit || !['DIG', 'ROCK', 'SAND', 'FILL'].includes(r.key) ? '' : r.unit === 'M' ? 'payé au mètre' : 'payé au m³'; }
  protected load(): void {
    const l = this.line();
    this.request?.unsubscribe();
    this.data.set(null); this.failed.set(false);
    if (!l || this.wrong()) return;
    this.request = this.api.trench(l.id, { what: this.what(), from: this.from(), to: this.to(), book: this.book() }).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: d => this.data.set(d), error: () => this.failed.set(true) });
  }
}
