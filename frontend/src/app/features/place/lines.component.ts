import { ChangeDetectionStrategy, Component, DestroyRef, afterNextRender, inject, input, output, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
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
import { Part, PlaceApi, PlacePage, WorkLine } from './place.api';
import { placeSay, span, stepSay, ticks } from './place-words';

/** T252, T253, T254 (docs/modules/place/lignes.md): each line drawn straight, one strip for each step. Light = seen, « environ »; full = measured. */
@Component({
  selector: 'app-lines',
  imports: [ArabicComponent, ButtonComponent, EmptyComponent, IconComponent, LineFormComponent, LineMeasureComponent, LineSeenComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (page().lines.length) {
      <p class="key"><span><i class="seen"></i> vu, environ</span><span><i class="pending"></i> mesuré, à vérifier</span><span><i class="accepted"></i> mesuré et accepté</span></p>
    }
    @for (l of page().lines; track l.id) {
      <section class="card" [attr.aria-label]="l.name">
        <header><h2><bdi>{{ l.name }}</bdi><small>de {{ l.points[0]?.label }} à {{ l.points[l.points.length - 1]?.label }}</small></h2>
          <div class="acts">
            @if (page().maySay) { <hydra-button kind="main" icon="here" label="Jusqu'où ?" (press)="seen().show(l)" /><hydra-button icon="count" label="Mesurer" (press)="measure().show(l)" /> }
            @if (page().mayPlan) { <hydra-button kind="quiet" icon="sign" label="Modifier" (press)="form().show(l)" /> }
          </div></header>
        <div class="steps">
          @for (s of l.steps; track s.label) {
            <div class="step"><b>{{ s.label }}<hydra-ar [of]="s.label" /></b>
              <div class="strip" role="img" [attr.aria-label]="s.label + ' : ' + say(s, l)">@for (p of s.parts; track p.id) { <i [class]="p.state.toLowerCase()" [style.left.%]="at(l, p).left" [style.width.%]="at(l, p).width"></i> }</div>
              <small>{{ say(s, l) }}</small></div>
          }
          <div class="step ruler" aria-hidden="true"><b></b><div class="marks">@for (t of marks(l); track t.label) { <span [style.left.%]="t.left">{{ t.label }}</span> }</div></div>
        </div>
        @if (said(l).length) {
          <details><summary>Ce qui a été dit ({{ said(l).length }})</summary>
            <ul>@for (x of said(l); track x.part.id) {
              <li><span class="what"><b>{{ x.step }}</b> de {{ place(l, x.part.from) }} à {{ place(l, x.part.to) }}<small>{{ day(x.part.day) }}, {{ x.part.who }}{{ x.part.state === 'SEEN' ? '' : x.part.state === 'PENDING' ? ' · métrage à vérifier' : ' · métrage accepté' }}</small></span>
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
    <app-line-seen [lines]="page().lines" (saved)="changed.emit()" />
    <app-line-measure [projectId]="page().projectId!" (saved)="changed.emit()" />
  `,
  styleUrl: './lines.component.scss',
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
  protected readonly busy = signal('');
  protected readonly say = stepSay;
  protected readonly day = dateText;
  protected readonly at = (l: WorkLine, p: Part) => span(l, p.from, p.to);
  protected readonly marks = (l: WorkLine) => ticks(l, 9);
  protected readonly place = (l: WorkLine, pk: number) => placeSay(l.points, pk);
  protected readonly said = (l: WorkLine) => l.steps.flatMap(s => s.parts.map(part => ({ step: s.label, part }))).sort((a, b) => b.part.day.localeCompare(a.part.day));

  constructor() {
    afterNextRender(() => {
      const last = (l: WorkLine) => l.steps.flatMap(s => s.parts.map(p => p.day)).sort().at(-1) ?? '', first = [...this.page().lines].sort((a, b) => last(b).localeCompare(last(a)))[0];
      if (this.asks() && this.page().maySay && first) this.seen().show(first);
    });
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
