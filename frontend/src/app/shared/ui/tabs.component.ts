import { ChangeDetectionStrategy, Component, ElementRef, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { IconComponent } from './icon.component';

export interface Tab {
  label: string;
  link: string;
  params?: Record<string, string>;
}

/** Pages of one place. The rare ones wait under « Plus ». Links, so the address, « retour » and a new tab work. */
@Component({
  selector: 'hydra-tabs',
  imports: [RouterLink, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(document:click)': 'closeOutside($event)', '(keydown.escape)': 'close(true)' },
  template: `
    <nav [attr.aria-label]="label()">
      <div class="line">
        @for (t of tabs(); track t.link) {
          <a [routerLink]="t.link" [queryParams]="t.params" [class.on]="t.link === current()" [attr.aria-current]="t.link === current() ? 'page' : null">{{ t.label }}</a>
        }
      </div>
      @if (more().length) {
        <details>
          <summary>Plus <hydra-icon name="more" /></summary>
          <div class="list">
            @for (t of more(); track t.link) {
              <a [routerLink]="t.link" [queryParams]="t.params" [class.on]="t.link === current()" [attr.aria-current]="t.link === current() ? 'page' : null"
                 (click)="close()">{{ t.label }}</a>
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
  /** Link of the open tab. Given by the page, because one tab may cover several addresses. */
  readonly current = input('');
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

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
