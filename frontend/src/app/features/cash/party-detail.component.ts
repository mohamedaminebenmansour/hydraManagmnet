import { LoadErrorComponent } from '@app/shared/load-error.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { OperationList } from './operation-list';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { PartyService } from '@app/core/services/party.service';
import { CashService } from '@app/core/services/cash.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import {
  Party, CashSummary,
  PaymentMode, PAYMENT_MODE_LABEL, PAYMENT_MODE_ICON,
  formatAmount, formatDate,
  movementTypeVisual, movementStatusVisual, movementPending, partyRoles, partyTypeVisual,
} from '@app/core/models/cash.model';
import { PartyAddressCardComponent } from './party-address-card.component';
import { PartyAccountComponent } from './party/party-account.component';
import { PartyTermsCardComponent } from './party/party-terms-card.component';
import { PartyRibCardComponent } from './rib/party-rib-card.component';
import { HistoryComponent } from '@app/shared/history/history.component';
import { avatarGradient, initials } from '@app/shared/hydra-design';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/**
 * PartyDetailComponent — /tresorerie/parties/:id
 * Fiche tiers: avatar + type + téléphone + "Payer ce tiers" and/or "Encaisser" CTA (T126: the server says which side)
 * + total payé (POSTED OUT) + count + lastDate + table of recent movements
 * linked to the movement detail view.
 *
 * TASK 4 — uses the new /api/parties/{id}/cash-summary endpoint (single
 * round-trip: aggregate + 10 recent POSTED OUT). Falls back to listMovements
 * for the broader history view (showing more than 10 lines).
 */
