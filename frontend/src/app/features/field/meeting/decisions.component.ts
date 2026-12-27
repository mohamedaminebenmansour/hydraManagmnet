import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { dateText } from '@app/shared/forms/date-text';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { StatusComponent, Tone } from '@app/shared/ui/status.component';
import { Decision } from './meeting.api';

/** T229: decisions of a meeting: what, who, for when, and how it is now. A task opens its own page; somebody outside is closed here. */
@Component({
  selector: 'app-decisions',
  imports: [ButtonComponent, RouterLink, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ul>@for (d of list(); track d.id) {
      <li>
        <div><strong>@if (d.ticketId) { <a [routerLink]="['/tickets', d.ticketId]"><bdi>{{ d.what }}</bdi></a> } @else { <bdi>{{ d.what }}</bdi> }</strong>
          <small><bdi>{{ d.who }}</bdi>{{ d.dueOn ? ', pour le ' + date(d.dueOn) : '' }}{{ earlier() ? ', décidé le ' + date(d.heldOn) : '' }}</small></div>
        <span class="acts"><hydra-status [tone]="tone(d)" [label]="d.late ? 'En retard' : d.state" />
          @if (d.mayClose && !d.done) { <hydra-button icon="approve" label="C'est fait" [busy]="busy() === d.id" (press)="close.emit(d)" /> }
          @if (d.mayClose && d.done) { <hydra-button kind="quiet" icon="redo" label="Pas fait" [busy]="busy() === d.id" (press)="close.emit(d)" /> }</span>
      </li> }</ul>
  `,
  styles: `
    ul { margin: 0; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2) var(--hy-4); padding: var(--hy-3) var(--hy-4); border-top: 1px solid var(--hy-line); }
    div { display: grid; flex: 1 1 220px; gap: var(--hy-1); min-width: 0; overflow-wrap: anywhere; }
    small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    a { color: var(--hy-brand-strong); }
    .acts { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); }
    @media print { hydra-button { display: none; } a { color: inherit; text-decoration: none; } }
  `,
})
export class DecisionsComponent {
  readonly list = input.required<readonly Decision[]>();
  /** Decided at another meeting: say when. */
  readonly earlier = input(false);
  readonly busy = input('');
  /** Turn « fait » on or off. */
  readonly close = output<Decision>();
  protected readonly date = dateText;
  protected tone(d: Decision): Tone { return d.late ? 'bad' : d.state === 'Annulé' ? 'off' : d.done ? 'ok' : d.state === 'En cours' || d.state === 'À vérifier' ? 'info' : 'wait'; }
}
