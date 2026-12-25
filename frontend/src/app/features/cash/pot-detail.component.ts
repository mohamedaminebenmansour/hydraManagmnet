import { LoadErrorComponent } from '@app/shared/load-error.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { OperationList } from './operation-list';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { DatePickerModule } from 'primeng/datepicker';
import { TooltipModule } from 'primeng/tooltip';
import { CashService } from '@app/core/services/cash.service';
import { PartyService } from '@app/core/services/party.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { ViewModeService } from '@app/core/view-mode.service';
import { PotLedgerPanelComponent } from './pot-ledger-panel.component';
import { CashBoxCardComponent } from './count/cash-box-card.component';
import { BankAccountCardComponent } from './bank/bank-account-card.component';
import { balanceText,
  CashMovement, CashPot, StatementLine,
  PaymentMode, PAYMENT_MODE_LABEL, PAYMENT_MODE_ICON, NATURE_LABEL,
  formatAmount, formatDate,
  movementTypeVisual, movementStatusVisual, movementPending, potDirection, potTypeVisual, isBox } from '@app/core/models/cash.model';
import { HistoryComponent } from '@app/shared/history/history.component';
import { StartMarkComponent } from '@app/features/depart/start-mark.component';

/**
 * PotDetailComponent — /tresorerie/caisses/:potId
 *
 * Shows the caisse: name + big balance + movement history (card list) +
 * an Excel-like "État de caisse" table (TASK 4) calling the statement API
 * with optional from/to filters. Each row carries Date / Bon / Tiers /
 * Nature / Désignation / Mode / Montant / Statut — the same columns as a
 * paper caisse sheet. Status chips are French (Brouillon / En attente /
 * Comptabilisé / Annulé).
 */
