import { ChangeDetectionStrategy, Component, DestroyRef, afterNextRender, inject, input, output, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { dateText } from '@app/shared/forms/date-text';
import { ArabicComponent } from '@app/shared/ui/arabic.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { LineFormComponent } from './line-form.component';
import { LineMeasureComponent } from './line-measure.component';
import { LineSeenComponent } from './line-seen.component';
import { groundSay } from './ground-words';
import { Hole, LineStep, Part, PlaceApi, PlacePage, RockPiece, Special, WorkLine } from './place.api';
import { ProblemFormComponent } from './problem-form.component';
import { holeSay } from './problem-words';
import { ROCK, rockTotals } from './rock-words';
import { SpecialFormComponent } from './special-form.component';
import { SpecialsComponent } from './specials.component';
import { StoryComponent } from './story.component';
import { Stretch } from './where.component';
import { placeSay, span, stepSay, ticks } from './place-words';

/** T252, T253, T254 (docs/modules/place/lignes.md): each line drawn straight, one strip for each step. Light = seen, « environ »; full = measured. */
@Component({
  selector: 'app-lines',
  imports: [ArabicComponent, ButtonComponent, EmptyComponent, IconComponent, LineFormComponent, LineMeasureComponent, LineSeenComponent, ProblemFormComponent, RouterLink, SpecialFormComponent, SpecialsComponent, StoryComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (page().lines.length) {
      <p class="key"><span><i class="seen"></i> vu, environ</span><span><i class="pending"></i> mesuré, à vérifier</span><span><i class="accepted"></i> mesuré et accepté</span><span><i class="hole"></i> trou laissé</span><span><i class="special"></i> endroit difficile</span></p>
      <p class="tip">Touchez une étape : tout ce qui s'est passé à cet endroit s'ouvre.</p>
    }
    @for (l of page().lines; track l.id) {
      <section class="card" [attr.aria-label]="l.name">
        <header><h2><bdi>{{ l.name }}</bdi><small>de {{ l.points[0]?.label }} à {{ l.points[l.points.length - 1]?.label }}</small></h2>
          <div class="acts">
            @if (page().maySay) { <hydra-button kind="main" icon="here" label="Jusqu'où ?" (press)="seen().show(l)" /><hydra-button icon="count" label="Mesurer" (press)="measure().show(l)" /> }
            @if (page().mayMessage) { <hydra-button icon="problem" label="Problème" (press)="problem().show(whole(l))" /> }
            @if (page().mayPlan) { <hydra-button kind="quiet" icon="start" label="Endroit difficile" (press)="special().show(whole(l))" /><hydra-button kind="quiet" icon="sign" label="Modifier" (press)="form().show(l)" /> }
          </div></header>
        <div class="steps">
          @for (s of l.steps; track s.label) {
            <div class="step"><b>{{ s.label }}<hydra-ar [of]="s.label" /></b>
              <button type="button" class="strip" [attr.aria-label]="s.label + ' : ' + say(s, l) + '. Voir l\\'histoire'" (click)="touch(l, $event)">@for (p of s.parts; track p.id) { <i [class]="p.state.toLowerCase()" [style.left.%]="at(l, p).left" [style.width.%]="at(l, p).width"></i> }
                @for (h of s.holes; track h.from) { <i class="hole" [style.left.%]="at(l, h).left" [style.width.%]="at(l, h).width"></i> }
                @for (d of specials(l); track d.id) { <i class="special" [style.left.%]="at(l, d).left" [style.width.%]="at(l, d).width"></i> }</button>
              <small>{{ say(s, l) }}@if (s.ground) { <span class="ground">{{ ground(s, l) }}</span> }@for (h of s.holes; track h.from) { <b class="gap">{{ hole(l, h) }}</b> }</small></div>
          }
          @if (rocks(l).length) {
            <div class="step"><b>Rocher<hydra-ar of="Rocher" /></b><a class="strip" routerLink="/avancement" [queryParams]="{ vue: 'rocher' }" queryParamsHandling="merge" [attr.aria-label]="'Rocher : ' + rockSay(l) + '. Voir la liste'">@for (r of rocks(l); track r.id) { <i [class]="look(r)" [style.left.%]="at(l, r).left" [style.width.%]="at(l, r).width" [title]="r.where"></i> }</a><small class="key">@for (t of rockKey(l); track t.state) { <span><i [class]="t.look"></i> {{ t.label }} {{ t.metres }} m</span> }</small></div>
          }
          <div class="step ruler" aria-hidden="true"><b></b><div class="marks">@for (t of marks(l); track t.label) { <span [style.left.%]="t.left">{{ t.label }}</span> }</div></div>
        </div>
        <app-specials [specials]="specials(l)" [mayPlan]="page().mayPlan" [maySay]="page().maySay || page().mayPlan" (edit)="special().show({ line: l, from: $event.from!, to: $event.to! }, $event)" (changed)="changed.emit()" />
        @if (said(l).length) {
          <details><summary>Ce qui a été dit ({{ said(l).length }})</summary>
            <ul>@for (x of said(l); track x.part.id) {
              <li><span class="what"><b>{{ x.step }}</b> de {{ place(l, x.part.from) }} à {{ place(l, x.part.to) }}<small>{{ day(x.part.day) }}, {{ x.part.who }}{{ x.part.implied ? ' · déduit de l\\'étape d\\'après' : '' }}{{ x.part.why ? ' · ' + x.part.why : '' }}{{ x.part.state === 'SEEN' ? '' : x.part.state === 'PENDING' ? ' · métrage à vérifier' : ' · métrage accepté' }}</small></span>
                @if (x.part.photo) { <hydra-button icon="photo" label="Photo" (press)="open(x.part.photo)" /> }
                @if (x.part.state !== 'SEEN') { <hydra-button icon="document" label="La saisie" [link]="'/terrain/' + x.part.id" /> }
                @else if (x.part.mine || page().mayPlan) { <hydra-button kind="quiet" icon="remove" label="Retirer" [busy]="busy() === x.part.id" (press)="remove(x.part)" /> }</li>
            }</ul></details>
        }
      </section>
    } @empty {
      <hydra-empty icon="line" [text]="page().mayPlan ? 'Pas encore de ligne. Collez les points du profil depuis Excel : le chantier pourra dire chaque soir jusqu\\'où il est arrivé.' : 'Pas encore de ligne. Le bureau ajoute les points du plan.'" />
    }
    @if (page().mayPlan) { <hydra-button icon="add" label="Ajouter une ligne" (press)="form().show(null)" /> }
    <app-line-form [projectId]="page().projectId!" (saved)="changed.emit()" />
    <app-line-seen [lines]="page().lines" [jumps]="page().words.jumps" (saved)="changed.emit()" />
    <app-line-measure [projectId]="page().projectId!" (saved)="changed.emit()" />
    <app-problem-form [page]="page()" (saved)="changed.emit()" />
    <app-special-form [page]="page()" (saved)="changed.emit()" />
    <app-place-story (problem)="problem().show($event)" (special)="special().show($event)" />
  `,
  styleUrls: ['./lines.component.scss', './rock.scss'],
})
export class LinesComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  private readonly gone = inject(DestroyRef);
  readonly page = input.required<PlacePage>();
  /** Opened from « Accueil » to say how far: the question is asked at once, on the line said last. */
  readonly asks = input(false);
  readonly changed = output<void>();
  protected readonly form = viewChild.required(LineFormComponent);
  protected readonly seen = viewChild.required(LineSeenComponent);
  protected readonly measure = viewChild.required(LineMeasureComponent);
  protected readonly problem = viewChild.required(ProblemFormComponent);
  protected readonly special = viewChild.required(SpecialFormComponent);
  protected readonly story = viewChild.required(StoryComponent);
  protected readonly busy = signal('');
  protected readonly say = stepSay;
  protected readonly ground = (s: LineStep, l: WorkLine) => groundSay(s.ground, s.seen, l.points);
  protected readonly day = dateText;
  protected readonly at = (l: WorkLine, p: { from: number | null; to: number | null }) => span(l, p.from ?? l.from, p.to ?? l.to);
  protected readonly hole = (l: WorkLine, h: Hole) => `Trou : ${holeSay(l.points, h)}${h.why ? ` (${h.why})` : ''}`;
  protected readonly specials = (l: WorkLine): Special[] => this.page().specials.filter(s => s.lineId === l.id);
  /** T399: where the rock is, along the line; the same pieces as the list and the map. */
  protected readonly rocks = (l: WorkLine): RockPiece[] => (this.page().rockPieces ?? []).filter(r => r.lineId === l.id);
  protected readonly rockKey = (l: WorkLine) => rockTotals({ rockPieces: this.rocks(l) });
  protected readonly rockSay = (l: WorkLine) => this.rockKey(l).map(t => `${t.label.toLowerCase()} ${t.metres} m`).join(', ');
  protected readonly look = (r: RockPiece) => ROCK[r.state].look;
  protected readonly marks = (l: WorkLine) => ticks(l, 9);
  protected readonly place = (l: WorkLine, pk: number) => placeSay(l.points, pk);
  protected readonly said = (l: WorkLine) => l.steps.flatMap(s => s.parts.map(part => ({ step: s.label, part }))).sort((a, b) => b.part.day.localeCompare(a.part.day));

  constructor() {
    afterNextRender(() => {
      const last = (l: WorkLine) => l.steps.flatMap(s => s.parts.map(p => p.day)).sort().at(-1) ?? '', first = [...this.page().lines].sort((a, b) => last(b).localeCompare(last(a)))[0];
      if (this.asks() && this.page().maySay && first) this.seen().show(first);
    });
  }

  /** Where the work is now: most problems are there. */
  protected whole(l: WorkLine): Stretch { const pk = Math.min(l.to, Math.max(l.from, ...l.steps.map(s => s.next))); return { line: l, from: pk, to: pk }; }
  /** A finger is wide: the part or the hole touched, or the twentieth of the line around it. With the keyboard, the whole line. */
  protected touch(l: WorkLine, e: MouseEvent): void {
    const box = (e.currentTarget as HTMLElement).getBoundingClientRect();
    if (!e.detail) { this.story().show(this.page(), { line: l, from: l.from, to: l.to }); return; }
    const pk = l.from + (l.to - l.from) * Math.max(0, Math.min(1, (e.clientX - box.left) / box.width)), half = (l.to - l.from) / 40;
    this.story().show(this.page(), { line: l, from: Math.max(l.from, pk - half), to: Math.min(l.to, pk + half) });
  }

  protected open(url: string): void { window.open(url, '_blank', 'noopener'); }
  protected async remove(p: Part): Promise<void> {
    if (!await this.asker.ask({ title: 'Retirer ce morceau ?', text: 'La ligne ne le montre plus. Il reste dans l\'historique.', yes: 'Oui, retirer', danger: true })) return;
    this.busy.set(p.id);
    this.api.unsee(p.id).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(''); this.changed.emit(); },
      error: err => { this.busy.set(''); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est retiré. Réessayez.') }); },
    });
  }
}
