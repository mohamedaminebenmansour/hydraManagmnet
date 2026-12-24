import { ChangeDetectionStrategy, Component, ElementRef, computed, effect, inject, input, output, signal, viewChild } from '@angular/core';
import { IconName } from '@app/shared/ui/icons';
import { IconComponent } from '@app/shared/ui/icon.component';

export interface PickOption { id: string; label: string; detail?: string; icon?: IconName }

export const plain = (s: string) => s.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();

/**
 * One choice in a list, with typing to search (« combobox » of the W3C). Without `remote` the list given is filtered here,
 * accents ignored; with `remote`, `(search)` asks the page for the answers. Arrows, Entrée, Échap, finger and mouse.
 * With `addWord` (« Nouveau fournisseur »), the last line of the list offers to create what is typed: `(add)` gives the text.
 * With `remember` (a short name), the last one chosen on this device comes first, marked « Dernier choix » (T138).
 */
@Component({
  selector: 'hydra-pick',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(focusout)': 'left($event)' },
  template: `
    <input #box class="hy-input" type="text" role="combobox" autocomplete="off" aria-autocomplete="list"
           [id]="inputId()" [value]="typing() ?? chosen()" [placeholder]="placeholder()" [attr.aria-expanded]="open()"
           [attr.aria-controls]="inputId() + '-list'" [attr.aria-activedescendant]="open() && lines() ? inputId() + '-' + at() : null"
           [attr.aria-invalid]="invalid() || null" [attr.aria-describedby]="invalid() ? inputId() + '-error' : null"
           (click)="show()" (input)="type(box.value)" (keydown)="press($event)" />
    @if (chosen() && clearable()) {
      <button type="button" class="side" aria-label="Effacer le choix" (click)="clear()"><hydra-icon name="close" /></button>
    } @else {
      <span class="side" aria-hidden="true"><hydra-icon [name]="remote() ? 'search' : 'more'" /></span>
    }
    <div class="list" role="listbox" [id]="inputId() + '-list'" [hidden]="!open()">
      @for (o of shown(); track o.id; let i = $index) {
        <div role="option" class="opt" [id]="inputId() + '-' + i" [class.at]="i === at()" [attr.aria-selected]="i === at()"
             (pointerdown)="$event.preventDefault()" (click)="pick(o)">
          @if (o.icon) { <hydra-icon [name]="o.icon" /> }
          <span><strong>{{ o.label }}</strong>@if (o.id === first() || o.detail) { <em>{{ o.id === first() ? 'Dernier choix' + (o.detail ? ' · ' + o.detail : '') : o.detail }}</em> }</span>
        </div>
      } @empty {
        <p>{{ busy() ? 'Recherche…' : emptyText() }}</p>
      }
      @if (addWord()) {
        <div role="option" class="opt add" [id]="inputId() + '-' + shown().length" [class.at]="at() === shown().length" [attr.aria-selected]="at() === shown().length"
             (pointerdown)="$event.preventDefault()" (click)="create()">
          <hydra-icon name="add" /><span><strong>{{ addWord() }}{{ typing()?.trim() ? ' : « ' + typing()!.trim() + ' »' : '' }}</strong></span>
        </div>
      }
    </div>
  `,
  styles: `
    :host { position: relative; display: block; }
    input { padding-right: var(--hy-touch); text-overflow: ellipsis; }
    .side { position: absolute; right: 0; top: 0; display: grid; place-items: center; width: var(--hy-touch); height: var(--hy-touch);
      border: 0; background: none; color: var(--hy-ink-2); }
    span.side { pointer-events: none; }
    button.side { cursor: pointer; }
    button.side:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: -3px; border-radius: var(--hy-r); }
    .list { position: absolute; left: 0; right: 0; top: calc(100% + 4px); z-index: 30; max-height: 300px; overflow: auto; padding: var(--hy-1);
      border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); box-shadow: var(--hy-shadow); }
    .opt { display: flex; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); padding: 6px var(--hy-3); border-radius: var(--hy-r-s); cursor: pointer; }
    .opt hydra-icon { color: var(--hy-ink-2); }
    .opt span { display: grid; min-width: 0; }
    .opt strong { font-weight: 600; overflow-wrap: anywhere; }
    .opt em { font-size: var(--hy-text-s); font-style: normal; color: var(--hy-ink-2); }
    .add { border-top: 1px solid var(--hy-line); color: var(--hy-brand-strong); }
    .at { background: var(--hy-brand-soft); }
    p { margin: 0; padding: var(--hy-3); color: var(--hy-ink-2); }
  `,
})
export class PickComponent {
  readonly inputId = input.required<string>();
  readonly options = input.required<PickOption[]>();
  /** Words shown for the current choice; the page knows it even when it is not in the list. */
  readonly chosen = input('');
  readonly placeholder = input('Choisir');
  readonly emptyText = input('Aucun résultat.');
  readonly remote = input(false);
  readonly busy = input(false);
  readonly clearable = input(true);
  readonly invalid = input(false);
  /** Only an id is kept, never a name. */
  readonly remember = input('');
  /** Not empty: the list ends with this action. */
  readonly addWord = input('');
  readonly add = output<string>();
  readonly picked = output<PickOption | null>();
  readonly search = output<string>();