@Component({
    selector: 'app-pot-detail',
    imports: [ButtonComponent, LoadErrorComponent, StartMarkComponent, HistoryComponent, ButtonModule, RouterLink, FormsModule, DatePickerModule, TooltipModule, PotLedgerPanelComponent, CashBoxCardComponent, BankAccountCardComponent],
    styleUrl: './pot-detail.component.scss',
    template: `
    <section class="pot-detail">
      <nav class="pd-bc">
        <a routerLink="/tresorerie"><i class="pi pi-wallet"></i> Trésorerie</a>
        <i class="pi pi-angle-right"></i>
        <a routerLink="/tresorerie/caisses">Caisses</a>
        <i class="pi pi-angle-right"></i>
        <span>{{ pot()?.name || '…' }}</span>
      </nav>

      @if (loading()) {
        <div class="pd-loading"><i class="pi pi-spin pi-spinner"></i> Chargement…</div>
      } @else {
        @let p = pot();
        @if (p) {
        <!-- Hero with big balance -->
        <header class="pd-hero"
                [style.--pot-color]="pv(p.type).color"
                [style.--pot-soft]="pv(p.type).soft">
          <div class="pd-icon"><i class="pi" [class]="pv(p.type).icon"></i></div>
          <div class="pd-text">
            <h1 class="pd-name">{{ p.name }}</h1>
            <div class="pd-meta">
              <span class="pd-chip">{{ pv(p.type).label }}</span>
              @if (p.currency) { <span class="pd-cur">{{ p.currency }}</span> }
            </div>
          </div>
          <div class="pd-balance-wrap">
            <div class="pd-balance-label">{{ p.type !== 'CURRENT' ? 'Solde' : (balance() ?? 0) > 0 ? 'Doit à la société' : 'La société lui doit' }}</div>
            <div class="pd-balance" [class.neg]="p.type !== 'CURRENT' && (balance() ?? 0) < 0" [class.words]="balance() === null">{{ balanceText(p.type === 'CURRENT' && balance() !== null ? size(balance()!) : balance()) }}</div>
          </div>
        </header>
        @if (p.type === 'BANK' && (p.bankName || p.ribMasked)) {
          <p class="pd-bank">{{ p.bankName }} @if (p.ribMasked) { · RIB {{ p.ribMasked }} }</p>
        }
        @if (p.type !== 'CURRENT') { <app-start-mark [target]="p.id" [mark]="counted()" /> }
        <app-pot-ledger-panel [pot]="p" [refresh]="counted()" />
        @if (isBox(p)) { <app-cash-box-card [pot]="p" (changed)="afterCount()" /> }
        @if (p.type === 'BANK') { <app-bank-account-card [potId]="p.id" /> }

        <!-- CTAs -->
        @if (canDraft) {
          <div class="pd-actions">
            <button pButton label="Encaisser" icon="pi pi-arrow-circle-down"
                    [routerLink]="['/tresorerie/operations/new']"
                    [queryParams]="{ toPotId: p.id, type: 'IN' }"></button>
            <button pButton label="Payer" icon="pi pi-arrow-circle-up" severity="danger"
                    [outlined]="true"
                    [routerLink]="['/tresorerie/operations/new']"
                    [queryParams]="{ fromPotId: p.id, type: 'OUT' }"></button>
            <button pButton label="Transférer" icon="pi pi-arrows-h" severity="info"
                    [outlined]="true"
                    [routerLink]="['/tresorerie/operations/new']"
                    [queryParams]="{ fromPotId: p.id, type: 'TRANSFER' }"></button>
          </div>
        }

        <!-- ÉTAT DE CAISSE (TASK 4) — Excel-like statement table -->
        <section class="pd-statement">
          <header class="pds-head">
            <h2><i class="pi pi-table"></i> État de caisse</h2>
            <div class="pds-filters">
              <p-datepicker [(ngModel)]="stmtFrom" dateFormat="dd/mm/yy"
                            [showIcon]="true" placeholder="Du" appendTo="body"
                            (onSelect)="reloadStatement()" (onClear)="reloadStatement()" />
              <p-datepicker [(ngModel)]="stmtTo" dateFormat="dd/mm/yy"
                            [showIcon]="true" placeholder="Au" appendTo="body"
                            (onSelect)="reloadStatement()" (onClear)="reloadStatement()" />
              <button pButton label="Actualiser" icon="pi pi-refresh" severity="secondary"
                      [text]="true" (click)="reloadStatement()"></button>
            </div>
          </header>

          @if (stmtLoading()) {
            <div class="pds-loading"><i class="pi pi-spin pi-spinner"></i> Chargement de l'état…</div>
          } @else if (statement().length === 0) {
            <div class="pds-empty">
              <i class="pi pi-inbox"></i>
              <p>Aucune opération sur la période sélectionnée.</p>
            </div>
          } @else {
            <div class="pds-table-wrap">
              <table class="pds-table">
                <thead>
                  <tr>
                    <th>Date</th>
                    <th>Bon</th>
                    <th>Tiers</th>
                    <th>Nature</th>
                    <th>Désignation</th>
                    <th>Mode</th>
                    <th class="num">Montant</th>
                    <th>Statut</th>
                  </tr>
                </thead>
                <tbody>
                  @for (s of statement(); track s.id) {
                    <tr [routerLink]="['/tresorerie/operations', s.id]"
                        [class.row-posted]="s.status === 'POSTED'"
                        [class.row-draft]="s.status === 'DRAFT'">
                      <td class="c-date">{{ formatDate(s.movementDate) }}</td>
                      <td class="c-bon">{{ s.voucherNo || '—' }}</td>
                      <td class="c-party">{{ s.partyName || '—' }}</td>
                      <td class="c-nat">
                        @if (s.nature) {
                          <span class="nat-chip">{{ natureLabel(s.nature) }}</span>
                        } @else { — }
                      </td>
                      <td class="c-label">{{ s.label || '—' }}</td>
                      <td class="c-mode">
                        @if (s.paymentMode) {
                          <span class="mode-chip" [title]="modeLabel(s.paymentMode)">
                            <i class="pi" [class]="modeIcon(s.paymentMode)"></i>
                            {{ modeLabel(s.paymentMode) }}
                          </span>
                        } @else { — }
                      </td>
                      <td class="c-amt num"
                          [class.in]="incoming(s)"
                          [class.out]="!incoming(s)">
                        {{ mvSign(s) }}{{ fmt(s.amount) }}
                      </td>
                      <td class="c-status">
                        <span class="mv-status" [style.--st-color]="sv(s.status, false).color"
                              [style.--st-soft]="sv(s.status, false).soft">
                          <i class="pi" [class]="sv(s.status, false).icon"></i>
                          {{ sv(s.status, false).label }}
                        </span>
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        </section>

        <!-- Movement history — DUAL VIEW: table (Excel-like) or cards -->
        <section class="pd-movements">
          <header class="pdm-head">
            <h2><i class="pi pi-list"></i> Opérations</h2>
            <div class="pdm-head-right">
              @if (operations.rows().length || !operations.failed()) { <span class="pdm-count">{{ operations.rows().length }}{{ operations.more() ? ' premières' : operations.rows().length > 1 ? ' opérations' : ' opération' }}</span> }
              <div class="view-toggle">
                <button aria-label="Tableau" pButton [text]="true" [outlined]="mvViewMode() !== 'table'"
                        icon="pi pi-list" pTooltip="Tableau" tooltipPosition="top"
                        (click)="viewModeService.set('movements', 'table')"
                        [style.class]="mvViewMode() === 'table' ? 'vt-active' : ''"></button>
                <button aria-label="Cartes" pButton [text]="true" [outlined]="mvViewMode() !== 'cards'"
                        icon="pi pi-th-large" pTooltip="Cartes" tooltipPosition="top"
                        (click)="viewModeService.set('movements', 'cards')"
                        [style.class]="mvViewMode() === 'cards' ? 'vt-active' : ''"></button>
              </div>
            </div>
          </header>

          @if (operations.loading()) {
            <div class="pdm-loading"><i class="pi pi-spin pi-spinner"></i> Chargement…</div>
          } @else if (operations.failed() && !operations.rows().length) {
            <app-load-error message="Les opérations n'ont pas pu être lues." (retry)="operations.load()" />
          } @else if (operations.rows().length === 0) {
            <div class="pdm-empty">
              <i class="pi pi-inbox"></i>
              <p>Aucune opération sur cette caisse.</p>
              <small>Encaissez ou payez pour voir l'historique ici.</small>
            </div>
          } @else {
            <!-- TABLE VIEW (Excel-like dense rows) -->
            @if (mvViewMode() === 'table') {
              <div class="pdm-table-wrap">
                <table class="pdm-table">
                  <thead>
                    <tr>
                      <th>Date</th>
                      <th>Libellé</th>
                      <th>Tiers</th>
                      <th>Type</th>
                      <th>Mode</th>
                      <th class="num">Montant</th>
                      <th>Statut</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (m of operations.rows(); track m.id) {
                      <tr [routerLink]="['/tresorerie/operations', m.id]"
                          [class.row-posted]="m.status === 'POSTED'"
                          [class.row-draft]="m.status === 'DRAFT'">
                        <td class="c-date">{{ formatDate(m.movementDate) }}</td>
                        <td class="c-label">{{ m.label || tv(m.movementType).label }}</td>
                        <td class="c-party">{{ partyName(m.partyId) || '—' }}</td>
                        <td class="c-type">
                          <i class="pi" [class]="tv(m.movementType).icon"
                             [style.color]="tv(m.movementType).color"></i>
                        </td>
                        <td class="c-mode">
                          @if (m.paymentMode) {
                            <span class="mode-chip">{{ modeLabel(m.paymentMode) }}</span>
                          } @else { — }
                        </td>
                        <td class="c-amt num"
                            [class.in]="incoming(m)"
                            [class.out]="!incoming(m)">
                          {{ mvSign(m) }}{{ fmt(m.amount) }}
                        </td>
                        <td class="c-status">
                          <span class="mv-status"
                                [style.--st-color]="sv(m.status, pd(m)).color"
                                [style.--st-soft]="sv(m.status, pd(m)).soft">
                            <i class="pi" [class]="sv(m.status, pd(m)).icon"></i>
                            {{ sv(m.status, pd(m)).label }}
                          </span>
                        </td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div>
            } @else {
              <!-- CARDS VIEW (visual summary) -->
              <div class="pdm-list">
                @for (m of operations.rows(); track m.id) {
                  <a [routerLink]="['/tresorerie/operations', m.id]" class="mv-row"
                     [style.--mv-color]="tv(m.movementType).color">
                    <div class="mv-icon">
                      <i class="pi" [class]="tv(m.movementType).icon"></i>
                    </div>
                    <div class="mv-body">
                      <div class="mv-label">{{ m.label || tv(m.movementType).label }}</div>
                      <div class="mv-meta">
                        <span class="mv-date">{{ formatDate(m.movementDate) }}</span>
                        @if (partyName(m.partyId)) {
                          <span class="mv-party">
                            <i class="pi pi-user"></i> {{ partyName(m.partyId) }}
                          </span>
                        }
                        @if (potName(m.fromPotId) && m.fromPotId !== p.id) {
                          <span class="mv-pot">← {{ potName(m.fromPotId) }}</span>
                        }
                        @if (potName(m.toPotId) && m.toPotId !== p.id) {
                          <span class="mv-pot">→ {{ potName(m.toPotId) }}</span>
                        }
                      </div>
                    </div>
                    <div class="mv-right">
                      <div class="mv-amount" [class.in]="incoming(m)" [class.out]="!incoming(m)">
                        {{ mvSign(m) }}{{ fmt(m.amount) }}
                      </div>
                      <span class="mv-status" [style.--st-color]="sv(m.status, pd(m)).color" [style.--st-soft]="sv(m.status, pd(m)).soft">
                        <i class="pi" [class]="sv(m.status, pd(m)).icon"></i> {{ sv(m.status, pd(m)).label }}
                      </span>
                    </div>
                  </a>
                }
              </div>
            }
          }
          @if (operations.more()) { <hydra-button kind="quiet" label="Voir les suivantes" [busy]="operations.asksMore()" (press)="operations.load(true)" /> }
        </section>
      }
      <hydra-history kind="BOX" [id]="pot()!.id" [mark]="pot()" />
      }
    </section>
  `
})
export class PotDetailComponent implements OnInit {
  protected readonly isBox = isBox;
  protected readonly size = Math.abs;
  private route = inject(ActivatedRoute);
  private cashService = inject(CashService);
  private partyService = inject(PartyService);
  private auth = inject(AuthService);
  viewModeService = inject(ViewModeService);

