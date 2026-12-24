import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PictureComponent } from '@app/shared/ui/picture.component';
import { Act } from './home-acts';

/** T138: up to four big buttons, a drawing and a word, the same on every screen; `rest` in small under them. The first one is what this person does most. */
@Component({
  selector: 'app-home-shortcuts',
  imports: [RouterLink, IconComponent, PictureComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <nav class="tiles" aria-label="Raccourcis">
      @for (a of tiles(); track a.label) {
        <a [routerLink]="a.link" [queryParams]="a.params" [attr.aria-label]="a.label"><hydra-picture [name]="a.picture" /><span>{{ a.short }}</span></a>
      }
    </nav>
    @if (rest().length) {
      <nav class="rest" aria-label="Moins souvent">
        @for (a of rest(); track a.label) { <a [routerLink]="a.link" [queryParams]="a.params"><hydra-icon [name]="a.icon" /><span>{{ a.label }}</span></a> }
      </nav>
    }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); }
    a { border: 1px solid var(--hy-line); background: var(--hy-surface); color: var(--hy-ink); font-weight: 600; text-decoration: none; }
    a:hover { border-color: var(--hy-brand); background: var(--hy-brand-soft); }
    a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    .tiles { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: var(--hy-3); }
    .tiles a { display: grid; justify-items: center; align-content: center; gap: var(--hy-2); min-height: 124px; padding: var(--hy-3) var(--hy-2); border-radius: var(--hy-r-l);
      font-size: var(--hy-text-l); line-height: 1.2; text-align: center; }
    .rest { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .rest a { display: inline-flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); padding: 0 var(--hy-3); border-radius: var(--hy-r); }
    .rest hydra-icon { color: var(--hy-brand-strong); }
    @media (max-width: 860px) {
      .tiles { grid-template-columns: 1fr 1fr; gap: var(--hy-2); }
      .rest { display: grid; grid-template-columns: 1fr 1fr; }
      .rest a { line-height: 1.2; }
    }
  `,
})
export class HomeShortcutsComponent {
  readonly tiles = input.required<Act[]>();
  readonly rest = input<Act[]>([]);
}
