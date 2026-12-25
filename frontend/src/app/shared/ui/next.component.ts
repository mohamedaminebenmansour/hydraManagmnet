import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { IconName } from './icons';
import { IconComponent } from './icon.component';

/** level: BLOCK = the server will refuse it. The word is written before the sentence, so colour is never alone. */
export interface NextLine { level: 'INFO' | 'WARN' | 'DANGER' | 'BLOCK'; icon: IconName; text: string }

/** « Ce qui va se passer »: the consequences, before the button. The lines come from the server, the blocking ones first. */
@Component({
  selector: 'hydra-next',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section aria-live="polite" [attr.aria-busy]="busy() || null">
      <h2>Ce qui va se passer</h2>
      @if (sorted().length) {
        <ul [class.old]="busy()">
          @for (l of sorted(); track l.text) {
            <li [class]="l.level"><hydra-icon [name]="l.level === 'BLOCK' ? 'refused' : l.level === 'WARN' || l.level === 'DANGER' ? 'late' : l.icon" />
              <span>@if (l.level === 'BLOCK') { <b>Impossible.</b> } @else if (l.level === 'DANGER') { <b>Attention.</b> } @else if (l.level === 'WARN') { <b>À vérifier.</b> } {{ l.text }}</span></li>
          }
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
  `,
})
export class NextComponent {
  readonly lines = input.required<NextLine[]>();
  readonly busy = input(false);
  readonly wait = input('Indiquez le montant et le compte.');
  private static readonly ORDER = { BLOCK: 0, DANGER: 1, WARN: 2, INFO: 3 };
  protected readonly sorted = computed(() => [...this.lines()].sort((a, b) => NextComponent.ORDER[a.level] - NextComponent.ORDER[b.level]));
}
