import { Component, OnChanges, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { DialogModule } from 'primeng/dialog';
import { serverMessage } from '@app/core/services/bank.service';
import { SelectModule } from 'primeng/select';
import { MessageService } from 'primeng/api';
import { CashService } from '@app/core/services/cash.service';
import { UserService } from '@app/core/services/user.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { UserOptionDto } from '@app/core/models/user.model';
import { BalanceResponse, CashPot, formatAmount, isBox } from '@app/core/models/cash.model';
import { ButtonComponent } from '@app/shared/ui/button.component';

/**
 * V1.1 — under the pot hero: the four balance cards (Écrit · dont non réel · Réel · En transit, R2 + R3)
 * and, with CASH_POT_MANAGE, the holder of a cash box (the person who clicks « Reçu »).
 * A separate component so pot-detail does not grow (FE-08).
 */
@Component({
    selector: 'app-pot-ledger-panel',
    imports: [ButtonComponent, FormsModule, RouterLink, SelectModule, DialogModule],
    template: `
    @if (b()?.hidden) {
      <p class="plp-hidden"><i class="pi pi-calculator" aria-hidden="true"></i> <strong>Comptez d'abord.</strong>
        Le solde s'affiche après le comptage de la caisse.</p>
    }
    @if (visible(); as b) {
      <div class="plp-cards" role="group" aria-label="Soldes de la caisse">
        <div class="plp-card">
          <div class="plp-label">Écrit</div>
          <div class="plp-value" [class.neg]="b.balance < 0">{{ fmt(b.balance) }}</div>
        </div>
        <div class="plp-card">
          <div class="plp-label">dont non réel</div>
          <div class="plp-value muted">{{ fmt(b.nonReal) }}</div>
          <small>prêts, cautions, avances, mouvements internes…</small>
        </div>
        <div class="plp-card strong">
          <div class="plp-label">Réel</div>
          <div class="plp-value" [class.neg]="b.real < 0">{{ fmt(b.real) }}</div>
        </div>
        <div class="plp-card" [class.transit]="b.transitOut > 0 || b.transitIn > 0">
          <div class="plp-label"><i class="pi pi-truck" aria-hidden="true"></i> En transit</div>
          <div class="plp-value">
            @if (b.transitOut > 0) { <span>sorti {{ fmt(b.transitOut) }}</span> }
            @if (b.transitIn > 0) { <span>à recevoir {{ fmt(b.transitIn) }}</span> }
            @if (b.transitOut === 0 && b.transitIn === 0) { <span>—</span> }
          </div>
        </div>
        @if (b.transitGap > 0) {
          <div class="plp-card transit">
            <div class="plp-label"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> Écart de transit</div>
            <div class="plp-value">{{ fmt(b.transitGap) }}</div>
            <small>envoyé mais pas reçu : <a [routerLink]="'/tresorerie/ecarts'" [queryParams]="{ state: 'OPEN' }">à décider</a></small>
          </div>
        }
      </div>
    }
    @if (canManage && isBox(pot())) {
      <div class="plp-holder">
        <label for="plp-holder-select">Détenteur de la caisse</label>
        <p-select inputId="plp-holder-select" [options]="users()" optionLabel="fullName" optionValue="id"
                  [(ngModel)]="holderId" placeholder="Personne" [showClear]="true" [filter]="true"
                  styleClass="plp-select" />
        <hydra-button label="Enregistrer" icon="save" [disabled]="holderId === (pot().holderId ?? null)" (press)="saveHolder()" />
        <small>Il confirme « Reçu » quand de l'argent arrive dans cette caisse.</small>
      </div>
      <p-dialog header="Changer le détenteur sans comptage ?" [(visible)]="forceVisible" [modal]="true"
                [style]="{ width: 'min(440px, 96vw)' }">
        <p>{{ forceMessage() }}</p>
        <label for="plp-force">Motif (obligatoire, enregistré)</label>
        <textarea id="plp-force" rows="2" class="plp-reason" [(ngModel)]="forceReason" maxlength="300"></textarea>
        <div class="plp-holder">
          <hydra-button label="Retour" kind="quiet" (press)="forceVisible.set(false)" />
          <hydra-button label="Changer quand même" icon="sign" kind="main" [disabled]="!forceReason.trim()" (press)="saveHolder(forceReason.trim())" />
        </div>
      </p-dialog>
    }
  `,
    styles: [`
    .plp-hidden { margin: 0 0 var(--hy-3); padding: var(--hy-3) 14px; border: 1px solid var(--hy-wait); background: var(--hy-wait-soft); border-radius: var(--hy-r); }
    .plp-cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: 10px; margin: var(--hy-3) 0; }
    .plp-card { background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: var(--hy-r); padding: 10px var(--hy-3); }
    .plp-card.strong { border-color: var(--hy-ok); background: var(--hy-ok-soft); }
    .plp-card.transit { border-color: var(--hy-wait); background: var(--hy-wait-soft); color: var(--hy-wait); }
    .plp-label { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .plp-value { font-size: var(--hy-text-l); font-weight: 700; display: flex; flex-direction: column; }
    .plp-value.muted { color: var(--hy-ink-2); }
    .plp-value.neg { color: var(--hy-bad); }
    .plp-card small, .plp-holder small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .plp-reason { width: 100%; font: inherit; border: 1px solid var(--hy-line); border-radius: var(--hy-r-s); padding: var(--hy-2); }
    .plp-holder { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); margin: var(--hy-2) 0 var(--hy-3); }
  `]
})
export class PotLedgerPanelComponent implements OnChanges {
  protected readonly isBox = isBox;
  pot = input.required<CashPot>();
  /** Changes when the box was counted: the balances are read again. */
  refresh = input(0);

  private cash = inject(CashService);
  private userService = inject(UserService);
  private msgs = inject(MessageService);
  private auth = inject(AuthService);

  canManage = this.auth.can(PERM.CASH_POT_MANAGE);
  b = signal<BalanceResponse | null>(null);
  visible = computed(() => (this.b()?.hidden ? null : this.b()));
  users = signal<UserOptionDto[]>([]);
  holderId: string | null = null;
  forceVisible = signal(false);
  forceMessage = signal('');
  forceReason = '';
  fmt = (a: number) => formatAmount(a);

  ngOnChanges(): void {
    const p = this.pot();
    this.holderId = p.holderId ?? null;
    this.cash.getBalanceDetail(p.id).subscribe(b => this.b.set(b));
    if (this.canManage && this.users().length === 0) {
      this.userService.options().subscribe({ next: u => this.users.set(u), error: () => this.users.set([]) });
    }
  }

  saveHolder(forceReason: string | null = null): void {
    this.cash.setHolder(this.pot().id, this.holderId, forceReason).subscribe({
      next: () => {
        this.forceVisible.set(false);
        this.msgs.add({ severity: 'success', summary: 'Détenteur enregistré' });
        this.cash.invalidatePots();
      },
      error: err => {
        const message = serverMessage(err, 'Réessayez.');
        // D144: a box with money changes hands on a count; only the gérant may go on without one.
        if (err?.error?.code === 'HANDOVER_COUNT_REQUIRED' && this.auth.me()?.isOwner) {
          this.forceReason = '';
          this.forceMessage.set(message);
          this.forceVisible.set(true);
          return;
        }
        this.msgs.add({ severity: 'error', summary: 'Détenteur non enregistré', detail: message });
      },
    });
  }
}
