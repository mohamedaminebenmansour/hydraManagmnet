import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { BankSeenMarkComponent } from '@app/features/cash/bank/bank-seen.component';
import { RouterLink, ActivatedRoute } from '@angular/router';
import { DocumentPickerDialogComponent } from './document-picker-dialog.component';
import { DocumentFileActionsComponent } from '@app/shared/document-file-actions.component'; // PHASE-B-DOC-ACTIONS
import { ButtonModule } from 'primeng/button';
import { PayInvoiceDialogComponent } from '@app/features/cash/payable/pay-invoice-dialog.component';
import { CostKeyCardComponent } from '@app/features/costs/cost-key-card.component';
import { formatAmount } from '@app/core/models/cash.model';
import { InvoiceToPay, invoicePaymentLook } from '@app/core/models/payable.model';
import { MessageService } from 'primeng/api';
import { PurchaseService } from '@app/core/services/purchase.service';
import { DocumentService, OpenOutcome } from '@app/core/services/document.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { Facture, factureStatusVisual, formatDate, formatQty } from '@app/core/models/stock.model';

@Component({
  selector: 'app-facture-detail',
  standalone: true,
  imports: [RouterLink, ButtonModule, BankSeenMarkComponent, DocumentPickerDialogComponent,
  DocumentFileActionsComponent, PayInvoiceDialogComponent, CostKeyCardComponent], // PHASE-B-DOC-ACTIONS
  template: `
    <section class="fac-detail">
      @if (fac()) {
        <header class="head">
          <div>
            <h1><i class="pi pi-file"></i> {{ fac()?.reference || 'Facture sans référence' }}</h1>
            <p>{{ fac()?.projectName }} — <span class="chip" [style.--c]="sv(fac()!.status).color" [style.--s]="sv(fac()!.status).soft"><i class="pi" [class]="sv(fac()!.status).icon"></i> {{ sv(fac()!.status).label }}</span></p>
          </div>
          <a class="back" [routerLink]="'/stock/factures'"><i class="pi pi-arrow-left"></i> Retour</a>
        </header>
        <div class="card">
          <div class="info-grid">
            <div class="info"><label>Date</label><span>{{ fmt(fac()?.invoiceDate) }}</span></div>
            <div class="info"><label>Fournisseur</label><span>{{ fac()?.supplierName || '—' }}</span></div>
            <div class="info"><label>BC lié</label><span>{{ fac()?.bcReference || '—' }}</span></div>
            <div class="info"><label>BL lié</label><span>{{ fac()?.blReference || '—' }}</span></div>
            <div class="info"><label>Échéance</label><span>{{ fmt(fac()?.dueDate) }}</span></div>
            @if (fac()?.amountTtc != null) {
              <div class="info"><label>Montant TTC</label><span>{{ money(fac()?.amountTtc) }}</span></div>
            }
            @if (fac()?.withheldAmount) {
              <div class="info"><label>Retenue</label><span>{{ money(fac()?.withheldAmount) }}</span></div>
            }
          </div>
          @if (fac()?.status === 'VALIDATED' && fac()?.balance; as b) {
            <div class="balance">
              <div class="info"><label>Net à payer</label><span>{{ money(b.netToPay) }}</span></div>
              <div class="info"><label>Payé</label><span>{{ money(b.paid) }}</span></div>
              <div class="info"><label>En validation</label><span>{{ money(b.inProgress) }}</span></div>
              <div class="info left"><label>Reste à payer</label><span>{{ money(b.leftToPay) }}</span></div>
            </div>
          }
          @if (fac()?.payments?.length) {
            <ul class="payments" aria-label="Paiements de cette facture">
              @for (p of fac()!.payments; track p.movementId) {
                <li>
                  <span>{{ fmt(p.date) }} · {{ p.number || 'Sans n°' }} · <strong>{{ money(p.amount) }}</strong></span>
                  <span class="chip" [style.--c]="payLook(p.state).color" [style.--s]="payLook(p.state).soft">
                    <i class="pi" [class]="payLook(p.state).icon" aria-hidden="true"></i> {{ payLook(p.state).label }}</span>
                  @if (p.byBank && p.state === 'PAID') { <app-bank-seen-mark [seenOn]="p.seenOn ?? null" /> }
                  @if (canSeeCash) { <a [routerLink]="['/tresorerie/operations', p.movementId]">Voir l'opération</a> }
                </li>
              }
            </ul>
          }
          @if (fac()?.documentId) {
            <div class="doc-link">
              <i class="pi pi-file-pdf"></i>
              <span class="doc-label">Justificatif lié</span>
              <!-- PHASE-B-DOC-ACTIONS: shared Ouvrir/Télécharger -->
              <app-document-file-actions [documentId]="fac()?.documentId" [autoLoadLatest]="true" />
            </div>
          } @else if (canMove()) {
            <div class="doc-link">
              <i class="pi pi-paperclip"></i>
              <span style="color: #94a3b8;">Aucun justificatif lié.</span>
              <button pButton label="Lier un document" icon="pi pi-link" [text]="true" severity="info"
                      (click)="docPickerVisible.set(true)"></button>
            </div>
          }
          @if (fac()?.notes) { <div class="notes"><i class="pi pi-info-circle"></i> {{ fac()?.notes }}</div> }
          @if (fac()!.status !== 'CANCELLED') { <app-cost-key-card kind="FACTURE" [docId]="fac()!.id" /> }
          <table class="lines-table">
            <thead><tr><th>Description</th><th class="num">Qté</th><th>Unité</th><th class="num">Prix unit.</th><th class="num">Ligne HT</th></tr></thead>
            <tbody>
              @for (line of fac()?.lines ?? []; track line.id) {
                <tr>
                  <td>{{ line.description }}</td>
                  <td class="num">{{ line.qty }}</td>
                  <td>{{ line.uom || '—' }}</td>
                  <td class="num">{{ line.unitPrice != null ? money(line.unitPrice) : '—' }}</td>
                  <td class="num">{{ line.lineHt != null ? money(line.lineHt) : '—' }}</td>
                </tr>
              }
            </tbody>
          </table>
          <div class="actions">
            @if (canPay()) {
              <button pButton label="Payer" icon="pi pi-money-bill" severity="success" (click)="openPay()"></button>
            }
            @if (fac()?.status === 'DRAFT' && canMove()) {
              <button pButton label="Valider" icon="pi pi-check" severity="success" (click)="validate()"></button>
            }
            @if (canCancel()) {
              <button pButton label="Annuler la facture" icon="pi pi-times" severity="danger" [text]="true" (click)="cancel()"></button>
            }
          </div>
        </div>
      } @else if (loading()) { <div class="loading"><i class="pi pi-spin pi-spinner"></i> Chargement…</div> }

      @if (fac()?.projectId) {
        <app-document-picker-dialog [projectId]="fac()!.projectId" kind="FACTURE"
                                    [(visible)]="docPickerVisible"
                                    (picked)="onDocPicked($event)" />
        <app-pay-invoice-dialog [invoice]="toPay()" [(visible)]="payVisible" (paid)="refresh()" />
      }
    </section>
  `,
  styles: [`
    .fac-detail { max-width: 800px; }
    .head { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 16px; }
    .head h1 { margin: 0 0 4px; font-size: 22px; font-weight: 800; display: flex; align-items: center; gap: 10px; }
    .head h1 i { color: #7c3aed; }
    .head p { margin: 0; color: #64748b; font-size: 14px; }
    .back { color: #475569; text-decoration: none; font-size: 13px; font-weight: 600; display: inline-flex; align-items: center; gap: 6px; }
    .card { background: #fff; border: 1px solid #e2e8f0; border-radius: 14px; padding: 22px; }
    .info-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; margin-bottom: 16px; }
    .info { display: flex; flex-direction: column; gap: 2px; }
    .info label { font-size: 12px; color: #94a3b8; text-transform: uppercase; }
    .info span { font-size: 14px; font-weight: 600; }
    .balance { display: grid; grid-template-columns: repeat(4, 1fr); gap: 12px; margin-bottom: 16px; padding: 12px; background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 8px; }
    .balance .left span { color: #b45309; font-size: 16px; }
    .payments { list-style: none; padding: 0; margin: 0 0 16px; display: flex; flex-direction: column; gap: 6px; font-size: 13px; }
    .payments li { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
    @media (max-width: 640px) { .balance { grid-template-columns: 1fr 1fr; } }
    .notes { background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 8px; padding: 10px 12px; margin-bottom: 16px; font-size: 13px; color: #475569; }
    .lines-table { width: 100%; border-collapse: collapse; font-size: 14px; margin-bottom: 16px; }
    .lines-table th { background: #f8fafc; color: #64748b; font-weight: 600; font-size: 12px; text-transform: uppercase; text-align: left; padding: 10px 12px; border-bottom: 1px solid #e2e8f0; }
    .lines-table th.num { text-align: right; }
    .lines-table td { padding: 10px 12px; border-bottom: 1px solid #f1f5f9; }
    .lines-table td.num { text-align: right; font-variant-numeric: tabular-nums; }
    .actions { display: flex; gap: 8px; border-top: 1px solid #e2e8f0; padding-top: 16px; }
    .chip { display: inline-flex; align-items: center; gap: 5px; padding: 3px 10px; border-radius: 999px; font-size: 12px; font-weight: 700; background: var(--s); color: var(--c); }
    .loading { text-align: center; padding: 40px; color: #64748b; }
    .doc-link { display: flex; align-items: center; gap: 8px; margin-bottom: 16px; padding: 10px 12px; background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 8px; font-size: 14px; }
    .doc-link i { color: #dc2626; }
    .doc-open { color: #2563eb; text-decoration: none; font-weight: 600; }
    .doc-label { font-weight: 600; color: #475569; margin-right: 4px; }
    .doc-open:hover { text-decoration: underline; }
  `]
})
export class FactureDetailComponent implements OnInit {
  private purchase = inject(PurchaseService);
  private documentService = inject(DocumentService); // PHASE-B-DOC-VIEW
  private auth = inject(AuthService);
  private route = inject(ActivatedRoute);
  private msgs = inject(MessageService);
  fac = signal<Facture | null>(null);
  loading = signal(true);
  canMove = computed(() => this.auth.can(PERM.INVOICE_WRITE) || !!this.auth.me()?.isOwner);
  docPickerVisible = signal(false);
  payVisible = signal(false);
  toPay = signal<InvoiceToPay | null>(null);
  canSeeCash = this.auth.can(PERM.CASH_READ);
  canPay = computed(() => this.fac()?.status === 'VALIDATED' && (this.fac()?.balance?.leftToPay ?? 0) > 0
    && this.auth.can(PERM.CASH_SUBMIT));
  /** A draft, or a validated invoice with no payment (the server checks again). */
  canCancel = computed(() => this.canMove() && (this.fac()?.status === 'DRAFT'
    || this.fac()?.status === 'VALIDATED' && !(this.fac()?.payments ?? []).some(p => p.state !== 'NONE')));
  payLook = invoicePaymentLook;
  money = (a: number | null | undefined) => formatAmount(a);
  sv = factureStatusVisual;
  fmt = formatDate;
  ngOnInit(): void {
    const id = this.route.snapshot.paramMap.get('id');
    if (id) this.purchase.getFacture(id).subscribe(f => { this.fac.set(f); this.loading.set(false); });
  }
  openPay(): void {
    const f = this.fac(); if (!f) return;
    this.toPay.set({ id: f.id, reference: f.reference ?? null, supplierName: f.supplierName ?? null,
      leftToPay: f.balance?.leftToPay ?? 0 });
    this.payVisible.set(true);
  }
  refresh(): void {
    const f = this.fac(); if (!f) return;
    this.purchase.getFacture(f.id).subscribe(r => { if (r) this.fac.set(r); });
  }
  onDocPicked(docId: string): void {
    const f = this.fac(); if (!f) return;
    this.purchase.linkFactureDocument(f.id, docId).subscribe(ok => {
      if (ok) {
        this.msgs.add({ severity: 'success', summary: 'Justificatif lié', detail: 'Document rattaché à la facture.' });
        this.purchase.getFacture(f.id).subscribe(refreshed => { if (refreshed) this.fac.set(refreshed); });
      }
    });
  }

