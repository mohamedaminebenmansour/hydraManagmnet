import { ChangeDetectionStrategy, Component, effect, inject, input, output, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MessageService } from 'primeng/api';
import { InputTextModule } from 'primeng/inputtext';
import { RadioButtonModule } from 'primeng/radiobutton';
import { formatDate } from '@app/core/models/cash.model';
import { PaymentRib, RIB_CHECKS, RibCheck, formatRib, ribParts } from '@app/core/models/party-rib.model';
import { serverMessage } from '@app/core/services/bank.service';
import { PartyRibService } from '@app/core/services/party-rib.service';
import { ButtonComponent } from '@app/shared/ui/button.component';

/** V1.5 (D145): on a bank transfer, the RIB to pay (or the one that was paid) and what to check first. T461: the second person checks the account here, the two numbers side by side. */
@Component({
  selector: 'app-payment-rib',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ButtonComponent, FormsModule, InputTextModule, RadioButtonModule],
  template: `
    @if (rib(); as r) {
      @if (r.transfer) {
        <div class="pr" [class.warn]="r.warnings.length > 0 || r.account?.state === 'ASK'">
          @if (r.rib) {
            <div><i class="pi pi-building-columns" aria-hidden="true"></i> {{ r.paid ? 'Viré vers' : 'À virer vers' }}
              <strong>{{ format(r.rib) }}</strong> {{ r.bankName }} @if (r.accountName) { — {{ r.accountName }} }</div>
          } @else if (!r.warnings.length && !r.account?.text) {
            <div><i class="pi pi-building-columns" aria-hidden="true"></i> Viré sans RIB validé dans HYDRA</div>
          }
          @for (w of r.warnings; track w) {
            <div class="w"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> {{ w }}</div>
          }
          @if (r.account; as a) {
            @if (a.text && a.state !== 'SEEN') { <div class="w"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> {{ a.text }}</div> }
            @if (a.nowRib && a.otherRib) {
              <div class="two">
                @for (c of sides(r); track c.title) {
                  <div class="one" [class.new]="c.isNew">
                    <small>{{ c.title }}</small>
                    <div class="num">{{ c.start }}<b>{{ c.end }}</b></div>
                    <small>{{ c.bank }}</small>
                  </div>
                }
              </div>
            }
            @if (a.state === 'SEEN') {
              <div class="ok"><i class="pi pi-check-circle" aria-hidden="true"></i> Compte vérifié par {{ a.by }} le {{ date(a.at) }}@if (a.how) { : {{ a.how }} }@if (a.reason) { ({{ a.reason }}) }</div>
            } @else if (a.state === 'ASK') {
              @if (!a.mayAnswer) {
                <div>Une autre personne vérifie ce compte avant que l'argent parte.</div>
              } @else if (!open()) {
                <div class="act"><hydra-button [label]="a.alone ? 'Passer seul, avec une raison' : 'Vérifier ce compte'" icon="approve" (press)="open.set(true)" /></div>
              } @else {
                <p class="call"><i class="pi pi-phone" aria-hidden="true"></i> Appelez le numéro que vous connaissez, jamais celui écrit dans le message qui annonce le RIB.</p>
                <fieldset>
                  <legend>Comment l'avez-vous vérifié ?{{ a.alone ? ' (facultatif)' : '' }}</legend>
                  @for (c of checks; track c.value) {
                    <div class="opt">
                      <p-radioButton [inputId]="'acc-' + c.value" name="account-check" [value]="c.value" [(ngModel)]="how" />
                      <label [for]="'acc-' + c.value">{{ c.label }}</label>
                    </div>
                  }
                </fieldset>
                <label class="why" for="acc-why">{{ a.alone ? 'Pourquoi passez-vous seul ? (obligatoire, gardé dans l\\'historique)' : 'Remarque' }}</label>
                <input id="acc-why" pInputText [(ngModel)]="reason" maxlength="400" />
                <div class="act">
                  <hydra-button label="Fermer" kind="quiet" (press)="open.set(false)" />
                  <hydra-button [label]="a.alone ? 'Passer seul' : 'Le compte est juste'" icon="approve" kind="main" [busy]="busy()"
                                [disabled]="a.alone ? reason.trim().length < 3 : !how" [why]="a.alone ? 'Écrivez pourquoi vous passez seul.' : 'Dites comment vous avez vérifié.'" (press)="send()" />
                </div>
              }
            }
          }
        </div>
      }
    }
  `,
  styles: [`
    .pr { border: 1px solid var(--hy-line); border-radius: var(--hy-r); padding: 10px 14px; margin: 10px 0; background: var(--hy-surface); }
    .pr.warn { border-color: var(--hy-wait); background: var(--hy-wait-soft); }
    .w, .call { color: var(--hy-wait); font-weight: 600; margin-top: var(--hy-1); }
    .ok { color: var(--hy-ok); font-weight: 600; margin-top: var(--hy-1); }
    .two { display: grid; grid-template-columns: repeat(auto-fit, minmax(130px, 1fr)); gap: var(--hy-2); margin: var(--hy-2) 0; }
    .one { border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); padding: var(--hy-2); min-width: 0; }
    .one.new { border: 2px solid var(--hy-wait); }
    .one small { color: var(--hy-ink-2); }
    .num { font-variant-numeric: tabular-nums; overflow-wrap: anywhere; }
    .num b { font-size: var(--hy-text-l); }
    fieldset { border: 0; padding: 0; margin: var(--hy-2) 0; }
    legend, .why { font-size: var(--hy-text-s); font-weight: 600; color: var(--hy-ink-2); }
    .opt { display: flex; gap: var(--hy-2); align-items: center; margin: var(--hy-2) 0; }
    #acc-why { width: 100%; }
    .act { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: var(--hy-2); margin-top: var(--hy-2); }
  `],
})
export class PaymentRibComponent {
  private svc = inject(PartyRibService);
  private msgs = inject(MessageService);
  movementId = input.required<string>();
  /** The account was checked: the payment may go on. */
  checked = output<void>();
  rib = signal<PaymentRib | null>(null);
  open = signal(false);
  busy = signal(false);
  how: RibCheck | null = null;
  reason = '';
  readonly checks = RIB_CHECKS;
  readonly format = formatRib;
  date = (d: string | null) => formatDate(d ?? '');

