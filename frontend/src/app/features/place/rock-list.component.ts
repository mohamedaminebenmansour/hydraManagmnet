import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal, viewChild } from '@angular/core';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { dateText } from '@app/shared/forms/date-text';
import { RockPriceComponent } from '@app/shared/rock-price/rock-price.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { qty, todayInTunis } from '../field/site-day-words';
import { PlaceApi, PlacePage, RockPiece } from './place.api';
import { RockCostComponent } from './rock-cost.component';
import { RockAnswerComponent } from './rock-answer.component';
import { RockMeasureComponent } from './rock-measure.component';
import { ROCK, mondays, rockStory, rockTotals } from './rock-words';

/** T399 « Rocher » (docs/modules/place/rocher.md RC8 to RC12): each piece from where to where, in one state, with its photos and who said it. The metres are those of the map and of the line. */
@Component({
  selector: 'app-rock-list',
  imports: [ButtonComponent, EmptyComponent, IconComponent, LoadingComponent, RockAnswerComponent, RockCostComponent, RockMeasureComponent, RockPriceComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (pieces().length) {
      <p class="key">@for (t of totals(); track t.state) { <span><i [class]="t.look"></i> {{ t.label }} <b>{{ metres(t.metres) }} m</b></span> }</p>
      <p class="tip">Le chantier dit, le bureau mesure, le client accepte ou refuse. Ces métrages ne s'ajoutent pas.</p>
    }
    <div class="acts">
      @if (pieces().length) { <label class="week">Semaine du <select #w class="hy-input" (change)="week.set(w.value)">@for (d of weeks; track d) { <option [value]="d" [selected]="d === week()">{{ day(d) }}</option> }</select></label> <a class="pdf" [href]="api.rockPage(page().projectId!, week())" target="_blank" rel="noopener"><hydra-icon name="pdf" /> La page à signer</a> }
      @if (page().mayPlan && toAnswer().length) { <hydra-button kind="main" icon="sign" label="La réponse du client" (press)="answer().show(toAnswer())" /> }
      @if (page().mayPlan && page().lines.length) { <hydra-button icon="add" label="Du rocher que personne n'a dit" (press)="measure().show(null)" /> }
    </div>
    @for (r of pieces(); track r.id) {
      <article [attr.aria-label]="'Rocher ' + r.where">
        <header><h2><bdi>{{ r.line }}</bdi><small>{{ r.where }}</small></h2><strong>{{ metres(r.metres) }} m</strong><hydra-status [tone]="state(r).tone" [label]="state(r).label" /></header>
        <i class="band" [class]="state(r).look" aria-hidden="true"></i>
        @if (r.covered) { <p class="covered"><b>{{ r.state === 'SAID' ? 'Déjà couvert, sans mesure.' : 'Déjà couvert, sans signature du client.' }}</b>{{ r.why ? ' ' + r.why : '' }}</p> }
        @for (s of story(r); track s) { <p>{{ s }}</p> }
        @if (r.photos.length) { <ul>@for (p of r.photos; track p.url) { <li><a [href]="p.url" target="_blank" rel="noopener"><img [src]="p.url" [alt]="'Photo du rocher' + (p.what ? ', ' + p.what.toLowerCase() : '')" loading="lazy" /></a><small>@if (p.what) { <b>{{ p.what }}. </b> }{{ p.proof }}</small></li> }</ul> }
        @else { <p class="covered">Aucune photo.</p> }
        <div class="acts">
          @if (page().mayPlan && r.state !== 'ACCEPTED') { <hydra-button [kind]="r.state === 'SAID' ? 'main' : 'quiet'" icon="count" [label]="r.state === 'SAID' ? 'Mesurer' : 'Mesurer encore'" (press)="measure().show(r)" /> }
          @if (page().mayPlan && r.state !== 'SAID') { <hydra-button [kind]="r.state === 'MEASURED' ? 'main' : 'quiet'" icon="sign" [label]="r.state === 'MEASURED' ? 'Réponse du client' : 'Changer la réponse'" (press)="answer().show([r])" /> }
          @if (r.paper) { <hydra-button icon="document" label="La page signée" (press)="open(r.paper)" /> }
        </div>
      </article>
    } @empty { <hydra-empty icon="line" text="Pas de rocher sur ce chantier. Le chef touche « Le rocher commence ici » au téléphone, dans « Travail »." /> }
    @if (pieces().length) { @defer (on immediate) { <app-rock-cost [projectId]="page().projectId!" [mark]="page()" /> } @placeholder { <hydra-loading /> } }
    @if (prices) { <hydra-rock-price [projectId]="page().projectId!" [mark]="page()" /> }
    <app-rock-measure [page]="page()" (saved)="changed.emit()" /><app-rock-answer [projectId]="page().projectId!" (saved)="changed.emit()" />
  `,
  styleUrls: ['./rock.scss'],
  styles: `
    :host, article { display: grid; gap: var(--hy-3); grid-template-columns: minmax(0, 1fr); } h2, p, ul { margin: 0; }
    article { gap: var(--hy-2); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    header { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-1) var(--hy-3); } h2 { flex: 1 1 200px; font-size: var(--hy-text-l); overflow-wrap: anywhere; } strong { font-size: var(--hy-text-l); }
    small, .tip { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; } h2 small { display: block; }
    .band { display: block; height: 16px; } .covered { color: var(--hy-wait); }
    .key, .acts { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2) var(--hy-4); } .acts { gap: var(--hy-2); } .key span { display: inline-flex; align-items: center; gap: var(--hy-2); }
    ul { display: grid; grid-template-columns: repeat(auto-fill, minmax(150px, 1fr)); gap: var(--hy-3); padding: 0; list-style: none; } img { display: block; width: 100%; height: 130px; border-radius: var(--hy-r-s); object-fit: cover; } li small { display: block; margin-top: var(--hy-1); }
    .pdf { display: inline-flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); padding: 0 var(--hy-4); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font-weight: 600; text-decoration: none; }
    .week { white-space: nowrap; display: flex; align-items: center; gap: var(--hy-2); font-size: var(--hy-text-s); font-weight: 600; }
    a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
  `,
})
export class RockListComponent {
  protected readonly api = inject(PlaceApi);
  /** The Mondays of the last five weeks, this one first. */
  protected readonly weeks = mondays(todayInTunis(), 5);
  protected readonly week = signal(this.weeks[0]);
  protected readonly day = dateText;
  /** Who reads no contract does not learn what it says. */
  protected readonly prices = [PERM.MARKET_READ, PERM.SUBCONTRACT_READ].some(r => inject(AuthService).can(r));
  readonly page = input.required<PlacePage>();
  readonly changed = output<void>();
  protected readonly measure = viewChild.required(RockMeasureComponent);
  protected readonly answer = viewChild.required(RockAnswerComponent);
  protected readonly pieces = computed(() => this.page().rockPieces ?? []);
  protected readonly totals = computed(() => rockTotals(this.page()));
  protected readonly toAnswer = computed(() => this.pieces().filter(r => r.state === 'MEASURED'));
  protected readonly state = (r: RockPiece) => ROCK[r.state];
  protected readonly story = rockStory;
  protected readonly metres = qty;
  protected open(url: string): void { window.open(url, '_blank', 'noopener'); }
}
