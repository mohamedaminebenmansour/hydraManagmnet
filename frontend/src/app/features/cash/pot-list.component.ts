import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { CashService } from '@app/core/services/cash.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { CashPot, balanceText, formatAmount, potTypeVisual } from '@app/core/models/cash.model';
import { BankPotDialogComponent } from './bank-pot-dialog.component';
import { CurrentAccountDialogComponent } from './current-account-dialog.component';
import { CashSettingsCardComponent } from './cash-settings-card.component';
import { StartMarkComponent } from '@app/features/depart/start-mark.component';
import { PeriodExportComponent } from './period-export.component';
import { WaitingPaymentsComponent } from './waiting-payments.component';
import { totalText } from './total-text';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/**
 * /tresorerie/caisses: the one page of balances (T223, it took « Vue d'ensemble » and « Espace Finance »): the total, every account, the payments that wait, the export of a period.
 * The current account of a partner is a debt, not money of the company: it is in the list, never in the total.
 */
@Component({
    selector: 'app-pot-list',
    imports: [LoadingComponent, PageComponent, ButtonComponent, RouterLink, BankPotDialogComponent, CurrentAccountDialogComponent, CashSettingsCardComponent, PeriodExportComponent, StartMarkComponent, WaitingPaymentsComponent],
    styleUrl: './pot-list.component.scss',
    template: `
    <hydra-page class="pot-list" title="Caisses" sub="Banques, caisse centrale et caisses des chantiers. Touchez une carte pour son historique.">
        <ng-container ngProjectAs="[action]">
          @if (canManage) {
            <hydra-button label="Ajouter un compte courant" icon="person" (press)="currentVisible.set(true)" />
            <hydra-button label="Ajouter un compte bancaire" icon="bank" (press)="bankVisible.set(true)" />
          }
          @if (canPost) {
            <hydra-button label="Demandes d'argent" icon="todo" link="/tresorerie/demandes" />
          }
          <hydra-button label="Exporter une période" icon="download" (press)="exportOpen.set(true)" />
          @if (canDraft) {
            <hydra-button label="Nouvelle opération" icon="add" kind="main" link="/tresorerie/operations/new" />
          }
        </ng-container>
      <app-bank-pot-dialog [(visible)]="bankVisible" (created)="reload()" />
      <app-current-account-dialog [(visible)]="currentVisible" (created)="reload()" />
      <app-period-export [(open)]="exportOpen" />
      <app-start-mark />
      <app-cash-settings-card />

      @if (loading()) {
        <hydra-loading shape="page" />
      } @else if (pots().length === 0) {
        <div class="pl-empty">
          <i class="pi pi-building"></i>
          <h3>Aucune caisse</h3>
          @if (canCreateCompany) {
            <p>Créez la caisse centrale de l'entreprise pour commencer.</p>
            <hydra-button label="Créer la caisse centrale" icon="add" kind="main" (press)="ensureCompany()" />
          } @else {
            <p>Aucune caisse de vos chantiers pour le moment.</p>
          }
        </div>
      } @else {
        <p class="total"><span>{{ held() }}</span> <strong>{{ total() }}</strong></p>
        @if (canCreateCompany && !hasCentral()) {
          <p class="no-central"><span>La caisse centrale n'existe pas encore.</span> <hydra-button label="Créer la caisse centrale" icon="add" (press)="ensureCompany()" /></p>
        }
        <div class="pl-grid">
          @for (p of pots(); track p.id) {
            <a [routerLink]="['/tresorerie/caisses', p.id]" class="pot-card">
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
        <app-waiting-payments />
      }
    </hydra-page>
  `
})
export class PotListComponent implements OnInit {
  private cashService = inject(CashService);
  private auth = inject(AuthService);
  private readonly gone = inject(DestroyRef);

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

  /** Accounts whose balance could not be read: the total says so, never a sum without them. */
  private readonly failed = signal<ReadonlySet<string>>(new Set());
  protected readonly exportOpen = signal(false);
  protected readonly hasCentral = computed(() => this.pots().some(p => p.type === 'COMPANY'));
  /** Only what this person sees: without the banks, the words do not promise them. */
  protected readonly held = computed(() => this.pots().some(p => p.type === 'BANK') ? 'Dans les banques et les caisses' : 'Dans les caisses');
  protected readonly total = computed(() => totalText(this.pots().filter(p => p.type !== 'CURRENT').map(p => p.id), this.balances(), this.failed()));

  ngOnInit(): void { this.read(false); }

  reload(): void { this.read(true); }

  ensureCompany(): void { this.cashService.ensureCompanyPot().pipe(takeUntilDestroyed(this.gone)).subscribe(() => this.read(true)); }

  private read(again: boolean): void {
    this.cashService.loadPots(again).pipe(takeUntilDestroyed(this.gone)).subscribe(() => {
      this.loading.set(false);
      this.failed.set(new Set());
      for (const p of this.pots()) {
        this.cashService.getBalance(p.id).pipe(takeUntilDestroyed(this.gone)).subscribe(b => { if (b === undefined) this.failed.update(f => new Set(f).add(p.id)); });
      }
    });
  }
}
