import { Component, OnInit, inject, signal, computed } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { DialogModule } from 'primeng/dialog';
import { TextareaModule } from 'primeng/textarea';
import { MessageService } from 'primeng/api';
import { VoucherCardComponent } from '@app/features/cash/voucher/voucher-card.component';
import { PaymentWithholdingComponent } from '@app/features/cash/withholding/payment-withholding.component';
import { PaymentRibComponent } from '@app/features/cash/rib/payment-rib.component';
import { PaidWorkComponent } from '@app/shared/proof/paid-work.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { serverCode } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ProcessService } from '@app/core/services/process.service';
import { AuthService } from '@app/core/auth.service';
import {
  ApprovalDesk,
  roleLabel,
} from '@app/core/models/process.model';
import {
  PAYMENT_MODE_LABEL, PAYMENT_MODE_ICON, NATURE_LABEL,
  formatAmount, formatDate,
} from '@app/core/models/cash.model';

/**
 * ApprovalDeskComponent — /processus/etapes/:stepInstanceId/validation
 *
 * The "real validation screen" (TASK 2). An approver opens a dossier and
 * sees the full truth before deciding:
 *   - Header: Projet | Tiers | big "À payer: X TND"
 *   - Band: Demandé / À payer / Écart + motif (warning color if variance)
 *   - Meta chips: Mode, Bon, Nature, Date, Caisse
 *   - Document block: name + "Ouvrir" button (links to document detail)
 *   - If no document + requiresAttachment: strong warning + disable Approuver
 *   - Timeline mini: previous steps DONE with who/when
 *   - Actions: Approuver | Rejeter (dialog, comment required on reject)
 *
 * Calls the approval-desk API ONCE per open (single round-trip, no N+1).
 * On success: toast + navigate back to Mes tâches.
 */
