import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { Router, RouterLink, ActivatedRoute } from '@angular/router';
import { DocumentFileActionsComponent } from '@app/shared/document-file-actions.component'; // PHASE-B-DOC-ACTIONS
import { DialogModule } from 'primeng/dialog';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CostKeyCardComponent } from '@app/features/costs/cost-key-card.component';
import { AskService } from '@app/shared/ui/ask.service';
import { moneyText } from '@app/shared/ui/money.component';
import { localDay } from '@app/core/models/payable.model';
import { totalOf } from './order/order-line';
import { HistoryComponent } from '@app/shared/history/history.component';
import { MessageService } from 'primeng/api';
import { PurchaseService } from '@app/core/services/purchase.service';
import { DocumentService, OpenOutcome } from '@app/core/services/document.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { PurchaseOrder, bcStatusVisual } from '@app/core/models/stock.model';
import { formatDate } from '@app/core/models/cash.model';
import { RecordChainComponent } from '@app/shared/chain/record-chain.component';
import { OrderChecksComponent } from './order/order-checks.component';
import { OrderTableComponent } from './order/order-table.component';
import { RemindComponent } from '@app/features/letter/remind.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

@Component({
    selector: 'app-bc-detail',
    imports: [LoadingComponent, ButtonComponent, PageComponent, RemindComponent, RouterLink, RecordChainComponent, DialogModule, FormsModule, HistoryComponent,
        DocumentFileActionsComponent, CostKeyCardComponent, OrderChecksComponent, OrderTableComponent], // PHASE-B-DOC-ACTIONS
    template: `
    <section class="bc-detail">
      @if (bc()) {
        <hydra-page [title]="bc()!.number || bc()!.reference || 'Commande sans numéro'">
          <hydra-button action label="Commandes" icon="back" kind="quiet" link="/stock/commandes" />
          <div class="meta">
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
        </hydra-page>
        <app-record-chain style="margin-bottom: var(--hy-4)" kind="orders" [id]="bc()!.id" [version]="bc()" />
        <app-remind kind="SUPPLIER_ORDER" [id]="bc()!.id" [version]="bc()" />
        <div class="card">
          <div class="info-grid">
            <div class="info"><label>Date</label><span>{{ day(bc()?.orderedAt) }}</span></div>
            <div class="info"><label>Livraison prévue</label><span>{{ day(bc()?.expectedAt) }}</span></div>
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
          <app-order-table [order]="bc()!" />
          @if (bc()!.status === 'DRAFT') { <app-order-checks [order]="bc()!" [(reason)]="reason" [(ready)]="ready" /> }
          <div class="actions">
            @if (bc()?.status === 'DRAFT' && canMove()) {
              <hydra-button label="Confirmer" icon="approve" kind="main" [disabled]="!ready()" why="Écrivez le motif demandé, ou réglez ce qui bloque." (press)="confirm()" />
              <hydra-button label="Modifier" icon="sign" [link]="'/stock/commandes/' + bc()!.id + '/' + 'modifier'" />
              <hydra-button label="Annuler" icon="close" kind="quiet" (press)="cancel()" />
            }
            @if (bc()?.status === 'PENDING_APPROVAL') {
              <p class="visa-hint"><i class="pi pi-hourglass" aria-hidden="true"></i>
                En attente de visa (chef de projet, puis Direction). Suivez l'avancement dans « Mes actions ».</p>
              @if (cumulAbove(); as cumul) {
                <p class="visa-hint"><i class="pi pi-calculator" aria-hidden="true"></i>
                  Visa requis : cumul de {{ cumul }} TND sur 30 jours avec ce fournisseur.</p>
              }
              @if (canMove()) {
                <hydra-button label="Annuler" icon="close" kind="quiet" (press)="cancel()" />
              }
            }
            @if (bc()?.status === 'CONFIRMED' || bc()?.status === 'CLOSED') {
              <p class="visa-hint"><i class="pi pi-lock" aria-hidden="true"></i>
                Bon de commande validé : il ne change plus. En cas d'erreur, utilisez « Corriger ».</p>
            }
            @if (bc()?.status === 'CONFIRMED' && canReceive) {
              <hydra-button label="Réceptionner (BL)" icon="delivery" kind="main" [params]="{ bcId: bc()?.id ?? null }" link="/stock/receptions/new" />
            }
            @if (bc()?.status === 'CONFIRMED' && canMove()) {
              <hydra-button label="Corriger" icon="sign" (press)="correctVisible.set(true)" />
              <hydra-button label="Clôturer la commande" icon="private" (press)="closeVisible.set(true)" />
              <hydra-button label="Annuler" icon="close" kind="quiet" (press)="cancel()" />
            }
          </div>
        </div>
        <hydra-history kind="ORDER" [id]="bc()!.id" [mark]="bc()" />
      } @else if (loading()) {
        <hydra-loading shape="page" />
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
          <hydra-button label="Annuler" kind="quiet" (press)="correctVisible.set(false)" />
          <hydra-button label="Corriger" icon="sign" kind="main" [busy]="correcting()" [disabled]="!correctReason.trim()" why="Écrivez le motif." (press)="confirmCorrect()" />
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
          <hydra-button label="Annuler" kind="quiet" (press)="closeVisible.set(false)" />
          <hydra-button label="Clôturer" icon="private" kind="main" [busy]="closing()" (press)="confirmClose()" />
        </ng-template>
      </p-dialog>
    </section>
  `,
    styles: [`.bc-detail { max-width: 1000px; } app-remind { display: block; margin-bottom: var(--hy-4); }
    .meta { display: grid; gap: var(--hy-1); margin-bottom: var(--hy-4); }
    .meta p { margin: 0; color: var(--hy-ink-2); }
    .ref, .link-bc { margin: 2px 0 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); display: flex; align-items: center; gap: 6px; }
    .link-bc a { color: var(--hy-brand); font-weight: 600; }
    .reason-label { display: block; margin: var(--hy-3) 0 var(--hy-1); font-size: var(--hy-text-s); font-weight: 600; color: var(--hy-ink); }
    .reason { width: 100%; border: 1px solid var(--hy-line); border-radius: var(--hy-r-s); padding: var(--hy-2); font: inherit; }
    .visa-hint { display: flex; align-items: center; gap: var(--hy-2); margin: 0; color: var(--hy-wait); font-size: var(--hy-text); flex-basis: 100%; }
    .card { background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); padding: 22px; }
    .info-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(9em, 100%), 1fr)); gap: var(--hy-3); margin-bottom: var(--hy-4); }
    .info { min-width: 0; overflow-wrap: anywhere; display: flex; flex-direction: column; gap: 2px; }
    .info label { font-size: var(--hy-text-s); color: var(--hy-ink-2); text-transform: uppercase; letter-spacing: .04em; }
    .info span { font-size: var(--hy-text); font-weight: 600; }
    .notes { background: var(--hy-ground); border: 1px solid var(--hy-line); border-radius: var(--hy-r-s); padding: 10px var(--hy-3); margin-bottom: var(--hy-4); font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .notes i { color: var(--hy-ink-2); margin-right: 6px; }
    .actions { display: flex; flex-wrap: wrap; gap: var(--hy-2); border-top: 1px solid var(--hy-line); padding-top: 16px; }
    .doc-link { display: flex; align-items: center; gap: var(--hy-2); margin-bottom: var(--hy-4); padding: 10px var(--hy-3); background: var(--hy-ground); border: 1px solid var(--hy-line); border-radius: var(--hy-r-s); font-size: var(--hy-text); }
    .doc-link i { color: var(--hy-bad); }
    .doc-label { font-weight: 600; color: var(--hy-ink-2); margin-right: var(--hy-1); }
    .chip { display: inline-flex; align-items: center; gap: 5px; padding: 3px 10px; border-radius: 999px; font-size: var(--hy-text-s); font-weight: 700; background: var(--s); color: var(--c); }
    .close-hint { font-size: var(--hy-text); color: var(--hy-ink-2); line-height: 1.5; }
    .close-hint i { color: var(--hy-wait); margin-right: var(--hy-1); }
    .close-hint small { color: var(--hy-ink-2); }
  `]
})
export class BcDetailComponent implements OnInit {
  readonly day = formatDate;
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
  /** T103: what the company's checks say before « Confirmer ». */
  reason = signal('');
  ready = signal(true);
  loading = signal(true);
  canReceive = this.auth.can(PERM.STOCK_MOVE);
  canMove = computed(() => this.auth.can(PERM.PURCHASE_WRITE) || !!this.auth.me()?.isOwner);
  closeVisible = signal(false);
  sv = bcStatusVisual;

