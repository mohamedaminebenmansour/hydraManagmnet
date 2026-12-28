import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, effect, inject, input, model, signal, untracked, viewChild } from '@angular/core';
import { AlertComponent } from './alert.component';
import { ButtonComponent } from './button.component';
import { Messages, SaidError } from './messages.service';
import { Typing } from '../forms/typing';
import { ArabicComponent } from './arabic.component';

/**
 * Side panel, or a small window in the middle (`kind="window"`, with its own « Annuler » in `foot`): the list stays behind, with its filters. Closes with Échap, « Fermer » or a click beside it.
 * `kind="sheet"` (T70): the side panel, which comes from the bottom on a phone. For filters, so the list stays in view.
 * Closing asks first when something was typed, so typing is never lost: `dirty` says it, or the panel sees it by itself (T317). « Back » asks too. The browser's own dialog keeps the keyboard inside
 * and gives the focus back to the button that opened it.
 * T138: an error said while it is open is written above its buttons, because the corner of the page is behind it.
 * `<hydra-panel title="Nouvelle opération" [(open)]="open" [dirty]="form.dirty"> … <div foot> … </div></hydra-panel>`
 */
@Component({
  selector: 'hydra-panel',
  imports: [ArabicComponent, AlertComponent, ButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <dialog #box [class.window]="kind() === 'window'" [class.sheet]="kind() === 'sheet'" [attr.aria-label]="title()" (cancel)="$event.preventDefault(); ask()"
            (keydown.escape)="$event.preventDefault(); ask()" (close)="open.set(false)" (click)="beside($event)">
      @if (open()) {
        <div class="inside">
          <header>
            <h2>{{ title() }}<hydra-ar [of]="title()" /></h2>
            @if (kind() !== 'window') { <hydra-button label="Fermer" icon="close" (press)="ask()" /> }
          </header>
          @if (asking()) {
            <div class="ask" role="alert">
              <span>Fermer sans enregistrer ? Ce que vous avez écrit ou dit sera perdu.</span>
              <hydra-button label="Continuer à écrire" (press)="asking.set(false)" />
              <hydra-button label="Fermer sans enregistrer" kind="danger" (press)="open.set(false)" />
            </div>
          }
          <div class="body" (input)="saw($event)"><ng-content /></div>
          @for (e of errors(); track e) {
            <hydra-alert tone="bad" [title]="e.summary ?? 'Erreur'" [text]="e.detail" [closable]="true" (closed)="close(e)" />
          }
          <footer><ng-content select="[foot]" /></footer>
        </div>
      }
    </dialog>
  `,
  styles: `
    dialog { margin: 0 0 0 auto; width: min(560px, 100%); height: 100dvh; max-width: none; max-height: none; padding: 0; border: 0;
      background: var(--hy-surface); color: var(--hy-ink); box-shadow: var(--hy-shadow); }
    dialog::backdrop { background: var(--hy-veil); }
    .window { margin: auto; width: min(480px, calc(100% - 2 * var(--hy-4))); height: fit-content; max-height: calc(100dvh - 2 * var(--hy-4));
      border-radius: var(--hy-r-l); }
    .window footer { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: var(--hy-2); }
    .sheet { width: min(400px, 100%); }
    @media (max-width: 640px) {
      .sheet { margin: auto 0 0; width: 100%; height: fit-content; max-height: 85dvh; border-radius: var(--hy-r-l) var(--hy-r-l) 0 0; }
      .sheet .inside { max-height: 85dvh; }
    }
    .inside { display: flex; flex-direction: column; height: 100%; }
    header { display: flex; align-items: center; justify-content: space-between; gap: var(--hy-3); padding: var(--hy-3) var(--hy-5);
      border-bottom: 1px solid var(--hy-line); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    .body { flex: 1; overflow: auto; padding: var(--hy-4) var(--hy-5); }
    hydra-alert { padding: var(--hy-2) var(--hy-5); }
    footer { padding: var(--hy-3) var(--hy-5); border-top: 1px solid var(--hy-line); }
    footer:empty { display: none; }
    /* T127, DESIGN-RULES §2: on a phone the button that saves takes the whole width, under the thumb. */
    @media (max-width: 640px) {
      header, .body, footer, hydra-alert { padding-inline: var(--hy-4); }
      footer:not(:empty) { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-2); }
      .window footer { grid-template-columns: repeat(auto-fit, minmax(120px, 1fr)); }
    }
    .ask { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); padding: var(--hy-3) var(--hy-5);
      background: var(--hy-wait-soft); color: var(--hy-wait); font-weight: 600; }
    .ask span { flex: 1 1 100%; }
  `,
})
export class PanelComponent {
  readonly title = input.required<string>();
  readonly kind = input<'side' | 'window' | 'sheet'>('side');
  /** Left out: a text written in the panel counts. */
  readonly dirty = input<boolean>();
  readonly open = model(false);
  protected readonly asking = signal(false);
  /** The boxes a word was typed in. One that HYDRA emptied after it saved, or that is gone, holds nothing more. */
  private readonly wrote = new Set<HTMLInputElement>();
  private readonly typing = inject(Typing);
  private readonly box = viewChild.required<ElementRef<HTMLDialogElement>>('box');

  protected readonly errors = signal<SaidError[]>([]);
  private readonly messages = inject(Messages);

  constructor() {
    inject(DestroyRef).onDestroy(() => { this.typing.closed(this); this.messages.windowClosed(this.errors); });
    effect(() => {
      const el = this.box().nativeElement;
      const open = this.open();
      if (open && !el.open) { this.asking.set(false); this.wrote.clear(); el.showModal(); this.typing.opened(this); untracked(() => this.messages.windowOpened(this.errors)); }
      if (!open && el.open) { el.close(); this.typing.closed(this); untracked(() => this.messages.windowClosed(this.errors)); }
    });
  }

  protected close(e: SaidError): void {
    this.errors.update(list => list.filter(x => x !== e));
  }

  unsent(): boolean { return this.open() && (this.dirty() ?? [...this.wrote].some(b => b.isConnected && !!b.value.trim())); }

  /** Words only: a search, a filter or a date is chosen again in one touch. */
  protected saw(e: Event): void {
    const box = e.target as HTMLInputElement;
    if (this.kind() !== 'sheet' && (box.tagName === 'TEXTAREA' || (box.tagName === 'INPUT' && (box.type === 'text' || box.type === 'number')))) this.wrote.add(box);
  }

  ask(): void {
    if (this.unsent()) this.asking.set(true);
    else this.open.set(false);
  }

  protected beside(e: MouseEvent): void {
    if (e.target === this.box().nativeElement) this.ask();
  }
}
