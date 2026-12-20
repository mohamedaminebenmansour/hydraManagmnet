import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { IconComponent } from './icon.component';
import { ButtonComponent } from './button.component';

/** A failed load, never shown as an empty list. `<hydra-error text="Impossible de charger les factures." (retry)="load()" />` */
@Component({
  selector: 'hydra-error',
  imports: [IconComponent, ButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div role="alert">
      <hydra-icon name="late" />
      <span>{{ text() }}</span>
      @if (canRetry()) { <hydra-button label="Réessayer" icon="retry" (press)="retry.emit()" /> }
    </div>
  `,
  styles: `
    div { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); padding: var(--hy-3) var(--hy-4);
      border-radius: var(--hy-r); background: var(--hy-bad-soft); color: var(--hy-bad); font-weight: 600; }
    span { flex: 1 1 200px; }
  `,
})
export class ErrorComponent {
  readonly text = input.required<string>();
  readonly canRetry = input(true);
  readonly retry = output<void>();
}
