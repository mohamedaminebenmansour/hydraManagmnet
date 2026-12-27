import { ChangeDetectionStrategy, Component, computed, effect, input, model, output, signal, untracked } from '@angular/core';
import { QuickDates, dateText, quickDates, readDate } from './date-text';

/**
 * A date always written jj/mm/aaaa, whatever the language of the browser (the field « date » of the browser shows mm/dd/yyyy on an
 * English Windows). `value` is ISO (`2026-12-20`) or ''. While the text is not a date, `value` keeps '' and the field says it.
 * `unreadable` tells the page, so it can refuse to go on instead of losing what was typed (T305).
 * `quick="past"` adds « Aujourd'hui » and « Hier » under it, `quick="due"` « Aujourd'hui » and « Fin du mois » (T138).
 */
@Component({
  selector: 'hydra-date-input',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="box"><input class="hy-input" type="text" inputmode="numeric" autocomplete="off" placeholder="jj/mm/aaaa" maxlength="10"
           [id]="inputId()" [value]="text()" [disabled]="disabled()" [attr.aria-invalid]="wrong() || null"
           [attr.aria-label]="label() || null" (input)="typed($any($event.target).value)" (blur)="leave()" />
    <span aria-hidden="true"><i class="pi pi-calendar"></i></span></div>
    @if (quicks().length) {
      <div class="quick">@for (q of quicks(); track q.value) { <button type="button" [disabled]="disabled()" [attr.aria-pressed]="q.value === value()" (click)="choose(q.value)">{{ q.label }}</button> }</div>
    }
  `,
  styles: `
    :host { display: block; }
    .box { position: relative; }
    input { padding-right: 40px; font-variant-numeric: tabular-nums; }
    span { position: absolute; right: var(--hy-3); top: 0; bottom: 0; display: flex; align-items: center; color: var(--hy-ink-2); pointer-events: none; }
    .quick { display: flex; flex-wrap: wrap; gap: var(--hy-2); margin-top: var(--hy-2); }
    button { min-height: var(--hy-touch); padding: 0 var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface);
      color: var(--hy-brand-strong); font: 500 var(--hy-text)/1.2 var(--hy-font); cursor: pointer; }
    button[aria-pressed=true] { border-color: var(--hy-brand); background: var(--hy-brand-soft); font-weight: 600; }
    button:focus-visible { outline: 3px solid var(--hy-focus); }
  `,
})
export class DateInputComponent {
  readonly inputId = input.required<string>();
  /** For a field without a visible label (filter bars). */
  readonly label = input('');
  readonly disabled = input(false);
  readonly quick = input<QuickDates | ''>('');
  readonly value = model<string>('');
  /** true when the person leaves a text that is not a date, false when it is one again. Never in the middle of the typing. */
  readonly unreadable = output<boolean>();
  protected readonly quicks = computed(() => { const kind = this.quick(); return kind ? quickDates(kind) : []; });
  protected readonly text = signal('');
  protected readonly wrong = signal(false);
  private said = false;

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
    if (v !== undefined) this.say(false);
    if (v !== undefined && v !== this.value()) this.value.set(v);
    if (v === undefined && this.value()) this.value.set('');
  }

  protected choose(iso: string): void {
    this.wrong.set(false);
    this.say(false);
    this.text.set(dateText(iso));
    this.value.set(iso);
  }

  private say(wrong: boolean): void {
    if (wrong !== this.said) this.unreadable.emit(wrong);
    this.said = wrong;
  }

  protected leave(): void {
    const v = readDate(this.text());
    if (v) this.text.set(dateText(v));
    if (v === undefined) this.say(true);
  }
}
