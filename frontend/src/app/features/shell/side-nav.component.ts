import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Place, PlaceCode } from '@app/core/modules/places';
import { IconComponent } from '@app/shared/ui/icon.component';

/** The places, « Réglages » at the bottom. On a phone the same list is the drawer opened by « Menu ». */
@Component({
  selector: 'app-side-nav',
  imports: [RouterLink, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a class="logo" routerLink="/"><img src="/img/hydra.svg" alt="" width="30" height="30" />HYDRA</a>
    <nav aria-label="Menu principal">
      @for (p of work(); track p.code) {
        <a class="place" [class.on]="p.code === current()" [attr.aria-current]="p.code === current() ? 'true' : null" [routerLink]="p.path" [queryParams]="p.params">
          <hydra-icon [name]="p.icon" /><span>{{ p.label }}</span>
          @if (p.code === 'accueil' && todo() > 0) { <b [attr.aria-label]="todo() + ' à faire'">{{ todo() }}</b> }
        </a>
      }
      @for (p of settings(); track p.code) {
        <a class="place end" [class.on]="p.code === current()" [attr.aria-current]="p.code === current() ? 'true' : null" [routerLink]="p.path" [queryParams]="p.params">
          <hydra-icon [name]="p.icon" /><span>{{ p.label }}</span>
        </a>
      }
    </nav>
  `,
  styles: `
    :host { display: flex; flex-direction: column; gap: var(--hy-1); height: 100%; padding: var(--hy-4) var(--hy-3); }
    .logo { display: flex; align-items: center; gap: var(--hy-2); padding: var(--hy-1) var(--hy-2) var(--hy-4);
      font-size: var(--hy-text-l); font-weight: 700; color: var(--hy-ink); text-decoration: none; }
    nav { display: flex; flex: 1; flex-direction: column; gap: var(--hy-1); }
    .place { display: flex; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); padding: 0 var(--hy-3);
      border-radius: var(--hy-r); color: var(--hy-ink-2); font-weight: 500; text-decoration: none; }
    .place hydra-icon { font-size: var(--hy-text-l); }
    .place:hover { background: var(--hy-ground); color: var(--hy-ink); }
    a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: -2px; border-radius: var(--hy-r); }
    .on, .on:hover { background: var(--hy-brand-soft); color: var(--hy-brand-strong); font-weight: 700; }
    .end { margin-top: auto; }
    b { margin-left: auto; min-width: 24px; padding: 1px 7px; border-radius: 99px; background: var(--hy-brand); color: var(--hy-on-brand);
      font-size: var(--hy-text-s); text-align: center; }
  `,
})
export class SideNavComponent {
  readonly places = input.required<Place[]>();
  readonly current = input<PlaceCode | null>(null);
  readonly todo = input(0);
  protected readonly work = computed(() => this.places().filter(p => p.code !== 'reglages'));
  protected readonly settings = computed(() => this.places().filter(p => p.code === 'reglages'));
}
