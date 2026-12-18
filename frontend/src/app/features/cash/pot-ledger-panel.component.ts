import { Component, OnChanges, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SelectModule } from 'primeng/select';
import { ButtonModule } from 'primeng/button';
import { MessageService } from 'primeng/api';
import { CashService } from '@app/core/services/cash.service';
import { UserService } from '@app/core/services/user.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { UserOptionDto } from '@app/core/models/user.model';
import { BalanceResponse, CashPot, formatAmount } from '@app/core/models/cash.model';

/**
 * V1.1 — under the pot hero: the four balance cards (Écrit · dont non réel · Réel · En transit, R2 + R3)
 * and, with CASH_POT_MANAGE, the holder of a cash box (the person who clicks « Reçu »).
 * A separate component so pot-detail does not grow (FE-08).
 */
@Component({
  selector: 'app-pot-ledger-panel',
  standalone: true,
  imports: [FormsModule, SelectModule, ButtonModule],
  template: `
    @if (b(); as b) {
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
            <small>envoyé mais pas reçu : à décider</small>
          </div>
        }
      </div>
    }
    @if (canManage && pot().type !== 'BANK') {
      <div class="plp-holder">
        <label for="plp-holder-select">Détenteur de la caisse</label>
        <p-select inputId="plp-holder-select" [options]="users()" optionLabel="fullName" optionValue="id"
                  [(ngModel)]="holderId" placeholder="Personne" [showClear]="true" [filter]="true"
                  styleClass="plp-select" />
        <button pButton label="Enregistrer" icon="pi pi-save" [outlined]="true" size="small"
                [disabled]="holderId === (pot().holderId ?? null)" (click)="saveHolder()"></button>
        <small>Il confirme « Reçu » quand de l'argent arrive dans cette caisse.</small>
      </div>
    }
  `,
  styles: [`
    .plp-cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: 10px; margin: 12px 0; }
    .plp-card { background: #fff; border: 1px solid #e2e8f0; border-radius: 10px; padding: 10px 12px; }
    .plp-card.strong { border-color: #16a34a; background: #f0fdf4; }
    .plp-card.transit { border-color: #fde68a; background: #fffbeb; color: #92400e; }
    .plp-label { font-size: 12px; color: #64748b; }
    .plp-value { font-size: 18px; font-weight: 700; display: flex; flex-direction: column; }
    .plp-value.muted { color: #64748b; }
    .plp-value.neg { color: #b91c1c; }
    .plp-card small, .plp-holder small { color: #64748b; font-size: 11px; }
    .plp-holder { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin: 8px 0 12px; }
  `],
})
export class PotLedgerPanelComponent implements OnChanges {
  pot = input.required<CashPot>();

  private cash = inject(CashService);
  private userService = inject(UserService);
  private msgs = inject(MessageService);
  private auth = inject(AuthService);

  canManage = this.auth.can(PERM.CASH_POT_MANAGE);
  b = signal<BalanceResponse | null>(null);
  users = signal<UserOptionDto[]>([]);
  holderId: string | null = null;
  fmt = (a: number) => formatAmount(a);

  ngOnChanges(): void {
    const p = this.pot();
    this.holderId = p.holderId ?? null;
    this.cash.getBalanceDetail(p.id).subscribe(b => this.b.set(b));
    if (this.canManage && this.users().length === 0) {
      this.userService.options().subscribe({ next: u => this.users.set(u), error: () => this.users.set([]) });
    }
  }

  saveHolder(): void {
    this.cash.setHolder(this.pot().id, this.holderId).subscribe(ok => {
      if (ok) {
        this.msgs.add({ severity: 'success', summary: 'Détenteur enregistré' });
        this.cash.invalidatePots();
      }
    });
  }
}
