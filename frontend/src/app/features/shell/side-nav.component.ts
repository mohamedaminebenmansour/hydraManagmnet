import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { NavItem } from '@app/core/modules/site-menu';
import { IconComponent } from '@app/shared/ui/icon.component';
import { ArabicComponent } from '@app/shared/ui/arabic.component';

/** The places, « Réglages » at the bottom. On a phone the same list is the drawer opened by « Menu ».
 * `narrow`: on a computer only, the word goes under its icon; no place ever loses its word (T67). */
@Component({
  selector: 'app-side-nav',
  imports: [ArabicComponent, RouterLink, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[class.narrow]': 'narrow()' },
  template: `
    <a class="logo" routerLink="/"><img src="/img/hydra.svg" alt="" width="30" height="30" />HYDRA</a>
    <nav aria-label="Menu principal">
      @for (p of work(); track p.code) {
        <a class="place" [class.on]="p.code === current()" [attr.aria-current]="p.code === current() ? 'true' : null" [routerLink]="p.path" [queryParams]="p.params">
          <hydra-icon [name]="p.icon" /><span>{{ p.label }}<hydra-ar [of]="p.label" /></span>
          @if (p.code === 'accueil' && todo() > 0) { <b [attr.aria-label]="todo() + ' à faire'">{{ todo() }}</b> }
        </a>
      }
      @for (p of settings(); track p.code) {
        <a class="place end" [class.on]="p.code === current()" [attr.aria-current]="p.code === current() ? 'true' : null" [routerLink]="p.path" [queryParams]="p.params">
          <hydra-icon [name]="p.icon" /><span>{{ p.label }}<hydra-ar [of]="p.label" /></span>
        </a>
      }
    </nav>
    <button type="button" class="fold" aria-controls="app-menu" [attr.aria-expanded]="!narrow()" (click)="fold.emit()">
      <hydra-icon [name]="narrow() ? 'widen' : 'narrow'" /><span>{{ narrow() ? 'Ouvrir' : 'Réduire' }}</span>
    </button>
  `,
  styles: `
    :host { display: flex; flex-direction: column; gap: var(--hy-1); height: 100%; padding: var(--hy-4) var(--hy-3); }
    .logo { display: flex; align-items: center; gap: var(--hy-2); padding: var(--hy-1) var(--hy-2) var(--hy-4);
      font-size: var(--hy-text-l); font-weight: 700; color: var(--hy-ink); text-decoration: none; }
    nav { display: flex; flex: 1; flex-direction: column; gap: var(--hy-1); }
    .place, .fold { display: flex; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); padding: 0 var(--hy-3);
      border-radius: var(--hy-r); color: var(--hy-ink-2); font-weight: 500; text-decoration: none; }
    .fold { flex: none; border: 0; background: none; font: 500 var(--hy-text)/1.3 var(--hy-font); cursor: pointer; }
    .place hydra-icon, .fold hydra-icon { font-size: var(--hy-text-l); }
    .place:hover, .fold:hover { background: var(--hy-ground); color: var(--hy-ink); }
    a:focus-visible, .fold:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: -2px; border-radius: var(--hy-r); }
    .on, .on:hover { background: var(--hy-brand-soft); color: var(--hy-brand-strong); font-weight: 700; }
    .end { margin-top: auto; }
    b { margin-left: auto; min-width: 24px; padding: 1px 7px; border-radius: 99px; background: var(--hy-brand); color: var(--hy-on-brand);
      font-size: var(--hy-text-s); text-align: center; }
    @media (max-width: 860px) { .fold { display: none; } }
    @media (min-width: 861px) {
      :host(.narrow) { padding-inline: var(--hy-1); }
      :host(.narrow) .logo { flex-direction: column; gap: var(--hy-1); padding-inline: 0; font-size: var(--hy-text); }
      :host(.narrow) .place, :host(.narrow) .fold { position: relative; flex-direction: column; justify-content: center; gap: 2px; min-height: 56px;
        padding: 0; font-size: var(--hy-text-s); }
      :host(.narrow) b { position: absolute; top: 2px; right: var(--hy-2); }
    }
  `,
})
export class SideNavComponent {
  readonly places = input.required<NavItem[]>();
  readonly current = input<string | null>(null);
  readonly todo = input(0);
  readonly narrow = input(false);
  readonly fold = output<void>();
  protected readonly work = computed(() => this.places().filter(p => p.code !== 'reglages'));
  protected readonly settings = computed(() => this.places().filter(p => p.code === 'reglages'));
}