  // F8: « Corriger » opens the new draft on the same page, so the page follows the route parameter.
  private readonly asker = inject(AskService);
  private params = this.route.paramMap.pipe(takeUntilDestroyed());

  ngOnInit(): void {
    this.params.subscribe(p => {
      const id = p.get('id');
      if (!id) return;
      this.loading.set(true);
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
        detail: (bc.number ?? 'Le bon') + ' est annulé. Changez ce qui est faux, enregistrez, puis confirmez.' });
      void this.router.navigate(['/stock/commandes', created.id, 'modifier']);
    });
  }

  /** T318: what leaves is said once more before it is final. */
  async confirm(): Promise<void> {
    const bc = this.bc(); if (!bc) return;
    const total = totalOf((bc.lines ?? []).map(l => ({ qty: l.qtyOrdered, price: l.unitPrice ?? null })));
    const past = !!bc.expectedAt && bc.expectedAt.slice(0, 10) < localDay(new Date());
    if (!await this.asker.ask({ title: 'Confirmer cette commande ?', yes: 'Oui, confirmer', no: 'Pas encore', text: `${bc.supplierName || 'Sans fournisseur'}, ${bc.projectName ?? ''} : `
      + `${total == null ? 'total inconnu, une ligne n\'a pas de prix' : moneyText(total) + '\u00a0TND HT'}. ${past ? 'La livraison prévue le ' + formatDate(bc.expectedAt!) + ' est déjà passée. ' : ''}`
      + 'Une fois confirmée, la commande ne change plus.' })) return;
    this.purchase.confirmBc(bc.id, bc.edition, this.reason().trim() || null).subscribe(updated => { if (updated) { this.bc.set(updated); this.msgs.add(updated.status === 'PENDING_APPROVAL'
        ? { severity: 'info', summary: 'BC envoyé au visa', detail: 'Montant au-dessus du seuil : le chef de projet puis la Direction doivent le viser.' }
        : { severity: 'success', summary: 'BC confirmé' }); } });
  }

  closing = signal(false);

  confirmClose(): void {
    const bc = this.bc(); if (!bc) return;
    this.closing.set(true);
    this.purchase.closeBc(bc.id, undefined, undefined, bc.edition).subscribe(updated => {
      this.closing.set(false);
      this.closeVisible.set(false);
      if (updated) {
        this.bc.set(updated);
        this.msgs.add({ severity: 'success', summary: 'Commande clôturée', detail: 'Le bon de commande est maintenant clos.' });
      }
    });
  }

  async cancel(): Promise<void> {
    const bc = this.bc(); if (!bc) return;
    if (!await this.asker.ask({ title: 'Annuler cette commande ?', yes: 'Oui, annuler la commande', no: 'La garder', danger: true, text: `${bc.number ?? 'Le brouillon'}, ${bc.supplierName || 'sans fournisseur'} : elle ne pourra plus être confirmée ni reçue.` })) return;
    this.purchase.cancelBc(bc.id, 'Annulé depuis le détail', bc.edition).subscribe(updated => { if (updated) { this.bc.set(updated); this.msgs.add({ severity: 'info', summary: 'BC annulé' }); } });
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