  protected readonly open = signal(false);
  protected readonly typing = signal<string | null>(null);
  protected readonly at = signal(0);
  private readonly box = viewChild.required<ElementRef<HTMLInputElement>>('box');
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  private readonly last = signal('');
  /** The last choice, when it is in the list and the list is long enough for it to help. */
  protected readonly first = computed(() => {
    const id = this.last(), list = this.options();
    return !this.typing()?.trim() && list.length > 2 && list.some(o => o.id === id) ? id : '';
  });
  private readonly ordered = computed(() => {
    const id = this.first(), list = this.options();
    return id ? [...list.filter(o => o.id === id), ...list.filter(o => o.id !== id)] : list;
  });

  protected readonly shown = computed(() => {
    const q = plain(this.typing() ?? '').trim();
    if (this.remote() || !q) return this.ordered();
    return this.options().filter(o => plain(o.label + ' ' + (o.detail ?? '')).includes(q));
  });

  constructor() {
    // The words typed can be the words chosen: Angular then sees no change and would leave the box empty after close().
    effect(() => { const chosen = this.chosen(); if (this.typing() == null) this.box().nativeElement.value = chosen; });
  }

  protected readonly lines = computed(() => this.shown().length + (this.addWord() ? 1 : 0));

  protected show(): void {
    if (this.open()) return;
    if (this.remember()) try { this.last.set(localStorage.getItem(this.key()) ?? ''); } catch { /* private mode: only a comfort */ }
    this.open.set(true);
    this.at.set(Math.max(0, this.ordered().findIndex(o => o.label === this.chosen())));
    this.box().nativeElement.select();
    if (this.remote()) this.search.emit('');
  }

  protected type(text: string): void {
    this.typing.set(text);
    this.open.set(true);
    this.at.set(0);
    if (this.remote()) this.search.emit(text);
  }

  protected press(e: KeyboardEvent): void {
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault();
      if (!this.open()) return this.show();
      const n = this.lines();
      if (n) this.at.update(i => (i + (e.key === 'ArrowDown' ? 1 : n - 1)) % n);
      setTimeout(() => this.host.nativeElement.querySelector('.at')?.scrollIntoView({ block: 'nearest' }));
    } else if (e.key === 'Enter' && this.open()) {
      e.preventDefault();
      const o = this.shown()[this.at()];
      if (o) this.pick(o);
      else if (this.addWord()) this.create();
    } else if (e.key === 'Escape' && this.open()) {
      e.preventDefault();
      e.stopPropagation(); // closes the list only, not the panel around it
      this.close();
    }
  }

  protected pick(o: PickOption): void {
    if (this.remember()) try { localStorage.setItem(this.key(), o.id); } catch { /* private mode */ }
    this.close();
    this.picked.emit(o);
  }

  protected create(): void {
    const text = (this.typing() ?? '').trim();
    this.close();
    this.add.emit(text);
  }

  protected clear(): void {
    this.close();
    this.picked.emit(null);
    this.box().nativeElement.focus();
  }

  protected left(e: FocusEvent): void {
    if (!this.host.nativeElement.contains(e.relatedTarget as Node | null)) this.close();
  }

  private key(): string { return 'hydra-last-' + this.remember(); }

  private close(): void {
    this.open.set(false);
    this.typing.set(null);
    this.box().nativeElement.value = this.chosen(); // same signal value as before: Angular would not rewrite it
  }
}