@Component({
    selector: 'app-party-detail',
    imports: [PartyAccountComponent, LoadingComponent, ButtonComponent, LoadErrorComponent, HistoryComponent, RouterLink, PartyAddressCardComponent, PartyTermsCardComponent, PartyRibCardComponent],
    styleUrl: './party-detail.component.scss',
    template: `
    <section class="party-detail">
      <nav class="pd-bc">
        <a routerLink="/tresorerie"><i class="pi pi-wallet"></i> Trésorerie</a>
        <i class="pi pi-angle-right"></i>
        <a routerLink="/tresorerie/parties">Tiers</a>
        <i class="pi pi-angle-right"></i>
        <span>{{ party()?.name || '…' }}</span>
      </nav>

      @if (loading()) {
        <hydra-loading shape="page" />
      } @else {
        @let p = party();
        @if (p) {
        <!-- Hero -->
        <header class="pd-hero"
                [style.--p-color]="pv(p.type).color"
                [style.--p-soft]="pv(p.type).soft">
          <span class="pd-avatar" [style.background]="grad(p)">{{ init(p) }}</span>
          <div class="pd-text">
            <div class="pd-name">{{ p.name }}</div>
            <div class="pd-meta">
              <span class="pd-chip"><i class="pi" [class]="pv(p.type).icon"></i> {{ roles(p) }}</span>
              @if (p.phone) { <span class="pd-phone"><i class="pi pi-phone"></i> {{ p.phone }}</span> }
              @if (p.taxId) { <span class="pd-phone"><i class="pi pi-id-card" aria-hidden="true"></i> MF {{ p.taxId }}</span> }
            </div>
            @if (p.mergedInto) {
              <!-- F4: this record was merged; it stays as an alias of the kept one -->
              <div class="pd-phone">
                <i class="pi pi-link" aria-hidden="true"></i> Fusionné dans
                <a [routerLink]="['/tresorerie/parties', p.mergedInto]">{{ p.mergedIntoName || 'la fiche gardée' }}</a>
              </div>
            }
          </div>
          @if (canDraft && !p.mergedInto && !asking()) {
            <div class="pd-cta">
              @if (receives()) {
                <hydra-button label="Encaisser" icon="receive" kind="main" [params]="{ partyId: p.id, type: 'IN' }" link="/tresorerie/operations/new" />
              }
              @if (pays()) {
              <hydra-button label="Payer ce tiers" icon="pay" kind="main" [params]="{ partyId: p.id, type: 'OUT' }" link="/tresorerie/operations/new" />
              }
              @if (pays() && canSubmit) {
                <hydra-button label="Ce qu'on lui doit" icon="document" [params]="{ supplierId: p.id }" link="/tresorerie/a-payer" />
              }
            </div>
          }
        </header>

        <!-- TASK 4 — total paid + count + lastDate (from cash-summary endpoint) -->
        @if (summary()) {
          @let s = summary()!;
          @if (s.receives) {
            <div class="pd-stats received">
              <div class="stat"><span class="s-n">{{ fmt(s.received) }}</span><span class="s-l">Total encaissé (comptabilisé)</span></div>
              <div class="stat"><span class="s-n">{{ s.receiptCount }}</span><span class="s-l">Encaissement(s)</span></div>
              <div class="stat"><span class="s-n">{{ s.lastReceiptDate ? formatDate(s.lastReceiptDate) : '—' }}</span><span class="s-l">Dernier encaissement</span></div>
            </div>
          }
          @if (s.pays) {
          <div class="pd-stats">
            <div class="stat stat-paid">
              <span class="s-n">{{ fmt(s.totalPaid) }}</span>
              <span class="s-l">Total payé (comptabilisé)</span>
            </div>
            @if (s.left !== null) {
              <div class="stat">
                <span class="s-n">{{ fmt(s.left < 0 ? -s.left : s.left) }}</span>
                <span class="s-l">{{ s.left < 0 ? 'Il a reçu de trop' : 'Reste à lui payer, selon son compte' }}</span>
              </div>
            }
            @if (s.withheld > 0) {
              <div class="stat">
                <span class="s-n">{{ fmt(s.withheld) }}</span>
                <span class="s-l">Retenu à la source, dû à l'État</span>
              </div>
            }
            <div class="stat">
              <span class="s-n">{{ s.movementCount }}</span>
              <span class="s-l">Paiement(s)</span>
            </div>
            <div class="stat">
              <span class="s-n">{{ s.lastMovementDate ? formatDate(s.lastMovementDate) : '—' }}</span>
              <span class="s-l">Dernier paiement</span>
            </div>
          </div>
          }
        }

        @if (seesAccount && pays() && !asking()) { <app-party-account [partyId]="p.id" [mayLink]="canSubmit" /> }
        <app-party-terms-card [partyId]="p.id" [readOnly]="!!p.mergedInto" (changed)="reload()" />
        <app-party-address-card [partyId]="p.id" [readOnly]="!!p.mergedInto" />
        @if (!p.mergedInto) { <app-party-rib-card [partyId]="p.id" [phone]="p.phone ?? null" /> }

        <!-- Movement history (full list — broader than cash-summary recent) -->
        <section class="pd-movements">
          <header class="pdm-head">
            <h2><i class="pi pi-list"></i> {{ receives() ? (pays() ? 'Paiements et encaissements' : 'Encaissements') : 'Paiements' }}</h2>
          </header>

          @if (operations.loading()) {
            <hydra-loading shape="small" />
          } @else if (operations.failed() && !operations.rows().length) {
            <app-load-error message="Les opérations n'ont pas pu être lues." (retry)="operations.load()" />
          } @else if (operations.rows().length === 0) {
            <div class="pdm-empty">
              <i class="pi pi-inbox"></i>
              <p>Aucun {{ pays() ? 'paiement' : 'encaissement' }} pour ce tiers.</p>
              @if (canDraft) { <small>Utilisez « {{ pays() ? 'Payer ce tiers' : 'Encaisser' }} » pour créer le premier.</small> }
            </div>
          } @else {
            <div class="pdm-list">
              @for (m of operations.rows(); track m.id) {
                <a [routerLink]="['/tresorerie/operations', m.id]" class="mv-row"
                   [style.--mv-color]="tv(m.movementType).color">
                  <div class="mv-icon"><i class="pi" [class]="tv(m.movementType).icon"></i></div>
                  <div class="mv-body">
                    <div class="mv-label">{{ m.label || tv(m.movementType).label }}</div>
                    <div class="mv-meta">
                      <span>{{ formatDate(m.movementDate) }}</span>
                      @if (potName(m.fromPotId)) {
                        <span><i class="pi pi-building"></i> {{ potName(m.fromPotId) }}</span>
                      }
                      @if (m.voucherNo) {
                        <span class="mv-bon"><i class="pi pi-ticket"></i> Bon papier {{ m.voucherNo }}</span>
                      }
                      @if (m.paymentMode) {
                        <span class="mv-mode"><i class="pi" [class]="modeIcon(m.paymentMode)"></i> {{ modeLabel(m.paymentMode) }}</span>
                      }
                    </div>
                  </div>
                  <div class="mv-right">
                    <div class="mv-amount" [class.in]="m.movementType === 'IN'" [class.out]="m.movementType === 'OUT'">
                      {{ m.movementType === 'IN' ? '+' : m.movementType === 'OUT' ? '−' : '' }}{{ fmt(m.amount) }}
                    </div>
                    <span class="mv-status" [style.--st-color]="sv(m.status, pd(m)).color" [style.--st-soft]="sv(m.status, pd(m)).soft">
                      <i class="pi" [class]="sv(m.status, pd(m)).icon"></i> {{ sv(m.status, pd(m)).label }}
                    </span>
                  </div>
                </a>
              }
            </div>
          }
          @if (operations.more()) { <hydra-button kind="quiet" label="Voir les suivantes" [busy]="operations.asksMore()" (press)="operations.load(true)" /> }
        </section>
        }
        <hydra-history kind="PARTY" [id]="party()!.id" [mark]="party()" />
      }
    </section>
  `
})
export class PartyDetailComponent implements OnInit {
  private route = inject(ActivatedRoute);
  private partyService = inject(PartyService);
  private cashService = inject(CashService);
  private auth = inject(AuthService);

