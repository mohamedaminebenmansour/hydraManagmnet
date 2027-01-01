import { ChangeDetectionStrategy, Component, inject, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { MoneyComponent, moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent, Tone } from '@app/shared/ui/status.component';
import { Candidate, DebtMonth, Settlement, WithholdingApi } from './withholding.api';
import { dayText, monthText } from './withholding-words';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** « À verser à l'État » (RS10): one card per month; nobody types the debt. The payment to the State is a payment like the others, linked here to its month. */
@Component({
  selector: 'app-state-debt',
  imports: [LoadingComponent, ButtonComponent, EmptyComponent, FieldComponent, MoneyComponent, MoneyInputComponent, PanelComponent, RouterLink, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ul class="months">
      @for (m of months(); track m.month) {
        <li>
          <div class="top"><h2>{{ month(m.month) }}</h2><hydra-status [tone]="look(m).tone" [label]="look(m).label" /></div>
          <dl>
            <div><dt>Retenu sur {{ m.payments }} paiement{{ m.payments > 1 ? 's' : '' }}</dt><dd><hydra-money [value]="m.withheld" /></dd></div>
            @if (m.waiting > 0) { <div><dt>En plus, sur des paiements en validation</dt><dd><hydra-money [value]="m.waiting" /></dd></div> }
            @for (x of m.settlements; track x.id) {
              <div><dt>Versé par <a [routerLink]="['/tresorerie/operations', x.movementId]">{{ x.number || 'un paiement en validation' }}</a>, le {{ day(x.date) }}
                @if (canWrite()) { <hydra-button kind="quiet" icon="remove" label="Délier" (press)="unlink(m, x)" /> }</dt><dd>−<hydra-money [value]="x.amount" /></dd></div>
            }
            <div class="left"><dt>{{ m.left < 0 ? 'Versé en trop' : 'Reste à verser' }}</dt><dd><hydra-money [value]="m.left < 0 ? -m.left : m.left" [unit]="true" /></dd></div>
          </dl>
          @if (m.left < 0) { <p class="note">Un paiement de ce mois a été annulé après le versement : voyez avec votre comptable.</p> }
          @if (canWrite() && m.left > 0) {
            <div class="do">
              <hydra-button icon="pay" label="Payer l'État" link="/tresorerie/operations/new" [params]="payParams(m)" />
              <hydra-button icon="ok" label="C'est déjà payé" (press)="choose(m)" />
            </div>
          }
        </li>
      } @empty { <li><hydra-empty icon="taxes" text="Aucune retenue pour l'instant. Elle apparaît ici dès qu'un paiement en porte une." /></li> }
    </ul>

    <hydra-panel [title]="'Quel paiement a réglé ' + (asked() ? month(asked()!.month) : '') + ' ?'" [(open)]="open">
      @if (asked(); as m) {
        <div class="form">
          <p>Reste à verser : <strong>{{ money(m.left) }}&nbsp;TND</strong>. Si le paiement règle aussi d'autres taxes, seule la part de la retenue est comptée.</p>
          @if (list(); as all) {
            <div role="radiogroup" aria-label="Paiements" class="list">
              @for (c of all; track c.movementId) {
                <label [class.on]="picked()?.movementId === c.movementId"><input type="radio" name="wd-pay" [checked]="picked()?.movementId === c.movementId" (change)="picked.set(c); amount.set(least(c, m))" />
                  <span><strong>{{ c.label || 'Sans désignation' }}</strong><small>{{ day(c.date) }}{{ c.party ? ' · ' + c.party : '' }}{{ c.number ? ' · ' + c.number : '' }}{{ c.waiting ? ' · en validation' : '' }}</small></span>
                  <hydra-money [value]="c.amount" /></label>
              } @empty { <p class="note">Aucun paiement ne correspond : il doit être sorti depuis le 1er {{ month(m.month) }}, sans facture ni fournisseur. Faites-le avec « Payer l'État ».</p> }
            </div>
            @if (picked()) {
              <hydra-field label="Part de la retenue" for="wd-part"><hydra-money-input inputId="wd-part" [value]="amount()" (valueChange)="amount.set($event)" /></hydra-field>
            }
          } @else { <hydra-loading shape="small" /> }
        </div>
      }
      <hydra-button foot kind="main" icon="ok" label="Lier ce paiement" [busy]="busy()" [disabled]="!picked() || !amount()" why="Choisissez un paiement et sa part." (press)="settle()" />
    </hydra-panel>
  `,
  styles: `
    dt a { color: var(--hy-brand); }
    .months { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(100%, 380px), 1fr)); gap: var(--hy-4); margin: 0; padding: 0; list-style: none; }
    .months > li { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); align-content: start; padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .top { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: var(--hy-2); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    h2::first-letter { text-transform: uppercase; }
    dl { display: grid; gap: var(--hy-2); margin: 0; }
    dl div { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: var(--hy-3); }
    dd { margin: 0; white-space: nowrap; }
    .left { padding-block-start: var(--hy-2); border-block-start: 1px solid var(--hy-line); font-weight: 700; }
    .do { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .note, small { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .form, .list { display: grid; gap: var(--hy-3); }
    .form p { margin: 0; }
    .list { gap: var(--hy-2); }
    .list label { display: grid; grid-template-columns: auto minmax(0, 1fr) auto; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); padding: var(--hy-2) var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); cursor: pointer; }
    .list .on { border-color: var(--hy-brand); background: var(--hy-brand-soft); }
    .list input { width: 20px; height: 20px; accent-color: var(--hy-brand); }
    small { display: block; }
  `,
})
export class StateDebtComponent {
  readonly months = input.required<DebtMonth[]>();
  readonly canWrite = input(false);
  readonly changed = output<void>();
  private readonly api = inject(WithholdingApi);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);

  protected readonly month = monthText;
  protected readonly day = dayText;
  protected readonly money = moneyText;
  protected readonly open = signal(false);
  protected readonly busy = signal(false);
  protected readonly asked = signal<DebtMonth | null>(null);
  protected readonly list = signal<Candidate[] | null>(null);
  protected readonly picked = signal<Candidate | null>(null);
  protected readonly amount = signal<number | null>(null);
  protected readonly least = (c: Candidate, m: DebtMonth) => Math.min(c.free, m.left);

  protected look(m: DebtMonth): { tone: Tone; label: string } {
    switch (m.state) {
      case 'LATE': return { tone: 'bad', label: `En retard, à verser avant le ${dayText(m.dueOn)}` };
      case 'DUE': return { tone: 'wait', label: `À verser avant le ${dayText(m.dueOn)}` };
      case 'WAITING': return { tone: 'info', label: 'Paiements en validation' };
      default: return { tone: 'ok', label: 'Versé' };
    }
  }

  protected payParams(m: DebtMonth): Record<string, string> {
    return { type: 'OUT', amount: String(m.left), label: `Retenues à la source, ${monthText(m.month)}` };
  }

  protected choose(m: DebtMonth): void {
    this.asked.set(m);
    this.picked.set(null);
    this.amount.set(null);
    this.list.set(null);
    this.open.set(true);
    this.api.candidates(m.month).subscribe({ next: l => this.list.set(l), error: e => { this.open.set(false); this.fail(e); } });
  }

  protected settle(): void {
    const m = this.asked(), c = this.picked();
    if (!m || !c || this.busy()) return;
    this.busy.set(true);
    this.api.settle(m.month, c.movementId, this.amount()).subscribe({ next: () => { this.open.set(false); this.done('Versement lié'); }, error: e => this.fail(e) });
  }

  protected async unlink(m: DebtMonth, x: Settlement): Promise<void> {
    if (!(await this.asker.ask({ title: 'Délier ce paiement', text: `${moneyText(x.amount)} TND redeviennent à verser pour ${monthText(m.month)}. Le paiement lui-même ne change pas.`, yes: 'Oui, délier', no: 'Non' }))) return;
    this.api.unsettle(x.id).subscribe({ next: () => this.done('Paiement délié'), error: e => this.fail(e) });
  }

  private done(summary: string): void { this.busy.set(false); this.msgs.add({ severity: 'success', summary }); this.changed.emit(); }
  private fail(e: unknown): void { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); }
}
