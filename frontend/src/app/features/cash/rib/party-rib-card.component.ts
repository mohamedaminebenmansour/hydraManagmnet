import { ChangeDetectionStrategy, Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MessageService } from 'primeng/api';
import { ButtonModule } from 'primeng/button';
import { DialogModule } from 'primeng/dialog';
import { InputTextModule } from 'primeng/inputtext';
import { RadioButtonModule } from 'primeng/radiobutton';
import { Observable } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { formatDate } from '@app/core/models/cash.model';
import { RIB_CHECKS, RIB_STATUS, Rib, RibCheck, RibState, formatRib, ribProblem } from '@app/core/models/party-rib.model';
import { serverMessage } from '@app/core/services/bank.service';
import { PartyRibService } from '@app/core/services/party-rib.service';

/**
 * V1.5 (D145, `39` R9) — the RIB on the page of a third party. One person proposes, another checks it with the third
 * party and approves. Until then payments keep the old RIB.
 */
@Component({
  selector: 'app-party-rib-card',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, ButtonModule, DialogModule, InputTextModule, RadioButtonModule],
  template: `
    @if (state(); as s) {
      <section class="rib" aria-label="RIB du tiers">
        <div class="head">
          <h2><i class="pi pi-building-columns" aria-hidden="true"></i> RIB</h2>
          @if (canPropose && !s.waiting) {
            <button pButton [label]="s.active ? 'Changer le RIB' : 'Ajouter un RIB'" icon="pi pi-pencil" size="small"
                    [outlined]="true" (click)="openForm()"></button>
          }
        </div>
        @if (s.active; as a) {
          <p><strong class="num">{{ format(a.rib) }}</strong> {{ a.bankName }} @if (a.accountName) { — {{ a.accountName }} }<br>
            <span class="ok"><i class="pi pi-check-circle" aria-hidden="true"></i> Validé</span>
            <span class="muted"> par {{ a.decidedByName }} le {{ date(a.decidedAt) }}
              @if (a.ownApproval) { (proposé et validé par la même personne) }</span></p>
        } @else {
          <p class="muted">Aucun RIB validé. Un virement affichera un avertissement.</p>
        }
        @if (s.waiting; as w) {
          <div class="wait">
            <p><i class="pi pi-hourglass" aria-hidden="true"></i> <strong>À valider</strong> :
              <strong class="num">{{ format(w.rib) }}</strong> {{ w.bankName }} @if (w.accountName) { — {{ w.accountName }} }<br>
              Proposé par {{ w.proposedByName }} le {{ date(w.proposedAt) }}@if (w.reason) { : {{ w.reason }} }</p>
            @for (x of s.warnings; track x) {
              <p class="bad"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> {{ x }}</p>
            }
            <div class="actions">
              @if (w.mine && canPropose) {
                <button pButton label="Annuler ma proposition" icon="pi pi-times" size="small" [text]="true"
                        [loading]="busy()" (click)="cancel(w)"></button>
              }
              @if (s.canDecide) {
                <button pButton label="Vérifier et décider" icon="pi pi-check" size="small" (click)="openDecision()"></button>
              }
            </div>
          </div>
        }
        @if (s.history.length) {
          <details>
            <summary>Anciens RIB ({{ s.history.length }})</summary>
            <ul>
              @for (h of s.history; track h.id) {
                <li><span class="num">{{ format(h.rib) }}</span> — {{ status[h.status] }}, proposé par {{ h.proposedByName }}
                  le {{ date(h.proposedAt) }}@if (h.decisionNote) { : {{ h.decisionNote }} }</li>
              }
            </ul>
          </details>
        }
      </section>
    }

    <p-dialog [header]="state()?.active ? 'Changer le RIB' : 'Ajouter un RIB'" [(visible)]="formVisible" [modal]="true"
              [style]="{ width: 'min(460px, 96vw)' }">
      <div class="field">
        <label for="rib-num">RIB (20 chiffres)</label>
        <input id="rib-num" pInputText inputmode="numeric" autocomplete="off" [(ngModel)]="rib" maxlength="30" />
        @if (rib && problem(rib); as p) { <small class="bad">{{ p }}</small> }
      </div>
      <div class="field">
        <label for="rib-bank">Banque</label>
        <input id="rib-bank" pInputText [(ngModel)]="bankName" maxlength="100" />
      </div>
      <div class="field">
        <label for="rib-name">Nom écrit sur le RIB</label>
        <input id="rib-name" pInputText [(ngModel)]="accountName" maxlength="150" />
      </div>
      @if (state()?.active) {
        <div class="field">
          <label for="rib-why">Pourquoi change-t-il ? (obligatoire)</label>
          <input id="rib-why" pInputText [(ngModel)]="reason" maxlength="300" />
        </div>
      }
      <p class="muted">Une autre personne doit le valider avant qu'il serve aux virements.</p>
      <div class="actions">
        <p-button label="Fermer" severity="secondary" [text]="true" (onClick)="formVisible.set(false)" />
        <p-button label="Envoyer pour validation" icon="pi pi-send" [loading]="busy()"
                  [disabled]="!!problem(rib) || (!!state()?.active && !reason.trim())" (onClick)="send()" />
      </div>
    </p-dialog>

    <p-dialog header="Valider ce RIB ?" [(visible)]="decisionVisible" [modal]="true" [style]="{ width: 'min(480px, 96vw)' }">
      @if (state()?.waiting; as w) {
        <p><strong class="num">{{ format(w.rib) }}</strong> {{ w.bankName }}</p>
        <p class="bad"><i class="pi pi-phone" aria-hidden="true"></i>
          N'appelez jamais le numéro écrit dans le message qui annonce le nouveau RIB : c'est la fraude la plus courante.
          @if (phone()) { Numéro connu : <strong>{{ phone() }}</strong>. }</p>
        <fieldset>
          <legend>Comment l'avez-vous vérifié ?</legend>
          @for (c of checks; track c.value) {
            <div class="opt">
              <p-radioButton [inputId]="'chk-' + c.value" name="rib-check" [value]="c.value" [(ngModel)]="check" />
              <label [for]="'chk-' + c.value">{{ c.label }}</label>
            </div>
          }
        </fieldset>
        <div class="field">
          <label for="rib-note">Remarque (obligatoire pour refuser)</label>
          <input id="rib-note" pInputText [(ngModel)]="note" maxlength="300" />
        </div>
        <div class="actions">
          <p-button label="Refuser" icon="pi pi-times" severity="danger" [outlined]="true" [loading]="busy()"
                    [disabled]="!note.trim()" (onClick)="decide(w, false)" />
          <p-button label="Valider" icon="pi pi-check" severity="success" [loading]="busy()" [disabled]="!check"
                    (onClick)="decide(w, true)" />
        </div>
      }
    </p-dialog>
  `,
  styles: [`
    .rib { background: #fff; border: 1px solid #e2e8f0; border-radius: 12px; padding: 12px 16px; margin: 12px 0; }
    .head { display: flex; justify-content: space-between; align-items: center; }
    .head h2 { margin: 0; font-size: 16px; display: flex; gap: 8px; align-items: center; }
    p { margin: 8px 0; }
    .num { font-variant-numeric: tabular-nums; }
    .muted { color: #64748b; }
    .ok { color: #16a34a; font-weight: 600; }
    .bad { color: #b45309; }
    .wait { border: 1px solid #fde68a; background: #fffbeb; border-radius: 10px; padding: 4px 12px 10px; }
    .field { display: flex; flex-direction: column; gap: 4px; margin: 10px 0; }
    .field label, legend { font-size: 13px; font-weight: 600; color: #475569; }
    fieldset { border: 0; padding: 0; margin: 12px 0; }
    .opt { display: flex; gap: 8px; align-items: center; margin: 8px 0; }
    .actions { display: flex; justify-content: flex-end; gap: 8px; }
    summary { cursor: pointer; color: #475569; font-weight: 600; }
  `],
})
export class PartyRibCardComponent {
  private svc = inject(PartyRibService);
  private msgs = inject(MessageService);

