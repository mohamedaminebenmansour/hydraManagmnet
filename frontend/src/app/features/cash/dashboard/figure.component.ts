import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { RouterLink } from '@angular/router';
import { IconComponent } from '@app/shared/ui/icon.component';
import { IconName } from '@app/shared/ui/icons';
import { moneyText } from '@app/shared/ui/money.component';

/**
 * One figure of a dashboard (TB1): a label, an amount in TND, one line under it (its date, or the month before), and one click to its lines.
 * No value is « — » with the reason written under it, never 0.
 * `<app-dash-figure label="Payé ce mois" [value]="m.out" note="du 1er au 20 novembre : …" link="/tresorerie/ou-va-argent" [params]="…" />`
 */
@Component({
  selector: 'app-dash-figure',
  imports: [IconComponent, NgTemplateOutlet, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-template #inner>
      <span class="label">@if (icon(); as i) { <hydra-icon [name]="i" /> }{{ label() }}</span>
      @if (text() != null) { <strong [class.bad]="bad()"><span class="n">{{ text() }}</span>@if (unit() && words() == null) { <small>TND</small> }</strong> }
      @else { <strong class="none">{{ absent() }}</strong> }
      @if (note()) { <span class="note">{{ note() }}</span> }
    </ng-template>
    @if (link(); as to) {
      <a [routerLink]="to" [queryParams]="params()"><ng-container *ngTemplateOutlet="inner" /></a>
    } @else { <div><ng-container *ngTemplateOutlet="inner" /></div> }
  `,
  styles: `
    :host { display: block; min-width: 0; }
    a, div { display: grid; grid-template-columns: minmax(min-content, 1fr); align-content: start; gap: var(--hy-1); height: 100%; box-sizing: border-box; padding: var(--hy-4);
      border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); color: var(--hy-ink); text-decoration: none; }
    a:hover { border-color: var(--hy-brand); background: var(--hy-ground); }
    a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    .label { display: flex; align-items: center; gap: var(--hy-2); color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 600; }
    strong { font-size: var(--hy-title); line-height: 1.2; font-variant-numeric: tabular-nums; }
    .n { white-space: nowrap; } /* « 1 200 000,000 » never cut; the unit may go under it */
    strong.bad { color: var(--hy-bad); }
    strong.none { font-size: var(--hy-text-l); color: var(--hy-ink-2); }
    small { margin-inline-start: var(--hy-1); font-size: var(--hy-text-s); font-weight: 500; color: var(--hy-ink-2); }
    .note { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    @media (max-width: 600px) { a, div { padding: var(--hy-3); } strong { font-size: var(--hy-text-l); } }
  `,
  host: { '[attr.data-figure]': 'label()' },
})
export class DashFigureComponent {
  readonly label = input.required<string>();
  readonly value = input<number | null | undefined>(null);
  /** Shown instead of the amount: « 3 rouges », « Comptez d'abord ». */
  readonly words = input<string | null>(null);
  readonly signed = input(false);
  readonly unit = input(true);
  readonly note = input('');
  readonly absent = input('—');
  readonly icon = input<IconName>();
  readonly link = input<string>();
  readonly params = input<Record<string, string>>();
  protected readonly text = computed(() => this.words() ?? (this.value() == null ? null : moneyText(this.value(), this.signed())));
  protected readonly bad = computed(() => (this.value() ?? 0) < 0 && this.words() == null);
}
