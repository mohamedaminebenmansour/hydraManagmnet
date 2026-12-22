import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Tab } from './tabs.component';

/** First level above the tabs, for a place with many pages (T58: « Argent »). A group opens its first page. */
@Component({
  selector: 'hydra-tab-groups',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <nav [attr.aria-label]="label()">
      @for (g of groups(); track g.label) {
        <a [routerLink]="g.link" [queryParams]="g.params" [class.on]="g.label === current()" [attr.aria-current]="g.label === current() ? 'true' : null">{{ g.label }}</a>
      }
    </nav>
  `,
  styles: `
    :host { display: block; }
    nav { display: inline-flex; gap: var(--hy-1); padding: var(--hy-1); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    a { display: flex; align-items: center; justify-content: center; min-height: var(--hy-touch); padding: 0 var(--hy-4); border-radius: var(--hy-r);
      color: var(--hy-ink-2); font-weight: 600; text-align: center; text-decoration: none; }
    a:hover { color: var(--hy-ink); background: var(--hy-ground); }
    a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    .on, .on:hover { color: var(--hy-brand-strong); background: var(--hy-brand-soft); }
    @media (max-width: 640px) {
      nav { display: flex; }
      a { flex: 1; padding: 0 var(--hy-1); }
    }
  `,
})
export class TabGroupsComponent {
  readonly label = input.required<string>();
  readonly groups = input.required<Tab[]>();
  /** Name of the open group. */
  readonly current = input('');
}
