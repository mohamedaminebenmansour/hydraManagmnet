import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { catchError, of, switchMap } from 'rxjs';
import { taxValueText } from '@app/core/services/purchase-tax.service';
import { MoneyComponent, moneyText } from '@app/shared/ui/money.component';
import { WithholdingApi } from './withholding.api';
import { dayText } from './withholding-words';

/** T101: on a payment and on its visa, why the money that leaves is less than what is settled. Nothing when no tax is kept. */
@Component({
  selector: 'app-payment-withholding',
  imports: [MoneyComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (tax(); as t) {
      <section aria-label="Retenue à la source">
        <h2>Retenue à la source</h2>
        <dl>
          <div><dt>Montant réglé</dt><dd><hydra-money [value]="t.settled" /></dd></div>
          <div><dt>{{ t.rule }}, {{ percent(t.rate) }} de {{ money(t.base) }}</dt><dd>−<hydra-money [value]="t.amount" /></dd></div>
          <div class="net"><dt>Net payé</dt><dd><hydra-money [value]="t.net" [unit]="true" /></dd></div>
        </dl>
        @if (t.reason) { <p>Calcul : {{ money(t.expected) }}. Changé parce que : {{ t.reason }}</p> }
        <p>@if (t.certificate) { Attestation n° {{ t.certificate }} du {{ day(t.certificateOn) }}. } @else { Dû à l'État une fois le paiement validé. Attestation à faire. }</p>
      </section>
    }
  `,
  styles: `
    :host { display: block; }
    section { display: grid; gap: var(--hy-2); margin-block-end: var(--hy-4); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    h2, p, dl, dd { margin: 0; }
    h2 { font-size: var(--hy-text); }
    dl { display: grid; gap: var(--hy-1); }
    dl div { display: flex; justify-content: space-between; gap: var(--hy-3); }
    dd { white-space: nowrap; }
    .net { padding-block-start: var(--hy-1); border-block-start: 1px solid var(--hy-line); font-weight: 700; }
    p { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
  `,
})
export class PaymentWithholdingComponent {
  readonly movementId = input.required<string>();
  private readonly api = inject(WithholdingApi);
  protected readonly money = moneyText;
  protected readonly day = dayText;
  protected readonly percent = (v: number) => taxValueText('PERCENT', v);
  protected readonly tax = toSignal(toObservable(this.movementId).pipe(switchMap(id => this.api.onPayment(id).pipe(catchError(() => of(null))))));
}
