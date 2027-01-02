import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';
import { IconName } from './icons';
import { IconComponent } from './icon.component';

/**
 * level: BLOCK = the server will refuse it. The word is written before the sentence, so colour is never alone.
 * loss (T453): what is lost when nobody reads it: 1 a paper, 2 more than what is owed, 3 money that does not come back.
 */
export interface NextLine { level: 'INFO' | 'WARN' | 'DANGER' | 'BLOCK'; icon: IconName; text: string; loss?: number }

const RANK = { BLOCK: 0, DANGER: 1, WARN: 2, INFO: 3 };
/** 2 and 3 are about money, whatever its colour. */
const isMoney = (l: NextLine) => l.level === 'DANGER' || (l.level === 'WARN' && (l.loss ?? 0) >= 2);
const weight = (l: NextLine) => (l.level === 'BLOCK' ? 100 : l.level === 'INFO' ? 0 : 10 * Math.max(l.loss ?? 0, l.level === 'DANGER' ? 2 : 0) + 3 - RANK[l.level]);

/** What is refused, then the warning that loses the most. The others are folded: four equal warnings are read by nobody. */
export function firstAndRest(lines: readonly NextLine[]): { first: NextLine[]; rest: NextLine[]; quiet: NextLine[] } {
  const loud = lines.filter(l => l.level !== 'INFO').sort((a, b) => weight(b) - weight(a)), shown = loud.filter(l => l.level === 'BLOCK').length + 1;
  return { first: loud.slice(0, shown), rest: loud.slice(shown), quiet: lines.filter(l => l.level === 'INFO') };
}

/** « Ce qui va se passer »: the consequences, before the button. The lines come from the server; the one that loses money first, the other warnings folded (T453). */
@Component({
  selector: 'hydra-next',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section aria-live="polite" [attr.aria-busy]="busy() || null">
      <h2>Ce qui va se passer</h2>
      @if (lines().length) {
        <ul [class.old]="busy()">
          @for (l of seen(); track l.text) {
            <li [class]="money(l) ? 'DANGER' : l.level"><hydra-icon [name]="l.level === 'BLOCK' ? 'refused' : l.level === 'INFO' ? l.icon : 'late'" />
              <span>@if (l.level === 'BLOCK') { <b>Impossible.</b> } @else if (money(l)) { <b>Attention.</b> } @else if (l.level === 'WARN') { <b>À vérifier.</b> } {{ l.text }}</span></li>
          }
          @if (parts().rest.length; as n) {
            <li><button type="button" [attr.aria-expanded]="all()" (click)="all.set(!all())">{{ all() ? 'Cacher les autres points' : n === 1 ? 'Voir 1 autre point à vérifier' : 'Voir ' + n + ' autres points à vérifier' }}</button></li>
          }
          @for (l of parts().quiet; track l.text) { <li class="INFO"><hydra-icon [name]="l.icon" /><span>{{ l.text }}</span></li> }
        </ul>
      } @else { <p>{{ wait() }}</p> }
    </section>
  `,
  styles: `
    section { padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    h2 { margin: 0 0 var(--hy-3); font-size: var(--hy-text-l); }
    p { margin: 0; color: var(--hy-ink-2); }
    ul { display: grid; gap: var(--hy-2); margin: 0; padding: 0; list-style: none; }
    .old { opacity: .5; }
    li { display: flex; gap: var(--hy-2); padding: var(--hy-1) 0; overflow-wrap: anywhere; }
    li hydra-icon { margin-top: 3px; color: var(--hy-ink-2); }
    .WARN, .DANGER, .BLOCK { padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r-s); }
    .WARN { background: var(--hy-wait-soft); } .WARN b, .WARN hydra-icon { color: var(--hy-wait); }
    .DANGER, .BLOCK { background: var(--hy-bad-soft); } .DANGER b, .DANGER hydra-icon, .BLOCK b, .BLOCK hydra-icon { color: var(--hy-bad); }
    button { min-height: var(--hy-touch); padding: 0; border: 0; background: none; color: var(--hy-brand-strong); font: inherit; text-align: start; text-decoration: underline; cursor: pointer; }
    button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
  `,
})
export class NextComponent {
  readonly lines = input.required<NextLine[]>();
  readonly busy = input(false);
  readonly wait = input('Indiquez le montant et le compte.');
  protected readonly all = signal(false);
  protected readonly money = isMoney;
  protected readonly parts = computed(() => firstAndRest(this.lines()));
  protected readonly seen = computed(() => (this.all() ? [...this.parts().first, ...this.parts().rest] : this.parts().first));
}

/** On a phone « Ce qui va se passer » is after the whole form: the one thing that loses money is also said here, under the amount. */
@Component({
  selector: 'hydra-next-first',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `@if (line(); as l) { <p><hydra-icon name="late" /><span><b>{{ l.level === 'BLOCK' ? 'Impossible.' : 'Attention.' }}</b> {{ l.text }}</span></p> }`,
  styles: `
    :host { display: none; }
    p { display: flex; gap: var(--hy-2); margin: 0; padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r-s); background: var(--hy-bad-soft); overflow-wrap: anywhere; }
    b, hydra-icon { color: var(--hy-bad); }
    @media (max-width: 700px) { :host { display: block; } }
  `,
})
export class NextFirstComponent {
  readonly lines = input.required<NextLine[]>();
  protected readonly line = computed(() => firstAndRest(this.lines()).first.find(l => l.level === 'BLOCK' || isMoney(l)) ?? null);
}
