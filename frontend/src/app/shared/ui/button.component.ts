import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { RouterLink } from '@angular/router';
import { IconName } from './icons';
import { IconComponent } from './icon.component';
import { ArabicComponent } from './arabic.component';

/**
 * `<hydra-button label="Payer" icon="pay" kind="main" [busy]="sending()" (press)="pay()" />`
 * One `main` per screen. While `busy` the button does nothing, so a double click never sends twice.
 * With `link` it is a real link: it can be opened in another tab.
 */
@Component({
  selector: 'hydra-button',
  imports: [ArabicComponent, IconComponent, NgTemplateOutlet, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-template #content>
      @if (busy()) { <hydra-icon name="busy" /> } @else if (icon(); as i) { <hydra-icon [name]="i" /> }
      <span>{{ label() }}<hydra-ar [of]="label()" /></span>
    </ng-template>
    @if (link(); as to) {
      <a class="btn" [class]="kind()" [routerLink]="to" [queryParams]="params()"><ng-container [ngTemplateOutlet]="content" /></a>
    } @else {
      <button class="btn" [class]="kind()" [type]="type()" [disabled]="disabled() || busy()" [attr.aria-busy]="busy() || null"
              (click)="press.emit()"><ng-container [ngTemplateOutlet]="content" /></button>
    }
  `,
  styles: `
    :host { display: inline-flex; }
    .btn {
      display: inline-flex; flex: 1; align-items: center; justify-content: center; gap: var(--hy-2);
      min-height: var(--hy-touch); padding: var(--hy-1) var(--hy-4); border-radius: var(--hy-r); border: 1px solid var(--hy-line);
      background: var(--hy-surface); color: var(--hy-ink); font: 600 var(--hy-text)/1.3 var(--hy-font);
      text-decoration: none; cursor: pointer;
    }
    .btn:hover { border-color: var(--hy-field-line); }
    .btn:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    .main { background: var(--hy-brand); border-color: var(--hy-brand); color: var(--hy-on-brand); }
    .main:hover { background: var(--hy-brand-strong); border-color: var(--hy-brand-strong); }
    .danger { background: var(--hy-bad); border-color: var(--hy-bad); color: var(--hy-on-brand); }
    .danger:hover { border-color: var(--hy-ink); }
    .quiet { border-color: transparent; background: transparent; color: var(--hy-brand); }
    .quiet:hover { background: var(--hy-brand-soft); border-color: transparent; }
    .btn:disabled { opacity: .55; cursor: not-allowed; }
  `,
})
export class ButtonComponent {
  readonly label = input.required<string>();
  readonly icon = input<IconName>();
  readonly kind = input<'main' | 'plain' | 'danger' | 'quiet'>('plain');
  readonly type = input<'button' | 'submit'>('button');
  readonly busy = input(false);
  readonly disabled = input(false);
  /** With `link`: the filter of the page it opens. */
  readonly params = input<Record<string, string | number | null>>();
  readonly link = input<string>();
  readonly press = output<void>();
}