  // Route only requires CASH_READ — creating operations needs CASH_DRAFT
  canDraft = this.auth.can(PERM.CASH_DRAFT);
  canSubmit = this.auth.can(PERM.CASH_SUBMIT);
  seesAccount = this.auth.can(PERM.INVOICE_READ);

  party = signal<Party | null>(null);
  summary = signal<CashSummary | null>(null);
  /** Until the server says which side it is, no button: a client must not be offered « Payer ce tiers ». Unknown: as a supplier. */
  asking = signal(true);
  receives = computed(() => this.summary()?.receives ?? false);
  pays = computed(() => this.summary()?.pays ?? true);
  loading = signal(true);
  protected readonly operations = new OperationList((size, skip) => this.cashService.listMovements({ partyId: this.id, size, skip }));

  private id = '';

  // Template helpers
  pv = partyTypeVisual;
  roles = partyRoles;
  tv = movementTypeVisual;
  sv = movementStatusVisual;
  pd = movementPending;
  fmt = (a: number) => formatAmount(a);
  formatDate = formatDate;
  grad = (p: Party) => avatarGradient(p.id);
  init = (p: Party) => initials(p.name);

  // V26 label helpers
  modeLabel(m: string | null | undefined): string {
    if (!m) return '';
    return PAYMENT_MODE_LABEL[m as PaymentMode] ?? m;
  }
  modeIcon(m: string | null | undefined): string {
    if (!m) return 'pi-circle';
    return PAYMENT_MODE_ICON[m as PaymentMode] ?? 'pi-circle';
  }

  ngOnInit(): void {
    this.id = this.route.snapshot.paramMap.get('id') ?? '';
    if (!this.id) {
      this.loading.set(false);
      return;
    }
    this.partyService.getParty(this.id).subscribe(p => {
      this.party.set(p);
      this.loading.set(false);
    });

    // TASK 4 — load the cash-summary (total paid + count + last date +
    // 10 recent POSTED OUT). Single round-trip via the new endpoint.
    this.cashService.getCashSummary(this.id).subscribe(s => {
      this.summary.set(s);
      this.asking.set(false);
    });

    // Also load the broader movement list (DRAFT + POSTED + VOID, all OUT
    // and IN to this party) for the full history view below the stats.
    this.operations.load();

    this.cashService.loadPots().subscribe();
  }

  protected reload(): void { this.partyService.getParty(this.id).subscribe(p => { if (p) this.party.set(p); }); }

  potName(id: string | null | undefined): string {
    if (!id) return '';
    return this.cashService.potById(id)?.name ?? '';
  }
}
