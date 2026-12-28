import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { CashService } from '@app/core/services/cash.service';
import { ControlPointsComponent } from '@app/shared/control-points.component';
import { Refusal, RefusalComponent } from '@app/shared/refusal.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { MoneyComponent, moneyText } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { MoneyRequest, RequestApi } from './request.api';
import { answerLook } from './request-words';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** What the person chose for one request; nothing typed = the amount asked, from the usual account. */
interface Choice { from: string; amount: number | null }

/**
 * T130 « Demandes d'argent » (docs/modules/cash/demande-argent.md): the chantier asks on the phone, the office answers here.
 * The account and the amount are already filled: one press sends. The transfer then follows the rules of any transfer.
 */
@Component({
  selector: 'app-money-requests',
  imports: [LoadingComponent, ButtonComponent, ControlPointsComponent, DatePipe, EmptyComponent, ErrorComponent, MoneyComponent, MoneyInputComponent, PageComponent, RefusalComponent, RouterLink, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Demandes d'argent" sub="Le chantier demande depuis son téléphone. Votre réponse y revient.">
      @if (failed()) { <hydra-error text="Impossible de lire les demandes." (retry)="load()" /> }
      @else if (all()) {
        @for (r of waiting(); track r.id) {
          <article [attr.aria-label]="'Demande de ' + r.askedBy">
            <div class="top"><strong>{{ r.potName }}</strong><span class="sum"><hydra-money [value]="r.amount" [unit]="true" /></span></div>
            @if (r.reason) { <p>{{ r.reason }}</p> }
            <p class="who">{{ r.askedBy }}, le {{ r.askedAt | date: 'dd/MM à HH:mm' }}</p>
            @if (r.canAnswer) {
              <div class="fields">
                <label>Envoyer depuis
                  <select [value]="choice(r).from" (change)="set(r, { from: $any($event.target).value })">
                    <option value="" [selected]="!choice(r).from">Choisir un compte…</option>
                    @for (p of sources(r); track p.id) { <option [value]="p.id" [selected]="p.id === choice(r).from">{{ p.name }}</option> }
                  </select></label>
                <label>Montant
                  <hydra-money-input [inputId]="'mr-' + r.id" [value]="choice(r).amount" (valueChange)="set(r, { amount: $event })" /></label>
              </div>
              @if (r.points?.length && choice(r).amount === r.amount) { <hydra-control-points [points]="r.points!" (correct)="set(r, { amount: $event })" /> }
              @if (refusing() === r.id) { <app-refusal to="money" [busy]="busy() === r.id" (refused)="refuse(r, $event)" (back)="refusing.set('')" /> }
              @else {
                <div class="do">
                  <hydra-button kind="main" icon="send" label="Envoyer l'argent" [busy]="busy() === r.id" [disabled]="!ready(r)" why="Choisissez le compte et le montant." (press)="send(r)" />
                  <hydra-button label="Refuser" [disabled]="busy() === r.id" (press)="refusing.set(r.id)" />
                </div>
              }
            } @else { <p class="who">Une autre personne doit répondre à votre demande.</p> }
          </article>
        } @empty { <hydra-empty icon="money" text="Aucune demande n'attend une réponse." /> }
        @if (answered().length) {
          <h2>Réponses des 30 derniers jours</h2>
          <ul>
            @for (r of answered(); track r.id) {
              <li>
                <span class="words">
                  @if (r.movementId) { <a [routerLink]="['/tresorerie/operations', r.movementId]">{{ r.potName }}</a> } @else { <strong>{{ r.potName }}</strong> }
                  <small>{{ r.decidedBy }}, le {{ r.decidedAt | date: 'dd/MM à HH:mm' }}@if (r.refuseReason) { : {{ r.refuseReason }} }</small>
                </span>
                <hydra-money [value]="r.amount" />
                <hydra-status [tone]="look(r).tone" [label]="look(r).label" />
              </li>
            }
          </ul>
        }
      } @else { <hydra-loading shape="page" /> }
    </hydra-page>
  `,
  styles: `
    article { display: grid; gap: var(--hy-2); margin-bottom: var(--hy-4); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .top { display: flex; flex-wrap: wrap; justify-content: space-between; gap: var(--hy-2); font-size: var(--hy-text-l); }
    .sum { font-weight: 700; }
    p { margin: 0; overflow-wrap: anywhere; }
    .who, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .fields { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--hy-3); }
    label { display: grid; gap: var(--hy-1); font-size: var(--hy-text-s); font-weight: 600; }
    select { width: 100%; min-height: var(--hy-touch); padding: 0 var(--hy-3); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: 500 var(--hy-text) var(--hy-font); }
    .do { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    h2 { margin: var(--hy-5) 0 var(--hy-2); font-size: var(--hy-text-l); }
    ul { list-style: none; margin: 0; padding: 0; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); padding: var(--hy-3) var(--hy-4); border-top: 1px solid var(--hy-line); }
    li:first-child { border-top: 0; }
    .words { flex: 1 1 200px; } .words a { color: var(--hy-brand); font-weight: 700; } small { display: block; }
  `,
})
export class MoneyRequestsComponent {
  private readonly api = inject(RequestApi);
  private readonly cash = inject(CashService);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly all = signal<MoneyRequest[] | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal('');
  protected readonly refusing = signal('');
  private readonly choices = signal<Record<string, Partial<Choice>>>({});
  protected readonly waiting = computed(() => (this.all() ?? []).filter(r => r.status === 'PENDING'));
  protected readonly answered = computed(() => (this.all() ?? []).filter(r => r.status !== 'PENDING'));
  protected readonly look = answerLook;

  constructor() {
    this.cash.loadPots().pipe(takeUntilDestroyed()).subscribe({ error: () => this.failed.set(true) });
    this.load();
  }

  protected load(): void {
    this.failed.set(false);
    this.api.list().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: l => this.all.set(l), error: () => this.failed.set(true) });
  }

  protected sources(r: MoneyRequest) { return this.cash.pots().filter(p => p.id !== r.potId && p.active !== false); }

  protected choice(r: MoneyRequest): Choice {
    const usual = this.sources(r).some(p => p.id === r.usualSource) ? r.usualSource! : '';
    return { from: usual, amount: r.amount, ...this.choices()[r.id] };
  }

  protected set(r: MoneyRequest, c: Partial<Choice>): void { this.choices.update(all => ({ ...all, [r.id]: { ...all[r.id], ...c } })); }

  protected ready(r: MoneyRequest): boolean { const c = this.choice(r); return !!c.from && (c.amount ?? 0) > 0; }

  protected send(r: MoneyRequest): void {
    const c = this.choice(r);
    this.busy.set(r.id);
    this.api.send(r.id, { fromPotId: c.from, amount: c.amount! }).subscribe({
      next: a => this.done(a.warning ? 'warn' : 'success', a.warning ? 'Envoi préparé' : 'Argent envoyé', a.warning ?? `${moneyText(c.amount)} TND vers ${r.potName}.`),
      error: err => this.done('error', 'Envoi impossible', serverMessage(err, 'Réessayez.')),
    });
  }

  protected refuse(r: MoneyRequest, answer: Refusal): void {
    this.busy.set(r.id);
    this.api.refuse(r.id, answer).subscribe({
      next: () => this.done('success', 'Demande refusée', 'La personne reçoit votre raison sur son téléphone.'),
      error: err => this.done('error', 'Refus impossible', serverMessage(err, 'Réessayez.')),
    });
  }

  private done(severity: string, summary: string, detail: string): void {
    this.busy.set('');
    this.msgs.add({ severity, summary, detail });
    this.load();
  }
}