  constructor() {
    effect(() => {
      const id = this.movementId();
      untracked(() => {
        this.open.set(false);
        this.how = null;
        this.reason = '';
        this.svc.forMovement(id).subscribe({ next: r => this.rib.set(r), error: () => this.rib.set(null) });
      });
    });
  }

  /** The old account on the left, the new one on the right, the end in big letters. */
  sides(r: PaymentRib): { title: string; start: string; end: string; bank: string | null; isNew: boolean }[] {
    const a = r.account!;
    const now = { ...ribParts(a.nowRib), bank: a.nowBank };
    const other = { ...ribParts(a.otherRib), bank: a.otherBank };
    return a.otherIsNew
      ? [{ title: 'Ancien compte (utilisé)', ...now, isNew: false }, { title: 'Nouveau, pas encore validé', ...other, isNew: true }]
      : [{ title: 'Ancien compte', ...other, isNew: false }, { title: 'Nouveau compte (utilisé)', ...now, isNew: true }];
  }

  send(): void {
    this.busy.set(true);
    this.svc.checkAccount(this.movementId(), { how: this.how, reason: this.reason.trim() || null }).subscribe({
      next: r => {
        this.busy.set(false);
        this.open.set(false);
        this.rib.set(r);
        this.msgs.add({ severity: 'success', summary: 'Compte vérifié', detail: 'Le paiement peut continuer.' });
        this.checked.emit();
      },
      error: err => {
        this.busy.set(false);
        this.msgs.add({ severity: 'error', summary: 'Action impossible', detail: serverMessage(err, 'Réessayez.') });
      },
    });
  }
}
