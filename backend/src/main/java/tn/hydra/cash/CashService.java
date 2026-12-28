package tn.hydra.cash;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.cash.movement.CashAccounts;
import tn.hydra.cash.movement.MovementApproval;
import tn.hydra.cash.movement.MovementPosting;
import tn.hydra.cash.movement.MovementReads;
import tn.hydra.cash.movement.MovementWriter;
import tn.hydra.cash.movement.StatementReads;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The door to the money of HYDRA: other modules call this class, each method hands over to a small class of {@code cash/movement/} (T14).
 * Add no rule here. A movement is a draft, then validated (never edited again), or cancelled; a balance is always computed, never stored.
 */
@Service
public class CashService {

    private final CashAccounts cashAccounts;
    private final MovementReads movementReads;
    private final StatementReads statementReads;
    private final MovementWriter movementWriter;
    private final MovementApproval movementApproval;
    private final MovementPosting movementPosting;

    public CashService(CashAccounts cashAccounts, MovementReads movementReads, StatementReads statementReads,
                       MovementWriter movementWriter, MovementApproval movementApproval, MovementPosting movementPosting) {
        this.cashAccounts = cashAccounts;
        this.movementReads = movementReads;
        this.statementReads = statementReads;
        this.movementWriter = movementWriter;
        this.movementApproval = movementApproval;
        this.movementPosting = movementPosting;
    }

    // ══════════════════════════════════════════════════════════════
    //  RESPONSE / REQUEST RECORDS
    // ══════════════════════════════════════════════════════════════

    public record PotResponse(UUID id, UUID orgId, String type, UUID projectId,
                              String name, String currency, boolean active,
                              Instant createdAt,
                              // V1.1: bank account (RIB masked « •••• 1234 ») and holder of a cash box
                              String bankName, String ribMasked, UUID holderId) {}

    /** V1.1 (R2, R3): balance = written; nonReal + real = balance (only REAL is income or cost);
     * transitOut = sent from this pocket and not yet received; transitIn = on its way to this pocket.
     */
    public record BalanceResponse(UUID potId, BigDecimal balance, String currency,
                                  BigDecimal nonReal, BigDecimal real, BigDecimal transitOut, BigDecimal transitIn, BigDecimal transitGap, boolean hidden) {}

    public record MovementResponse(UUID id, UUID orgId, String movementType,
                                    BigDecimal amount, String currency, LocalDate movementDate,
                                    UUID fromPotId, UUID toPotId, UUID projectId, UUID partyId,
                                    String label, String note, String status,
                                    UUID processInstanceId, UUID createdBy, Instant createdAt,
                                    UUID postedBy, Instant postedAt,
                                    UUID voidedBy, Instant voidedAt, String voidReason,
                                    BigDecimal claimedAmount, BigDecimal assessedAmount,
                                    String varianceReason, UUID documentId,
                                    // V26 enriched fields — Tunisian état de caisse (all nullable)
                                    String paymentMode, String paymentRef,
                                    String voucherNo, String nature, String invoiceRef,
                                    UUID bcId, UUID factureId,
                                    // V1.1: type of money, number, receipt of a transfer, reversal link
                                    String moneyKind, String number, BigDecimal receivedAmount,
                                    UUID reversesId) {}

    /**
     * Richer movement response — includes the human-readable names of the
     * related entities so the frontend doesn't have to N+1 query pots, party,
     * project, and the postedBy/voidedBy users.
     *
     * Backend-side JOINs: from_pot.name, to_pot.name, party.name, project.name,
     * postedByUser.full_name, voidedByUser.full_name.
     */
    public record MovementDetailResponse(
            UUID id, UUID orgId, String movementType,
            BigDecimal amount, String currency, LocalDate movementDate,
            UUID fromPotId, String fromPotName,
            UUID toPotId, String toPotName,
            UUID projectId, String projectName,
            UUID partyId, String partyName, String partyType,
            String label, String note, String status,
            UUID processInstanceId, UUID createdBy, Instant createdAt,
            UUID postedBy, String postedByName, Instant postedAt,
            UUID voidedBy, String voidedByName, Instant voidedAt, String voidReason,
            BigDecimal claimedAmount, BigDecimal assessedAmount, String varianceReason,
            UUID documentId, String documentName,
            // V26 enriched fields — Tunisian état de caisse (all nullable)
            String paymentMode, String paymentRef,
            String voucherNo, String nature, String invoiceRef,
            // V28 (TASK 6) — void request flag (finance asks, owner voids)
            Instant voidRequestedAt, String voidRequestReason,
            UUID bcId, String bcReference, UUID factureId, String factureReference,
            java.util.List<String> materialWarnings,
            // V1.1: type of money, number, transit receipt, reversal links, can the viewer click « Reçu »
            String moneyKind, String number, BigDecimal receivedAmount, Instant receivedAt,
            UUID reversesId, String reversesNumber, UUID reversedById, String reversedByNumber,
            boolean canConfirm) {}

