import { ChangeDetectionStrategy, Component, computed, input, model } from '@angular/core';
import { IconComponent } from '@app/shared/ui/icon.component';
import { FAMILIES, SiteCondition } from './site-day.api';
import { ArabicComponent } from '@app/shared/ui/arabic.component';

/** T116 (FJ15): the ground, the water, the depth, the access and the weather of the day, by touch. Closed at first: the usual day is copied, not typed. */
@Component({
  selector: 'app-day-conditions',
  imports: [ArabicComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <details>
      <summary><strong>Conditions du chantier<hydra-ar [of]="'Conditions du chantier'" /></strong><small>{{ words() || 'Facultatif : sol, eau, profondeur, accès, météo' }}</small></summary>
      @for (f of families(); track f.value) {
        <fieldset>
          <legend>{{ f.label }}<hydra-ar [of]="f.label" /></legend>
          @for (c of f.list; track c.id) {
            <button type="button" [attr.aria-pressed]="on(c.id)" (click)="toggle(c.id)">@if (on(c.id)) { <hydra-icon name="ok" /> }{{ c.label }}</button>
          }
        </fieldset>
      }
    </details>
  `,
  styles: `
    details { border: 1px solid var(--hy-line); border-radius: var(--hy-r); padding: 0 var(--hy-3); }
    summary { display: grid; gap: var(--hy-1); padding: var(--hy-3) 0; min-height: var(--hy-touch); cursor: pointer; }
    small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    fieldset { display: flex; flex-wrap: wrap; gap: var(--hy-2); margin: 0 0 var(--hy-3); padding: 0; border: 0; }
    legend { padding: 0 0 var(--hy-1); font-size: var(--hy-text-s); font-weight: 600; }
    button { display: inline-flex; align-items: center; gap: var(--hy-1); min-height: var(--hy-touch); padding: 0 var(--hy-3); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r);
      background: var(--hy-surface); color: var(--hy-ink); font: inherit; cursor: pointer; }
    button[aria-pressed='true'] { border-color: var(--hy-brand); color: var(--hy-brand); font-weight: 600; }
    button:focus-visible, summary:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
  `,
})
export class DayConditionsComponent {
  readonly offered = input.required<readonly SiteCondition[]>();
  readonly chosen = model.required<readonly string[]>();
  protected readonly families = computed(() => FAMILIES.map(f => ({ ...f, list: this.offered().filter(c => c.family === f.value) })).filter(f => f.list.length));
  protected readonly words = computed(() => this.offered().filter(c => this.on(c.id)).map(c => c.label).join(', '));

  protected on(id: string): boolean { return this.chosen().includes(id); }
  protected toggle(id: string): void { this.chosen.update(all => all.includes(id) ? all.filter(x => x !== id) : [...all, id]); }
}
