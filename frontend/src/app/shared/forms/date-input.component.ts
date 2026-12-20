import { ChangeDetectionStrategy, Component, effect, input, model, signal, untracked } from '@angular/core';
import { dateText, readDate } from './date-text';

/**
 * A date always written jj/mm/aaaa, whatever the language of the browser (the field « date » of the browser shows mm/dd/yyyy on an
 * English Windows). `value` is ISO (`2026-12-20`) or ''. While the text is not a date, `value` keeps '' and the field says it.
 */
@Component({
  selector: 'hydra-date-input',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <input class="hy-input" type="text" inputmode="numeric" autocomplete="off" placeholder="jj/mm/aaaa" maxlength="10"
           [id]="inputId()" [value]="text()" [disabled]="disabled()" [attr.aria-invalid]="wrong() || null"
           [attr.aria-label]="label() || null" (input)="typed($any($event.target).value)" (blur)="leave()" />
    <span aria-hidden="true"><i class="pi pi-calendar"></i></span>
  `,
  styles: `
    :host { position: relative; display: block; }
    input { padding-right: 40px; font-variant-numeric: tabular-nums; }
    span { position: absolute; right: var(--hy-3); top: 0; bottom: 0; display: flex; align-items: center; color: var(--hy-ink-2); pointer-events: none; }
  `,
})
export class DateInputComponent {
  readonly inputId = input.required<string>();
  /** For a field without a visible label (filter bars). */
  readonly label = input('');
  readonly disabled = input(false);
  readonly value = model<string>('');
  protected readonly text = signal('');
  protected readonly wrong = signal(false);

  constructor() {
    // A value given by the page is written in full; while typing, the text of the person stays as it is.
    effect(() => {
      const v = this.value() ?? '';
      if ((readDate(untracked(this.text)) ?? '') !== v) this.text.set(dateText(v));
    });
  }

  protected typed(text: string): void {
    this.text.set(text);
    const v = readDate(text);
    this.wrong.set(v === undefined);
    if (v !== undefined && v !== this.value()) this.value.set(v);
    if (v === undefined && this.value()) this.value.set('');
  }

  protected leave(): void {
    const v = readDate(this.text());
    if (v) this.text.set(dateText(v));
  }
}
