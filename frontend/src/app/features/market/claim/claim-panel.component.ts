import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { Claim, ClaimApi, ClaimRequest } from './claim.api';
import { KINDS, STATES, claimNext } from './claim-words';

type Step = '' | 'amount' | 'drop' | 'asked' | 'accept' | 'refuse' | 'cancel';
const today = () => new Date().toLocaleDateString('sv-SE', { timeZone: 'Africa/Tunis' });

/** R-54-12: one sum to ask: where it comes from, and the one next step. */
@Component({
  selector: 'app-claim-panel',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, IconComponent, MoneyComponent, MoneyInputComponent, PanelComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="claim() ? kinds[claim()!.kind] : 'Réclamation'" [(open)]="open" [dirty]="typing()">
      @if (claim(); as c) {
        <div class="body">
          <div class="top"><hydra-status [tone]="states[c.state].tone" [label]="states[c.state].label" />
            @if (c.amount !== null) { <strong><hydra-money [value]="c.amount" /></strong> }
            <span>{{ c.projectName }} · {{ c.market }} · {{ c.client }}</span></div>
          <p class="next" [class.late]="c.late"><hydra-icon [name]="c.late ? 'late' : 'info'" /> {{ next(c) }}</p>
          <dl>
            @if (c.reason) { <div><dt>Pourquoi</dt><dd>{{ c.reason }}</dd></div> }
            @if (c.acceptedAmount !== null) { <div><dt>Montant accepté</dt><dd><hydra-money [value]="c.acceptedAmount" /></dd></div> }
            @if (c.answerNote && c.state === 'ACCEPTED') { <div><dt>Réponse du client</dt><dd>{{ c.answerNote }}</dd></div> }
            @if (c.note) { <div><dt>Note</dt><dd>{{ c.note }}</dd></div> }
            @if (c.by) { <div><dt>Décidé par</dt><dd>{{ c.by }}</dd></div> }
          </dl>
          @if (c.bills.length) {
            <h3>Calcul par décompte</h3>
            <ul>@for (b of c.bills; track b.number) {
              <li><span><strong>Décompte n° {{ b.number }}</strong><small>À payer avant le {{ day(b.due) }}, {{ b.paidOn ? 'soldé le ' + day(b.paidOn) : 'pas encore soldé' }} · {{ b.days }} {{ b.days > 1 ? 'jours' : 'jour' }} de retard</small></span>
                @if (b.amount !== null) { <hydra-money [value]="b.amount" /> } @else { <small>taux à saisir</small> }</li>
            }</ul>
          }
          @if (c.detail) { <h3>Calcul</h3><p class="calc">{{ c.detail }}</p> }

          @if (step() === 'amount') {
            <section class="step">
              <hydra-field label="Montant à réclamer" for="cl-amount" [help]="c.kind === 'ADVANCE' ? 'Estimé sur le montant HT. Vérifiez la base dans le cahier des charges.' : ''" [error]="tried() && !amount() ? 'Écrivez le montant.' : ''">
                <hydra-money-input inputId="cl-amount" [value]="amount()" (valueChange)="amount.set($event)" /></hydra-field>
              <hydra-field label="Note" for="cl-note" [optional]="true" help="Comment le montant est calculé."><textarea #n id="cl-note" class="hy-input" rows="2" maxlength="1000" [value]="text()" (input)="put(n.value)"></textarea></hydra-field>
            </section>
          }
          @if (step() === 'asked') {
            <section class="step"><h3>Demande faite au client</h3>
              <div class="two"><hydra-field label="Demandé le" for="cl-on"><hydra-date-input inputId="cl-on" [value]="on()" (valueChange)="on.set($event); typing.set(true)" /></hydra-field>
                <hydra-field label="N° de la lettre" for="cl-ref" [optional]="true"><input #r id="cl-ref" class="hy-input" maxlength="60" [value]="text()" (input)="put(r.value)" /></hydra-field></div></section>
          }
          @if (step() === 'accept' || step() === 'refuse') {
            <section class="step"><h3>{{ step() === 'accept' ? 'Le client a accepté' : 'Le client a refusé' }}</h3>
              <div class="two"><hydra-field label="Réponse du" for="cl-on2"><hydra-date-input inputId="cl-on2" [value]="on()" (valueChange)="on.set($event); typing.set(true)" /></hydra-field>
                @if (step() === 'accept') { <hydra-field label="Montant accepté" for="cl-got"><hydra-money-input inputId="cl-got" [value]="amount()" (valueChange)="amount.set($event)" /></hydra-field> }</div>
              <hydra-field [label]="step() === 'accept' ? 'Ce qu\\'il a dit' : 'Sa raison'" for="cl-said" [optional]="true"><input #s id="cl-said" class="hy-input" maxlength="500" [value]="text()" (input)="put(s.value)" /></hydra-field></section>
          }
          @if (step() === 'drop' || step() === 'cancel') {
            <section class="step"><h3>{{ step() === 'drop' ? 'Ne pas réclamer' : 'Annuler cette réclamation' }}</h3>
              <hydra-field label="Pourquoi ?" for="cl-why" [help]="step() === 'drop' ? 'La raison reste visible. Vous pourrez changer d\\'avis.' : 'HYDRA la proposera de nouveau.'">
                <input #w id="cl-why" class="hy-input" maxlength="300" [value]="text()" (input)="put(w.value)" /></hydra-field></section>
          }
        </div>
      }
      @if (mine(); as c) {
          <div foot class="acts">
            @switch (step()) {
              @case ('amount') { <hydra-button kind="main" icon="ok" [label]="c.id ? 'Enregistrer' : 'Réclamer'" [busy]="busy()" (press)="decide(c)" />
                @if (c.id) { <hydra-button label="Fermer" (press)="step.set('')" /> } @else { <hydra-button label="Ne pas réclamer" (press)="start('drop')" /> } }
              @case ('drop') { <hydra-button kind="main" icon="ok" label="Ne pas réclamer" [disabled]="short()" why="Écrivez le motif." [busy]="busy()" (press)="run(api.create(request(c, text().trim())), 'Décision enregistrée')" /><hydra-button label="Retour" (press)="start('amount')" /> }
              @case ('asked') { <hydra-button kind="main" icon="send" label="Enregistrer la demande" [disabled]="!on()" why="Choisissez la date." [busy]="busy()" (press)="run(api.asked(c.id!, on(), said(), c.version), 'Demande enregistrée')" /><hydra-button label="Retour" (press)="step.set('')" /> }
              @case ('accept') { <hydra-button kind="main" icon="ok" label="Enregistrer l'accord" [disabled]="!on() || !amount()" why="Choisissez la date et le montant." [busy]="busy()" (press)="run(api.answer(c.id!, on(), amount(), said(), c.version), 'Accord enregistré')" /><hydra-button label="Retour" (press)="step.set('')" /> }
              @case ('refuse') { <hydra-button kind="main" icon="refused" label="Enregistrer le refus" [disabled]="!on()" why="Choisissez la date." [busy]="busy()" (press)="run(api.answer(c.id!, on(), null, said(), c.version), 'Refus enregistré')" /><hydra-button label="Retour" (press)="step.set('')" /> }
              @case ('cancel') { <hydra-button kind="danger" icon="remove" label="Annuler la réclamation" [disabled]="short()" why="Écrivez le motif." [busy]="busy()" (press)="remove(c)" /><hydra-button label="Garder" (press)="step.set('')" /> }
              @default {
                @if (c.state === 'TO_ASK') {
                  @if (letters) { <hydra-button [kind]="c.letter ? 'plain' : 'main'" icon="document" [label]="c.letter ? 'Voir la lettre' : 'Préparer la lettre'" link="/courriers" [params]="c.letterId ? { courrier: c.letterId } : { modele: c.kind, reclamation: c.id! }" /> }
                  <hydra-button [kind]="letters ? 'plain' : 'main'" icon="send" label="Demande faite au client" (press)="start('asked')" />
                  <hydra-button icon="sign" label="Modifier" (press)="start('amount')" />
                }
                @if (c.state === 'WAITING') { <hydra-button kind="main" icon="ok" label="Accepté" (press)="start('accept')" /><hydra-button icon="refused" label="Refusé" (press)="start('refuse')" /> }
                @if (c.askedOn) { <hydra-button kind="quiet" icon="redo" label="Annuler la dernière étape" [busy]="busy()" (press)="run(api.undo(c.id!, c.version), 'Étape annulée')" /> }
                @if (c.id) { <hydra-button kind="quiet" icon="remove" [label]="c.state === 'DROPPED' ? 'Changer d\\'avis' : 'Annuler la réclamation'" (press)="start('cancel')" /> }
              }
            }
          </div>
      }
    </hydra-panel>
  `,
  styles: `
    .body { display: grid; gap: var(--hy-3); }
    .top { display: grid; justify-items: start; gap: var(--hy-1); }
    .top strong { font-size: var(--hy-text-l); }
    p, h3, dl, dd, ul { margin: 0; }
    h3 { font-size: var(--hy-text); }
    .next { padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); color: var(--hy-info); background: var(--hy-info-soft); font-weight: 600; }
    .next.late { color: var(--hy-wait); background: var(--hy-wait-soft); }
    dl { display: grid; gap: var(--hy-2); }
    dt, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    ul { padding: 0; list-style: none; }
    li { display: flex; justify-content: space-between; align-items: center; gap: var(--hy-3); padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
    small { display: block; }
    .calc { white-space: pre-line; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .step { display: grid; gap: var(--hy-3); padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); align-items: start; }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    @media (max-width: 600px) { .two { grid-template-columns: 1fr; } }
  `,
})
export class ClaimPanelComponent {
  readonly changed = output<void>();
  protected readonly api = inject(ClaimApi);
  private readonly msgs = inject(MessageService);
  protected readonly letters = inject(AuthService).can(PERM.LETTER_WRITE);
  /** The same until the server answers: a retry never makes two claims (BE-08). */
  private id = '';
  protected readonly kinds = KINDS;
  protected readonly states = STATES;
  protected readonly next = claimNext;
  protected readonly day = dateText;
  protected readonly open = signal(false);
  protected readonly claim = signal<Claim | null>(null);
  /** The buttons stay at the bottom of the panel only when they are the first thing of their block. */
  protected readonly mine = computed(() => (this.claim()?.canWrite ? this.claim() : null));
  protected readonly step = signal<Step>('');
  protected readonly on = signal('');
  protected readonly text = signal('');
  protected readonly amount = signal<number | null>(null);
  protected readonly typing = signal(false);
  protected readonly tried = signal(false);
  protected readonly busy = signal(false);
  protected readonly short = computed(() => this.text().trim().length < 3);

  show(c: Claim): void {
    this.id = crypto.randomUUID();
    this.claim.set(c);
    this.busy.set(false);
    this.start(c.state === 'FOUND' && c.canWrite ? 'amount' : '');
    this.open.set(true);
  }

  protected start(step: Step): void {
    const c = this.claim();
    this.on.set(today());
    this.text.set(step === 'amount' ? c?.note ?? '' : '');
    this.amount.set(c?.amount ?? null);
    this.tried.set(false);
    this.typing.set(false);
    this.step.set(step);
  }

  protected put(v: string): void { this.text.set(v); this.typing.set(true); }
  protected said(): string | null { return this.text().trim() || null; }

  protected request(c: Claim, dropReason: string | null): ClaimRequest {
    return { id: c.id ?? this.id, marketId: c.marketId, kind: c.kind, stopId: c.stopId, amount: dropReason ? c.amount : this.amount(), note: dropReason ? null : this.said(), dropReason, version: c.version };
  }

  protected decide(c: Claim): void {
    this.tried.set(true);
    if (!this.amount()) return;
    const r = this.request(c, null);
    this.run(c.id ? this.api.change(r) : this.api.create(r), c.id ? 'Réclamation modifiée' : 'Réclamation enregistrée');
  }

  protected run(call: Observable<Claim>, done: string): void {
    if (this.busy()) return;
    this.busy.set(true);
    call.subscribe({
      next: c => { this.busy.set(false); this.claim.set(c); this.start(''); this.msgs.add({ severity: 'success', summary: done }); this.changed.emit(); },
      error: e => this.fail(e),
    });
  }

  protected remove(c: Claim): void {
    this.busy.set(true);
    this.api.cancel(c.id!, this.text().trim(), c.version).subscribe({
      next: () => { this.busy.set(false); this.typing.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Réclamation annulée' }); this.changed.emit(); },
      error: e => this.fail(e),
    });
  }

  private fail(e: unknown): void {
    this.busy.set(false);
    this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez dans un instant.'), life: 9000 });
  }
}
