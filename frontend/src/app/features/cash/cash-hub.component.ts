import { Component, DestroyRef, OnInit, computed, effect, inject, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { CashService } from '@app/core/services/cash.service';
import { PartyService } from '@app/core/services/party.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { CashPot, balanceText, potTypeVisual } from '@app/core/models/cash.model';
import { StartMarkComponent } from '@app/features/depart/start-mark.component';

/**
 * The total of the accounts, only when every balance is known. One hidden until the count (D154), one not read or one still loading:
 * the words say it, never a sum without it. Pure; tested in money-screens.spec.ts.
 */
export function totalText(ids: readonly string[], balances: Readonly<Record<string, number | null | undefined>>, failed: ReadonlySet<string>): string {
  if (ids.some(id => balances[id] === null)) return balanceText(null);
  if (ids.some(id => failed.has(id))) return 'Indisponible';
  if (ids.some(id => balances[id] === undefined)) return '…';
  return balanceText(ids.reduce((m, id) => m + Math.round(balances[id]! * 1000), 0) / 1000);   // whole millimes: 0,1 + 0,2 = 0,300
}

/**
 * CashHubComponent — /tresorerie
 *
 * The "home" of money in Hydra. Owner/finance lands here and immediately sees:
 *   - Caisses (centrale + chantiers) with balances
 *   - Big "Nouvelle opération" CTA
 *   - Tiers directory
 *   - 3-step "how it works" strip (Saisir → Valider → Suivre)
 *
 * UX: one-screen-one-purpose, icon + color carry meaning, big touch targets.
 */
@Component({
    selector: 'app-cash-hub',
    imports: [StartMarkComponent, ButtonModule, RouterLink],
    styleUrl: './cash-hub.component.scss',
    template: `
    <section class="cash-hub">
      <header class="hub-head">
        <h1>Vue d'ensemble</h1>
        <p>Caisses, paiements et tiers, en un coup d'œil.</p>
      </header>
      <app-start-mark />

      <!-- Quick stats -->
      <div class="hub-stats">
        <div class="stat">
          <span class="s-n">{{ pots().length }}</span>
          <span class="s-l"><i class="pi pi-building"></i> Caisses et comptes</span>
        </div>
        <div class="stat">
          <span class="s-n">{{ totalBalance() }}</span>
          <span class="s-l"><i class="pi pi-wallet"></i> Total</span>
        </div>
        <div class="stat">
          <span class="s-n">{{ parties().length }}</span>
          <span class="s-l"><i class="pi pi-users"></i> Tiers</span>
        </div>
      </div>

      <!-- 3 main cards -->
      <div class="hub-cards">
        <a routerLink="/tresorerie/ou-va-argent" class="hcard caisses">
          <div class="hc-band"></div>
          <div class="hc-body">
            <div class="hc-icon"><i class="pi pi-sitemap"></i></div>
            <div class="hc-text">
              <div class="hc-title">Où va l'argent</div>
              <div class="hc-desc">Du total jusqu'au paiement, par chantier, tiers, compte ou mois</div>
            </div>
            <i class="pi pi-angle-right hc-arrow"></i>
          </div>
        </a>

        <a routerLink="/tresorerie/etat-comptes" class="hcard caisses">
          <div class="hc-band"></div>
          <div class="hc-body">
            <div class="hc-icon"><i class="pi pi-shield"></i></div>
            <div class="hc-text">
              <div class="hc-title">État des comptes</div>
              <div class="hc-desc">Ce qui ne va pas, et la dernière preuve de chaque compte</div>
            </div>
            <i class="pi pi-angle-right hc-arrow"></i>
          </div>
        </a>

        <a routerLink="/tresorerie/caisses" class="hcard caisses">
          <div class="hc-band"></div>
          <div class="hc-body">
            <div class="hc-icon"><i class="pi pi-building"></i></div>
            <div class="hc-text">
              <div class="hc-title">Caisses</div>
              <div class="hc-desc">Caisse centrale + caisses chantier avec soldes</div>
            </div>
            <i class="pi pi-angle-right hc-arrow"></i>
          </div>
        </a>

        @if (canDraft) {
          <a routerLink="/tresorerie/operations/new" class="hcard new-op">
            <div class="hc-band"></div>
            <div class="hc-body">
              <div class="hc-icon"><i class="pi pi-plus-circle"></i></div>
              <div class="hc-text">
                <div class="hc-title">Nouvelle opération</div>
                <div class="hc-desc">Paiement, encaissement ou transfert entre caisses</div>
              </div>
              <i class="pi pi-angle-right hc-arrow"></i>
            </div>
          </a>
        }

        <a routerLink="/tresorerie/parties" class="hcard parties">
          <div class="hc-band"></div>
          <div class="hc-body">
            <div class="hc-icon"><i class="pi pi-users"></i></div>
            <div class="hc-text">
              <div class="hc-title">Tiers</div>
              <div class="hc-desc">Sous-traitants, fournisseurs et leurs paiements</div>
            </div>
            <i class="pi pi-angle-right hc-arrow"></i>
          </div>
        </a>
      </div>

      <!-- Caisses preview (top 3) -->
      @if (pots().length > 0) {
        <section class="hub-preview">
          <header class="pv-head">
            <h2><i class="pi pi-building"></i> Mes caisses</h2>
            <a routerLink="/tresorerie/caisses" class="pv-link">Voir tout <i class="pi pi-angle-right"></i></a>
          </header>
          <div class="pv-grid">
            @for (p of topPots(); track p.id) {
              <a [routerLink]="['/tresorerie/caisses', p.id]" class="pot-chip">
                <i class="pi" [class]="pv(p.type).icon"></i>
                <div class="pot-info">
                  <div class="pot-name">{{ p.name }}</div>
                  <div class="pot-balance" [class.neg]="(balances()[p.id] ?? 0) < 0">
                    {{ balanceOf(p) }}
                  </div>
                </div>
              </a>
            }
          </div>
        </section>
      }

    </section>
  `
})
export class CashHubComponent implements OnInit {
  private cashService = inject(CashService);
  private partyService = inject(PartyService);
  private auth = inject(AuthService);
  private destroyRef = inject(DestroyRef);

  // Hide creation CTAs from read-only users (route guard only checks CASH_READ)
  canDraft = this.auth.can(PERM.CASH_DRAFT);

  pots = this.cashService.visiblePots;
  balances = this.cashService.balances;
  parties = this.partyService.parties;

  // Helper exposed to template
  pv = potTypeVisual;
  topPots = computed(() => this.pots().slice(0, 3));

  /** Balances the server could not give: the total says so, never a sum without them. */
  private readonly failed = signal<ReadonlySet<string>>(new Set());
  private readonly asked = new Set<string>();

  totalBalance = computed(() => totalText(this.pots().map(p => p.id), this.balances(), this.failed()));

  protected balanceOf(p: CashPot): string {
    return totalText([p.id], this.balances(), this.failed());
  }

  constructor() {
    // Every account of the total is read, also the central box created a moment later.
    effect(() => {
      for (const p of this.pots()) untracked(() => this.readBalance(p.id));
    });
  }

  private readBalance(id: string): void {
    if (this.asked.has(id)) return;
    this.asked.add(id);
    this.cashService.getBalance(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe(b => {
      if (b === undefined) this.failed.update(f => new Set(f).add(id));
    });
  }

  ngOnInit(): void {
    this.cashService.loadPots().pipe(takeUntilDestroyed(this.destroyRef)).subscribe(pots => {
      // Ensure the company pot exists (calm no-op if already there)
      if (this.auth.can(PERM.BANK_READ) && pots.filter(p => p.type === 'COMPANY').length === 0) {
        this.cashService.ensureCompanyPot().subscribe();
      }
    });
    this.partyService.loadParties().subscribe();
  }
}
