import { ChangeDetectionStrategy, Component, ElementRef, afterRenderEffect, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { IconComponent } from './icon.component';
import { ArabicComponent } from './arabic.component';

export interface Tab {
  label: string;
  link: string;
  params?: Record<string, string>;
  /** For tabs of one page, which share an address and differ by a parameter: `current` compares it instead of the link. */
  key?: string;
}

/** Pages of one place. The rare ones wait under « Plus ». Links, so the address, « retour » and a new tab work. */
@Component({
  selector: 'hydra-tabs',
  imports: [ArabicComponent, RouterLink, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(window:resize)': 'edges()', '(document:click)': 'closeOutside($event)', '(keydown.escape)': 'close(true)' },
  template: `
    <nav [attr.aria-label]="label()">
      <div class="line" [class.right]="right()" (scroll)="edges()">
        @for (t of tabs(); track t.key ?? t.link) {
          <a [routerLink]="t.link" [queryParams]="t.params" [class.on]="(t.key ?? t.link) === current()" [attr.aria-current]="(t.key ?? t.link) === current() ? 'page' : null"><span>{{ t.label }}<hydra-ar [of]="t.label" /></span></a>
        }
      </div>
      @if (more().length) {
        <details>
          <summary [class.on]="inMore()">Plus <hydra-icon name="more" /></summary>
          <div class="list">
            @for (t of more(); track t.key ?? t.link) {
              <a [routerLink]="t.link" [queryParams]="t.params" [class.on]="(t.key ?? t.link) === current()" [attr.aria-current]="(t.key ?? t.link) === current() ? 'page' : null"
                 (click)="close()"><span>{{ t.label }}<hydra-ar [of]="t.label" /></span></a>
            }
          </div>
        </details>
      }
    </nav>
  `,
  styles: `
    :host { display: block; }
    nav { display: flex; border-bottom: 1px solid var(--hy-line); }
    .line { display: flex; gap: var(--hy-1); min-width: 0; overflow-x: auto; scrollbar-width: none; }
    /* More tabs on the right: the last one fades, instead of a word cut in the middle. */
    .right { mask-image: linear-gradient(to right, black calc(100% - 40px), transparent); }
    a, summary { display: flex; flex: none; align-items: center; gap: 6px; min-height: var(--hy-touch); padding: 0 var(--hy-3);
      color: var(--hy-ink-2); font-weight: 600; text-decoration: none; cursor: pointer; border-bottom: 3px solid transparent; }
    a:hover, summary:hover { color: var(--hy-ink); }
    a:focus-visible, summary:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: -3px; }
    .on { color: var(--hy-brand-strong); border-color: var(--hy-brand); }
    details { position: relative; flex: none; }
    summary { list-style: none; }
    summary::-webkit-details-marker { display: none; }
    .list { position: absolute; right: 0; top: 100%; z-index: 20; display: grid; min-width: 220px; padding: var(--hy-1);
      border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); box-shadow: var(--hy-shadow); }
    .list a { border-bottom: 0; border-radius: var(--hy-r-s); }
    .list a:hover { background: var(--hy-ground); }
    .list .on { background: var(--hy-brand-soft); }
  `,
})
export class TabsComponent {
  readonly label = input.required<string>();
  readonly tabs = input.required<Tab[]>();
  readonly more = input<Tab[]>([]);
  /** Link (or key) of the open tab. Given by the page, because one tab may cover several addresses. */
  readonly current = input('');
  /** « Plus » is marked when the open page is inside it. */
  protected readonly inMore = computed(() => this.more().some(t => (t.key ?? t.link) === this.current()));
  protected readonly right = signal(false);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  constructor() {
    // Phone: the line is wider than the screen; the open tab is brought into view (only this line moves, never the page).
    afterRenderEffect(() => {
      this.current();
      this.tabs();
      const line = this.host.nativeElement.querySelector<HTMLElement>('.line'), on = line?.querySelector<HTMLElement>('.on');
      if (line && on && on.offsetLeft + on.offsetWidth > line.offsetLeft + line.clientWidth) line.scrollLeft = on.offsetLeft + on.offsetWidth - line.offsetLeft - line.clientWidth;
      this.edges();
    });
  }

  protected edges(): void {
    const line = this.host.nativeElement.querySelector<HTMLElement>('.line');
    this.right.set(!!line && line.scrollWidth - line.scrollLeft - line.clientWidth > 4);
  }

  protected close(focus = false): void {
    const list = this.host.nativeElement.querySelector('details');
    if (!list?.open) return;
    list.open = false;
    if (focus) list.querySelector('summary')?.focus();
  }

  protected closeOutside(e: Event): void {
    if (!this.host.nativeElement.contains(e.target as Node)) this.close();
  }
}
