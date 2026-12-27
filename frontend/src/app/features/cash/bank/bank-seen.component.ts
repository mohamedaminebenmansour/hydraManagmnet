import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { BankSeen } from '@app/core/models/bank.model';
import { formatDate } from '@app/core/models/cash.model';
import { BankService } from '@app/core/services/bank.service';

/** D154 — « Payé » in HYDRA is not « seen at the bank »: the date on the statement, or « pas encore ». */
@Component({
  selector: 'app-bank-seen-mark',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (seenOn(); as d) {
      <span class="mark seen"><i class="pi pi-building-columns" aria-hidden="true"></i> Vu en banque le {{ date(d) }}</span>
    } @else {
      <span class="mark"><i class="pi pi-clock" aria-hidden="true"></i> Pas encore vu en banque</span>
    }
  `,
  styles: [`
    .mark { display: inline-flex; align-items: center; gap: 5px; font-size: var(--hy-text-s); font-weight: 600; color: var(--hy-wait); }
    .mark.seen { color: var(--hy-ok); }
  `],
})
export class BankSeenMarkComponent {
  seenOn = input.required<string | null>();
  readonly date = formatDate;
}

/** The mark on the page of an operation: one per bank account it goes through, nothing for cash. */
@Component({
    selector: 'app-bank-seen',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [BankSeenMarkComponent],
    template: `
    @for (s of seen(); track $index) {
      <p class="line">{{ s.potName }} : <app-bank-seen-mark [seenOn]="s.seenOn" /></p>
    }
  `,
    styles: [`.line { margin: 0 0 var(--hy-3); display: flex; flex-wrap: wrap; align-items: center; gap: 6px; color: var(--hy-ink-2); }`]
})
export class BankSeenComponent {
  private bank = inject(BankService);
  movementId = input.required<string>();
  seen = signal<BankSeen[]>([]);

  constructor() {
    effect(onCleanup => {
      const sub = this.bank.seen(this.movementId()).subscribe({
        next: s => this.seen.set(s),
        error: () => this.seen.set([]),
      });
      onCleanup(() => sub.unsubscribe());
    });
  }
}