    /** One event in the movement timeline. */
    public record MovementTimelineEvent(
            String action,         // CASH_MOVEMENT_CREATED | SUBMITTED | POSTED | VOIDED | REJECTED
            Instant at,            // event_log.created_at
            UUID userId,           // event_log.user_id (nullable for system-triggered)
            String userName,       // app_user.full_name (nullable)
            String details,        // event_log.details (raw JSON string for the frontend to parse)
            String source           // 'cash_movement' | 'process_instance' | 'process_step'
    ) {}

    /** Full timeline view = movement snapshot + ordered events. */
    public record MovementTimeline(
            UUID movementId,
            String movementType,
            BigDecimal amount,
            String currency,
            BigDecimal claimedAmount,
            BigDecimal assessedAmount,
            String varianceReason,
            String status,
            String fromPotName,
            String toPotName,
            String partyName,
            String projectName,
            UUID processInstanceId,
            UUID documentId, String documentName,
            // V26 enriched fields — cheap to include in the snapshot since the
            // detail fetch already SELECTs them; lets the timeline surface
            // "paid by CHEQUE / voucher 0142 / nature SOUS_TRAITANCE" at a glance.
            String paymentMode, String paymentRef,
            String voucherNo, String nature, String invoiceRef,
            List<MovementTimelineEvent> events) {}

    /**
     * Create-movement request.
     * claimed/assessed (TASK 1): when assessedAmount is provided the amount
     * column is kept IN SYNC with it (amount = assessed — the caisse posts the
     * assessed amount). claimedAmount alone defaults assessed to the same value.
     * If claimed != assessed, varianceReason is REQUIRED (service-enforced +
     * DB check chk_cm_variance_reason).
     *
     * V26 enriched fields (Tunisian état de caisse — all optional):
     *   - paymentMode : ESPECE | CHEQUE | VIREMENT | VERSEMENT | MANDAT | AUTRE
     *   - paymentRef  : n° chèque / réf virement / réf mandat (free text)
     *   - voucherNo   : Bon N° (petty-cash voucher best practice)
     *   - nature      : ALIM_CAISSE | SOUS_TRAITANCE | MATERIEL | TRANSPORT |
     *                   MAIN_OEUVRE | LOCATION | LABO | CARBURANT | DIVERS
     *   - invoiceRef  : réf facture / situation du tiers (optional)
     * NULL-safe: any combination may be omitted. The service normalizes blanks
     * to null and rejects unknown enum codes with a French 400.
     */
    public record CreateMovementRequest(String movementType, BigDecimal amount,
                                         LocalDate movementDate, UUID fromPotId, UUID toPotId,
                                         UUID projectId, UUID partyId,
                                         String label, String note,
                                         UUID processInstanceId,
                                         BigDecimal claimedAmount, BigDecimal assessedAmount,
                                         String varianceReason,
                                         String paymentMode, String paymentRef,
                                         String voucherNo, String nature, String invoiceRef,
                                         UUID bcId, UUID factureId,
                                         // V1.1 (R2): type of money, REAL by default, INTERNAL for a transfer
                                         String moneyKind) {
        @com.fasterxml.jackson.annotation.JsonCreator
        public CreateMovementRequest {}

        /** Before V1.1 (callers without a type of money). */
        public CreateMovementRequest(String movementType, BigDecimal amount,
                                     LocalDate movementDate, UUID fromPotId, UUID toPotId,
                                     UUID projectId, UUID partyId, String label, String note,
                                     UUID processInstanceId,
                                     BigDecimal claimedAmount, BigDecimal assessedAmount, String varianceReason,
                                     String paymentMode, String paymentRef,
                                     String voucherNo, String nature, String invoiceRef,
                                     UUID bcId, UUID factureId) {
            this(movementType, amount, movementDate, fromPotId, toPotId, projectId, partyId, label, note,
                    processInstanceId, claimedAmount, assessedAmount, varianceReason, paymentMode, paymentRef,
                    voucherNo, nature, invoiceRef, bcId, factureId, null);
        }
    }

