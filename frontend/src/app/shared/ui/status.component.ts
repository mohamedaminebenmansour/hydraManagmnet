import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { IconName } from './icons';
import { IconComponent } from './icon.component';
import { ArabicComponent } from './arabic.component';

export type Tone = 'ok' | 'wait' | 'bad' | 'info' | 'off';
const ICON: Record<Tone, IconName> = { ok: 'ok', wait: 'waiting', bad: 'late', info: 'info', off: 'history' };

/** A state: colour + icon + word, always the three. `<hydra-status tone="wait" label="Chez le gérant" />` */
@Component({
  selector: 'hydra-status',
  imports: [ArabicComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<span [class]="tone()"><hydra-icon [name]="shown()" />{{ label() }}<hydra-ar [of]="label()" /></span>`,
  styles: `
    span { display: inline-flex; align-items: center; gap: 6px; padding: 3px var(--hy-2); border-radius: var(--hy-r-s);
      font-weight: 600; font-size: var(--hy-text-s); white-space: nowrap; }
    @media (max-width: 640px) { span { white-space: normal; } }
    .ok { color: var(--hy-ok); background: var(--hy-ok-soft); }
    .wait { color: var(--hy-wait); background: var(--hy-wait-soft); }
    .bad { color: var(--hy-bad); background: var(--hy-bad-soft); }
    .info { color: var(--hy-info); background: var(--hy-info-soft); }
    .off { color: var(--hy-ink-2); background: var(--hy-ground); }
  `,
})
export class StatusComponent {
  readonly tone = input.required<Tone>();
  readonly label = input.required<string>();
  readonly icon = input<IconName>();
  protected readonly shown = computed(() => this.icon() ?? ICON[this.tone()]);
}
