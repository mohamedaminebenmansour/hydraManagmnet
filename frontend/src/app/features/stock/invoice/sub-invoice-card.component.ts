import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { Facture } from '@app/core/models/stock.model';
import { serverMessage } from '@app/core/services/bank.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { SubAnswer, SubAnswerApi, SubQuestion, firstAnswer } from './sub-answer.api';
import { SubAnswerComponent } from './sub-answer.component';

/** T155: on one invoice of a subcontractor, what it is for, and the door to say it or to change it. Nothing is shown for an ordinary supplier. */
@Component({
  selector: 'app-sub-invoice-card',
  imports: [ButtonComponent, IconComponent, RouterLink, SubAnswerComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (question(); as q) {
      @if (q.contractId) {
        <section>
          <h2>Le travail facturé</h2>
          @if (editing()) {
            <app-sub-answer [question]="q" [amount]="invoice().amountTtc ?? null" [(answer)]="answer" />
            @if (refused()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ refused() }}</p> }
            <div class="bar">
              @if (q.answer) { <hydra-button label="Garder" (press)="editing.set(false)" /> }
              <hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy()" (press)="save()" />
            </div>
          } @else {
            <p class="said"><hydra-icon [name]="q.answer ? 'ok' : 'late'" /> <strong>{{ said() }}</strong></p>
            @if (q.answer === 'SITUATION') {
              <p class="hint">Travail validé : {{ money(q.chosenAmount) }} TND. Le reste à payer vient du compte (retenue de garantie, déductions, avances) :
                @if (seesAccount) { <a [routerLink]="['/sous-traitants', q.contractId]">voir le compte {{ q.contract }}</a> } @else { contrat {{ q.contract }} }.</p>
            }
            @if (q.answer === 'WAITING') { <p class="hint">Rien n'est dû sur cette facture avant la validation du travail.</p> }
            @if (mayAnswer()) { <hydra-button kind="quiet" [icon]="q.answer ? 'sign' : 'add'" [label]="q.answer ? 'Changer' : 'Dire pour quelle situation'" (press)="open(q)" /> }
          }
        </section>
      }
    }
  `,
  styles: `
    section { display: grid; justify-items: start; gap: var(--hy-3); padding: var(--hy-4) var(--hy-5); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    app-sub-answer { width: 100%; }
    h2, p { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    a { color: var(--hy-brand); font-weight: 600; }
    .said { display: flex; align-items: center; gap: var(--hy-2); }
    .hint { color: var(--hy-ink-2); }
    .bad { color: var(--hy-bad); }
    .bar { display: flex; flex-wrap: wrap; gap: var(--hy-3); }
    @media (max-width: 640px) { section { padding: var(--hy-4); } }
  `,
})
export class SubInvoiceCardComponent {
  readonly invoice = input.required<Facture>();
  /** The question as the server answers it: its checks are asked again at the validation. */
  readonly changed = output<SubQuestion>();

  private readonly api = inject(SubAnswerApi);
  private readonly auth = inject(AuthService);
  protected readonly question = signal<SubQuestion | null>(null);
  protected readonly answer = signal<SubAnswer>({ situations: [], other: false });
  protected readonly editing = signal(false);
  protected readonly busy = signal(false);
  protected readonly refused = signal('');
  protected readonly money = moneyText;
  protected readonly seesAccount = this.auth.can(PERM.SUBCONTRACT_READ);
  protected readonly mayAnswer = computed(() => this.auth.can(PERM.INVOICE_WRITE) && this.invoice().status !== 'CANCELLED');
  protected readonly said = computed(() => {
    const q = this.question()!;
    const numbers = q.situations.filter(s => q.chosen.includes(s.id)).map(s => 'n°' + s.number);
    return q.answer === 'SITUATION' ? `Situation${numbers.length > 1 ? 's' : ''} ${numbers.join(', ')}`
      : q.answer === 'WAITING' ? 'Situation pas encore validée' : q.answer === 'OTHER' ? 'Autre chose que son contrat' : 'Personne n\'a dit pour quelle situation est cette facture';
  });
  private readonly key = computed(() => this.invoice().id + this.invoice().status);

  constructor() {
    effect(() => {
      this.key();
      untracked(() => {
        const id = this.invoice().id;
        this.api.of(id).subscribe({ next: q => { if (this.invoice().id === id) this.show(q); }, error: () => this.question.set(null) });
      });
    });
  }

  private show(q: SubQuestion): void {
    this.question.set(q);
    this.changed.emit(q);
    if (q.contractId && !q.answer && this.mayAnswer()) this.open(q); else this.editing.set(false);
  }

  protected open(q: SubQuestion): void {
    this.answer.set(firstAnswer(q));
    this.refused.set('');
    this.editing.set(true);
  }

  protected save(): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.refused.set('');
    this.api.answer(this.invoice().id, this.answer()).subscribe({
      next: q => { this.busy.set(false); this.show(q); },
      error: e => { this.busy.set(false); this.refused.set(serverMessage(e, 'Non enregistré. Réessayez.')); },
    });
  }
}