    /**
     * Update DRAFT movement. Same shape as create minus processInstanceId
     * (the workflow link is set by PaymentFacade only). V26 enriched fields
     * are accepted here so a DRAFT can be enriched after creation.
     */
    public record UpdateMovementRequest(String movementType, BigDecimal amount,
                                         LocalDate movementDate, UUID fromPotId, UUID toPotId,
                                         UUID projectId, UUID partyId,
                                         String label, String note,
                                         // V26 enriched fields — allowed on DRAFT update only
                                         String paymentMode, String paymentRef,
                                         String voucherNo, String nature, String invoiceRef,
                                         // TASK 1 — claimed/assessed/variance allowed on DRAFT update
                                         BigDecimal claimedAmount, BigDecimal assessedAmount,
                                         String varianceReason,
                                         // V1.1 (R2): type of money (null keeps the current one)
                                         String moneyKind) {
        @com.fasterxml.jackson.annotation.JsonCreator
        public UpdateMovementRequest {}

        /** Before V1.1. */
        public UpdateMovementRequest(String movementType, BigDecimal amount,
                                     LocalDate movementDate, UUID fromPotId, UUID toPotId,
                                     UUID projectId, UUID partyId, String label, String note,
                                     String paymentMode, String paymentRef,
                                     String voucherNo, String nature, String invoiceRef,
                                     BigDecimal claimedAmount, BigDecimal assessedAmount, String varianceReason) {
            this(movementType, amount, movementDate, fromPotId, toPotId, projectId, partyId, label, note,
                    paymentMode, paymentRef, voucherNo, nature, invoiceRef,
                    claimedAmount, assessedAmount, varianceReason, null);
        }
    }

    public record PostResponse(UUID id, String status, BigDecimal fromPotBalanceAfter) {}

    public record VoidRequest(String reason) {}

    /** TASK 6 — body for POST /api/cash/movements/{id}/request-void. */
    public record VoidRequestRequest(String reason) {}

    /**
     * StatementLine — one row of an "état de caisse" (Excel-like statement).
     *
     * <p>Single source of truth for both {@code GET /pots/{id}/statement} and
     * {@code GET /movements/export} — same column set, same order, same field
     * names so the export API is literally the statement rows serialized as
     * CSV (or JSON). Designed to match the columns a Tunisian BTP caisse
     * paper sheet shows per line:
     * <ul>
     *   <li>{@code movementDate} — Date du mouvement</li>
     *   <li>{@code voucherNo}    — Bon N° (petty-cash voucher)</li>
     *   <li>{@code partyName}    — Tiers (sous-traitant / fournisseur)</li>
     *   <li>{@code nature}       — Nature (SOUS_TRAITANCE / MATERIEL / …)</li>
     *   <li>{@code label}        — Désignation (libellé du mouvement)</li>
     *   <li>{@code movementType} — Type (IN / OUT / TRANSFER)</li>
     *   <li>{@code paymentMode}  — Mode (ESPECE / CHEQUE / VIREMENT / …)</li>
     *   <li>{@code paymentRef}   — Réf. (n° chèque / virement / mandat)</li>
     *   <li>{@code invoiceRef}   — Facture (réf facture / situation)</li>
     *   <li>{@code amount}       — Montant</li>
     *   <li>{@code status}       — Statut (Brouillon / En attente / Comptabilisé / Annulé)</li>
     *   <li>{@code projectName} — Projet</li>
     *   <li>{@code processInstanceId} — Lien vers le workflow d'approbation (nullable)</li>
     * </ul>
     *
     * <p>POSTED rows are always included; DRAFT + PENDING (movement linked to
     * an in-progress PAYMENT_APPROVAL process) rows are included with their
     * status so the caisse can see "what's still pending" alongside what's
     * already posted. The frontend renders the status as a French chip so the
     * owner can tell at a glance.
     */
    public record StatementLine(
            UUID id,
            LocalDate movementDate,
            String voucherNo,
            UUID partyId,
            String partyName,
            String nature,
            String label,
            String movementType,
            String paymentMode,
            String paymentRef,
            String invoiceRef,
            BigDecimal amount,
            String currency,
            String status,
            UUID projectId,
            String projectName,
            UUID processInstanceId,
            UUID toPotId
    ) {}

    // CashAccounts: cash boxes and bank accounts
    public List<PotResponse> listPots(Authentication auth) { return cashAccounts.listPots(auth); }
    public PotResponse ensureCompanyPot(Authentication auth) { return cashAccounts.ensureCompanyPot(auth); }
    public PotResponse ensureProjectPot(Authentication auth, UUID projectId) { return cashAccounts.ensureProjectPot(auth, projectId); }
    public PotResponse getPot(Authentication auth, UUID id) { return cashAccounts.getPot(auth, id); }
    public BalanceResponse balance(Authentication auth, UUID potId) { return cashAccounts.balance(auth, potId); }
    public BigDecimal requireSufficientBalance(UUID potId, UUID orgId, BigDecimal amount, boolean lock) {
        return cashAccounts.requireSufficientBalance(potId, orgId, amount, lock);
    }

