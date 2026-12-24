import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { MoneyComponent } from './money.component';

export interface BarPart { label: string; value: number | null | undefined; tone: 'done' | 'doing' | 'left' }

/**
 * How far something is: « Payé, en validation, reste ». The amounts come ready from the server; only the widths are made here.
 * Every part is also a word with its amount, so nothing is said by the colour alone.
 * `<hydra-bar label="Facture" [parts]="[{ label: 'Payé', value: 8000, tone: 'done' }, { label: 'Reste', value: 2000, tone: 'left' }]" />`
 */
@Component({
  selector: 'hydra-bar',
  imports: [MoneyComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="track" aria-hidden="true">@for (p of drawn(); track p.label) { <span [class]="p.tone" [style.flex-grow]="p.value"></span> }</div>
    <dl [attr.aria-label]="label()">
      @for (p of parts(); track p.label) { <div><dt><i [class]="p.tone" aria-hidden="true"></i>{{ p.label }}</dt><dd><hydra-money [value]="p.value" [unit]="true" /></dd></div> }
    </dl>
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); }
    .track { display: flex; gap: 2px; height: var(--hy-3); border-radius: var(--hy-r-s); overflow: hidden; background: var(--hy-line); }
    .track span { flex: 0 1 0; min-width: var(--hy-1); }
    .done { background: var(--hy-ok); } .doing { background: var(--hy-wait); } .left { background: var(--hy-field-line); }
    dl { display: grid; gap: var(--hy-2); margin: 0; }
    dl div { display: flex; align-items: baseline; justify-content: space-between; gap: var(--hy-3); }
    dt { display: flex; align-items: center; gap: var(--hy-2); color: var(--hy-ink-2); }
    dt i { flex: none; width: var(--hy-3); height: var(--hy-3); border-radius: var(--hy-1); }
    dd { margin: 0; font-weight: 600; }
  `,
})
export class BarComponent {
  readonly label = input.required<string>();
  readonly parts = input.required<BarPart[]>();
  /** Nothing, or less than nothing, has no width. */
  protected readonly drawn = computed(() => this.parts().filter(p => (p.value ?? 0) > 0));
}
