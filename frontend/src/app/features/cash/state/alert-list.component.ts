import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { AuthService } from '@app/core/auth.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { ALERTS, amountText, day, detail } from './alert-words';
import { MoneyAlert } from './state.api';

const FIRST = 6;

/** Money alerts, red first: what, where, how much, who, and the one action that repairs it (AL3, AL5). */
@Component({
  selector: 'app-alert-list',
  imports: [ButtonComponent, IconComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ul>
      @for (r of shown(); track r.a.code + r.a.subject) {
        <li [class.red]="r.a.red && !r.a.snoozed">
          <span class="ic"><hydra-icon [name]="r.icon" /></span>
          <div class="what">
            <strong>{{ r.title }}</strong>
            <span>{{ r.detail }}</span>
            @if (r.a.snooze; as s) { <span>Reportée jusqu'au {{ day(s.until) }} par {{ s.by }} : « {{ s.reason }} »</span> }
            @else { <span class="who"><hydra-icon name="person" />{{ r.a.mine ? 'Pour vous' : 'Pour ' + (r.a.who ?? 'la finance') }}</span> }
          </div>
          <div class="how">
            @if (r.amount) { <b>{{ r.amount }}</b> }
            @if (!r.a.snoozed) { <hydra-status [tone]="r.a.red ? 'bad' : 'wait'" [label]="r.a.red ? 'Urgent' : 'À faire'" /> }
          </div>
          <div class="do">
            @if (r.action.link) { <hydra-button [label]="r.action.label" [link]="r.action.link" [params]="r.action.params" /> }
            @else { <hydra-button [label]="r.action.label" (press)="look.emit(r.a)" /> }
            @if (canSnooze() || r.a.mine) {
              @if (r.a.snoozed) { <hydra-button kind="quiet" icon="redo" label="Reprendre" (press)="resume.emit(r.a)" /> }
              @else { <hydra-button kind="quiet" icon="waiting" label="Reporter" (press)="snooze.emit(r.a)" /> }
            }
          </div>
        </li>
      }
    </ul>
    @if (rows().length > shown().length) {
      <hydra-button kind="quiet" icon="more" [label]="rows().length - shown().length === 1 ? 'Voir la suivante' : 'Voir les ' + (rows().length - shown().length) + ' autres'" (press)="all.set(true)" />
    }
  `,
  styles: `
    :host { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-2); }
    :host > hydra-button { justify-self: start; }
    ul { margin: 0; padding: 0; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); list-style: none; overflow: hidden; }
    li { display: grid; grid-template-columns: 40px minmax(0, 1fr) auto 310px; align-items: center; gap: var(--hy-2) var(--hy-4); padding: var(--hy-3) var(--hy-4); border-bottom: 1px solid var(--hy-line); }
    li:last-child { border-bottom: 0; }
    .ic { display: grid; place-items: center; width: 40px; height: 40px; border-radius: var(--hy-r); background: var(--hy-wait-soft); color: var(--hy-wait); font-size: var(--hy-text-l); }
    .red .ic { background: var(--hy-bad-soft); color: var(--hy-bad); }
    .what { display: grid; gap: 2px; min-width: 0; overflow-wrap: anywhere; }
    .what span { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .what .who { display: flex; align-items: center; gap: 6px; }
    .how { display: grid; justify-items: end; gap: var(--hy-1); }
    b { font-variant-numeric: tabular-nums; white-space: nowrap; }
    .do { display: flex; justify-content: space-between; gap: var(--hy-1); }
    @media (max-width: 1080px) {
      li { grid-template-columns: 40px minmax(0, 1fr) auto; align-items: start; }
      .do { grid-column: 2 / -1; justify-content: flex-start; }
    }
    @media (max-width: 640px) {
      li { grid-template-columns: 40px minmax(0, 1fr); }
      .how { grid-column: 2; display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-1) var(--hy-3); }
      .do { grid-column: 1 / -1; flex-wrap: wrap; }
    }
  `,
})
export class AlertListComponent {
  private readonly auth = inject(AuthService);
  readonly alerts = input.required<MoneyAlert[]>();
  readonly canSnooze = input(false);
  readonly look = output<MoneyAlert>();
  readonly snooze = output<MoneyAlert>();
  readonly resume = output<MoneyAlert>();
  protected readonly all = signal(false);
  protected readonly day = day;
  protected readonly rows = computed(() => this.alerts().map(a => {
    const k = ALERTS[a.code];
    return { a, icon: k.icon, title: k.title(a), detail: detail(a), amount: amountText(a.code, a.amount), action: k.action(a, p => this.auth.can(p)) };
  }));
  protected readonly shown = computed(() => this.all() ? this.rows() : this.rows().slice(0, FIRST));
}
