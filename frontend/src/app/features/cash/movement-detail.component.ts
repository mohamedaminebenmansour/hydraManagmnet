import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { finalize } from 'rxjs';
import { PaymentRibComponent } from './rib/payment-rib.component';
import { DialogModule } from 'primeng/dialog';
import { InputTextModule } from 'primeng/inputtext';
import { TextareaModule } from 'primeng/textarea';
import { InputNumberModule } from 'primeng/inputnumber';
import { MessageService } from 'primeng/api';
import { MachinePaperCardComponent } from '@app/features/machine/machine-paper-card.component';
import { CostKeyCardComponent } from '@app/features/costs/cost-key-card.component';
import { VoucherCardComponent } from './voucher/voucher-card.component';
import { PaymentSourceComponent } from './source/payment-source.component';
import { PaymentWithholdingComponent } from './withholding/payment-withholding.component';
import { BankSeenComponent } from './bank/bank-seen.component';
import { CashService } from '@app/core/services/cash.service';
import { DocumentService, OpenOutcome } from '@app/core/services/document.service';
import { HistoryComponent } from '@app/shared/history/history.component';
import { DocumentFileActionsComponent } from '@app/shared/document-file-actions.component'; // PHASE-B-DOC-ACTIONS
import { AskService } from '@app/shared/ui/ask.service';
import { serverMessage } from '@app/core/services/bank.service';
import { DraftExtra, OperationApi } from './operation/operation.api';
import { DraftPostComponent } from './operation/draft-post.component';
import { PartyService } from '@app/core/services/party.service';
import { ProcessService } from '@app/core/services/process.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { ProcessTimeline } from '@app/core/models/process.model';
import { RecordChainComponent } from '@app/shared/chain/record-chain.component';
import {
  CashMovement, MovementTimeline, formatAmount, formatDate, movementTypeVisual, movementStatusVisual, movementPending,
  timelineActionVisual, parseTimelineDetails,
  REJECTED_VISUAL, movementRejected, moneyKindLabel,
} from '@app/core/models/cash.model';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/**
 * /tresorerie/operations/:id : all fields + status chip + audit timeline (B6, GET /timeline).
 * DRAFT (no process) IN/TRANSFER → Valider (poster, CASH_POST) + Modifier; its author above the limit: why another person validates (T126)
 * DRAFT (no process) OUT → NO direct post (B5): payments must go through the
 *   approval workflow — « Compléter et envoyer » opens the form on this draft (T21)
 * DRAFT (process en cours) → "En attente" chip, no action buttons
 * DRAFT (process rejeté)  → "Rejeté" chip (TASK 4) + resubmission shortcut
 * POSTED → Annuler (CASH_VOID) with required reason dialog
 * VOID   → read-only
 */
@Component({
    selector: 'app-movement-detail',
    imports: [LoadingComponent, ButtonComponent, MachinePaperCardComponent, HistoryComponent, RecordChainComponent, BankSeenComponent, DialogModule, InputTextModule, InputNumberModule, TextareaModule, FormsModule, RouterLink,
        DocumentFileActionsComponent, DraftPostComponent, PaymentRibComponent, PaymentSourceComponent, PaymentWithholdingComponent, CostKeyCardComponent, VoucherCardComponent], // PHASE-B-DOC-ACTIONS
    styleUrl: './movement-detail.component.scss',
    templateUrl: './movement-detail.component.html'
})
export class MovementDetailComponent implements OnInit {
  private route = inject(ActivatedRoute);
  private documentService = inject(DocumentService); // PHASE-B-DOC-VIEW
  private router = inject(Router);
  private cashService = inject(CashService);
  private partyService = inject(PartyService);
  private processService = inject(ProcessService);
  private msgs = inject(MessageService);
  private asker = inject(AskService);
  private auth = inject(AuthService);

  movement = signal<CashMovement | null>(null);
  timeline = signal<MovementTimeline | null>(null);
  processTimeline = signal<ProcessTimeline | null>(null);
  voidReason = '';
  loading = signal(true);
  acting = signal(false);
  voidVisible = false;
  reverseVisible = false;
  reverseReason = '';
  /** T459: the wrong payment is reversed, then its form opens with its values. */
  correcting = false;
  partialVisible = false;
  partialAmount: number | null = null;
  partialNote = '';
  kindLabel = moneyKindLabel;

  // Permission gates (route only requires CASH_READ — actions re-checked here)
  canDraft = this.auth.can(PERM.CASH_DRAFT);
  canPost = this.auth.can(PERM.CASH_POST);
  canVoid = this.auth.can(PERM.CASH_VOID);
  canSubmit = this.auth.can(PERM.CASH_SUBMIT);
  /** What this person may do with a draft or a waiting request, and why it was refused. */
  extra = signal<DraftExtra | null>(null);
  asking = signal(false);
  private operations = inject(OperationApi);
  canReadDocs = this.auth.can(PERM.DOCUMENT_READ);

