import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { RouterLink } from '@angular/router';
import { IconName } from './icons';
import { IconComponent } from './icon.component';
import { StatusComponent } from './status.component';

/**
 * One line to open: icon, title, detail, late mark, number, arrow.
 * `<hydra-list-row icon="pay" title="…" detail="…" late="2 en retard" [count]="3" link="/…" [params]="{ due: 'LATE' }" />`
 */
@Component({
  selector: 'hydra-list-row',
  imports: [IconComponent, NgTemplateOutlet, RouterLink, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-template #content>
      @if (icon(); as i) { <span class="ic"><hydra-icon [name]="i" /></span> }
      <span class="text">
        <span class="words"><strong><bdi>{{ title() }}</bdi></strong>@if (detail()) { <em>{{ detail() }}</em> }</span>
        @if (late()) { <hydra-status tone="bad" [label]="late()" /> }
      </span>
      @if (count() != null) { <span class="n">{{ count() }}</span> }
      <hydra-icon class="go" name="open" />
    </ng-template>
    @if (link(); as to) {
      <a class="row" [routerLink]="to" [queryParams]="params()" (click)="press.emit()"><ng-container [ngTemplateOutlet]="content" /></a>
    } @else {
      <button type="button" class="row" (click)="press.emit()"><ng-container [ngTemplateOutlet]="content" /></button>
    }
  `,
  styles: `
    :host { display: block; border-bottom: 1px solid var(--hy-line); }
    :host(:last-child) { border-bottom: 0; }
    .row { display: flex; align-items: center; gap: var(--hy-3); width: 100%; min-height: 64px; padding: var(--hy-3) var(--hy-4);
      border: 0; background: none; color: var(--hy-ink); font: 500 var(--hy-text)/1.4 var(--hy-font); text-align: left;
      text-decoration: none; cursor: pointer; }
    .row:hover { background: var(--hy-ground); }
    .row:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: -3px; }
    .ic { display: grid; place-items: center; flex: none; width: 40px; height: 40px; border-radius: var(--hy-r);
      background: var(--hy-brand-soft); color: var(--hy-brand-strong); font-size: var(--hy-text-l); }
    .text { display: flex; flex: 1; flex-wrap: wrap; align-items: center; gap: var(--hy-1) var(--hy-3); min-width: 0; }
    .words { flex: 1 1 180px; min-width: 0; overflow-wrap: anywhere; } /* no room for both (phone): the late mark goes under */
    em { display: block; font-style: normal; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .n { font-size: var(--hy-text-l); font-weight: 700; }
    .go { color: var(--hy-ink-2); }
  `,
})
export class ListRowComponent {
  readonly title = input.required<string>();
  readonly detail = input('');
  readonly icon = input<IconName>();
  readonly count = input<number | null>(null);
  /** What is late, in words; empty = nothing. */
  readonly late = input('');
  readonly link = input<string>();
  readonly params = input<Record<string, string>>();
  readonly press = output<void>();
}