@Component({
    selector: 'app-approval-desk',
    imports: [FieldComponent, 
        FormsModule, RouterLink,
        DialogModule, TextareaModule, PaymentRibComponent, PaymentWithholdingComponent, PaidWorkComponent, VoucherCardComponent,
        PageComponent, ButtonComponent, StatusComponent, LoadingComponent, EmptyComponent,
    ],
    styleUrl: './approval-desk.component.scss',
    template: `
    <hydra-page class="desk" title="Dossier de validation" [sub]="desk()?.currentStepName ?? ''">
      <hydra-button action kind="quiet" icon="back" label="Mes actions" link="/mes-actions" />

      @if (loading()) {
        <hydra-loading />
      } @else if (desk()) {
        @let d = desk()!;

        <!-- What is paid, to whom, for which project; and whose turn it is -->
        <header class="card what">
          <div class="who">
            <strong>{{ d.partyName || d.movementLabel || 'Paiement sans libellé' }}</strong>
            @if (d.partyName) { <span>{{ d.movementLabel || 'Paiement sans libellé' }}</span> }
            <span>{{ d.projectName || 'Projet inconnu' }}@if (d.partyType === 'SUB') { · sous-traitant } @if (d.partyType === 'SUPPLIER') { · fournisseur }</span>
          </div>
          <div class="amount"><span>À payer</span><strong>{{ fmt(d.assessedAmount) }}</strong></div>
          <div class="turn">
            @if (d.canComplete) { <hydra-status tone="wait" label="À votre action" /> } @else { <hydra-status tone="off" icon="read" label="Lecture seule" /> }
            <span>{{ roleLabel(d.currentStepRole) }}@if (d.assigneeName) { · {{ d.assigneeName }} }</span>
            <span>{{ statusLabel(d.movementStatus) }}</span>
            @if (d.movementId) { <a [routerLink]="['/tresorerie/operations', d.movementId]">Fiche mouvement complète</a> }
          </div>
        </header>

        @if (d.movementId && d.partyType === 'SUB') { <app-paid-work [movementId]="d.movementId" /> }
        @if (d.movementId) { <app-payment-withholding [movementId]="d.movementId" /> }
        @if (d.movementId) { <app-voucher-card [movementId]="d.movementId" /> }
        @if (d.movementId) { <app-payment-rib [movementId]="d.movementId" /> }

        <!-- ── BAND: Demandé / À payer / Écart + motif ── -->
        <section class="desk-amounts">
          <div class="amt-card">
            <div class="amt-label">Montant demandé</div>
            <div class="amt-value">{{ fmt(d.claimedAmount) }}</div>
          </div>
          <div class="amt-card amt-pay">
            <div class="amt-label">À payer</div>
            <div class="amt-value">{{ fmt(d.assessedAmount) }}</div>
          </div>
          <div class="amt-card" [class.amt-variance]="hasVariance(d)">
            <div class="amt-label">
              Écart
              @if (hasVariance(d)) { <i class="pi pi-exclamation-triangle"></i> }
            </div>
            <div class="amt-value" [class.variance-text]="hasVariance(d)">
              {{ varianceText(d) }}
            </div>
            @if (d.varianceReason) {
              <div class="amt-reason">{{ d.varianceReason }}</div>
            }
          </div>
        </section>

        @if (d.said.length) {
          <section class="said" aria-label="Ce que HYDRA a signalé">
            <strong><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> HYDRA a signalé avant l'envoi</strong>
            @for (t of d.said; track $index) { <p>{{ t }}</p> }
          </section>
        }

        <section class="desk-meta">
          <span><i class="pi" [class]="modeIcon(d.paymentMode)" aria-hidden="true"></i>{{ modeLabel(d.paymentMode) }}</span>
          @if (d.voucherNo) { <span><i class="pi pi-ticket" aria-hidden="true"></i>N° du bon papier : {{ d.voucherNo }}</span> }
          @if (d.nature) { <span><i class="pi pi-tag" aria-hidden="true"></i>{{ natureLabel(d.nature) }}</span> }
          <span><i class="pi pi-calendar" aria-hidden="true"></i>{{ formatDate(d.movementDate) }}</span>
          @if (d.fromPotName) { <span><i class="pi pi-building" aria-hidden="true"></i>{{ d.fromPotName }}</span> }
          @if (d.paymentRef) { <span><i class="pi pi-file" aria-hidden="true"></i>Réf : {{ d.paymentRef }}</span> }
        </section>

        <!-- ── DOCUMENT BLOCK ── -->
        <section class="desk-doc">
          <header class="dd-head">
            <h2><i class="pi pi-paperclip"></i> Pièce justificative</h2>
            @if (d.requiresAttachment && !d.hasAttachment) {
              <span class="dd-warn"><i class="pi pi-exclamation-triangle"></i> Requise</span>
            }
          </header>
          @if (d.documentId && d.documentName) {
            <div class="dd-attached">
              <i class="pi pi-file-pdf"></i>
              <span class="dd-name" [title]="d.documentName">{{ d.documentName }}</span>
              <a [routerLink]="['/documents', d.documentId]" class="dd-open">
                <i class="pi pi-external-link"></i> Ouvrir
              </a>
            </div>
          } @else {
            <div class="dd-missing" [class.dd-required]="d.requiresAttachment">
              <i class="pi" [class]="d.requiresAttachment ? 'pi-exclamation-triangle' : 'pi-info-circle'"></i>
              <span>
                @if (d.requiresAttachment) {
                  <strong>Pièce justificative requise</strong> — joignez la facture / le bon
                  de livraison sur le mouvement avant d'approuver.
                } @else {
                  Aucune pièce jointe sur ce paiement.
                }
              </span>
            </div>
          }
        </section>

        <!-- ── MINI TIMELINE ── -->
        @if (d.steps.length > 0) {
          <section class="desk-timeline">
            <header class="dt-head">
              <h2><i class="pi pi-list"></i> Historique du processus</h2>
            </header>
            <div class="dt-list">
              @for (s of d.steps; track s.stepOrder) {
                <div class="dt-step" [class.done]="s.status === 'DONE'"
                     [class.pending]="s.status === 'PENDING'"
                     [class.rejected]="s.status === 'REJECTED'">
                  <div class="dt-dot">
                    <i class="pi" [class]="stepStatusIcon(s.status)"></i>
                  </div>
                  <div class="dt-body">
                    <div class="dt-title">
                      <span class="dt-name">{{ s.name }}</span>
                      <span class="dt-role">{{ roleLabel(s.assigneeRole) }}</span>
                    </div>
                    <div class="dt-meta">
                      @if (s.assigneeName) { <span>{{ s.assigneeName }}</span> }
                      @if (s.completedAt) { <span>· {{ formatDate(s.completedAt) }}</span> }
                      @if (s.comment) { <span>· "{{ s.comment }}"</span> }
                    </div>
                  </div>
                </div>
              }
            </div>
          </section>
        }

        <!-- ── ACTIONS ── -->
        <section class="desk-actions">
          @if (!d.canComplete && !d.canReject) {
            <div class="da-readonly">
              <i class="pi pi-lock"></i>
              Lecture seule — vous n'êtes pas l'assignataire de cette étape (rôle: {{ roleLabel(d.currentStepRole) }}).
            </div>
          } @else {
            @if (!d.canComplete) {
              <div class="da-hint">
                <i class="pi pi-lock"></i>
                C'est votre demande : une autre personne doit l'approuver. Vous pouvez seulement la rejeter.
              </div>
            } @else if (d.currentStepRole === 'FINANCE') {
              <div class="da-hint"><i class="pi pi-info-circle"></i> Contrôlez le dossier (montants, pièce, écart) avant d'envoyer au gérant.</div>
            } @else if (d.currentStepRole === 'OWNER') {
              <div class="da-hint"><i class="pi pi-info-circle"></i> Vous autorisez la sortie de caisse pour le montant À payer.</div>
            }
            @if (asksWord()) {
              <hydra-field label="Motif pour approuver" for="da-word" help="Votre entreprise demande une raison. Elle est gardée avec votre nom.">
                <textarea #w id="da-word" class="hy-input" rows="2" maxlength="500" [value]="word()" (input)="word.set(w.value)"></textarea>
              </hydra-field>
            }
            <div class="da-btns">
              <hydra-button label="Rejeter" icon="close" [disabled]="acting()" (press)="openRejectDialog()" />
              @if (d.canComplete) {
                <hydra-button kind="main" label="Approuver" icon="approve" [busy]="acting()" [disabled]="!canApprove(d)" why="Il faut une pièce justificative." (press)="approve()" />
              }
            </div>
          }
        </section>
      } @else {
        <hydra-empty icon="info" text="Dossier introuvable, ou vous n'y avez pas accès." />
      }

      <!-- ── REJECT DIALOG (comment required) ── -->
      <p-dialog header="Rejeter le paiement" [(visible)]="rejectOpen"
                [modal]="true" [style]="{ width: '480px' }" [dismissableMask]="false">
        <div class="reject-form">
          <label for="reject-why">Motif du rejet <span class="req">*</span></label>
          <textarea id="reject-why" pInputTextarea [(ngModel)]="rejectComment" rows="4"
                    placeholder="Ex: Facture non conforme — revoir le tronçon 3…"></textarea>
          <small>Le commentaire est obligatoire et apparaîtra dans l'historique.</small>
        </div>
        <ng-template pTemplate="footer">
          <hydra-button label="Annuler" kind="quiet" (press)="closeRejectDialog()" />
          <hydra-button label="Confirmer le rejet" icon="close" kind="danger" [busy]="acting()" [disabled]="!rejectComment.trim() || acting()" why="Écrivez le motif." (press)="confirmReject()" />
        </ng-template>
      </p-dialog>
    </hydra-page>
  `
})
export class ApprovalDeskComponent implements OnInit {
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private processService = inject(ProcessService);
  private msgs = inject(MessageService);

