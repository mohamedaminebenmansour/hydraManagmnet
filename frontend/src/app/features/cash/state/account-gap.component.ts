import { ChangeDetectionStrategy, Component, inject, input, model } from '@angular/core';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { day } from './alert-words';
import { Account } from './state.api';

/** The difference between HYDRA and the bank, cut in three parts that add up (AL7), each with the place where it is repaired. */
@Component({
  selector: 'app-account-gap',
  imports: [ButtonComponent, EmptyComponent, MoneyComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="account()?.name ?? ''" [(open)]="open">
      @if (account(); as a) {
        @if (a.gap; as g) {
          <p>Le {{ day(a.lastCheck!) }}, jour du dernier relevé</p>
          <dl>
            <div><dt>Solde dans HYDRA</dt><dd><hydra-money [value]="g.hydra" /></dd></div>
            <div><dt>Solde du relevé</dt><dd><hydra-money [value]="a.statementBalance" /></dd></div>
            <div class="sum"><dt>Écart</dt><dd><hydra-money [value]="g.total" [signed]="true" [unit]="true" /></dd></div>
          </dl>
          <h3>D'où vient cet écart</h3>
          <ol>
            <li>
              <div><strong>Non vu en banque</strong><span>Dans HYDRA, pas encore sur le relevé</span></div><b><hydra-money [value]="g.unseen" [signed]="true" /></b>
              @if (g.unseen && bank) { <hydra-button label="Voir les opérations" link="/tresorerie/non-vues" [params]="{ potId: a.id }" /> }
            </li>
            <li>
              <div><strong>À expliquer</strong><span>{{ a.toExplain === 1 ? '1 ligne' : a.toExplain + ' lignes' }} du relevé, pas dans HYDRA</span></div><b><hydra-money [value]="g.lines" [signed]="true" /></b>
              @if (a.toExplain && bank) { <hydra-button label="Expliquer" link="/tresorerie/a-expliquer" [params]="{ potId: a.id }" /> }
            </li>
            <li [class.bad]="g.rest">
              <div><strong>Sans explication</strong>
                <span>{{ g.rest ? "Opération oubliée ou saisie deux fois, ou solde de départ du compte qui manque." : 'Rien : tout est expliqué.' }}</span></div><b><hydra-money [value]="g.rest" [signed]="true" /></b>
              @if (g.rest) { <hydra-button label="Voir tout le compte" link="/tresorerie/ou-va-argent" [params]="{ view: 'LINES', period: 'DATES', to: a.lastCheck!, potId: a.id }" /> }
            </li>
          </ol>
        } @else { <hydra-empty icon="document" text="Aucun relevé importé : HYDRA ne peut pas comparer ce compte avec la banque." /> }
      }
      @if (account(); as a) { <hydra-button foot icon="open" label="Ouvrir le compte" [link]="'/tresorerie/caisses/' + a.id" /> }
    </hydra-panel>
  `,
  styles: `
    p { margin: 0 0 var(--hy-3); color: var(--hy-ink-2); }
    dl { margin: 0; }
    dl div { display: flex; justify-content: space-between; gap: var(--hy-4); padding: var(--hy-2) 0; }
    dd { margin: 0; }
    .sum { border-top: 1px solid var(--hy-field-line); font-size: var(--hy-text-l); font-weight: 700; }
    h3 { margin: var(--hy-5) 0 var(--hy-2); font-size: var(--hy-text); }
    ol { display: grid; gap: var(--hy-2); margin: 0; padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: minmax(0, 1fr) auto; align-items: start; gap: var(--hy-2) var(--hy-4); padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    li span { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    li hydra-button { justify-self: start; grid-column: 1 / -1; }
    .bad { border-color: var(--hy-bad); background: var(--hy-bad-soft); }
  `,
})
export class AccountGapComponent {
  readonly account = input.required<Account | null>();
  readonly open = model(false);
  protected readonly bank = inject(AuthService).can(PERM.BANK_RECONCILE);
  protected readonly day = day;
}
