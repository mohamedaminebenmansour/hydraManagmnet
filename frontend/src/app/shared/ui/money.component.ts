import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

const TND = new Intl.NumberFormat('fr-FR', { minimumFractionDigits: 3, maximumFractionDigits: 3 });

/** `12 345,678`. No value is « — », never 0: a hidden or unknown amount must not look like an empty box. */
export function moneyText(value: number | null | undefined, signed = false): string {
  if (value == null || Number.isNaN(value)) return '—';
  const sign = value < 0 ? '−' : signed && value > 0 ? '+' : '';
  return sign + TND.format(Math.abs(value)).replace(/\u202f/g, '\u00a0'); // the narrow space is too tight in our font
}

/** An amount in TND: three decimals, a sign and red when negative. `<hydra-money [value]="left()" />` */
@Component({
  selector: 'hydra-money',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<span [class.bad]="(value() ?? 0) < 0">{{ text() }}@if (unit() && value() != null) { <small>TND</small> }</span>`,
  styles: `
    span { font-variant-numeric: tabular-nums; white-space: nowrap; }
    .bad { color: var(--hy-bad); }
    small { margin-left: var(--hy-1); font-size: var(--hy-text-s); font-weight: 500; color: var(--hy-ink-2); }
  `,
})
export class MoneyComponent {
  readonly value = input.required<number | null | undefined>();
  readonly signed = input(false);
  readonly unit = input(false);
  protected readonly text = computed(() => moneyText(this.value(), this.signed()));
}
