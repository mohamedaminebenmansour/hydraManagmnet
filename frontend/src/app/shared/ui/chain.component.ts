import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { IconComponent } from './icon.component';
import { IconName } from './icons';

export interface ChainLink { title: string; detail: string; tone: 'ok' | 'wait' | 'bad' | 'none'; link?: string }

/** The chain of a record: each step is a link, a missing one is grey and says so, the one that waits is orange. `<hydra-chain [steps]="steps()" />` */
@Component({
  selector: 'hydra-chain',
  imports: [IconComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ol [class.column]="column()">
      @for (s of steps(); track s.title) {
        <li [class]="s.tone">
          <hydra-icon [name]="icons[s.tone]" />
          <span>@if (s.link) { <a [routerLink]="s.link">{{ s.title }}</a> } @else { <b>{{ s.title }}</b> }<small>{{ s.detail }}</small></span>
        </li>
      }
    </ol>
  `,
  styles: `
    ol { display: flex; margin: 0; padding: 0; list-style: none; }
    li { position: relative; flex: 1 1 0; min-width: 0; padding: 0 var(--hy-3) 0 0; }
    li hydra-icon { position: relative; z-index: 1; padding-inline-end: var(--hy-2); background: var(--hy-surface); font-size: var(--hy-text-l); }
    li:not(:last-child)::before { content: ''; position: absolute; inset: 9px var(--hy-2) auto 0; border-top: 2px solid var(--hy-line); }
    span { display: block; margin-top: var(--hy-1); overflow-wrap: anywhere; }
    a { color: var(--hy-brand-strong); font-weight: 600; }
    a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    b { font-weight: 600; }
    small { display: block; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .ok hydra-icon { color: var(--hy-ok); }
    .wait hydra-icon, .wait small { color: var(--hy-wait); }
    .wait small { font-weight: 600; }
    .bad hydra-icon, .bad small { color: var(--hy-bad); }
    .none hydra-icon, .none b { color: var(--hy-ink-2); font-weight: 500; }
    .column { display: grid; }
    .column li { display: flex; gap: var(--hy-1); padding: 0 0 var(--hy-3); }
    .column li:not(:last-child)::before { inset: var(--hy-4) auto 0 8px; border-top: 0; border-inline-start: 2px solid var(--hy-line); }
    .column li hydra-icon { padding: 0 var(--hy-1) var(--hy-1) 0; align-self: start; }
    .column span { margin: 0; }
    @media (max-width: 860px) {
      ol { display: grid; }
      li { display: flex; gap: var(--hy-1); padding: 0 0 var(--hy-3); }
      li:not(:last-child)::before { inset: var(--hy-4) auto 0 8px; border-top: 0; border-inline-start: 2px solid var(--hy-line); }
      li hydra-icon { padding: 0 var(--hy-1) var(--hy-1) 0; align-self: start; }
      span { margin: 0; }
    }
  `,
})
export class ChainComponent {
  readonly steps = input.required<ChainLink[]>();
  /** In a panel: from top to bottom. */
  readonly column = input(false);
  protected readonly icons: Record<ChainLink['tone'], IconName> = { ok: 'ok', wait: 'waiting', bad: 'refused', none: 'none' };
}
