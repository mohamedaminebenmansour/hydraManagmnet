import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { IconComponent } from '@app/shared/ui/icon.component';
import { Act } from './home-acts';

/** Up to four acts. Phone: big tiles, the main act included. Larger screens: without it, because it is the button of the page. */
@Component({
  selector: 'app-home-shortcuts',
  imports: [RouterLink, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <nav aria-label="Raccourcis">
      @for (a of acts(); track a.link) {
        <a [class.main]="a === main()" [routerLink]="a.link" [queryParams]="a.params">
          <hydra-icon [name]="a.icon" /><span class="long">{{ a.label }}</span><span class="short">{{ a.short }}</span>
        </a>
      }
    </nav>
  `,
  styles: `
    nav { display: grid; gap: var(--hy-2); }
    a { display: flex; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); padding: 0 var(--hy-4); border: 1px solid var(--hy-line);
      border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font-weight: 600; text-decoration: none; }
    a:hover { border-color: var(--hy-field-line); }
    a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    hydra-icon { color: var(--hy-brand-strong); }
    .main, .short { display: none; }
    @media (max-width: 860px) {
      nav { grid-template-columns: 1fr 1fr; }
      a, .main { display: grid; justify-items: center; align-content: center; gap: var(--hy-2); min-height: 92px; padding: var(--hy-2); text-align: center; }
      hydra-icon { font-size: var(--hy-title); }
      .long { display: none; }
      .short { display: inline; }
    }
  `,
})
export class HomeShortcutsComponent {
  readonly acts = input.required<Act[]>();
  readonly main = input<Act | null>(null);
}
