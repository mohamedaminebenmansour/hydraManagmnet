import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { TabsComponent } from '@app/shared/ui/tabs.component';

export const TO_PAY = '/tresorerie/a-payer', OWED_TO_US = TO_PAY + '/on-nous-doit', NO_INVOICE = TO_PAY + '/sans-facture';

/** T149: the pages of « À payer ». The two sides of the money first, then the payments whose invoice is missing. Only what this person may open. */
@Component({
  selector: 'app-payable-tabs',
  imports: [TabsComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<hydra-tabs label="À payer" [tabs]="tabs" [current]="current()" />`,
})
export class PayableTabsComponent {
  readonly current = input.required<string>();
  private readonly auth = inject(AuthService);
  protected readonly tabs = [
    { label: 'On doit', link: TO_PAY, perm: PERM.CASH_SUBMIT }, { label: 'On nous doit', link: OWED_TO_US, perm: PERM.MARKET_READ },
    { label: 'Payé sans facture', link: NO_INVOICE, perm: PERM.CASH_SUBMIT },
  ].filter(t => this.auth.can(t.perm));
}
