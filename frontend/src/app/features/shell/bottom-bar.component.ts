import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { NavItem, phoneBar } from '@app/core/modules/site-menu';
import { IconComponent } from '@app/shared/ui/icon.component';
import { ArabicComponent } from '@app/shared/ui/arabic.component';

/** Phone: the first places under the thumb. « Menu » opens all of them, so nothing is out of reach. */
@Component({
  selector: 'app-bottom-bar',
  imports: [ArabicComponent, RouterLink, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <nav aria-label="Menu du téléphone">
      @for (p of shown(); track p.code) {
        <a [class.on]="p.code === current()" [attr.aria-current]="p.code === current() ? 'true' : null" [routerLink]="p.path" [queryParams]="p.params">
          <hydra-icon [name]="p.icon" /><span>{{ p.label }}<hydra-ar [of]="p.label" /></span>
        </a>
      }
      <button type="button" [class.on]="elsewhere()" aria-controls="app-menu" [attr.aria-expanded]="menuOpen()" (click)="menu.emit()"><hydra-icon name="menu" /><span>Menu<hydra-ar [of]="'Menu'" /></span></button>
    </nav>
  `,
  styles: `
    nav { display: flex; text-align: center; background: var(--hy-surface); border-top: 1px solid var(--hy-line); padding-bottom: env(safe-area-inset-bottom); }
    a, button { display: grid; flex: 1; justify-items: center; align-content: center; gap: 2px; min-width: 0; min-height: 56px; padding: 0;
      border: 0; border-top: 3px solid transparent; background: none; color: var(--hy-ink-2); font: 600 var(--hy-text-s)/1.2 var(--hy-font); text-decoration: none; cursor: pointer; }
    a, button { overflow-wrap: anywhere; }
    hydra-icon { font-size: 20px; }
    .on { color: var(--hy-brand-strong); border-color: var(--hy-brand); }
    :focus-visible { outline: 3px solid var(--hy-focus); outline-offset: -3px; }
  `,
})
export class BottomBarComponent {
  readonly places = input.required<NavItem[]>();
  readonly current = input<string | null>(null);
  readonly menuOpen = input(false);
  readonly menu = output<void>();
  protected readonly shown = computed(() => phoneBar(this.places()));
  /** The open place is not in the bar: « Menu » is lit, because it is there. */
  protected readonly elsewhere = computed(() => !!this.current() && !this.shown().some(p => p.code === this.current()));
}
