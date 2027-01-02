import { DatePipe } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { LineProofComponent } from '@app/features/subcontract/line-proof.component';
import { moneyProofs } from '../proof/money-proofs';
import { MoneyComponent, moneyText } from '@app/shared/ui/money.component';
import { StatusComponent, Tone } from '@app/shared/ui/status.component';

export interface AccountInvoice {
  id: string; reference: string | null; projectId: string; projectName: string; date: string; dueDate: string | null; state: 'DRAFT' | 'TO_PAY' | 'LATE' | 'PAID' | 'CREDIT';
  amount: number; paid: number; left: number; creditOf: string | null; documentId: string | null;
}
export interface PartyAccount { left: number; unlinked: number; drafts: number; draftAmount: number; invoices: AccountInvoice[] }
export interface Compared { ours: number; his: number; difference: number; why: string[] }

const STATES: Record<AccountInvoice['state'], { tone: Tone; label: string }> = {
  DRAFT: { tone: 'wait', label: 'Pas encore validée' }, TO_PAY: { tone: 'info', label: 'À payer' }, LATE: { tone: 'bad', label: 'En retard' }, PAID: { tone: 'ok', label: 'Payée' }, CREDIT: { tone: 'off', label: 'Avoir déduit' },
};
const FIRST = 5;

/** T451 (docs/modules/cash/compte-fournisseur.md): what we owe this supplier, invoice by invoice, and his own statement beside ours. */
@Component({
  selector: 'app-party-account',
  imports: [ButtonComponent, DatePipe, FieldComponent, LineProofComponent, MoneyComponent, MoneyInputComponent, RouterLink, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (account(); as a) {
      @if (a.invoices.length || a.unlinked) {
        <section>
          <header><h2>Son compte</h2><strong><hydra-money [value]="a.left" [unit]="true" /></strong></header>
          <p class="soft">Reste à payer sur ses factures validées.
            @if (a.drafts) { {{ a.drafts }} {{ a.drafts > 1 ? 'factures attendent' : 'facture attend' }} une validation : {{ text(a.draftAmount) }} TND. }</p>
          @if (a.unlinked) { <p class="wait">Déjà payé sans facture : {{ text(a.unlinked) }} TND. @if (mayLink()) { <a routerLink="/tresorerie/a-payer/sans-facture">Lier à une facture</a> }</p> }
          <ul>
            @for (i of shown(); track i.id) {
              <li>
                <span><a [routerLink]="['/stock/factures', i.id]">{{ i.reference || 'Sans numéro' }}</a>&ngsp;<small>{{ i.date | date: 'dd/MM/yyyy' }} · {{ i.projectName }}</small></span>
                <hydra-status [tone]="states[i.state].tone" [label]="states[i.state].label" />
                <span class="sum"><hydra-money [value]="i.state === 'TO_PAY' || i.state === 'LATE' ? i.left : i.amount" />
                  @if (i.left && i.left !== i.amount) { <small>sur {{ text(i.amount) }}</small> }</span>
                <small class="paper">@if (proofs.door(i.id); as d) { @if (d.open) { <button type="button" (click)="proof.show('facture ' + (i.reference || 'sans numéro'), proofs.of(i.id))">{{ d.label }}</button> } @else { {{ d.label }} } }</small>
              </li>
            }
          </ul>
          @if (a.invoices.length > first && !all()) { <hydra-button kind="quiet" icon="more" [label]="'Voir les ' + a.invoices.length + ' factures'" (press)="all.set(true)" /> }
          <div class="compare">
            <hydra-field label="Le solde écrit sur son relevé" for="pa-his"><hydra-money-input inputId="pa-his" [value]="his()" (valueChange)="his.set($event); answer.set(null)" /></hydra-field>
            <hydra-button icon="compare" label="Comparer" [busy]="busy()" [disabled]="his() == null" why="Écrivez d'abord le solde de son relevé." (press)="compare()" />
          </div>
          @if (answer(); as r) {
            <div class="answer" role="status">
              @if (r.difference) { <p><b>Différence : {{ text(r.difference < 0 ? -r.difference : r.difference) }} TND.</b> {{ r.difference > 0 ? 'Il demande plus que votre compte.' : 'Il demande moins que votre compte.' }}</p> }
              @for (w of r.why; track $index) { <p>{{ w }}</p> }
            </div>
          }
          <app-line-proof #proof />
          @if (wrong()) { <p class="wait">{{ wrong() }}</p> }
        </section>
      }
    }
  `,
  styles: `
    section { display: grid; gap: var(--hy-3); margin-block: var(--hy-4); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    header { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: baseline; gap: var(--hy-2); }
    header strong { font-size: var(--hy-title); }
    h2, p, ul { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    ul { padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: minmax(0, 1fr) auto 150px 150px; align-items: center; gap: var(--hy-2) var(--hy-3); padding-block: var(--hy-2); border-top: 1px solid var(--hy-line); }
    .soft, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .sum { text-align: end; font-weight: 700; }
    .sum small { display: block; font-weight: 400; }
    .wait { color: var(--hy-wait); font-weight: 600; }
    a { color: var(--hy-brand); font-weight: 600; }
    .paper button { min-height: var(--hy-touch); padding: 0; border: 0; background: none; color: var(--hy-brand-strong); font: inherit; text-align: start; text-decoration: underline; cursor: pointer; }
    .paper button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    .compare { display: flex; flex-wrap: wrap; align-items: end; gap: var(--hy-2); }
    .compare hydra-field { flex: 0 1 260px; }
    .answer { display: grid; gap: var(--hy-1); padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-info-soft); }
    @media (max-width: 700px) { li { grid-template-columns: minmax(0, 1fr) auto; } }
  `,
})
export class PartyAccountComponent {
  readonly partyId = input.required<string>();
  readonly mayLink = input(false);
  private readonly http = inject(HttpClient);
  protected readonly account = signal<PartyAccount | null>(null);
  protected readonly proofs = moneyProofs();
  protected readonly all = signal(false);
  protected readonly his = signal<number | null>(null);
  protected readonly answer = signal<Compared | null>(null);
  protected readonly wrong = signal('');
  protected readonly busy = signal(false);
  protected readonly states = STATES;
  protected readonly first = FIRST;
  protected readonly text = moneyText;
  protected readonly shown = computed(() => (this.all() ? this.account()?.invoices : this.account()?.invoices.slice(0, FIRST)) ?? []);

  constructor() {
    effect(() => {
      const id = this.partyId();
      untracked(() => this.http.get<PartyAccount>(`/api/parties/${id}/account`).subscribe({ next: a => { this.account.set(a); this.proofs.ask('invoices', a.invoices.map(i => i.id)); }, error: e => this.wrong.set(serverMessage(e, 'Son compte n\'a pas pu être lu.')) }));
    });
  }

  protected compare(): void {
    if (this.busy() || this.his() == null) return;
    this.busy.set(true);
    this.wrong.set('');
    this.http.get<Compared>(`/api/parties/${this.partyId()}/account/compare`, { params: { balance: String(this.his()) } }).subscribe({
      next: r => { this.busy.set(false); this.answer.set(r); },
      error: e => { this.busy.set(false); this.wrong.set(serverMessage(e, 'Comparaison impossible. Réessayez.')); },
    });
  }
}