  partyId = input.required<string>();
  phone = input<string | null>(null);

  readonly checks = RIB_CHECKS;
  readonly status = RIB_STATUS;
  readonly format = formatRib;
  readonly problem = ribProblem;
  private auth = inject(AuthService);
  canPropose = this.auth.can(PERM.PARTY_MANAGE) || this.auth.can(PERM.CASH_POST);
  state = signal<RibState | null>(null);
  formVisible = signal(false);
  decisionVisible = signal(false);
  busy = signal(false);
  rib = '';
  bankName = '';
  accountName = '';
  reason = '';
  check: RibCheck | null = null;
  note = '';
  date = (d: string | null) => formatDate(d ?? '');

  constructor() {
    effect(() => {
      const id = this.partyId();
      untracked(() => this.svc.state(id).subscribe({ next: s => this.state.set(s), error: () => this.state.set(null) }));
    }, { allowSignalWrites: true });
  }

  openForm(): void {
    this.rib = this.bankName = this.accountName = this.reason = '';
    this.formVisible.set(true);
  }

  openDecision(): void {
    this.check = null;
    this.note = '';
    this.decisionVisible.set(true);
  }

  send(): void {
    this.run(this.svc.propose(this.partyId(), {
      rib: this.rib, bankName: this.bankName.trim() || null, accountName: this.accountName.trim() || null,
      reason: this.reason.trim() || null,
    }), 'RIB envoyé pour validation');
  }

  decide(w: Rib, approve: boolean): void {
    this.run(this.svc.decide(w.id, { approve, checkedHow: approve ? this.check : null, note: this.note.trim() || null }),
      approve ? 'RIB validé' : 'RIB refusé');
  }

  cancel(w: Rib): void {
    this.run(this.svc.cancel(w.id), 'Proposition annulée');
  }

  private run(call: Observable<RibState>, ok: string): void {
    this.busy.set(true);
    call.subscribe({
      next: s => {
        this.busy.set(false);
        this.state.set(s);
        this.formVisible.set(false);
        this.decisionVisible.set(false);
        this.msgs.add({ severity: 'success', summary: ok });
      },
      error: err => {
        this.busy.set(false);
        this.msgs.add({ severity: 'error', summary: 'Action impossible', detail: serverMessage(err, 'Réessayez.') });
      },
    });
  }
}