  // Template helpers
  tv = movementTypeVisual;
  sv = movementStatusVisual;
  pd = movementPending;
  tav = timelineActionVisual;
  fmt = (a: number) => formatAmount(a);
  formatDate = formatDate;

  /**
   * Status chip for the hero (TASK 4 — complete French chip set):
   * Brouillon | En attente | Comptabilisé | Rejeté | Annulé.
   * "Rejeté" = DRAFT whose approval timeline contains a rejection event.
   */
  chip(m: CashMovement) {
    if (movementRejected(m, this.timeline()?.events)) return REJECTED_VISUAL;
    return movementStatusVisual(m.reversedById ? 'VOID' : m.status, movementPending(m)); // reversed: the books keep it, the reader sees « Annulé »
  }

  /** True when the movement's approval was rejected (drives the action note). */
  isRejected(): boolean {
    const m = this.movement();
    return !!m && movementRejected(m, this.timeline()?.events);
  }

  /**
   * TASK 6 — the attached proof document (movement read model first; the
   * timeline snapshot is the fallback while the page loads).
   */
  materialWarnings = signal<string[]>([]);
  bcId = computed(() => this.movement()?.bcId ?? null);

  proofDocumentId(): string | null {
    return this.movement()?.documentId ?? this.timeline()?.documentId ?? null;
  }

  proofDocumentName(): string {
    return this.movement()?.documentName ?? this.timeline()?.documentName ?? 'Pièce jointe';
  }

  /**
   * TASK 6 — small badge separating the three timeline sources
   * (cash_movement = opération itself, process_instance/process_step = validation).
   */
  sourceBadge(ev: { source?: string | null }): { label: string; color: string } | null {
    switch (String(ev.source ?? '')) {
      case 'process_instance': return { label: 'Validation', color: 'var(--hy-brand)' };
      case 'process_step':     return { label: 'Étape', color: 'var(--hy-brand)' };
      default: return null; // 'cash_movement' rows need no badge
    }
  }

  /** Timeline event timestamp — date + time (fr-FR). */
  fmtDateTime(iso: string | null | undefined): string {
    if (!iso) return '—';
    const d = new Date(iso);
    if (isNaN(d.getTime())) return iso;
    return d.toLocaleString('fr-FR', {
      day: '2-digit', month: '2-digit', year: 'numeric',
      hour: '2-digit', minute: '2-digit'
    });
  }

  /** Human-readable note extracted from the event details JSON (reason, title, reference…). */
  eventNote(ev: { details?: string | null }): string | null {
    const d = parseTimelineDetails(ev.details);
    if (!d) return null;
    for (const key of ['reason', 'title', 'reference', 'label', 'stepName']) {
      const v = d[key];
      if (typeof v === 'string' && v.trim()) return v.trim();
    }
    return null;
  }

  private id = '';

  ngOnInit(): void {
    this.id = this.route.snapshot.paramMap.get('id') ?? '';
    this.load();
  }

  load(): void {
    if (!this.id) {
      this.loading.set(false);
      return;
    }
    this.cashService.getMovement(this.id).subscribe(m => {
      this.movement.set(m);
      // Part 4.2 — extract material warnings from detail response
      this.materialWarnings.set(m?.materialWarnings ?? []);
      this.voidReason = '';
      this.loading.set(false);
      this.extra.set(null);
      if (m?.status === 'DRAFT' && this.canDraft) {
        this.asking.set(true);
        this.operations.draft(m.id).pipe(finalize(() => this.asking.set(false))).subscribe({ next: d => this.extra.set(d), error: () => {} });
      }
      // If the movement has a linked process, fetch the process timeline
      // to show the step strip (visual progress: done / current / waiting).
      if (m?.processInstanceId) {
        this.processService.getTimeline(m.processInstanceId).subscribe(pt => {
          this.processTimeline.set(pt);
        });
      }
    });
    // B6 — audit timeline (independent from the movement fetch)
    this.cashService.getTimeline(this.id).subscribe(t => this.timeline.set(t));
    this.partyService.loadParties().subscribe();
    this.cashService.loadPots().subscribe();
  }

  /** The request leaves the lists of the approvers and is a draft again: correct it, send it again, or give it up. */
  async takeBack(instance: string): Promise<void> {
    if (!await this.asker.ask({ title: 'Reprendre cette demande ?', text: "Elle n'attend plus de validation. Vous pourrez la corriger et la renvoyer, ou l'abandonner.", yes: 'Reprendre' })) return;
    this.acting.set(true);
    this.processService.cancel(instance, "Reprise par son auteur").subscribe({
      next: () => { this.acting.set(false); this.msgs.add({ severity: 'success', summary: 'Demande reprise', detail: 'Corrigez-la puis renvoyez-la, ou abandonnez-la.' }); this.load(); },
      error: () => { this.acting.set(false); this.load(); }, // the service already said why
    });
  }