  // PHASE-B-DOC-VIEW — Ouvrir / Télécharger the linked justificatif (latest revision).
  onProofOutcome(o: OpenOutcome, verb: 'Ouverture' | 'Téléchargement'): void {
    if (o.kind === 'error') this.msgs.add({ severity: 'error', summary: verb + ' impossible', detail: o.message });
    else if (o.kind === 'downloaded' && o.reason === 'popup-blocked')
      this.msgs.add({ severity: 'info', summary: 'Fenêtre bloquée', detail: 'Le fichier a été téléchargé à la place.' });
  }
  openProof(): void {
    const f = this.fac(); if (!f?.documentId) return;
    this.documentService.openDocument(f.documentId, f.reference).subscribe(o => this.onProofOutcome(o, 'Ouverture'));
  }
  downloadProof(): void {
    const f = this.fac(); if (!f?.documentId) return;
    this.documentService.downloadDocument(f.documentId, f.reference).subscribe(o => this.onProofOutcome(o, 'Téléchargement'));
  }

  validate(): void {
    const f = this.fac(); if (!f) return;
    this.purchase.validateFacture(f.id).subscribe(updated => { if (updated) { this.fac.set(updated); this.msgs.add({ severity: 'success', summary: 'Facture validée' }); } });
  }
  cancel(): void {
    const f = this.fac(); if (!f) return;
    this.purchase.cancelFacture(f.id, 'Annulée').subscribe(updated => { if (updated) { this.fac.set(updated); this.msgs.add({ severity: 'info', summary: 'Facture annulée' }); } });
  }
}
