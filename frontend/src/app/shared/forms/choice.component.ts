import { ChangeDetectionStrategy, Component, input, model } from '@angular/core';
import { IconName } from '@app/shared/ui/icons';
import { IconComponent } from '@app/shared/ui/icon.component';

export interface ChoiceOption { value: string; label: string; icon: IconName }

/** Two to four choices, all visible (radio buttons drawn side by side). */
@Component({
  selector: 'hydra-choice',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <fieldset>
      <legend>{{ label() }}</legend>
      @for (o of options(); track o.value) {
        <label [class.on]="o.value === value()">
          <input type="radio" [name]="label()" [value]="o.value" [checked]="o.value === value()" (change)="value.set(o.value)" />
          <hydra-icon [name]="o.icon" /> {{ o.label }}
        </label>
      }
    </fieldset>
  `,
  styles: `
    fieldset { display: flex; gap: var(--hy-1); margin: 0; padding: var(--hy-1); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-ground); }
    legend, input { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    label { display: flex; flex: 1; align-items: center; justify-content: center; gap: var(--hy-2); min-height: var(--hy-touch); padding: 0 var(--hy-2);
      border-radius: var(--hy-r); color: var(--hy-ink-2); font-weight: 600; cursor: pointer; }
    label:hover { color: var(--hy-ink); }
    .on { background: var(--hy-surface); color: var(--hy-brand-strong); box-shadow: 0 0 0 1px var(--hy-brand); }
    label:has(:focus-visible) { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    @media (max-width: 480px) { fieldset { flex-wrap: wrap; } label { min-width: min-content; flex-direction: column; gap: 2px; text-align: center; min-height: 60px; font-size: var(--hy-text-s); } }
  `,
})
export class ChoiceComponent {
  readonly label = input.required<string>();
  readonly options = input.required<ChoiceOption[]>();
  readonly value = model.required<string>();
}
