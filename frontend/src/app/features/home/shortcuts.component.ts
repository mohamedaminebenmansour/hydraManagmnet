import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { IconComponent } from '@app/shared/ui/icon.component';
import { Act } from './home-acts';

/** Up to four acts. Phone: big tiles, the main act included. Larger screens: without it, because it is the button of the page.
 * `first` (T67, T127): the act this person does most on site, wide and above the others. `rare`: small links under the tiles. */
@Component({
  selector: 'app-home-shortcuts',
  imports: [RouterLink, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <nav aria-label="Raccourcis">
      @if (first(); as t) {
        <a class="ticket" [class.main]="t === main()" [routerLink]="t.link" [queryParams]="t.params"><hydra-icon [name]="t.icon" /><span>{{ t.label }}</span></a>
      }
      @for (a of acts(); track a.label) {
        <a [class.main]="a === main()" [routerLink]="a.link" [queryParams]="a.params">
          <hydra-icon [name]="a.icon" /><span class="long">{{ a.label }}</span><span class="short">{{ a.short }}</span>
        </a>
      }
    </nav>
    @if (rare().length) {
      <nav class="rare" aria-label="Moins souvent">
        @for (a of rare(); track a.label) { <a [routerLink]="a.link" [queryParams]="a.params"><hydra-icon [name]="a.icon" /><span>{{ a.label }}</span></a> }
      </nav>
    }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-2); }
    nav { display: grid; gap: var(--hy-2); }
    a { display: flex; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); padding: 0 var(--hy-4); border: 1px solid var(--hy-line);
      border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font-weight: 600; text-decoration: none; }
    a:hover { border-color: var(--hy-field-line); }
    a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    hydra-icon { color: var(--hy-brand-strong); }
    .main, .short { display: none; }
    @media (max-width: 860px) {
      nav { grid-template-columns: 1fr 1fr; }
      nav:not(.rare) a, .main { display: grid; justify-items: center; align-content: center; gap: var(--hy-2); min-height: 92px; padding: var(--hy-2); text-align: center; }
      hydra-icon { font-size: var(--hy-title); }
      .long { display: none; }
      .short { display: inline; }
      nav:not(.rare) .ticket { grid-column: 1 / -1; display: flex; justify-content: center; gap: var(--hy-3); min-height: var(--hy-touch-site); border-color: var(--hy-brand);
        background: var(--hy-brand); color: var(--hy-on-brand); font-size: var(--hy-text-l); }
      .ticket hydra-icon { color: inherit; }
      .rare { grid-template-columns: 1fr; }
      .rare hydra-icon { font-size: inherit; }
    }
  `,
})
export class HomeShortcutsComponent {
  readonly acts = input.required<Act[]>();
  readonly main = input<Act | null>(null);
  readonly first = input<Act | null>(null);
  readonly rare = input<Act[]>([]);
}
