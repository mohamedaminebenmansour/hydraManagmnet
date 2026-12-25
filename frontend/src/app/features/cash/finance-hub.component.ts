import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { DatePickerModule } from 'primeng/datepicker';
import { SelectModule } from 'primeng/select';
import { DialogModule } from 'primeng/dialog';
import { MessageService } from 'primeng/api';
import { PageComponent } from '@app/shared/ui/page.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { CashService } from '@app/core/services/cash.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import {
  balanceText, CashMovement, CashPot, formatAmount, formatDate,
  potTypeVisual,
} from '@app/core/models/cash.model';

/**
 * FinanceHubComponent — /tresorerie/finance
 *
 * The FINANCE role's home (also visible to OWNER). One screen with:
 *  - Cards: each pot name + computed balance (existing APIs)
 *  - Block: paiements en attente (DRAFT movements with a linked process —
 *    i.e. submitted for approval but not yet posted)
 *  - Button: « Exporter la période » → opens a dialog with date range +
 *    optional pot filter → calls the export API → downloads a CSV.
 *
 * Out of scope (STANDING RULE 9): no "écriture", no "journal général",
 * no accounting jargon — just caisses, pending, and monthly export.
 */
@Component({
    selector: 'app-finance-hub',
    imports: [
        FormsModule, RouterLink,
        ButtonModule, DatePickerModule, SelectModule, DialogModule,
        PageComponent, ButtonComponent, ListRowComponent, EmptyComponent, LoadingComponent,
    ],
    styleUrl: './finance-hub.component.scss',
    template: `
    <hydra-page title="Espace Finance" sub="Caisses, paiements en attente, export du mois pour le cabinet.">
      <hydra-button action kind="main" icon="download" label="Exporter la période" (press)="openExport()" />

      <section>
        <header><h2>Caisses</h2><a routerLink="/tresorerie/caisses">Voir tout</a></header>
        @if (pots().length === 0) {
          <hydra-empty icon="money" text="Aucune caisse. Créez d'abord la caisse centrale." />
        } @else {
          <div class="pots">
            @for (p of pots(); track p.id) {
              <a class="pot" [routerLink]="['/tresorerie/caisses', p.id]">
                <span>{{ pv(p.type).label }}</span>
                <strong>{{ p.name }}</strong>
                <b [class.bad]="(balances()[p.id] || 0) < 0">{{ balance(p) }}</b>
              </a>
            }
          </div>
        }
      </section>

      <section>
        <header>
          <h2>Paiements en attente @if (pending().length) { ({{ pending().length }}) }</h2>
          <a routerLink="/mes-actions">Voir Mes actions</a>
        </header>
        <div class="list">
          @if (pendingLoading()) {
            <hydra-loading [lines]="3" />
          } @else {
            @for (m of pending(); track m.id) {
              <hydra-list-row icon="waiting" [title]="m.label || 'Paiement sans libellé'" [detail]="line(m)" [link]="'/tresorerie/operations/' + m.id" />
            } @empty {
              <hydra-empty icon="ok" text="Aucun paiement en attente de validation." />
            }
          }
        </div>
      </section>

      <!-- Export dialog -->
      <p-dialog header="Exporter la période" [(visible)]="exportOpen"
                [modal]="true" [style]="{ width: '480px' }" [dismissableMask]="true">
        <div class="exp-form">
          <div class="exp-row">
            <div class="exp-field">
              <label>Du <small>(facultatif)</small></label>
              <p-datepicker [(ngModel)]="expFrom" dateFormat="dd/mm/yy"
                            [showIcon]="true" placeholder="Début de période" appendTo="body" />
            </div>
            <div class="exp-field">
              <label>Au <small>(facultatif)</small></label>
              <p-datepicker [(ngModel)]="expTo" dateFormat="dd/mm/yy"
                            [showIcon]="true" placeholder="Fin de période" appendTo="body" />
            </div>
          </div>
          <div class="exp-field">
            <label>Caisse <small>(facultatif — toutes si vide)</small></label>
            <p-select [options]="potOptions()" optionValue="id" optionLabel="name"
                      [(ngModel)]="expPotId" placeholder="Toutes les caisses"
                      filter styleClass="w-100" [showClear]="true" />
          </div>
          <div class="exp-field">
            <label>Statut</label>
            <p-select [options]="statusOptions" optionValue="value" optionLabel="label"
                      [(ngModel)]="expStatus" placeholder="Tous les statuts"
                      styleClass="w-100" [showClear]="true" />
          </div>
          <small class="exp-hint">
            Le CSV s'ouvre dans Excel avec les colonnes : Date, Bon, Tiers, Nature,
            Désignation, Type, Mode, Réf, Facture, Montant, Devise, Statut, Projet.
          </small>
        </div>
        <ng-template pTemplate="footer">
          <button pButton label="Annuler" severity="secondary" [text]="true"
                  (click)="exportOpen = false"></button>
          <button pButton label="Exporter CSV" icon="pi pi-download"
                  [loading]="exporting()" (click)="runExport()"></button>
        </ng-template>
      </p-dialog>
    </hydra-page>
  `
})
export class FinanceHubComponent implements OnInit {
  private cashService = inject(CashService);
  private auth = inject(AuthService);
  private msgs = inject(MessageService);