  // Route only requires CASH_READ — creating operations needs CASH_DRAFT
  canDraft = this.auth.can(PERM.CASH_DRAFT);

  pot = signal<CashPot | null>(null);
  loading = signal(true);
  balance = signal<number | null | undefined>(undefined);
  readonly balanceText = balanceText;

  protected readonly operations = new OperationList((size, skip) => this.cashService.listMovements({ potId: this.potId, size, skip }));

  // Dual view toggle — defaults to 'table' (Excel mental model for BTP users)
  mvViewMode = this.viewModeService.forPage('movements', matchMedia('(max-width: 600px)').matches ? 'cards' : 'table'); // on a phone the table hides the amounts

  // TASK 4 — État de caisse
  statement = signal<StatementLine[]>([]);
  stmtLoading = signal(false);
  stmtFrom: Date | null = null;
  stmtTo: Date | null = null;

  potId = '';

  // Template helpers
  pv = potTypeVisual;
  tv = movementTypeVisual;
  sv = movementStatusVisual;
  pd = movementPending;
  fmt = (a: number) => formatAmount(a);
  formatDate = formatDate;

  ngOnInit(): void {
    this.potId = this.route.snapshot.paramMap.get('potId') ?? '';
    if (!this.potId) {
      this.loading.set(false);
      return;
    }

    // Load pot + balance + movements + parties (for party names)
    this.cashService.loadPots().subscribe(pots => {
      const found = pots.find(p => p.id === this.potId);
      this.pot.set(found ?? null);
      this.loading.set(false);
      if (found) {
        this.cashService.getBalance(found.id).subscribe(b => {
          this.balance.set(b);
        });
      }
    });

    this.partyService.loadParties().subscribe();
    this.operations.load();
    this.reloadStatement();
  }

