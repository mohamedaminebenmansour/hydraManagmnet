import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { MoneyComponent, moneyText } from '@app/shared/ui/money.component';
import { HomeTickets } from './home.api';

/** « Mes tickets, mon avance » (T56): the money I advanced on site. Each number opens the list it counts; a hidden balance is said, never 0. */
@Component({
  selector: 'app-home-tickets',
  imports: [ButtonComponent, ListRowComponent, MoneyComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2>{{ title() }}</h2>
    @for (b of tickets().boxes; track b.id) {
      <div class="box">
        <span>{{ b.name }}<small>Doit être dans la caisse</small></span>
        @if (b.countFirst) { <em>Comptez d'abord la caisse</em> } @else { <hydra-money [value]="b.inDrawer ?? b.left" [unit]="true" /> }
        @if (b.waiting) { <small class="more">{{ text(b.waiting) }} TND de tickets envoyés attendent le bureau. Reste à justifier : {{ text(b.left!) }} TND</small> }
        @if (b.ownMoney) { <small class="more">Vous avez payé {{ text(b.ownMoney) }} TND de votre poche.</small> }
      </div>
    }
    @for (l of lines(); track l.status) {
      <hydra-list-row [icon]="l.icon" [title]="l.title" [detail]="l.detail" [late]="l.late" [count]="l.count" link="/terrain"
                      [params]="{ kind: 'CASH', source: 'mine', status: l.status }" />
    }
    <hydra-button icon="photo" label="Nouveau ticket" link="/terrain" [params]="{ nouveau: 'CASH' }" />
  `,
  styles: `
    :host { display: block; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    h2 { margin: 0; padding: var(--hy-4) var(--hy-4) var(--hy-3); font-size: var(--hy-text-l); }
    hydra-button { display: flex; padding: var(--hy-3) var(--hy-4) var(--hy-4); border-block-start: 1px solid var(--hy-line); }
    .box { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-1) var(--hy-3);
      padding: var(--hy-3) var(--hy-4); border-block: 1px solid var(--hy-line); background: var(--hy-ground); }
    .box + .box { border-block-start: 0; }
    small { display: block; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .more { flex-basis: 100%; }
    hydra-money { font-size: var(--hy-text-l); font-weight: 700; }
    em { font-style: normal; font-weight: 600; color: var(--hy-wait); }
  `,
})
export class HomeTicketsComponent {
  readonly tickets = input.required<HomeTickets>();
  protected readonly text = moneyText;
  /** The word « avance » only for who holds a box. */
  protected readonly title = computed(() => (this.tickets().boxes.length ? 'Mes tickets, mon avance' : 'Mes tickets'));
  protected readonly lines = computed(() => {
    const t = this.tickets();
    const total = (amount: number) => (amount ? `${moneyText(amount)} TND` : '');
    return [
      ...(t.toFix.count ? [{ status: 'TO_FIX', icon: 'redo' as const, title: t.toFix.count > 1 ? 'Refusés' : 'Refusé', late: 'À corriger',
        detail: total(t.toFix.amount), count: t.toFix.count }] : []),
      { status: 'PENDING', icon: 'waiting' as const, title: 'En attente du bureau', late: '', detail: total(t.waiting.amount), count: t.waiting.count },
      { status: 'ACCEPTED_MONTH', icon: 'ok' as const, title: 'Acceptés ce mois-ci', late: '', detail: '', count: t.accepted.count },
    ];
  });
}
