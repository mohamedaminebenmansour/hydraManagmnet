import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { IconName } from './icons';
import { IconComponent } from './icon.component';

export type ChainState = 'DONE' | 'NOW' | 'TODO' | 'NONE' | 'BAD';
export interface ChainStep { label: string; state: ChainState; text: string; date?: string | null; link?: string | null }
const LOOK: Record<ChainState, { icon: IconName; word: string }> = {
  DONE: { icon: 'ok', word: 'Fait' }, NOW: { icon: 'waiting', word: 'En attente' }, TODO: { icon: 'more', word: 'Pas encore' },
  NONE: { icon: 'info', word: 'Manque' }, BAD: { icon: 'refused', word: 'Arrêté' },
};

/** The path of one fact, step after step: what is done, what waits, where it goes. `<hydra-chain [steps]="steps()" />` */
@Component({
  selector: 'hydra-chain',
  imports: [DatePipe, IconComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ol>
      @for (s of steps(); track $index) {
        <li [class]="s.state">
          @let l = look(s.state);
          <hydra-icon [name]="s.state === 'TODO' ? 'waiting' : l.icon" />
          <div>
            <b>{{ s.label }}</b> <span class="word">{{ l.word }}</span>
            <p>@if (s.link) { <a [routerLink]="s.link">{{ s.text }}</a> } @else { {{ s.text }} } @if (s.date) { <small>{{ s.date | date: 'dd/MM/yyyy' }}</small> }</p>
          </div>
        </li>
      }
    </ol>
  `,
  styles: `
    ol { display: grid; margin: 0; padding: 0; list-style: none; }
    li { position: relative; display: grid; grid-template-columns: 24px minmax(0, 1fr); gap: var(--hy-2); padding-bottom: var(--hy-3); color: var(--c); }
    li:not(:last-child)::before { content: ''; position: absolute; left: 7px; top: 22px; bottom: 0; border-left: 2px solid var(--hy-line); }
    li:last-child { padding-bottom: 0; }
    li hydra-icon { margin-top: 3px; }
    b { color: var(--hy-ink); }
    .word { font-size: var(--hy-text-s); font-weight: 600; }
    p { margin: 0; color: var(--hy-ink-2); overflow-wrap: anywhere; }
    a { color: var(--hy-brand); }
    small { font-size: var(--hy-text-s); }
    .DONE { --c: var(--hy-ok); } .NOW { --c: var(--hy-wait); } .BAD { --c: var(--hy-bad); } .TODO, .NONE { --c: var(--hy-ink-2); }
  `,
})
export class ChainComponent {
  readonly steps = input.required<ChainStep[]>();
  protected readonly look = (s: ChainState) => LOOK[s];
}
