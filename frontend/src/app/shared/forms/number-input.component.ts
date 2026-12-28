import { ChangeDetectionStrategy, Component, computed, effect, input, model, signal, untracked } from '@angular/core';
import { decimalText, readDecimal } from './number-text';

/**
 * T312: the box for every quantity, rate or factor. `<hydra-number-input inputId="qty" [value]="qty()" (valueChange)="qty.set($event)" />`
 * A box `type="number"` lost what was typed before a dot: 2.5 became 5. Here the text stays as typed, a dot or a comma is the decimal sign, and the number is written
 * the French way when the person leaves. What is not a number is said under the box, never changed or rounded in silence. For an amount: `hydra-money-input`.
 */
@Component({
  selector: 'hydra-number-input',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <input class="hy-input" type="text" [attr.inputmode]="negative() ? null : decimals() ? 'decimal' : 'numeric'" autocomplete="off" [placeholder]="placeholder()" [id]="inputId()" [value]="text()"
           [attr.aria-invalid]="wrong() || null" [attr.aria-describedby]="wrong() ? inputId() + '-wrong' : null"
           (input)="typed($any($event.target).value)" (blur)="leave()" (focus)="$any($event.target).select()" />
    @if (wrong()) { <small [id]="inputId() + '-wrong'" role="alert">{{ decimals() ? 'Un nombre, avec ' + decimals() + ' chiffres au plus après la virgule.' : 'Un nombre entier, sans virgule.' }}</small> }
  `,
  styles: `
    :host { display: block; flex: 1 1 auto; min-width: 0; }
    input { text-align: right; font-variant-numeric: tabular-nums; }
    small { display: block; margin-top: var(--hy-1); font-size: var(--hy-text-s); font-weight: 600; color: var(--hy-bad); }
  `,
})
export class NumberInputComponent {
  readonly inputId = input.required<string>();
  readonly value = model<number | null>(null);
  /** How many decimals the server keeps for this number. 0: a whole number (pieces, days). */
  readonly decimals = input(3);
  readonly negative = input(false);
  readonly placeholder = input('');
  protected readonly text = signal('');
  private readonly left = signal(true);
  private readonly read = computed(() => readDecimal(this.text(), this.decimals(), this.negative()));
  /** A page reads it before it saves: while it is true, `value` is null (T333). « - » alone is the beginning of a number: it is said only when the person leaves. */
  readonly wrong = computed(() => this.read() === undefined && (this.left() || !/^\s*[-−]?[.,]?\s*$/.test(this.text())));

  constructor() {
    // A value given by the page is written in full; while typing, the text of the person stays as it is.
    effect(() => {
      const v = this.value();
      if ((untracked(this.read) ?? null) !== v) this.text.set(decimalText(v, untracked(this.decimals)));
    });
  }

  protected typed(text: string): void {
    this.left.set(false);
    this.text.set(text);
    this.value.set(this.read() ?? null);
  }

  protected leave(): void {
    this.left.set(true);
    const v = this.read();
    if (v != null) this.text.set(decimalText(v, this.decimals()));
  }
}
