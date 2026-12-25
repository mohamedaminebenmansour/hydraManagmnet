import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { CashService } from '@app/core/services/cash.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { CashPot, balanceText, formatAmount, potTypeVisual } from '@app/core/models/cash.model';
import { BankPotDialogComponent } from './bank-pot-dialog.component';
import { CurrentAccountDialogComponent } from './current-account-dialog.component';
import { CashSettingsCardComponent } from './cash-settings-card.component';

/**
 * PotListComponent — /tresorerie/caisses
 * Shows every caisse (COMPANY highlighted + PROJECT ones) with balances.
 */
@Component({
    selector: 'app-pot-list',
    imports: [ButtonModule, RouterLink, BankPotDialogComponent, CurrentAccountDialogComponent, CashSettingsCardComponent],
    styleUrl: './pot-list.component.scss',
    template: `
    <section class="pot-list">
      <header class="pl-head">
        <div>
          <h1><i class="pi pi-building"></i> Caisses</h1>
          <p>Caisse centrale + caisses chantier. Cliquez pour voir l'historique.</p>
        </div>
        <div class="pl-head-actions">
          @if (canManage) {
            <button pButton label="Ajouter un compte courant" icon="pi pi-user" [outlined]="true" (click)="currentVisible.set(true)"></button>
            <button pButton label="Ajouter un compte bancaire" icon="pi pi-building-columns" [outlined]="true"
                    (click)="bankVisible.set(true)"></button>
          }
          @if (canPost) {
            <button pButton label="Demandes d'argent" icon="pi pi-inbox" [outlined]="true" routerLink="/tresorerie/demandes"></button>
          }
          @if (canDraft) {
            <button pButton label="Nouvelle opération" icon="pi pi-plus"
                    routerLink="/tresorerie/operations/new"></button>
          }
        </div>
      </header>
      <app-bank-pot-dialog [(visible)]="bankVisible" (created)="reload()" />
      <app-current-account-dialog [(visible)]="currentVisible" (created)="reload()" />
      <app-cash-settings-card />

      @if (loading()) {
        <div class="pl-loading"><i class="pi pi-spin pi-spinner"></i> Chargement…</div>
      } @else if (pots().length === 0) {
        <div class="pl-empty">
          <i class="pi pi-building"></i>
          <h3>Aucune caisse</h3>
          @if (canCreateCompany) {
            <p>Créez la caisse centrale de l'entreprise pour commencer.</p>
            <button pButton label="Créer la caisse centrale" icon="pi pi-plus" (click)="ensureCompany()"></button>
          } @else {
            <p>Aucune caisse de vos chantiers pour le moment.</p>
          }
        </div>
      } @else {
        <div class="pl-grid">
          @for (p of pots(); track p.id) {
            <a [routerLink]="['/tresorerie/caisses', p.id]" class="pot-card"
               [class.company]="p.type === 'COMPANY'"
               [style.--pot-color]="pv(p.type).color"
               [style.--pot-soft]="pv(p.type).soft">
              <div class="pc-band"></div>
              <div class="pc-body">
                <div class="pc-icon"><i class="pi" [class]="pv(p.type).icon"></i></div>
                <div class="pc-info">
                  <div class="pc-name">{{ p.name }}</div>
                  <div class="pc-type">
                    <span class="pc-type-chip">{{ pv(p.type).label }}</span>
                    @if (p.currency) { <span class="pc-cur">{{ p.currency }}</span> }
                  </div>
                  @if (p.type === 'BANK' && p.ribMasked) { <div class="pc-cur">RIB {{ p.ribMasked }}</div> }
                  @if (p.type === 'CURRENT') {
                    <div>{{ (balances()[p.id] || 0) < 0 ? 'La société lui doit' : (balances()[p.id] || 0) > 0 ? 'Doit à la société' : 'Aucune dette' }}</div>
                    <div class="pc-balance" style="color: var(--hy-ink)">{{ balanceText(size(balances()[p.id])) }}</div>
                  } @else {
                  <div class="pc-balance" [class.neg]="(balances()[p.id] || 0) < 0">
                    {{ balanceText(balances()[p.id]) }}
                  </div>
                  }
                </div>
                <i class="pi pi-angle-right pc-arrow"></i>
              </div>
            </a>
          }
        </div>
      }
    </section>
  `
})
export class PotListComponent implements OnInit {
  private cashService = inject(CashService);
  private auth = inject(AuthService);

  // Route only requires CASH_READ — creating operations needs CASH_DRAFT
  canDraft = this.auth.can(PERM.CASH_DRAFT);
  canPost = this.auth.can(PERM.CASH_POST);
  canManage = this.auth.can(PERM.CASH_POT_MANAGE);
  canCreateCompany = this.auth.can(PERM.BANK_READ) && this.auth.can(PERM.CASH_DRAFT);
  /** ?ajouter=banque: asked by « Mise en route » (T157). */
  bankVisible = signal(inject(ActivatedRoute).snapshot.queryParamMap.get('ajouter') === 'banque');
  currentVisible = signal(false);

  pots = this.cashService.visiblePots;
  balances = this.cashService.balances;
  readonly balanceText = balanceText;
  /** D180: a debt is said with words, not with a minus sign. */
  protected readonly size = (b: number | null | undefined) => b == null ? b : Math.abs(b);
  loading = signal(true);

  pv = potTypeVisual;
  fmt = (b: number | undefined) => formatAmount(b ?? 0);

  ngOnInit(): void {
    this.cashService.loadPots().subscribe(() => {
      this.loading.set(false);
      // Async-load balances for each pot (updates shared signal → UI refreshes)
      for (const p of this.pots()) {
        this.cashService.getBalance(p.id).subscribe();
      }
    });
  }

  reload(): void {
    this.cashService.loadPots(true).subscribe(() => {
      for (const p of this.pots()) this.cashService.getBalance(p.id).subscribe();
    });
  }

  ensureCompany(): void {
    this.cashService.ensureCompanyPot().subscribe(() => {
      this.cashService.loadPots(true).subscribe(() => {
        this.loading.set(false);
        for (const p of this.pots()) {
          this.cashService.getBalance(p.id).subscribe();
        }
      });
    });
  }
}