    // MovementWriter: drafts and their attachment
    public MovementResponse createMovement(Authentication auth, CreateMovementRequest req) { return movementWriter.createMovement(auth, req); }
    public MovementResponse updateMovement(Authentication auth, UUID id, UpdateMovementRequest req) {
        return movementWriter.updateMovement(auth, id, req);
    }

    // MovementReads: movements, read only
    public MovementResponse getMovement(Authentication auth, UUID id) { return movementReads.getMovement(auth, id); }
    public MovementDetailResponse getMovementDetail(Authentication auth, UUID id) { return movementReads.getMovementDetail(auth, id); }
    public MovementTimeline getMovementTimeline(Authentication auth, UUID movementId) { return movementReads.getMovementTimeline(auth, movementId); }

    // MovementWriter: drafts and their attachment
    public MovementDetailResponse attachDocument(Authentication auth, UUID movementId, MultipartFile file, String title, String docType) {
        return movementWriter.attachDocument(auth, movementId, file, title, docType);
    }

    // MovementReads: movements, read only
    public List<MovementResponse> listMovements(Authentication auth, UUID potId, UUID partyId, UUID projectId,
            String status, LocalDate from, LocalDate to, Integer size, int skip) {
        return movementReads.listMovements(auth, potId, partyId, projectId, status, from, to, size, skip);
    }
    public List<MovementDetailResponse> listMovementsDetail(Authentication auth, UUID potId, UUID partyId, UUID projectId,
            String status, LocalDate from, LocalDate to) {
        return movementReads.listMovementsDetail(auth, potId, partyId, projectId, status, from, to);
    }

    // StatementReads: statement of an account and export
    public List<StatementLine> getPotStatement(Authentication auth, UUID potId, LocalDate from, LocalDate to, UUID projectId) {
        return statementReads.getPotStatement(auth, potId, from, to, projectId);
    }
    public List<StatementLine> exportMovements(Authentication auth, LocalDate from, LocalDate to, UUID potId, UUID projectId, String status) {
        return statementReads.exportMovements(auth, from, to, potId, projectId, status);
    }

    // MovementPosting: validate, cancel
    public PostResponse postMovement(Authentication auth, UUID id, boolean force) { return movementPosting.postMovement(auth, id, force); }
    public PostResponse postMovement(Authentication auth, UUID id) { return movementPosting.postMovement(auth, id); }
    public MovementResponse voidMovement(Authentication auth, UUID id, VoidRequest req) { return movementPosting.voidMovement(auth, id, req); }
    public MovementResponse requestVoid(Authentication auth, UUID id, VoidRequestRequest req) { return movementPosting.requestVoid(auth, id, req); }

    // MovementApproval: what the approval circuit does to a payment
    public String onProcessCompletedPostMovement(UUID movementId, UUID postedBy) {
        return movementApproval.onProcessCompletedPostMovement(movementId, postedBy);
    }
    public boolean noteSupplierWithoutInvoice(UUID movementId, UUID orgId, String reason) {
        return movementApproval.noteSupplierWithoutInvoice(movementId, orgId, reason);
    }
    public void linkProof(UUID movementId, UUID orgId, UUID documentId) { movementApproval.linkProof(movementId, orgId, documentId); }
    /** The approval reached its end: the payment leaves, if it is still the one that was asked (D351). */
    public String postApproved(UUID movementId, UUID instanceId, UUID by) { return movementApproval.postApproved(movementId, instanceId, by); }

    public void linkProcessInstance(UUID movementId, UUID processInstanceId, UUID orgId) {
        movementApproval.linkProcessInstance(movementId, processInstanceId, orgId);
    }
    public void handleProcessRejected(UUID movementId, UUID orgId, UUID rejectedBy) {
        movementApproval.handleProcessRejected(movementId, orgId, rejectedBy);
    }
    public void handleProcessWithdrawn(UUID movementId, UUID orgId, UUID by) {
        movementApproval.handleProcessWithdrawn(movementId, orgId, by);
    }
    public UUID findMovementIdForProcess(UUID processInstanceId, UUID orgId) {
        return movementApproval.findMovementIdForProcess(processInstanceId, orgId);
    }
}
