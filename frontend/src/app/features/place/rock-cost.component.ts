import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { FieldComponent } from '@app/shared/forms/field.component';
import { saveFile } from '@app/shared/list/list-state';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { idleText, longDay, qty } from '../field/site-day-words';
import { PlacePage } from './place.api';
import { RockCostApi, RockCostPage, RockDayKind } from './rock-cost.api';
import { FigureKey, KINDS, PAS_DIT, beside, dayValue, figures, lacks, monthText, noDayText } from './rock-cost-words';

const TOP = 30;

/** T402 « Ce que le rocher a pris » (docs/modules/line/cout-du-rocher.md): days, metres, machine hours and fuel, rock beside earth. Each figure opens its days. Read only, no amount. */
@Component({
  selector: 'app-rock-cost',
  imports: [ButtonComponent, EmptyComponent, ErrorComponent, FieldComponent, LoadingComponent, PanelComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section aria-labelledby="rc-title">
      <h2 id="rc-title">Ce que le rocher a pris, à côté de la terre</h2>
      @if (failed()) { <hydra-error text="Impossible de lire ce que le rocher a pris." (retry)="load()" /> }
      @else if (data(); as d) {
        @if (!d.months.length) { <hydra-empty icon="line" text="Personne n'a encore dit de tranchée avec son jour sur ce chantier." /> }
        @else {
          <div class="asks">
            <hydra-field label="Mois" for="rc-month"><select #m id="rc-month" class="hy-input" (change)="month.set(m.value)"><option value="" [selected]="!month()">Tout le chantier</option>@for (x of d.months; track x) { <option [value]="x" [selected]="x === month()">{{ monthText(x) }}</option> }</select></hydra-field>
            <hydra-button icon="document" label="Exporter Excel" [busy]="exporting()" (press)="excel()" />
          </div>
          @if (sentence()) { <p class="say">{{ sentence() }}</p> }
          <div class="sides">
            @for (s of sides(); track s.kind) {
              <article [class]="s.kind" [attr.aria-label]="KINDS[s.kind].title">
                <h3>{{ KINDS[s.kind].title }}</h3>
                @if (!s.days) { <p class="tip">Aucun jour.</p> }
                @else {
                  @for (f of s.figures; track f.key) {
                    <button type="button" [attr.aria-label]="f.label + ' : ' + f.value + '. Voir les jours.'" (click)="show(s.kind, f.key)"><small>{{ f.label }}</small><b [class.none]="f.value === PAS_DIT">{{ f.value }}</b>@if (f.more) { <small>{{ f.more }}</small> }</button>
                  }
                  @if (KINDS[s.kind].tip) { <p class="tip">{{ KINDS[s.kind].tip }}</p> }
                }
              </article>
            }
          </div>
          @if (d.noDay) { <p class="tip">{{ noDayText(d.noDay) }}</p> }
          <p class="tip">Les heures et le gasoil viennent des fiches du jour. Touchez un chiffre pour voir ses jours.</p>
        }
      } @else { <hydra-loading /> }
    </section>
    <hydra-panel [title]="title()" [(open)]="opened">
      <ul>
        @for (d of shown(); track d.day) {
          <li>
            <div class="top"><a [routerLink]="['/fiches', projectId(), d.day]">{{ longDay(d.day) }}</a><strong [class.none]="value(d) === PAS_DIT">{{ value(d) }}</strong></div>
            @for (g of d.dug; track $index) { <p><b>{{ g.kind === 'ROCK' ? 'Rocher' : g.kind === 'EARTH' ? 'Terre' : 'Terrain pas dit' }} {{ qty(g.metres) }} m</b> · <bdi>{{ g.line }}</bdi>, {{ g.where }}</p> }
            @for (m of d.machines; track $index) { <p [class.off]="!m.counted">{{ qty(m.count) }} × <bdi>{{ m.name }}</bdi> : {{ qty(m.hours) }} h{{ m.idle ? ' (' + idleText(m.idle).toLowerCase() + ')' : '' }}, gasoil {{ m.fuel === null ? PAS_DIT : qty(m.fuel) + ' L' }}@if (!m.counted) { <small>Pas compté : {{ m.article ?? 'autre article' }}</small> }</p> }
            @if (lacks(d)) { <p class="lack">{{ lacks(d) }}</p> }
          </li>
        }
      </ul>
      @if (days().length > shown().length) { <hydra-button label="Voir les jours d'avant" (press)="top.set(top() + 30)" /> }
    </hydra-panel>
  `,
  styles: `
    section { display: grid; gap: var(--hy-3); grid-template-columns: minmax(0, 1fr); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    h2, h3, p, ul { margin: 0; } h2 { font-size: var(--hy-text-l); } h3 { font-size: var(--hy-text); } small, .tip { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; }
    .asks { display: flex; flex-wrap: wrap; align-items: end; gap: var(--hy-3); } .asks hydra-field { flex: 1 1 200px; max-width: 320px; } select { width: 100%; } .say { font-weight: 600; }
    .sides { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: var(--hy-3); align-items: start; }
    article { display: grid; gap: var(--hy-2); padding: var(--hy-3); border: 1px solid var(--hy-line); border-top: 4px solid var(--hy-line); border-radius: var(--hy-r); } .ROCK { border-top-color: var(--hy-ink); } .EARTH { border-top-color: var(--hy-wait); }
    article button { display: grid; justify-items: start; gap: 0; min-height: var(--hy-touch); padding: var(--hy-1) var(--hy-2); border: 1px solid var(--hy-line); border-radius: var(--hy-r-s); background: var(--hy-surface); color: var(--hy-ink); font: inherit; text-align: start; cursor: pointer; }
    article button:hover { border-color: var(--hy-field-line); } button:focus-visible, a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    button b { font-size: var(--hy-text-l); font-variant-numeric: tabular-nums; } .none { color: var(--hy-wait); font-weight: 600; }
    ul { display: grid; gap: var(--hy-4); padding: 0; list-style: none; } li { display: grid; gap: var(--hy-1); padding-bottom: var(--hy-3); border-bottom: 1px solid var(--hy-line); }
    .top { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-1) var(--hy-3); } .top a { display: inline-flex; align-items: center; min-height: var(--hy-touch); color: var(--hy-brand); font-weight: 600; } .off { color: var(--hy-ink-2); } .off small { display: block; } .lack { color: var(--hy-wait); }
    @media (min-width: 900px) { .sides { grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); } }
  `,
})
export class RockCostComponent {
  private readonly api = inject(RockCostApi);
  private readonly gone = inject(DestroyRef);
  private request?: Subscription;
  readonly projectId = input.required<string>();
  /** The page that was read again: what a person measured here changes these figures too. */
  readonly mark = input<PlacePage>();
  protected readonly KINDS = KINDS;
  protected readonly PAS_DIT = PAS_DIT;
  protected readonly data = signal<RockCostPage | null>(null);
  protected readonly failed = signal(false);
  protected readonly exporting = signal(false);
  protected readonly month = signal('');
  protected readonly opened = signal(false);
  protected readonly top = signal(TOP);
  private readonly asked = signal<{ kind: RockDayKind; key: FigureKey }>({ kind: 'ROCK', key: 'days' });
  /** Rock and earth always, side by side; the others only when they have days. */
  protected readonly sides = computed(() => (this.data()?.sides ?? []).filter(s => s.days || s.kind === 'ROCK' || s.kind === 'EARTH').map(s => ({ ...s, figures: figures(s) })));
  protected readonly sentence = computed(() => { const d = this.data(); return d ? beside(d) : ''; });
  protected readonly days = computed(() => (this.data()?.days ?? []).filter(d => d.kind === this.asked().kind));
  protected readonly shown = computed(() => this.days().slice(0, this.top()));
  protected readonly title = computed(() => {
    const { kind, key } = this.asked(), f = this.sides().find(s => s.kind === kind)?.figures.find(x => x.key === key);
    return f ? key === 'days' ? `${f.value}, ${KINDS[kind].title.toLowerCase()}` : `${f.label}, ${KINDS[kind].of} : ${f.value}` : '';
  });
  protected readonly value = (d: RockCostPage['days'][number]) => dayValue(d, this.asked().key);
  protected readonly lacks = lacks;
  protected readonly longDay = longDay;
  protected readonly idleText = idleText;
  protected readonly monthText = monthText;
  protected readonly noDayText = noDayText;
  protected readonly qty = qty;

  constructor() { effect(() => { this.projectId(); this.month(); this.mark(); untracked(() => this.load()); }); }

  protected show(kind: RockDayKind, key: FigureKey): void { this.top.set(TOP); this.asked.set({ kind, key }); this.opened.set(true); }

  protected load(): void {
    this.failed.set(false);
    this.request?.unsubscribe();
    this.request = this.api.read(this.projectId(), this.month()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: d => this.data.set(d), error: () => this.failed.set(true) });
  }

  protected excel(): void {
    this.exporting.set(true);
    this.api.excel(this.projectId(), this.month()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: f => { this.exporting.set(false); saveFile(f, 'cout-du-rocher.xlsx'); }, error: () => { this.exporting.set(false); this.failed.set(true); } });
  }
}
