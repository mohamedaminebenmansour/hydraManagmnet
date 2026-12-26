import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { IconComponent } from '@app/shared/ui/icon.component';
import { ArabicComponent } from '@app/shared/ui/arabic.component';

/**
 * Frame of one field: label above, the control, then the error or the help. `origin` says why HYDRA filled it.
 * `<hydra-field label="Chantier" for="site" [error]="errors().site"> <input id="site" class="hy-input" /> </hydra-field>`
 */
@Component({
  selector: 'hydra-field',
  imports: [ArabicComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <label [attr.for]="for()">{{ label() }}@if (optional()) { <span>facultatif</span> }<hydra-ar [of]="label()" /></label>
    <ng-content />
    @if (error()) {
      <p class="bad" [id]="for() + '-error'"><hydra-icon name="late" /> {{ error() }}</p>
    } @else if (origin()) {
      <p><hydra-icon name="info" /> {{ origin() }}</p>
    } @else if (help()) {
      <p>{{ help() }}</p>
    }
  `,
  styles: `
    :host { display: grid; gap: 6px; min-width: 0; }
    label { font-weight: 600; }
    label span { margin-left: var(--hy-1); font-size: var(--hy-text-s); font-weight: 400; color: var(--hy-ink-2); }
    p { margin: 0; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .bad { color: var(--hy-bad); font-weight: 600; }
  `,
})
export class FieldComponent {
  readonly label = input.required<string>();
  /** id of the control, so a click on the label goes into it. */
  readonly for = input.required<string>();
  readonly optional = input(false);
  readonly help = input('');
  readonly origin = input<string | null>('');
  readonly error = input<string | null | undefined>('');
}
