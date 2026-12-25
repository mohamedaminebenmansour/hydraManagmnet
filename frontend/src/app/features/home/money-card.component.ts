import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { HomeMoney } from './home.api';

/** « Argent » of the home page: the totals this person may read, each one a link. An absent amount is not shown. */
@Component({
  selector: 'app-home-money',
  imports: [RouterLink, MoneyComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2>Argent</h2>
    @if (money().banks != null) {
      <a routerLink="/tresorerie/caisses"><span>Banques</span><hydra-money [value]="money().banks" [unit]="true" /></a>
    }
    @if (money().countFirst) {
      <a routerLink="/tresorerie/caisses"><span>Caisses</span><em>Comptez d'abord</em></a>
    } @else if (money().boxes != null) {
      <a routerLink="/tresorerie/caisses"><span>Caisses</span><hydra-money [value]="money().boxes" [unit]="true" /></a>
    }
    @if (money().inTransit) {
      <a routerLink="/tresorerie"><span>En route, pas encore reçu</span><hydra-money [value]="money().inTransit" [unit]="true" /></a>
    }
    @if (money().toPay != null) {
      <a routerLink="/tresorerie/a-payer">
        <span>À payer sous 7 jours<small>retards compris</small></span><hydra-money [value]="money().toPay" [unit]="true" />
      </a>
    }
    @if (money().owed != null) {
      <a routerLink="/tresorerie/a-payer"><span>À payer, en tout</span><hydra-money [value]="money().owed" [unit]="true" /></a>
    }
  `,
  styles: `
    :host { display: block; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    h2 { margin: 0; padding: var(--hy-4) var(--hy-4) var(--hy-2); font-size: var(--hy-text-l); }
    a { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 0 var(--hy-3); min-height: var(--hy-touch);
      padding: var(--hy-2) var(--hy-4); border-top: 1px solid var(--hy-line); color: var(--hy-ink); text-decoration: none; }
    a:hover { background: var(--hy-ground); }
    a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: -3px; }
    small { display: block; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    hydra-money { font-weight: 700; }
    em { font-style: normal; font-weight: 600; color: var(--hy-wait); }
  `,
})
export class HomeMoneyComponent {
  readonly money = input.required<HomeMoney>();
}