  counted = signal(0);

  /** V1.4: a count may post a small gap, so the balance and the statement are read again. */
  afterCount(): void {
    this.counted.update(n => n + 1);
    this.cashService.getBalance(this.potId).subscribe(b => this.balance.set(b));
    this.operations.load();
    this.reloadStatement();
  }

  /** (TASK 4) Load the état de caisse from /pots/{id}/statement with date filters. */
  reloadStatement(): void {
    if (!this.potId) return;
    this.stmtLoading.set(true);
    this.cashService.getStatement(this.potId, {
      from: this.stmtFrom ? this.toYmd(this.stmtFrom) : undefined,
      to:   this.stmtTo   ? this.toYmd(this.stmtTo)   : undefined,
    }).subscribe(lines => {
      this.statement.set(lines);
      this.stmtLoading.set(false);
    });
  }

  /** Seen from this box: a transfer that arrives here is money in. */
  incoming(m: { movementType: string; toPotId?: string | null }): boolean {
    return potDirection(m, this.potId) === 'IN';
  }
  mvSign(m: { movementType: string; toPotId?: string | null }): string {
    return this.incoming(m) ? '+' : '−';
  }

  // V26 label helpers for the statement table
  modeLabel(m: string | null | undefined): string {
    if (!m) return '';
    return PAYMENT_MODE_LABEL[m as PaymentMode] ?? m;
  }
  modeIcon(m: string | null | undefined): string {
    if (!m) return 'pi-circle';
    return PAYMENT_MODE_ICON[m as PaymentMode] ?? 'pi-circle';
  }
  natureLabel(n: string | null | undefined): string {
    if (!n) return '';
    return (NATURE_LABEL as any)[n] ?? n;
  }

  partyName(id: string | null | undefined): string {
    if (!id) return '';
    return this.partyService.partyById(id)?.name ?? '';
  }

  potName(id: string | null | undefined): string {
    if (!id) return '';
    return this.cashService.potById(id)?.name ?? '';
  }

  private toYmd(d: Date): string {
    const y = d.getFullYear();
    const m = String(d.getMonth() + 1).padStart(2, '0');
    const day = String(d.getDate()).padStart(2, '0');
    return `${y}-${m}-${day}`;
  }
}
