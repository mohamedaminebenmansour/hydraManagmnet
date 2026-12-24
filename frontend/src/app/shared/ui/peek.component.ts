import { ChangeDetectionStrategy, Component, ElementRef, inject, input, output, signal, viewChild } from '@angular/core';
import { IconComponent } from './icon.component';

/** A mouse that only passes over opens nothing. */
const WAIT_MS = 330;
/** Time to go from the word to the card with the mouse. */
const LEAVE_MS = 200;
let next = 0;

/**
 * A small card with more about what is read, without leaving the page: mouse, keyboard or finger. On a phone it comes from the bottom.
 * Never the only place for something needed to decide. `(opened)` is the moment to ask the server for its content.
 * `<hydra-peek label="Détail de la facture"> … </hydra-peek>`
 */
@Component({
  selector: 'hydra-peek',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(mouseenter)': 'over()', '(mouseleave)': 'out()', '(keydown.escape)': 'escape($event)' },
  template: `
    <button #word type="button" class="word" [attr.popovertarget]="id" popovertargetaction="show" [attr.aria-expanded]="open()"><hydra-icon name="info" />{{ label() }}</button>
    <div #card class="card" popover="auto" role="region" [id]="id" [attr.aria-label]="label()" (toggle)="toggled($any($event).newState === 'open')"><ng-content /></div>
  `,
  styles: `
    :host { display: inline-flex; }
    .word { display: inline-flex; align-items: center; gap: var(--hy-1); min-height: var(--hy-touch); padding: 0 var(--hy-1); border: 0; border-radius: var(--hy-r-s); background: none;
      color: var(--hy-brand-strong); font: 600 var(--hy-text-s)/1.3 var(--hy-font); text-align: start; cursor: pointer; }
    .word:focus-visible { outline: 3px solid var(--hy-focus); }
    .card { position: fixed; inset: auto; margin: 0; width: min(340px, calc(100vw - 2 * var(--hy-3))); max-height: min(60dvh, 420px); overflow: auto; padding: var(--hy-4);
      border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); color: var(--hy-ink); box-shadow: var(--hy-shadow); }
    @media (max-width: 640px) {
      .card { inset: auto 0 0 !important; width: 100%; max-height: 75dvh; padding: var(--hy-5) var(--hy-4); border-radius: var(--hy-r-l) var(--hy-r-l) 0 0; }
      .card::backdrop { background: var(--hy-veil); }
    }
  `,
})
export class PeekComponent {
  readonly label = input.required<string>();
  readonly opened = output<void>();
  protected readonly id = 'peek-' + ++next;
  protected readonly open = signal(false);
  private readonly word = viewChild.required<ElementRef<HTMLElement>>('word');
  private readonly card = viewChild.required<ElementRef<HTMLElement>>('card');
  private readonly view = inject(ElementRef).nativeElement.ownerDocument.defaultView as Window;
  private timer = 0;

  protected over(): void {
    this.view.clearTimeout(this.timer);
    if (!this.open() && this.mouse()) this.timer = this.view.setTimeout(() => this.show(), WAIT_MS);
  }

  protected out(): void {
    this.view.clearTimeout(this.timer);
    if (this.mouse()) this.timer = this.view.setTimeout(() => this.hide(), LEAVE_MS);
  }

  /** A finger also says « mouseenter » and « mouseleave »: there, only the press counts. */
  private mouse(): boolean { return this.view.matchMedia('(hover: hover)').matches; }

  /** Closes the card only, not the panel around it. */
  protected escape(e: Event): void {
    if (!this.open()) return;
    e.preventDefault();
    e.stopPropagation();
    this.hide();
  }

  protected toggled(open: boolean): void {
    this.open.set(open);
    if (!open) return;
    this.place();
    this.opened.emit();
  }

  private show(): void {
    const card = this.card().nativeElement;
    if (card.isConnected && !card.matches(':popover-open')) card.showPopover();
  }

  private hide(): void {
    const card = this.card().nativeElement;
    if (card.isConnected && card.matches(':popover-open')) card.hidePopover();
  }

  /** Under the word; above it when there is no room below. */
  private place(): void {
    const word = this.word().nativeElement.getBoundingClientRect();
    const card = this.card().nativeElement;
    const { offsetWidth: w, offsetHeight: h } = card;
    const { innerWidth, innerHeight } = this.view;
    card.style.left = Math.max(12, Math.min(word.left, innerWidth - w - 12)) + 'px';
    card.style.top = (word.bottom + h + 12 <= innerHeight ? word.bottom : Math.max(12, word.top - h)) + 'px';
  }
}