  /** T21: a draft nobody needs, or a refused request, leaves the lists and stays in the history. */
  async giveUp(): Promise<void> {
    if (!await this.asker.ask({ title: 'Abandonner cette opération ?', text: "Elle reste dans l'historique, comme annulée. Aucun argent ne bouge.", yes: 'Abandonner', danger: true })) return;
    this.acting.set(true);
    this.operations.cancel(this.id, null).subscribe({
      next: () => { this.acting.set(false); this.msgs.add({ severity: 'success', summary: 'Opération abandonnée' }); this.load(); },
      error: err => { this.acting.set(false); this.msgs.add({ severity: 'error', summary: 'Impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }

  potName(id: string | null | undefined): string {
    if (!id) return '';
    return this.cashService.potById(id)?.name ?? '';
  }

  partyName(id: string | null | undefined): string {
    if (!id) return '';
    return this.partyService.partyById(id)?.name ?? '';
  }

  post(): void {
    this.acting.set(true);
    this.cashService.postMovement(this.id).subscribe(res => {
      this.acting.set(false);
      if (res) {
        this.msgs.add({ severity: 'success', summary: 'Opération comptabilisée',
          detail: 'Le solde de la caisse est à jour.' });
        this.cashService.invalidatePots();
        this.load();
      }
    });
  }

  /** Open another movement (the link « Contre-passe » / « Contre-passée par ») in this same page. */
  open(id: string | null | undefined): void {
    if (!id) return;
    this.router.navigate(['/tresorerie/operations', id]).then(() => {
      this.id = id;
      this.load();
    });
  }

  showPartialDialog(m: CashMovement): void {
    this.partialAmount = m.amount;
    this.partialNote = '';
    this.partialVisible = true;
  }

  confirmReceived(amount: number | null): void {
    this.acting.set(true);
    const note = amount != null ? (this.partialNote.trim() || null) : null;
    this.cashService.confirmReceipt(this.id, amount, note).subscribe(m => {
      this.acting.set(false);
      if (m) {
        this.msgs.add({ severity: 'success', summary: 'Réception enregistrée',
          detail: 'Le solde de la caisse est à jour.' });
        this.partialVisible = false;
        this.cashService.invalidatePots();
        this.load();
      }
    });
  }

  showReverseDialog(correcting = false): void {
    this.correcting = correcting;
    this.reverseReason = '';
    this.reverseVisible = true;
  }

  confirmReverse(): void {
    const reason = this.reverseReason.trim();
    if (!reason) return;
    this.acting.set(true);
    this.cashService.reverseMovement(this.id, reason).subscribe(rev => {
      this.acting.set(false);
      if (rev) {
        this.msgs.add({ severity: 'success', summary: 'Opération contre-passée',
          detail: rev.number ? 'Correction ' + rev.number + ' créée.' : 'Correction créée.' });
        this.reverseVisible = false;
        this.cashService.invalidatePots();
        if (this.correcting) { this.load(); void this.router.navigate(['/tresorerie/operations/new'], { queryParams: { redo: this.id } }); }
        else this.open(rev.id);
      }
    });
  }

  showVoidDialog(): void {
    this.voidReason = '';
    this.voidVisible = true;
  }

  confirmVoid(): void {
    const reason = this.voidReason.trim();
    if (!reason) return;
    this.acting.set(true);
    this.cashService.voidMovement(this.id, reason).subscribe(m => {
      this.acting.set(false);
      if (m) {
        this.msgs.add({ severity: 'warn', summary: 'Opération annulée',
          detail: 'Elle est ignorée dans le calcul du solde.' });
        this.voidVisible = false;
        this.cashService.invalidatePots();
        this.load();
      }
    });
  }


  // PHASE-B-DOC-VIEW — Ouvrir / Télécharger the proof document (latest revision).
  onProofOutcome(o: OpenOutcome, verb: 'Ouverture' | 'Téléchargement'): void {
    if (o.kind === 'error') this.msgs.add({ severity: 'error', summary: verb + ' impossible', detail: o.message });
    else if (o.kind === 'downloaded' && o.reason === 'popup-blocked')
      this.msgs.add({ severity: 'info', summary: 'Fenêtre bloquée', detail: 'Le fichier a été téléchargé à la place.' });
  }
  openProof(): void {
    const id = this.proofDocumentId(); if (!id) return;
    this.documentService.openDocument(id, this.proofDocumentName()).subscribe(o => this.onProofOutcome(o, 'Ouverture'));
  }
  downloadProof(): void {
    const id = this.proofDocumentId(); if (!id) return;
    this.documentService.downloadDocument(id, this.proofDocumentName()).subscribe(o => this.onProofOutcome(o, 'Téléchargement'));
  }
}
