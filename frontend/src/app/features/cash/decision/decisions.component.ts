import { ChangeDetectionStrategy, Component, Injector, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { EMPTY, Observable, catchError, concatMap, finalize, from, tap } from 'rxjs';
import { CashService } from '@app/core/services/cash.service';
import { MyActionsService } from '@app/core/services/my-actions.service';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { DecisionCardComponent } from './decision-card.component';
import { Decision, DecisionApi, afterVisa, clearOnes, nameOf } from './decision.api';

/**
 * « Paiements à valider », decided in the list: on the home page (the first ones) and in « Mes actions » (all).
 * « Valider les n en règle » sends the visas one after the other; a payment with something to check never leaves with the others.
 */
@Component({
  selector: 'app-decisions',
  imports: [ButtonComponent, DecisionCardComponent, ErrorComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (done(); as text) { <p class="done" role="status"><hydra-icon name="ok" /> <span>{{ text }}</span></p> }
    @if (gone(); as text) { <p class="done gone" role="alert"><hydra-icon name="late" /> <span>{{ text }}</span></p> }
    @if (failed()) {
      <hydra-error text="Impossible de charger les paiements à valider." (retry)="load()" />
    } @else if (items().length) {
      <section class="card" aria-label="Paiements à valider" [attr.aria-busy]="working()">
        <header>
          <h2>{{ total() > 1 ? total() + ' paiements à valider' : 'Un paiement à valider' }}</h2>
          @if (together().items.length > 1) {
            <hydra-button icon="approve" [label]="'Valider les ' + together().items.length + ' en règle, ' + money(together().sum) + ' TND'" [disabled]="working()" (press)="all()" />
          }
        </header>
        @for (d of items(); track d.stepInstanceId) {
          <app-decision-card [d]="d" [busy]="busy().has(d.stepInstanceId)" [error]="errors()[d.stepInstanceId] ?? ''" (approve)="approve([d])" (refused)="refuse(d, $event)" />
        }
        @if (total() > items().length) {
          <footer><hydra-button kind="quiet" icon="open" [label]="'Voir les ' + total() + ' paiements'" link="/mes-actions" [params]="{ type: 'CASH_MOVEMENT' }" /></footer>
        }
      </section>
    }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); } :host:empty { display: none; }
    .card { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    header { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-2); padding: var(--hy-3) var(--hy-4); border-bottom: 1px solid var(--hy-line); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    footer { padding: var(--hy-2) var(--hy-4); border-top: 1px solid var(--hy-line); }
    .done { display: flex; gap: var(--hy-2); margin: 0; padding: var(--hy-3) var(--hy-4); border-radius: var(--hy-r); background: var(--hy-ok-soft); overflow-wrap: anywhere; }
    .done hydra-icon { color: var(--hy-ok); }
    .gone { background: var(--hy-wait-soft); } .gone hydra-icon { color: var(--hy-wait); }
  `,
})
export class DecisionsComponent implements OnInit {
  /** How many are shown (20 at most). */
  readonly size = input(20);
  /** A decision was made: the page around reads its own numbers again. */
  readonly changed = output<void>();
  /** The payments are on the screen: the page may hide its own line « Paiements à valider ». Never sent when they cannot be read. */
  readonly shown = output<void>();

  private readonly api = inject(DecisionApi);
  private readonly asker = inject(AskService);
  private readonly actions = inject(MyActionsService);
  private readonly injector = inject(Injector);
  protected readonly money = moneyText;
  protected readonly items = signal<Decision[]>([]);
  protected readonly total = signal(0);
  protected readonly failed = signal(false);
  protected readonly done = signal('');
  /** The server said no and the payment is no longer here: someone else decided meanwhile. */
  protected readonly gone = signal('');
  protected readonly busy = signal<ReadonlySet<string>>(new Set());
  protected readonly errors = signal<Record<string, string>>({});
  protected readonly working = computed(() => this.busy().size > 0);
  protected readonly together = computed(() => clearOnes(this.items()));

  ngOnInit(): void { this.load(); }

  protected load(after?: Decision[]): void {
    this.failed.set(false);
    this.api.list(this.size()).subscribe({
      next: p => {
        this.items.set(p.items);
        this.total.set(p.total);
        this.shown.emit();
        const lost = Object.entries(this.errors()).filter(([id]) => !p.items.some(d => d.stepInstanceId === id)).map(([, why]) => why);
        if (lost.length) this.gone.set(`Une autre personne a déjà traité ce paiement. ${lost[0]}`);
        if (after?.length === 1) this.done.set(afterVisa(after[0], p.items));
        else if (after?.length) this.done.set(`${after.length} paiements validés, ${moneyText(clearOnes(after).sum)} TND.`);
      },
      error: () => this.failed.set(true),
    });
  }

  protected async all(): Promise<void> {
    const { items, sum } = this.together();
    const yes = await this.asker.ask({ title: `Valider ${items.length} paiements ?`, yes: `Oui, valider ${moneyText(sum)} TND`,
      text: `${items.map(d => `${nameOf(d)} (${moneyText(d.amount)})`).join(', ')}. Chacun a son document et rien n'est à vérifier.` });
    if (yes) this.approve(items);
  }

  protected approve(list: Decision[]): void {
    const passed: Decision[] = [];
    this.run(list, d => this.api.approve(d).pipe(tap(() => passed.push(d))), () => passed);
  }

  protected refuse(d: Decision, why: string): void {
    this.run([d], x => this.api.refuse(x, why).pipe(tap(() => this.done.set(`${nameOf(x)} : refusé. ${x.askedBy ?? 'La personne'} voit votre réponse et peut corriger.`))), () => []);
  }

  /** One after the other: two payments of the same account never leave at the same time. A refusal by the server stays on its line. */
  private run(list: Decision[], call: (d: Decision) => Observable<unknown>, passed: () => Decision[]): void {
    if (this.working()) return;
    this.done.set('');
    this.gone.set('');
    this.errors.set({});
    this.busy.set(new Set(list.map(d => d.stepInstanceId)));
    from(list).pipe(
      concatMap(d => call(d).pipe(catchError(err => {
        this.errors.update(e => ({ ...e, [d.stepInstanceId]: err?.error?.message ?? 'Réessayez dans un instant.' }));
        return EMPTY;
      }))),
      finalize(() => {
        this.busy.set(new Set());
        this.load(passed());
        this.injector.get(CashService).invalidatePots(); // the balances were read before
        this.actions.decided.update(n => n + 1);
        this.changed.emit();
      }),
    ).subscribe();
  }
}
