import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ChainComponent } from '@app/shared/ui/chain.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { BILL_STATES, STEP_WORDS, awaited, billChain } from './bill-words';
import { Bill, MarketApi, StepKind } from './market.api';

/** T88 (CB1, CB2): the dates of one client bill, and the one button that says the next step. The date is today: 2 clicks, or typed when it is said late. */
@Component({
  selector: 'app-bill-life',
  imports: [ButtonComponent, ChainComponent, DateInputComponent, FieldComponent, MoneyComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let b = bill();
    <p class="line">
      <hydra-status [tone]="look().tone" [label]="look().label" />
      @if (late()) { <hydra-status tone="bad" [label]="late()" /> }
      <span>Reste <strong><hydra-money [value]="b.left" /></strong> sur <hydra-money [value]="b.amount" /></span>
    </p>
    <hydra-chain [steps]="chain()" />
    @if (canSay() && (offered().length || b.steps.length)) {
      <div class="say">
        @if (offered().length) { <hydra-field label="Date de l'étape" for="bill-day"><hydra-date-input inputId="bill-day" [value]="day()" (valueChange)="day.set($event)" /></hydra-field> }
        @if (back(); as why) {
          <hydra-field [label]="why === 'SHORT' ? 'Pourquoi le client a payé moins' : 'Ce que le client demande'" for="bill-note" [help]="why === 'SHORT' ? 'Par exemple : pénalité de retard, retenue, erreur.' : ''"
                       [error]="tried() && note().trim().length < 3 ? (why === 'SHORT' ? 'Écrivez la raison.' : 'Écrivez ce qu\\'il faut corriger.') : ''">
            <input #n id="bill-note" class="hy-input" maxlength="500" [value]="note()" (input)="note.set(n.value)" />
          </hydra-field>
          <hydra-button kind="main" icon="ok" [label]="why === 'SHORT' ? 'Enregistrer la raison' : 'Enregistrer le renvoi'" [busy]="busy()" (press)="say(why)" />
          <hydra-button kind="quiet" label="Annuler" (press)="back.set(null)" />
        } @else {
          @for (k of offered(); track k) {
            <hydra-button [kind]="$first && !needsWords(k) && !b.paidOn ? 'main' : 'plain'" [icon]="k === 'RETURNED' ? 'redo' : k === 'SHORT' ? 'sign' : 'ok'" [label]="words[k].button" [busy]="busy()"
                          (press)="needsWords(k) ? back.set(k) : say(k)" />
          }
          @if (b.steps.length) { <hydra-button kind="quiet" icon="redo" label="Annuler la dernière étape" (press)="undo()" /> }
        }
      </div>
    }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .line { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); margin: 0; }
    .say { display: flex; flex-wrap: wrap; align-items: end; gap: var(--hy-2); }
    .say hydra-field { flex: 0 1 200px; }
    .say hydra-field:nth-of-type(2) { flex: 1 1 260px; }
    @media (max-width: 600px) { .say { display: grid; } }
  `,
})
export class BillLifeComponent {
  readonly bill = input.required<Bill>();
  readonly canSay = input(false);
  readonly today = input.required<string>();
  readonly saved = output<void>();
  private readonly api = inject(MarketApi);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);

  protected readonly words = STEP_WORDS;
  protected readonly look = computed(() => BILL_STATES[this.bill().state.code]);
  protected readonly late = computed(() => (this.bill().state.lateDays > 0 ? awaited(this.bill()) : ''));
  protected readonly chain = computed(() => billChain(this.bill()));
  /** Once paid, only the dates that measure the client are still worth saying. */
  protected readonly offered = computed(() => this.bill().next.filter(k => !this.bill().paidOn || k === 'FILED' || k === 'ACCEPTED'));
  protected readonly day = signal('');
  protected readonly note = signal('');
  protected readonly back = signal<StepKind | null>(null);
  protected readonly needsWords = (k: StepKind) => k === 'RETURNED' || k === 'SHORT';
  protected readonly tried = signal(false);
  protected readonly busy = signal(false);

  constructor() {
    // Another bill, or the same one after a step: the form starts again.
    effect(() => { this.bill(); const day = this.today(); untracked(() => { this.day.set(day); this.note.set(''); this.back.set(null); this.tried.set(false); }); });
  }

  protected say(kind: StepKind): void {
    this.tried.set(true);
    if (this.needsWords(kind) && this.note().trim().length < 3) return;
    if (!this.day()) { this.msgs.add({ severity: 'warn', summary: 'Date manquante', detail: 'Écrivez la date comme 23/12/2026.' }); return; }
    this.send(this.api.say(this.bill().id!, kind, this.day(), this.note().trim() || null), `${STEP_WORDS[kind].done} : enregistré`);
  }

  protected async undo(): Promise<void> {
    const last = this.bill().steps.at(-1)!;
    if (await this.asker.ask({ title: 'Annuler la dernière étape', text: `« ${STEP_WORDS[last.kind].done} » sera annulé. L'historique garde la trace.`, yes: 'Oui, annuler cette étape', no: 'Non, la garder' })) {
      this.send(this.api.cancelStep(last.id), 'Étape annulée');
    }
  }

  private send(call: Observable<void>, done: string): void {
    this.busy.set(true);
    call.subscribe({
      next: () => { this.busy.set(false); this.msgs.add({ severity: 'success', summary: done }); this.saved.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez dans un instant.'), life: 8000 }); },
    });
  }
}
