import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { ALERTS, amountText } from '@app/features/cash/state/alert-words';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { HomeAlert } from './home.api';

/** « À surveiller » (T29, AL4): the money alerts of this person, five kinds at most, red first. Each line opens these alerts. */
@Component({
  selector: 'app-home-watch',
  imports: [ListRowComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2>À surveiller</h2>
    @for (l of lines(); track l.code) {
      <hydra-list-row [icon]="l.icon" [title]="l.title" [detail]="l.detail" [late]="l.late" [count]="l.count" link="/tresorerie/etat-comptes" [params]="{ alert: l.code }" />
    }
    @if (others() > 0) {
      <hydra-list-row icon="person" [title]="othersTitle()" detail="Suivis par l'équipe" [count]="others()" link="/tresorerie/etat-comptes" [params]="{ who: 'ALL' }" />
    }
  `,
  styles: `
    :host { display: block; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    h2 { margin: 0; padding: var(--hy-4) var(--hy-4) var(--hy-2); font-size: var(--hy-text-l); }
  `,
})
export class HomeWatchComponent {
  readonly alerts = input.required<HomeAlert[]>();
  readonly others = input(0);
  protected readonly othersTitle = computed(() => (this.others() > 1 ? 'Autres points à surveiller' : 'Autre point à surveiller'));
  protected readonly lines = computed(() => this.alerts().filter(a => ALERTS[a.code]).map(a => ({
    code: a.code, icon: ALERTS[a.code].icon, title: ALERTS[a.code].short, count: a.count > 1 ? a.count : null, late: a.red ? 'Urgent' : '',
    detail: a.name ? [a.name, amountText(a.code, a.amount)].filter(Boolean).join(' · ') : 'Plusieurs comptes',
  })));
}