  // Visible to FINANCE + OWNER (route guard enforces CASH_READ).
  canDraft = this.auth.can(PERM.CASH_DRAFT);

  pots = this.cashService.visiblePots;
  balances = this.cashService.balances;
  balance = (p: CashPot) => { const b = this.balances()[p.id]; return b === null ? balanceText(b) : formatAmount(b, p.currency || 'TND'); };

  // Pending payments = DRAFT movements with a linked process_instance_id
  pending = signal<CashMovement[]>([]);
  pendingLoading = signal(false);

  // Export dialog state (PrimeNG <p-dialog [(visible)]> needs a plain property,
  // not a signal — it does two-way binding via assignment)
  exportOpen = false;
  exporting = signal(false);
  expFrom: Date | null = null;
  expTo: Date | null = null;
  expPotId: string | null = null;
  expStatus: string | null = null;

  // Template helpers
  pv = potTypeVisual;
  /** « 12/01/2026 · Bon 14 · 1 200,000 »: when, the paper number if there is one, how much. */
  line = (m: CashMovement) => [formatDate(m.movementDate), m.voucherNo && `Bon ${m.voucherNo}`, formatAmount(m.amount)].filter(Boolean).join(' · ');

  readonly statusOptions = [
    { value: 'DRAFT',  label: 'Brouillon' },
    { value: 'POSTED', label: 'Comptabilisé' },
    { value: 'VOID',   label: 'Annulé' },
  ];

  potOptions = computed(() => this.pots().map(p => ({
    id: p.id, name: p.name,
  })));

  ngOnInit(): void {
    this.cashService.loadPots().subscribe(() => {
      // Async-load balances for every pot (so the cards show real numbers)
      for (const p of this.pots()) {
        this.cashService.getBalance(p.id).subscribe();
      }
    });
    this.loadPending();
  }

  /** Load DRAFT movements that have a linked process (= submitted for approval). */
  loadPending(): void {
    this.pendingLoading.set(true);
    this.cashService.listMovements({ status: 'DRAFT' }).subscribe(list => {
      // PENDING = DRAFT + process_instance_id set (running approval workflow).
      // Other DRAFTs (saved but not submitted) are NOT pending — they're just
      // unfinished drafts the user can still edit.
      this.pending.set((list ?? []).filter(m => !!m.processInstanceId));
      this.pendingLoading.set(false);
    });
  }

  openExport(): void {
    this.exportOpen = true;
  }

  /** Trigger the CSV download via the export API + browser Blob. */
  runExport(): void {
    this.exporting.set(true);
    this.cashService.exportMovementsCsv({
      from:   this.expFrom ? this.toYmd(this.expFrom) : undefined,
      to:     this.expTo   ? this.toYmd(this.expTo)   : undefined,
      potId:  this.expPotId ?? undefined,
      status: this.expStatus ?? undefined,
    }).subscribe(csv => {
      this.exporting.set(false);
      if (csv != null) {
        const filename = this.exportFilename();
        CashService.downloadCsv(csv, filename);
        this.msgs.add({
          severity: 'success', summary: 'Export prêt',
          detail: `${filename} téléchargé. Ouvrez-le dans Excel ou LibreOffice.`,
        });
        this.exportOpen = false;
      }
    });
  }

  /** Build a filename like 'hydra-caisse-2026-10.csv' from the date range. */
  private exportFilename(): string {
    const today = new Date();
    const y = today.getFullYear();
    const m = String(today.getMonth() + 1).padStart(2, '0');
    return `hydra-caisse-${y}-${m}.csv`;
  }

  private toYmd(d: Date): string {
    const y = d.getFullYear();
    const m = String(d.getMonth() + 1).padStart(2, '0');
    const day = String(d.getDate()).padStart(2, '0');
    return `${y}-${m}-${day}`;
  }
}
