import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { SumLine } from '@app/core/models/voucher.model';
import { moneyText } from '@app/shared/ui/money.component';

/** T431: « Comment ce montant est calculé », the same lines as on the bon the person received. Nothing to show: nothing is drawn. */
@Component({
  selector: 'app-sum-lines',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (lines().length) {
      <details [open]="open()">
        <summary>Comment ce montant est calculé</summary>
        <dl>
          @for (l of lines(); track $index) { <div [class.total]="l.sign === 0"><dt>{{ l.label }}</dt><dd>{{ l.sign < 0 ? '− ' : '' }}{{ money(l.amount) }}</dd></div> }
        </dl>
      </details>
    }
  `,
  styles: `
    summary { min-height: 44px; display: flex; align-items: center; color: var(--hy-brand-strong); font-weight: 600; cursor: pointer; }
    dl { display: grid; gap: var(--hy-1); max-width: 460px; margin: 0; }
    div { display: flex; justify-content: space-between; gap: var(--hy-3); }
    dt, dd { margin: 0; } dd { font-variant-numeric: tabular-nums; white-space: nowrap; }
    .total { padding-top: var(--hy-1); border-top: 1px solid var(--hy-line); font-weight: 700; }
  `,
})
export class SumLinesComponent {
  readonly lines = input.required<readonly SumLine[]>();
  readonly open = input(false);
  protected readonly money = moneyText;
}