  loading = signal(true);
  acting = signal(false);
  desk = signal<ApprovalDesk | null>(null);

  // Reject dialog
  rejectOpen = false;
  rejectComment = '';

  // Template helpers (exposed to the template)
  fmt = (a: number | null | undefined) => formatAmount(a);
  formatDate = formatDate;
  roleLabel = roleLabel;

  ngOnInit(): void {
    const stepInstanceId = this.route.snapshot.paramMap.get('stepInstanceId') ?? '';
    if (!stepInstanceId) {
      this.loading.set(false);
      return;
    }
    this.processService.getApprovalDesk(stepInstanceId).subscribe(d => {
      this.desk.set(d);
      this.loading.set(false);
    });
  }

  // ── Variance ──
  hasVariance(d: ApprovalDesk): boolean {
    return d.varianceAmount != null && Math.abs(d.varianceAmount) > 0.001;
  }
  varianceText(d: ApprovalDesk): string {
    if (d.varianceAmount == null) return '—';
    if (!this.hasVariance(d)) return 'Aucun';
    const sign = d.varianceAmount > 0 ? '−' : '+';
    return `${sign}${fmt(Math.abs(d.varianceAmount))}`;
  }

  // ── Can approve? (requires attachment check) ──
  canApprove(d: ApprovalDesk): boolean {
    if (!d.canComplete) return false;
    if (d.requiresAttachment && !d.hasAttachment) return false;
    return true;
  }

