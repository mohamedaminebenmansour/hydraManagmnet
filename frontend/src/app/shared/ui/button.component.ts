import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { RouterLink } from '@angular/router';
import { IconName } from './icons';
import { IconComponent } from './icon.component';
import { ArabicComponent } from './arabic.component';

let next = 0;

/**
 * `<hydra-button label="Payer" icon="pay" kind="main" [busy]="sending()" (press)="pay()" />`
 * One `main` per screen. While `busy` the button does nothing, so a double click never sends twice.
 * Grey, it says why in words under it (T356): `[disabled]="!reason()" why="Écrivez le motif."`: what to do, never « impossible », never on hover only.
 * With `link` it is a real link: it can be opened in another tab.
 */
@Component({
  selector: 'hydra-button',
  imports: [ArabicComponent, IconComponent, NgTemplateOutlet, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[class.says]': 'says()' },
  template: `
    <ng-template #content>
      @if (busy()) { <hydra-icon name="busy" /> } @else if (icon(); as i) { <hydra-icon [name]="i" /> }
      <span>{{ label() }}<hydra-ar [of]="label()" /></span>
    </ng-template>
    @if (link(); as to) {
      <a class="btn" [class]="kind()" [routerLink]="to" [queryParams]="params()"><ng-container [ngTemplateOutlet]="content" /></a>
    } @else {
      <button class="btn" [class]="kind()" [type]="type()" [disabled]="disabled() || busy()" [attr.aria-busy]="busy() || null"
              [attr.aria-describedby]="says() ? id : null" (click)="press.emit()"><ng-container [ngTemplateOutlet]="content" /></button>
      @if (says()) { <small [id]="id">{{ why() }}</small> }
    }
  `,
  styles: `
    :host { display: inline-flex; }
    :host(.says) { flex-direction: column; }
    small { max-width: 34ch; margin-top: var(--hy-1); color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; line-height: 1.3; }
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
    /* Off: grey, never pale. In the sun the words must still be read (T438). */
    .btn:disabled { background: var(--hy-ground); border-color: var(--hy-line); color: var(--hy-ink-2); cursor: not-allowed; }
    .quiet:disabled { background: transparent; border-color: transparent; }
    .btn[aria-busy=true] { cursor: progress; }
  `,
})
export class ButtonComponent {
  readonly label = input.required<string>();
  readonly icon = input<IconName>();
  readonly kind = input<'main' | 'plain' | 'danger' | 'quiet'>('plain');
  readonly type = input<'button' | 'submit'>('button');
  readonly busy = input(false);
  readonly disabled = input(false);
  /** What to do so that the button works. Shown only while it is grey and not at work. */
  readonly why = input<string | null>('');
  protected readonly id = 'btn-why-' + ++next;
  protected readonly says = computed(() => this.disabled() && !this.busy() && !!this.why() && !this.link());
  /** With `link`: the filter of the page it opens. */
  readonly params = input<Record<string, string | number | null>>();
  readonly link = input<string>();
  readonly press = output<void>();
}
