import { ChangeDetectionStrategy, Component, input, model } from '@angular/core';
import { FieldComponent } from '@app/shared/forms/field.component';
import { REASONS } from './source-words';

/** « Pourquoi sans document ? » (T57, PS4): one click on a usual reason, or a few words. */
@Component({
  selector: 'app-source-reason',
  imports: [FieldComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-field label="Pourquoi sans document ?" [for]="inputId()" [optional]="optional()" [error]="error()">
      <input #why [id]="inputId()" class="hy-input" maxlength="300" autocomplete="off" placeholder="Choisissez ou écrivez" [value]="reason()"
             [attr.aria-invalid]="error() ? true : null" (input)="reason.set(why.value)" />
      <div class="chips" role="group" aria-label="Raisons habituelles">
        @for (r of reasons; track r) { <button type="button" [attr.aria-pressed]="r === reason()" (click)="reason.set(r === reason() ? '' : r)">{{ r }}</button> }
      </div>
    </hydra-field>
  `,
  styles: `
    :host { display: block; }
    .chips { display: flex; flex-wrap: wrap; gap: var(--hy-2); margin-top: var(--hy-2); }
    button { min-height: var(--hy-touch); padding: 0 var(--hy-3); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface);
      color: var(--hy-ink); font: 500 var(--hy-text)/1.2 var(--hy-font); cursor: pointer; }
    button:hover { background: var(--hy-ground); }
    button[aria-pressed='true'] { border-color: var(--hy-brand); background: var(--hy-brand-soft); color: var(--hy-brand-strong); font-weight: 600; }
    button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
  `,
})
export class SourceReasonComponent {
  readonly inputId = input.required<string>();
  readonly optional = input(false);
  readonly error = input('');
  readonly reason = model.required<string>();
  protected readonly reasons = REASONS;
}