  /** T431: the server asked for a word with this yes. */
  protected readonly asksWord = signal(false);
  protected readonly word = signal('');

  // ── Approve ──
  approve(): void {
    const d = this.desk();
    if (!d || !this.canApprove(d)) return;
    this.acting.set(true);
    this.processService.complete(d.instanceId, d.stepInstanceId, this.word().trim() ? { comment: this.word().trim() } : {}).subscribe({
      next: () => {
        this.acting.set(false);
        this.msgs.add({
          severity: 'success', summary: 'Paiement approuvé',
          detail: 'L\'étape a été validée.',
        });
        this.router.navigate(['/mes-actions']);
      },
      error: e => {
        this.acting.set(false);
        if (serverCode(e) === 'CONTROL_REASON_NEEDED') this.asksWord.set(true);
        // error toast already shown by the service
      },
    });
  }

  // ── Reject ──
  openRejectDialog(): void {
    this.rejectComment = '';
    this.rejectOpen = true;
  }
  closeRejectDialog(): void {
    this.rejectOpen = false;
    this.rejectComment = '';
  }
  confirmReject(): void {
    const d = this.desk();
    if (!d || !this.rejectComment.trim()) return;
    this.acting.set(true);
    this.processService.reject(d.instanceId, d.stepInstanceId, this.rejectComment.trim()).subscribe({
      next: () => {
        this.acting.set(false);
        this.msgs.add({
          severity: 'success', summary: 'Paiement rejeté',
          detail: 'Le paiement a été rejeté avec votre commentaire.',
        });
        this.closeRejectDialog();
        this.router.navigate(['/mes-actions']);
      },
      error: () => {
        this.acting.set(false);
      },
    });
  }

  // ── Visual helpers (mode, nature, status icons/labels) ──
  modeLabel(m: string | null | undefined): string {
    if (!m) return 'Mode non renseigné';
    return PAYMENT_MODE_LABEL[m as keyof typeof PAYMENT_MODE_LABEL] ?? m;
  }
  modeIcon(m: string | null | undefined): string {
    if (!m) return 'pi-circle';
    return PAYMENT_MODE_ICON[m as keyof typeof PAYMENT_MODE_ICON] ?? 'pi-circle';
  }
  natureLabel(n: string | null | undefined): string {
    if (!n) return '';
    return NATURE_LABEL[n as keyof typeof NATURE_LABEL] ?? n;
  }
  statusLabel(s: string): string {
    switch (s?.toUpperCase()) {
      case 'DRAFT': return 'Brouillon';
      case 'POSTED': return 'Comptabilisé';
      case 'VOID': return 'Annulé';
      default: return s;
    }
  }
  stepStatusIcon(s: string): string {
    switch (s?.toUpperCase()) {
      case 'DONE': return 'pi-check';
      case 'PENDING': return 'pi-clock';
      case 'REJECTED': return 'pi-times';
      case 'SKIPPED': return 'pi-forward';
      default: return 'pi-circle';
    }
  }
}

function fmt(a: number | null | undefined): string {
  return formatAmount(a ?? 0);
}
