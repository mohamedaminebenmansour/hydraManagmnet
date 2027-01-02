import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PictureComponent } from '@app/shared/ui/picture.component';
import { Act } from './home-acts';
import { ArabicComponent } from '@app/shared/ui/arabic.component';

/** T138: up to four big buttons, a drawing and a word, the same on every screen; `rest` in small under them. The first one is what this person does most.
 * T203: on a phone, more than four small ones are too many to read: three, then « Plus » opens the others. */
@Component({
  selector: 'app-home-shortcuts',
  imports: [ArabicComponent, RouterLink, IconComponent, PictureComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <nav class="tiles" aria-label="Raccourcis">
      @for (a of tiles(); track a.label) {
        <a [routerLink]="a.link" [queryParams]="a.params" [attr.aria-label]="a.label"><hydra-picture [name]="a.picture" /><span>{{ a.short }}<hydra-ar [of]="a.short" /></span></a>
      }
    </nav>
    @if (rest().length) {
      <nav class="rest" aria-label="Moins souvent" [class.folded]="folded()">
        @for (a of rest(); track a.label) { <a [routerLink]="a.link" [queryParams]="a.params"><hydra-icon [name]="a.icon" /><span>{{ a.label }}<hydra-ar [of]="a.label" /></span></a> }
        @if (folded()) { <button type="button" (click)="all.set(true)"><hydra-icon name="more" /><span>Plus ({{ rest().length - 3 }})</span></button> }
      </nav>
    }
  `,
  styles: `
    :host { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    a, button { border: 1px solid var(--hy-line); background: var(--hy-surface); color: var(--hy-ink); font-weight: 600; text-decoration: none; }
    a:hover, button:hover { border-color: var(--hy-brand); background: var(--hy-brand-soft); }
    a:focus-visible, button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    .tiles { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: var(--hy-3); }
    .tiles a { display: grid; justify-items: center; align-content: center; gap: var(--hy-2); min-height: 124px; padding: var(--hy-3) var(--hy-2); border-radius: var(--hy-r-l);
      font-size: var(--hy-text-l); line-height: 1.2; text-align: center; overflow-wrap: anywhere; }
    .rest { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .rest a { display: inline-flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); padding: 0 var(--hy-3); border-radius: var(--hy-r); }
    .rest button { display: none; font: inherit; font-weight: 600; cursor: pointer; }
    .rest hydra-icon { color: var(--hy-brand-strong); }
    @media (max-width: 860px) {
      .tiles { grid-template-columns: 1fr 1fr; gap: var(--hy-2); }
      .rest { display: grid; grid-template-columns: 1fr 1fr; }
      .rest a, .rest button { min-width: 0; line-height: 1.2; overflow-wrap: anywhere; }
      .rest button { display: inline-flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); padding: 0 var(--hy-3); border-radius: var(--hy-r); }
      .folded a:nth-of-type(n + 4) { display: none; }
    }
  `,
})
export class HomeShortcutsComponent {
  readonly tiles = input.required<Act[]>();
  readonly rest = input<Act[]>([]);
  protected readonly all = signal(false);
  protected readonly folded = computed(() => !this.all() && this.rest().length > 4);
}
