import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { IconName } from './icons';
import { IconComponent } from './icon.component';
import { ButtonComponent } from './button.component';

/** Nothing to show: why, and what to do. `<hydra-empty text="Aucune facture à payer." action="Nouvelle facture" (press)="add()" />` */
@Component({
  selector: 'hydra-empty',
  imports: [IconComponent, ButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-icon [name]="icon()" />
    <p>{{ text() }}</p>
    @if (action()) { <hydra-button [label]="action()" (press)="press.emit()" /> }
  `,
  styles: `
    :host { display: grid; justify-items: center; gap: var(--hy-3); padding: var(--hy-6) var(--hy-4); text-align: center; color: var(--hy-ink-2); }
    hydra-icon { font-size: var(--hy-title-l); }
    p { margin: 0; max-width: 46ch; }
  `,
})
export class EmptyComponent {
  readonly text = input.required<string>();
  readonly icon = input<IconName>('empty');
  readonly action = input('');
  readonly press = output<void>();
}
