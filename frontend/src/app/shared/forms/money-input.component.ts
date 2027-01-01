import { ChangeDetectionStrategy, Component, effect, input, model, output, signal, untracked } from '@angular/core';
import { moneyText } from '@app/shared/ui/money.component';
import { readMoney } from './money-text';

/**
 * Amount in TND. Accepts what people type, shows `1 250,500` when they leave the field, never rounds in silence.
 * `unreadable` is true while the text is not an amount, so the page says it instead of sending something else.
 */
@Component({
  selector: 'hydra-money-input',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <input class="hy-input" [class.big]="big()" type="text" inputmode="decimal" autocomplete="off" [placeholder]="placeholder()"
           [id]="inputId()" [value]="text()" [attr.aria-invalid]="invalid() || null" [attr.aria-describedby]="invalid() ? inputId() + '-error' : null"
           (input)="typed($any($event.target).value)" (blur)="leave()" (focus)="$any($event.target).select()" />
    <span aria-hidden="true">TND</span>
  `,
  styles: `
    :host { position: relative; display: block; }
    input { padding-right: max(56px, 3em); text-align: right; font-variant-numeric: tabular-nums; }
    .big { min-height: 60px; font-size: var(--hy-title); font-weight: 700; }
    .big::placeholder { font-weight: 400; } /* an empty amount must not look like an amount */
    span { position: absolute; right: var(--hy-3); top: 0; bottom: 0; display: flex; align-items: center; color: var(--hy-ink-2); font-weight: 600; pointer-events: none; }
  `,
})
export class MoneyInputComponent {
  readonly inputId = input.required<string>();
  readonly big = input(false);
  readonly placeholder = input('0,000');
  readonly invalid = input(false);
  readonly value = model<number | null>(null);
  readonly unreadable = output<boolean>();
  protected readonly text = signal('');

  constructor() {
    // A value given by the page is written in full; while typing, the text of the person stays as it is.
    effect(() => {
      const v = this.value();
      if ((readMoney(untracked(this.text)) ?? null) !== v) this.text.set(v == null ? '' : moneyText(v));
    });
  }

  protected typed(text: string): void {
    this.text.set(text);
    const v = readMoney(text);
    this.unreadable.emit(v === undefined);
    this.value.set(v ?? null);
  }

  protected leave(): void {
    const v = readMoney(this.text());
    if (v != null) this.text.set(moneyText(v));
  }
}
