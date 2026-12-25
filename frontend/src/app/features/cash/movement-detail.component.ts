import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { finalize } from 'rxjs';
import { PaymentRibComponent } from './rib/payment-rib.component';
import { ButtonModule } from 'primeng/button';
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
    imports: [MachinePaperCardComponent, HistoryComponent, RecordChainComponent, BankSeenComponent, ButtonModule, DialogModule, InputTextModule, InputNumberModule, TextareaModule, FormsModule, RouterLink,
        DocumentFileActionsComponent, DraftPostComponent, PaymentRibComponent, PaymentSourceComponent, PaymentWithholdingComponent, CostKeyCardComponent, VoucherCardComponent], // PHASE-B-DOC-ACTIONS
    styleUrl: './movement-detail.component.scss',
    template: `
    <section class="mv-detail">
      <nav class="md-bc">
        <a routerLink="/tresorerie"><i class="pi pi-wallet"></i> Trésorerie</a>
        <i class="pi pi-angle-right"></i>
        @if (movement(); as m) {
          <span>{{ tv(m.movementType).label }} — {{ fmt(m.amount) }}</span>
        }
      </nav>

      @if (loading()) {
        <div class="md-loading"><i class="pi pi-spin pi-spinner"></i> Chargement…</div>
      } @else {
        @let m = movement();
        @if (m) {
        <!-- Hero -->
        <header class="md-hero"
                [style.--mv-color]="tv(m.movementType).color"
                [style.--mv-soft]="tv(m.movementType).soft">
          <div class="md-icon"><i class="pi" [class]="tv(m.movementType).icon"></i></div>
          <div class="md-text">
            <h1 class="md-title">{{ m.label || tv(m.movementType).label }}</h1>
            <div class="md-sub">{{ tv(m.movementType).label }} · {{ formatDate(m.movementDate) }}</div>
          </div>
          <div class="md-right">
            <div class="md-amount" [class.in]="m.movementType === 'IN'" [class.out]="m.movementType === 'OUT'">
              {{ m.movementType === 'IN' ? '+' : m.movementType === 'OUT' ? '−' : '' }}{{ fmt(m.amount) }}
            </div>
            <span class="md-status" [style.--st-color]="chip(m).color" [style.--st-soft]="chip(m).soft">
              <i class="pi" [class]="chip(m).icon"></i> {{ chip(m).label }}
            </span>
          </div>
        </header>

        @if (m.reversedById) {
          <div class="md-actions" style="margin-bottom: var(--hy-4)"><div class="md-note danger"><i class="pi pi-ban"></i> <span>Opération annulée : son effet sur les comptes est effacé par
            <a href="" (click)="$event.preventDefault(); open(m.reversedById)">{{ m.reversedByNumber || 'la correction' }}</a>.</span></div></div>
        }
        <app-record-chain style="margin-bottom: var(--hy-4)" kind="payments" [id]="m.id" [version]="m" />
        @if (!m.reversedById) { <app-bank-seen [movementId]="m.id" /> }
        @if (m.movementType === 'OUT') { <app-payment-withholding [movementId]="m.id" /> }
        @if (m.movementType === 'OUT') { <app-voucher-card [movementId]="m.id" />
          @if (m.status === 'POSTED') { <app-payment-source [movementId]="m.id" /> } }
        @if (m.paymentMode === 'VIREMENT' && m.partyId) { <app-payment-rib [movementId]="m.id" /> }
        @if (m.movementType === 'OUT' && m.status !== 'VOID') { <app-cost-key-card kind="MOVEMENT" [docId]="m.id" /> <app-machine-paper-card kind="MOVEMENT" [docId]="m.id" [version]="m" /> }
        <div class="md-grid">
          <div class="md-field">
            <div class="mdf-label">Caisse source</div>
            <div class="mdf-value">
              @if (m.fromPotId) {
                <a [routerLink]="['/tresorerie/caisses', m.fromPotId]">{{ potName(m.fromPotId) || 'Caisse' }}</a>
              } @else { — }
            </div>
          </div>
          <div class="md-field">
            <div class="mdf-label">Caisse destination</div>
            <div class="mdf-value">
              @if (m.toPotId) {
                <a [routerLink]="['/tresorerie/caisses', m.toPotId]">{{ potName(m.toPotId) || 'Caisse' }}</a>
              } @else { — }
            </div>
          </div>
          <div class="md-field">
            <div class="mdf-label">Tiers</div>
            <div class="mdf-value">
              @if (m.partyId) {
                <a [routerLink]="['/tresorerie/parties', m.partyId]">{{ partyName(m.partyId) || 'Tiers' }}</a>
              } @else { — }
            </div>
          </div>
          <div class="md-field">
            <div class="mdf-label">Devise</div>
            <div class="mdf-value">{{ m.currency || 'TND' }}</div>
          </div>
          <!-- V1.1: number, type of money (R2), receipt (R3), « Contre-passer » links (A3) -->
          @if (m.number) {
            <div class="md-field">
              <div class="mdf-label">Numéro</div>
              <div class="mdf-value">{{ m.number }}</div>
            </div>
          }
          <div class="md-field">
            <div class="mdf-label">Type d'argent</div>
            <div class="mdf-value">{{ kindLabel(m.moneyKind) }}</div>
          </div>
          @if (m.receivedAmount != null) {
            <div class="md-field">
              <div class="mdf-label">Montant reçu</div>
              <div class="mdf-value" [class.neg]="m.receivedAmount < m.amount">
                {{ fmt(m.receivedAmount) }}
                @if (m.receivedAmount < m.amount) { <small>(écart {{ fmt(m.amount - m.receivedAmount) }})</small> }
              </div>
            </div>
          }
          @if (m.reversesId) {
            <div class="md-field md-field-wide">
              <div class="mdf-label">Contre-passe</div>
              <div class="mdf-value">
                <a href="" (click)="$event.preventDefault(); open(m.reversesId)">
                  <i class="pi pi-replay" aria-hidden="true"></i> {{ m.reversesNumber || 'opération d’origine' }}
                </a>
              </div>
            </div>
          }
          @if (m.claimedAmount != null || m.assessedAmount != null) {
            <!-- TASK 5 — claimed vs assessed (« where every dinar went ») -->
            <div class="md-field">
              <div class="mdf-label">Montant demandé</div>
              <div class="mdf-value">{{ fmt(m.claimedAmount ?? m.amount) }}</div>
            </div>
            <div class="md-field">
              <div class="mdf-label">Montant à payer</div>
              <div class="mdf-value assessed">{{ fmt(m.assessedAmount ?? m.amount) }}</div>
            </div>
            @if (m.varianceReason) {
              <div class="md-field md-field-wide">
                <div class="mdf-label">Motif de l'écart</div>
                <div class="mdf-value">{{ m.varianceReason }}</div>
              </div>
            }
          }
          <div class="md-field md-field-wide">
            <div class="mdf-label">Note</div>
            <div class="mdf-value">{{ m.note || '—' }}</div>
          </div>
          @if (materialWarnings().length > 0) {
            <div class="material-warn-panel">
              <div class="mwp-header">
                <i class="pi pi-exclamation-triangle"></i>
                <strong>Avertissements rapprochement</strong>
              </div>
              <ul>
                @for (w of materialWarnings(); track w) { <li>{{ w }}</li> }
              </ul>
              <div class="mwp-links">
                @if (bcId()) {
                  <a [routerLink]="['/stock/commandes', bcId()]" class="mwp-link">
                    <i class="pi pi-shopping-cart"></i> Voir commande
                  </a>
                }
                <a [routerLink]="'/stock/rapprochement'" class="mwp-link">
                  <i class="pi pi-verified"></i> Rapprochement
                </a>
              </div>
              <small>Le paiement n'est pas bloqué — ces alertes sont informatives.</small>
            </div>
          }
          @if (m.processInstanceId) {
            <div class="md-field md-field-wide">
              <div class="mdf-label">Processus lié</div>
              <div class="mdf-value">
                <a [routerLink]="['/processes', m.processInstanceId]">
                  <i class="pi pi-sitemap"></i> Voir le workflow
                </a>
              </div>
            </div>
            @if (processTimeline(); as pt) {
              <div class="process-strip">
                <div class="ps-label">Progression du processus</div>
                <div class="ps-steps">
                  @for (s of pt.steps; track s.stepInstanceId) {
                    <div class="ps-step {{ s.status.toLowerCase() }}"
                         [class.ps-current]="s.status === 'PENDING'">
                      <div class="ps-dot">
                        @if (s.status === 'DONE') { <i class="pi pi-check"></i> }
                        @else if (s.status === 'PENDING') { <i class="pi pi-clock"></i> }
                        @else if (s.status === 'REJECTED') { <i class="pi pi-times"></i> }
                        @else { <i class="pi pi-circle"></i> }
                      </div>
                      <div class="ps-info">
                        <div class="ps-name">{{ s.name }}</div>
                        <div class="ps-role">{{ s.assigneeRole }}</div>
                        @if (s.assigneeName) { <div class="ps-who">{{ s.assigneeName }}</div> }
                      </div>
                    </div>
                  }
                </div>
              </div>
            }
          }
          @if (proofDocumentId()) {
            <!-- TASK 6 — open the payment proof stored in the Finance folder -->
            <div class="md-field md-field-wide">
              <div class="mdf-label">Pièce justificative</div>
              <div class="mdf-value proof">
                <i class="pi pi-file-pdf"></i>
                <span class="proof-name" [title]="proofDocumentName()">{{ proofDocumentName() }}</span>
                @if (canReadDocs) {
<span class="proof-btn">
                  <i class="pi pi-file-pdf"></i>
                  <span class="proof-label">{{ proofDocumentName() }}</span>
                  <!-- PHASE-B-DOC-ACTIONS: shared Ouvrir/Télécharger -->
                  <app-document-file-actions [documentId]="proofDocumentId()" [autoLoadLatest]="true" />
                </span>
                }
              </div>
            </div>
          }
          @if (m.status === 'VOID') {
            <div class="md-field md-field-wide">
              <div class="mdf-label">Motif d'annulation</div>
              <div class="mdf-value void-reason">{{ voidReason || '—' }}</div>
            </div>
          }
        </div>

        <!-- Actions -->
        <div class="md-actions">
          @if (pd(m)) {
            <div class="md-note info">
              <i class="pi pi-clock"></i>
              Un processus d'approbation est en cours — l'opération sera comptabilisée automatiquement à la validation.
              <a [routerLink]="['/mes-actions']">Mes actions</a>
            </div>
            @if (extra()?.canTakeBack) {
              <button pButton label="Reprendre ma demande" icon="pi pi-undo" [outlined]="true" [loading]="acting()" (click)="takeBack(m.processInstanceId!)"></button>
            }
          } @else if (m.status === 'DRAFT') {
            @if (canDraft && m.movementType !== 'OUT') {
              <button pButton label="Modifier" icon="pi pi-pencil" severity="info" [outlined]="true"
                      [routerLink]="['/tresorerie/operations', m.id, 'edit']"></button>
            }
            @if (m.movementType === 'OUT') {
              <!-- B5: no naked post for OUT — approval workflow only -->
              @if (isRejected()) {
                <!-- TASK 4: the approval was refused → clear French feedback -->
                <div class="md-note danger">
                  <i class="pi pi-times-circle"></i>
                  <span>Paiement refusé. @if (extra()?.refusal; as why) { Motif : « {{ why }} » } @else { Le motif est dans l'historique, plus bas. }</span>
                </div>
              } @else {
                <div class="md-note muted">
                  <i class="pi pi-shield"></i>
                  Les sorties d'argent passent par le workflow de validation.
                </div>
              }
              @if (canSubmit) {
                <button pButton [label]="isRejected() ? 'Corriger et renvoyer' : 'Compléter et envoyer'" icon="pi pi-send"
                        [routerLink]="['/tresorerie/operations', m.id, 'edit']"></button>
              }
            } @else {
              <app-draft-post [allowed]="canPost" [refusal]="extra()?.otherMustPost ?? null" [busy]="acting() || asking()" (post)="post()" />
            }
            @if (extra()?.canCancel) {
              <button pButton label="Abandonner" icon="pi pi-times" severity="danger" [outlined]="true" [loading]="acting()" (click)="giveUp()"></button>
            }
          } @else if (m.status === 'IN_TRANSIT') {
            <div class="md-note warn">
              <i class="pi pi-truck" aria-hidden="true"></i>
              En transit : l'argent a quitté « {{ potName(m.fromPotId) }} » mais n'est pas encore reçu dans
              « {{ potName(m.toPotId) }} ». Le détenteur de la caisse confirme la réception.
            </div>
            @if (m.canConfirm) {
              <button pButton label="Reçu" icon="pi pi-check"
                      [loading]="acting()" (click)="confirmReceived(null)"></button>
              <button pButton label="Reçu en partie" icon="pi pi-percentage" severity="warn" [outlined]="true"
                      (click)="showPartialDialog(m)"></button>
            }
            @if (canVoid) {
              <button pButton label="Annuler l'envoi" icon="pi pi-ban" severity="danger" [outlined]="true"
                      (click)="showVoidDialog()"></button>
            }
          } @else if (m.status === 'POSTED') {
            <div class="md-note info">
              <i class="pi pi-lock"></i>
              Opération comptabilisée — elle ne change plus.
              @if (canVoid && !m.reversedById && !m.reversesId) {
                Mois ouvert : « Annuler ». Mois clôturé : « Contre-passer » (une opération inverse liée, datée d'aujourd'hui).
              }
            </div>
            @if (canVoid && !m.reversedById && !m.reversesId) {
              <button pButton label="Annuler" icon="pi pi-ban" severity="danger" [outlined]="true"
                      (click)="showVoidDialog()"></button>
              <button pButton label="Contre-passer" icon="pi pi-replay" severity="secondary" [outlined]="true"
                      (click)="showReverseDialog()"></button>
            }
          } @else {
            <div class="md-note muted">
              <i class="pi pi-ban"></i>
              Opération annulée — ignorée dans le calcul du solde. Créez une nouvelle opération si besoin.
            </div>
          }
        </div>

        <!-- B6: audit timeline from GET /api/cash/movements/{id}/timeline -->
        @if (timeline(); as t) {
          <div class="md-timeline">
            <h2><i class="pi pi-history"></i> Étapes</h2>
            @if (t.events.length === 0) {
              <div class="md-note muted"><i class="pi pi-info-circle"></i> Aucun événement enregistré.</div>
            } @else {
              <ol class="tl-list">
                @for (ev of t.events; track $index) {
                  <li class="tl-item">
                    <span class="tl-dot" [style.background]="tav(ev.action).color">
                      <i class="pi" [class]="tav(ev.action).icon"></i>
                    </span>
                    <div class="tl-body">
                      <div class="tl-head">
                        <span class="tl-action">{{ tav(ev.action).label }}</span>
                        @if (sourceBadge(ev); as sb) {
                          <span class="tl-source" [style.--sb-color]="sb.color">{{ sb.label }}</span>
                        }
                        @if (ev.at) { <span class="tl-date">{{ fmtDateTime(ev.at) }}</span> }
                      </div>
                      <div class="tl-meta">
                        @if (ev.userName) { <span><i class="pi pi-user"></i> {{ ev.userName }}</span> }
                        @if (eventNote(ev)) { <span class="tl-reason">{{ eventNote(ev) }}</span> }
                      </div>
                    </div>
                  </li>
                }
              </ol>
            }
          </div>
        }
        <hydra-history kind="OPERATION" [id]="movement()!.id" [mark]="movement()" />
        } @else {
        <div class="md-empty">
          <i class="pi pi-exclamation-circle"></i>
          <p>Opération introuvable.</p>
          <button pButton label="Retour à la trésorerie" severity="info" routerLink="/tresorerie"></button>
        </div>
        }
      }

      <!-- Void dialog -->
      <p-dialog header="Annuler l'opération" [(visible)]="voidVisible" [modal]="true"
                [style]="{ width: '440px' }">
        <div class="void-form">
          <p class="void-warn">
            <i class="pi pi-exclamation-triangle"></i>
            L'opération sera marquée <strong>Annulée</strong> et ignorée du solde.
            Cette action est définitive.
          </p>
          <label>Motif (obligatoire)</label>
          <textarea pInputTextarea [(ngModel)]="voidReason" rows="3"
                    placeholder="Ex: erreur de saisie, paiement annulé…"></textarea>
        </div>
        <ng-template pTemplate="footer">
          <p-button label="Retour" [text]="true" (onClick)="voidVisible = false" />
          <p-button label="Confirmer l'annulation" icon="pi pi-ban" severity="danger"
                    [disabled]="!voidReason.trim()" [loading]="acting()"
                    (onClick)="confirmVoid()" />
        </ng-template>
      </p-dialog>

      <!-- V1.1 (A3): « Contre-passer » -->
      <p-dialog header="Contre-passer l'opération" [(visible)]="reverseVisible" [modal]="true"
                [style]="{ width: '440px' }">
        <p>Une opération inverse, liée à celle-ci, est créée et comptabilisée aujourd'hui.
           L'opération d'origine reste visible.</p>
        <div class="field">
          <label for="rev-reason">Motif (obligatoire)</label>
          <textarea id="rev-reason" style="display:block; width:100%; margin-top:4px" pInputTextarea [(ngModel)]="reverseReason" rows="3"
                    placeholder="Ex : montant saisi deux fois"></textarea>
        </div>
        <ng-template pTemplate="footer">
          <p-button label="Retour" [text]="true" (onClick)="reverseVisible = false" />
          <p-button label="Contre-passer" icon="pi pi-replay" severity="danger"
                    [disabled]="!reverseReason.trim()" [loading]="acting()" (onClick)="confirmReverse()" />
        </ng-template>
      </p-dialog>

      <!-- V1.1 (R3): « Reçu en partie » -->
      <p-dialog header="Reçu en partie" [(visible)]="partialVisible" [modal]="true"
                [style]="{ width: '420px' }">
        <div class="field">
          <label for="rcv-amount">Montant reçu (TND)</label>
          <p-inputNumber locale="fr-FR" inputId="rcv-amount" [(ngModel)]="partialAmount" mode="decimal"
                         [minFractionDigits]="0" [maxFractionDigits]="3" [min]="0" />
        </div>
        <div class="field">
          <label for="rcv-note">Note</label>
          <textarea id="rcv-note" pInputTextarea [(ngModel)]="partialNote" rows="2"
                    placeholder="Ex : il manque 500 TND"></textarea>
        </div>
        <ng-template pTemplate="footer">
          <p-button label="Retour" [text]="true" (onClick)="partialVisible = false" />
          <p-button label="Enregistrer" icon="pi pi-check"
                    [disabled]="partialAmount == null" [loading]="acting()"
                    (onClick)="confirmReceived(partialAmount)" />
        </ng-template>
      </p-dialog>
    </section>
  `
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
      case 'process_instance': return { label: 'Validation', color: '#0d9488' };
      case 'process_step':     return { label: 'Étape', color: '#0891b2' };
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

  showReverseDialog(): void {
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
        this.open(rev.id);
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
