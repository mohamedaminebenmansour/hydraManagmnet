import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { BankLine, BankTwin } from '@app/core/models/bank.model';
import { formatAmount, formatDate } from '@app/core/models/cash.model';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';

/** T133: the payments that may already be this bank line, what differs, and what to do: link it, or open it to correct it. */
@Component({
  selector: 'app-bank-twins',
  imports: [ButtonComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <p class="warn" role="status"><hydra-icon name="late" /> <span>{{ twins().length === 1 ? 'Cette opération est peut-être' : 'Une de ces opérations est peut-être' }} déjà cet argent.</span></p>
    <ul>
      @for (t of twins(); track t.movementId) {
        <li>
          <span>{{ t.number || 'Sans n°' }} · {{ date(t.movementDate) }} · {{ fmt(t.amount) }}@if (t.partyName) { · {{ t.partyName }}}
            <strong>{{ why(t) }}</strong></span>
          @if (t.canLink) {
            <hydra-button icon="approve" label="Rapprocher" [busy]="busy()" (press)="link.emit(t)" />
          } @else {
            <hydra-button label="Ouvrir pour corriger" [link]="'/tresorerie/operations/' + t.movementId" />
          }
        </li>
      }
    </ul>
  `,
  styles: `
    :host { display: block; margin-block: var(--hy-3); }
    .warn { display: flex; gap: var(--hy-2); margin: 0 0 var(--hy-2); color: var(--hy-wait); font-weight: 600; }
    ul { display: grid; gap: var(--hy-2); margin: 0; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: var(--hy-2); }
    strong { display: block; }
  `,
})
export class BankTwinsComponent {
  readonly line = input.required<BankLine>();
  readonly twins = input.required<BankTwin[]>();
  readonly busy = input(false);
  readonly link = output<BankTwin>();
  protected readonly fmt = formatAmount;
  protected readonly date = formatDate;

  protected why(t: BankTwin): string {
    const said = [t.sameCheque ? 'Même numéro de chèque' : 'Même montant'];
    if (!t.sameAccount) said.push(`saisie sur « ${t.potName} »`);
    if (!t.sameAmount) said.push(`la banque dit ${formatAmount(this.line().amount)}`);
    return said.join(', ');
  }
}
