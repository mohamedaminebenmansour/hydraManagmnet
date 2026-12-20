import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { Router, RouterLink, ActivatedRoute } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { DocumentFileActionsComponent } from '@app/shared/document-file-actions.component'; // PHASE-B-DOC-ACTIONS
import { DialogModule } from 'primeng/dialog';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { TabsModule } from 'primeng/tabs';
import { CostKeyCardComponent } from '@app/features/costs/cost-key-card.component';
import { HistoryTimelineComponent } from '@app/shared/history-timeline.component';
import { HistoryEntry } from '@app/core/models/history.model';
import { MessageService } from 'primeng/api';
import { PurchaseService } from '@app/core/services/purchase.service';
import { DocumentService, OpenOutcome } from '@app/core/services/document.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { PurchaseOrder, bcStatusVisual } from '@app/core/models/stock.model';

@Component({
  selector: 'app-bc-detail',
  standalone: true,
  imports: [RouterLink, ButtonModule, DialogModule, FormsModule, TabsModule, HistoryTimelineComponent,
  DocumentFileActionsComponent, CostKeyCardComponent], // PHASE-B-DOC-ACTIONS
  template: `
    <section class="bc-detail">
      @if (bc()) {
        <header class="head">
          <div>
            <h1><i class="pi pi-shopping-cart" aria-hidden="true"></i> {{ bc()?.number || bc()?.reference || 'BC sans numéro' }}</h1>
            @if (bc()?.number && bc()?.reference) { <p class="ref">Réf. fournisseur : {{ bc()?.reference }}</p> }
            @if (!bc()?.number && bc()?.status === 'DRAFT') { <p class="ref">Le numéro sera donné à la validation.</p> }
            @if (bc()?.replacesId) {
              <p class="link-bc"><i class="pi pi-replay" aria-hidden="true"></i> Remplace
                <a [routerLink]="['/stock/commandes', bc()?.replacesId]">{{ bc()?.replacesNumber }}</a></p>
            }
            @if (bc()?.replacedById) {
              <p class="link-bc"><i class="pi pi-arrow-right" aria-hidden="true"></i> Remplacé par
                <a [routerLink]="['/stock/commandes', bc()?.replacedById]">{{ bc()?.replacedByNumber }}</a></p>
            }
            <p>{{ bc()?.projectName }} — <span class="chip" [style.--c]="sv(bc()!.status).color" [style.--s]="sv(bc()!.status).soft"><i class="pi" [class]="sv(bc()!.status).icon"></i> {{ sv(bc()!.status).label }}</span></p>
          </div>
          <a class="back" [routerLink]="'/stock/commandes'"><i class="pi pi-arrow-left"></i> Retour</a>
        </header>
        <p-tabs [value]="tab()" (valueChange)="openTab($event)">
          <p-tablist>
            <p-tab value="details"><i class="pi pi-file"></i> Détails</p-tab>
            <p-tab value="history"><i class="pi pi-history"></i> Historique</p-tab>
          </p-tablist>
          <p-tabpanels>
          <p-tabpanel value="details">
        <div class="card">
          <div class="info-grid">
            <div class="info"><label>Date</label><span>{{ bc()?.orderedAt || '—' }}</span></div>
            <div class="info"><label>Livraison prévue</label><span>{{ bc()?.expectedAt || '—' }}</span></div>
            <div class="info"><label>Fournisseur</label><span>{{ bc()?.supplierName || '—' }}</span></div>
            <div class="info"><label>Lignes</label><span>{{ bc()?.lineCount ?? 0 }}</span></div>
          </div>
          @if (bc()?.notes) { <div class="notes"><i class="pi pi-info-circle"></i> {{ bc()?.notes }}</div> }
          @if (bc()?.documentId) {
            <div class="doc-link">
              <i class="pi pi-file-pdf"></i>
              <span class="doc-label">BC numérisé</span>
              <!-- PHASE-B-DOC-ACTIONS: shared Ouvrir/Télécharger -->
              <app-document-file-actions [documentId]="bc()?.documentId" [autoLoadLatest]="true" />
            </div>
          }
          @if (bc()!.status !== 'CANCELLED') { <app-cost-key-card kind="BC" [docId]="bc()!.id" /> }
          <table class="lines-table">
            <thead><tr><th>Article</th><th class="num">Qté</th><th>Unité</th></tr></thead>
            <tbody>
              @for (line of bc()?.lines ?? []; track line.id) {
                <tr><td>{{ line.itemName || '—' }}</td><td class="num">{{ line.qtyOrdered }}</td><td>{{ line.uom }}</td></tr>
              }
            </tbody>
          </table>
          <div class="actions">
            @if (bc()?.status === 'DRAFT' && canMove()) {
              <button pButton label="Confirmer" icon="pi pi-check" severity="success" (click)="confirm()"></button>
              <button pButton label="Annuler" icon="pi pi-times" severity="danger" [text]="true" (click)="cancel()"></button>
            }
            @if (bc()?.status === 'PENDING_APPROVAL') {
              <p class="visa-hint"><i class="pi pi-hourglass" aria-hidden="true"></i>
                En attente de visa (chef de projet, puis Direction). Suivez l'avancement dans l'onglet Historique ou dans « Mes actions ».</p>
              @if (cumulAbove(); as cumul) {
                <p class="visa-hint"><i class="pi pi-calculator" aria-hidden="true"></i>
                  Visa requis : cumul de {{ cumul }} TND sur 30 jours avec ce fournisseur.</p>
              }
              @if (canMove()) {
                <button pButton label="Annuler" icon="pi pi-times" severity="danger" [text]="true" (click)="cancel()"></button>
              }
            }
            @if (bc()?.status === 'CONFIRMED' || bc()?.status === 'CLOSED') {
              <p class="visa-hint"><i class="pi pi-lock" aria-hidden="true"></i>
                Bon de commande validé : il ne change plus. En cas d'erreur, utilisez « Corriger ».</p>
            }
            @if (bc()?.status === 'CONFIRMED' && canReceive) {
              <button pButton label="Réceptionner (BL)" icon="pi pi-truck" severity="info" routerLink="/stock/receptions/new" [queryParams]="{ bcId: bc()?.id }"></button>
            }
            @if (bc()?.status === 'CONFIRMED' && canMove()) {
              <button pButton label="Corriger" icon="pi pi-pencil" severity="secondary" [outlined]="true" (click)="correctVisible.set(true)"></button>
              <button pButton label="Clôturer la commande" icon="pi pi-lock" severity="warn" (click)="closeVisible.set(true)"></button>
              <button pButton label="Annuler" icon="pi pi-times" severity="danger" [text]="true" (click)="cancel()"></button>
            }
          </div>
        </div>
          </p-tabpanel>
          <p-tabpanel value="history">
            <div class="card">
              <app-history-timeline [entries]="history()" [loading]="historyLoading()" [error]="historyError()" (retry)="loadHistory()" />
            </div>
          </p-tabpanel>
          </p-tabpanels>
        </p-tabs>
      } @else if (loading()) {
        <div class="loading"><i class="pi pi-spin pi-spinner"></i> Chargement…</div>
      }
      <p-dialog header="Corriger le bon de commande" [(visible)]="correctVisible" [modal]="true" [style]="{ width: '460px' }">
        <div class="close-hint">
          <i class="pi pi-info-circle" aria-hidden="true"></i>
          {{ bc()?.number }} sera annulé et un nouveau brouillon, avec les mêmes lignes, le remplacera.
          Le nouveau bon recevra son propre numéro à la validation.
        </div>
        <label class="reason-label" for="correct-reason">Motif de la correction (obligatoire)</label>
        <textarea id="correct-reason" class="reason" rows="3" [(ngModel)]="correctReason"></textarea>
        <ng-template pTemplate="footer">
          <p-button label="Annuler" [text]="true" (onClick)="correctVisible.set(false)" />
          <p-button label="Corriger" icon="pi pi-pencil" [disabled]="!correctReason.trim()" [loading]="correcting()" (onClick)="confirmCorrect()" />
        </ng-template>
      </p-dialog>
      <p-dialog header="Clôturer la commande" [(visible)]="closeVisible" [modal]="true" [style]="{ width: '420px' }">
        <div class="close-hint">
          <i class="pi pi-info-circle"></i>
          Cette action est définitive. La commande sera marquée comme clôturée.
          <br><br>
          <small>Tous les lignes doivent être conformes (MATCHED). Sinon, la clôture sera refusée.</small>
        </div>
        <ng-template pTemplate="footer">
          <p-button label="Annuler" [text]="true" (onClick)="closeVisible.set(false)" />
          <p-button label="Clôturer" icon="pi pi-lock" severity="warn" [loading]="closing()" (onClick)="confirmClose()" />
        </ng-template>
      </p-dialog>
    </section>
  `,
  styles: [`.bc-detail { max-width: 800px; }
    .ref, .link-bc { margin: 2px 0 0; color: #64748b; font-size: 13px; display: flex; align-items: center; gap: 6px; }
    .link-bc a { color: #2563eb; font-weight: 600; }
    .reason-label { display: block; margin: 12px 0 4px; font-size: 13px; font-weight: 600; color: #334155; }
    .reason { width: 100%; border: 1px solid #cbd5e1; border-radius: 6px; padding: 8px; font: inherit; }
    .visa-hint { display: flex; align-items: center; gap: 8px; margin: 0; color: #b45309; font-size: 14px; flex-basis: 100%; }
    .head { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 16px; }
    .head h1 { margin: 0 0 4px; font-size: 22px; font-weight: 800; display: flex; align-items: center; gap: 10px; }
    .head h1 i { color: #2563eb; }
    .head p { margin: 0; color: #64748b; font-size: 14px; }
    .back { color: #475569; text-decoration: none; font-size: 13px; font-weight: 600; display: inline-flex; align-items: center; gap: 6px; }
    .card { background: #fff; border: 1px solid #e2e8f0; border-radius: 14px; padding: 22px; }
    .info-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; margin-bottom: 16px; }
    .info { display: flex; flex-direction: column; gap: 2px; }
    .info label { font-size: 12px; color: #94a3b8; text-transform: uppercase; letter-spacing: .04em; }
    .info span { font-size: 14px; font-weight: 600; }
    .notes { background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 8px; padding: 10px 12px; margin-bottom: 16px; font-size: 13px; color: #475569; }
    .notes i { color: #94a3b8; margin-right: 6px; }
    .lines-table { width: 100%; border-collapse: collapse; font-size: 14px; margin-bottom: 16px; }
    .lines-table th { background: #f8fafc; color: #64748b; font-weight: 600; font-size: 12px; text-transform: uppercase; text-align: left; padding: 10px 12px; border-bottom: 1px solid #e2e8f0; }
    .lines-table th.num { text-align: right; }
    .lines-table td { padding: 10px 12px; border-bottom: 1px solid #f1f5f9; }
    .lines-table td.num { text-align: right; font-variant-numeric: tabular-nums; }
    .actions { display: flex; gap: 8px; border-top: 1px solid #e2e8f0; padding-top: 16px; }
    .doc-link { display: flex; align-items: center; gap: 8px; margin-bottom: 16px; padding: 10px 12px; background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 8px; font-size: 14px; }
    .doc-link i { color: #dc2626; }
    .doc-label { font-weight: 600; color: #475569; margin-right: 4px; }
    .chip { display: inline-flex; align-items: center; gap: 5px; padding: 3px 10px; border-radius: 999px; font-size: 12px; font-weight: 700; background: var(--s); color: var(--c); }
    .loading { text-align: center; padding: 40px; color: #64748b; }
    .close-hint { font-size: 14px; color: #475569; line-height: 1.5; }
    .close-hint i { color: #d97706; margin-right: 4px; }
    .close-hint small { color: #94a3b8; }
  `]
})
export class BcDetailComponent implements OnInit {
  private purchase = inject(PurchaseService);
  private documentService = inject(DocumentService); // PHASE-B-DOC-VIEW
  private auth = inject(AuthService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private msgs = inject(MessageService);

  bc = signal<PurchaseOrder | null>(null);
  /** V1.0 (D138): the 30-day total, shown only when other BCs of this supplier are added to this one. */
  cumulAbove(): string | null {
    const b = this.bc();
    if (!b || b.approvalCumul == null) return null;
    const own = (b.lines ?? []).reduce((t, l) => t + (l.qtyOrdered ?? 0) * (l.unitPrice ?? 0), 0);
    return b.approvalCumul > own + 0.0005
      ? b.approvalCumul.toLocaleString('fr-FR', { minimumFractionDigits: 3, maximumFractionDigits: 3 })
      : null;
  }
  loading = signal(true);
  canReceive = this.auth.can(PERM.STOCK_MOVE);
  canMove = computed(() => this.auth.can(PERM.PURCHASE_WRITE) || !!this.auth.me()?.isOwner);
  closeVisible = signal(false);
  sv = bcStatusVisual;

  // F3 — « Historique » tab, loaded the first time it is opened (and again after each action).
  tab = signal<string | number>('details');
  history = signal<HistoryEntry[]>([]);
  historyLoading = signal(false);
  historyError = signal(false);
  private historyLoaded = false;

  openTab(value: string | number | undefined): void {
    this.tab.set(value ?? 'details');
    if (value === 'history' && !this.historyLoaded) this.loadHistory();
  }

  loadHistory(): void {
    const bc = this.bc(); if (!bc) return;
    this.historyLoading.set(true);
    this.historyError.set(false);
    this.purchase.getBcHistory(bc.id).subscribe({
      next: h => { this.history.set(h); this.historyLoading.set(false); this.historyLoaded = true; },
      error: () => { this.historyLoading.set(false); this.historyError.set(true); }
    });
  }

  // F8: « Corriger » opens the new draft on the same page, so the page follows the route parameter.
  private params = this.route.paramMap.pipe(takeUntilDestroyed());

  ngOnInit(): void {
    this.params.subscribe(p => {
      const id = p.get('id');
      if (!id) return;
      this.loading.set(true);
      this.historyLoaded = false;
      this.tab.set('details');
      this.purchase.getBc(id).subscribe(bc => { this.bc.set(bc); this.loading.set(false); });
    });
  }

  correctVisible = signal(false);
  correcting = signal(false);
  correctReason = '';

  confirmCorrect(): void {
    const bc = this.bc(); if (!bc || !this.correctReason.trim()) return;
    this.correcting.set(true);
    this.purchase.correctBc(bc.id, this.correctReason.trim()).subscribe(created => {
      this.correcting.set(false);
      if (!created) return;
      this.correctVisible.set(false);
      this.correctReason = '';
      this.msgs.add({ severity: 'success', summary: 'Nouveau brouillon créé',
        detail: (bc.number ?? 'Le bon') + ' est annulé. Vérifiez puis confirmez le brouillon qui le remplace.' });
      void this.router.navigate(['/stock/commandes', created.id]);
    });
  }

  confirm(): void {
    const bc = this.bc(); if (!bc) return;
    this.purchase.confirmBc(bc.id).subscribe(updated => { if (updated) { this.bc.set(updated); this.historyLoaded = false; this.msgs.add(updated.status === 'PENDING_APPROVAL'
        ? { severity: 'info', summary: 'BC envoyé au visa', detail: 'Montant au-dessus du seuil : le chef de projet puis la Direction doivent le viser.' }
        : { severity: 'success', summary: 'BC confirmé' }); } });
  }

  closing = signal(false);

  confirmClose(): void {
    const bc = this.bc(); if (!bc) return;
    this.closing.set(true);
    this.purchase.closeBc(bc.id).subscribe(updated => {
      this.closing.set(false);
      this.closeVisible.set(false);
      if (updated) {
        this.bc.set(updated); this.historyLoaded = false;
        this.msgs.add({ severity: 'success', summary: 'Commande clôturée', detail: 'Le bon de commande est maintenant clos.' });
      }
    });
  }

  cancel(): void {
    const bc = this.bc(); if (!bc) return;
    this.purchase.cancelBc(bc.id, 'Annulé depuis le détail').subscribe(updated => { if (updated) { this.bc.set(updated); this.historyLoaded = false; this.msgs.add({ severity: 'info', summary: 'BC annulé' }); } });
  }


  // PHASE-B-DOC-VIEW — Ouvrir / Télécharger the linked BC document (latest revision).
  onProofOutcome(o: OpenOutcome, verb: 'Ouverture' | 'Téléchargement'): void {
    if (o.kind === 'error') this.msgs.add({ severity: 'error', summary: verb + ' impossible', detail: o.message });
    else if (o.kind === 'downloaded' && o.reason === 'popup-blocked')
      this.msgs.add({ severity: 'info', summary: 'Fenêtre bloquée', detail: 'Le fichier a été téléchargé à la place.' });
  }
  openProof(): void {
    const bc = this.bc(); if (!bc?.documentId) return;
    this.documentService.openDocument(bc.documentId, bc.reference).subscribe(o => this.onProofOutcome(o, 'Ouverture'));
  }
  downloadProof(): void {
    const bc = this.bc(); if (!bc?.documentId) return;
    this.documentService.downloadDocument(bc.documentId, bc.reference).subscribe(o => this.onProofOutcome(o, 'Téléchargement'));
  }
}
