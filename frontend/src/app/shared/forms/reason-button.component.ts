import { ChangeDetectionStrategy, Component, input, output, signal } from '@angular/core';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconName } from '@app/shared/ui/icons';

/** An action that takes something back and needs a written reason: the button opens one line, the reason goes out with the second press. */
@Component({
  selector: 'hydra-reason-button',
  imports: [ButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (open()) {
      <label [for]="inputId()">{{ ask() }}</label>
      <span class="line">
        @for (w of ready(); track w) { <hydra-button [label]="w" [busy]="busy()" (press)="confirmed.emit(w)" /> }
        <input #r class="hy-input" [id]="inputId()" maxlength="300" [value]="reason()" (input)="reason.set(r.value)" />
        <hydra-button kind="danger" [icon]="icon()" [label]="label()" [busy]="busy()" [disabled]="reason().trim().length < 3" (press)="confirmed.emit(reason().trim())" />
        <hydra-button kind="quiet" label="Garder" (press)="open.set(false)" />
      </span>
    } @else { <hydra-button kind="quiet" [icon]="icon()" [label]="label()" (press)="open.set(true)" /> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-1); justify-items: start; }
    label { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 600; }
    .line { display: flex; flex-wrap: wrap; gap: var(--hy-2); align-items: center; }
  `,
})
export class ReasonButtonComponent {
  readonly inputId = input.required<string>();
  readonly label = input.required<string>();
  readonly ask = input('Pourquoi ?');
  readonly icon = input<IconName>('remove');
  /** The usual reasons: one press is the whole act. */
  readonly ready = input<string[]>([]);
  readonly busy = input(false);
  readonly confirmed = output<string>();
  protected readonly open = signal(false);
  protected readonly reason = signal('');
}
