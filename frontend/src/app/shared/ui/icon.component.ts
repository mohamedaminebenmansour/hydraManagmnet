import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { ICONS, IconName } from './icons';

/** `<hydra-icon name="pay" />`. Silent for screen readers: the word beside it says the same thing. */
@Component({
  selector: 'hydra-icon',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<i [class]="css()" aria-hidden="true"></i>`,
  styles: `:host { display: inline-flex; } i { font-size: inherit; }`,
})
export class IconComponent {
  readonly name = input.required<IconName>();
  protected readonly css = computed(() => `pi ${ICONS[this.name()]}${this.name() === 'busy' ? ' pi-spin' : ''}`);
}
