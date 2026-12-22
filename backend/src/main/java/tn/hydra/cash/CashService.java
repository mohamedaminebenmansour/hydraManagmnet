package tn.hydra.cash;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.count.BalanceVisibility;
import tn.hydra.cash.count.CashCountRules;
import tn.hydra.cash.ledger.LedgerRules;
import tn.hydra.cash.movement.CashAccess;
import tn.hydra.cash.movement.CashAccounts;
import tn.hydra.cash.movement.MovementReads;
import tn.hydra.cash.movement.MovementRows;
import tn.hydra.cash.movement.MovementWriter;
import tn.hydra.cash.movement.StatementReads;
import tn.hydra.cash.payable.AllocationService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.event.DomainEventService;
import tn.hydra.event.EventType;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static tn.hydra.cash.movement.CashText.blankToNull;
import static tn.hydra.cash.movement.CashText.jsonEscape;

/**
 * The door to the money of HYDRA: other modules call this class, each method hands over to a small class of {@code cash/movement/} (T14).
 * Add no rule here. A movement is a draft, then validated (never edited again), or cancelled; a balance is always computed, never stored.
 */
@Service
public class CashService {

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final CashAccess cashAccess;
    private final CashAccounts cashAccounts;
    private final MovementReads movementReads;
    private final MovementRows movementRows;
    private final StatementReads statementReads;
    private final MovementWriter movementWriter;

    private final DomainEventService domainEvents;
    private final LedgerRules ledger;
    private final AllocationService allocations;
    private final CashCountRules counts;
    private final BalanceVisibility visibility;

    public CashService(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit, CashAccess cashAccess, CashAccounts cashAccounts,
                       MovementReads movementReads, MovementRows movementRows, StatementReads statementReads,
                       MovementWriter movementWriter, DomainEventService domainEvents, LedgerRules ledger, AllocationService allocations,
                       CashCountRules counts, BalanceVisibility visibility) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
        this.cashAccess = cashAccess;
        this.cashAccounts = cashAccounts;
        this.movementReads = movementReads;
        this.movementRows = movementRows;
        this.statementReads = statementReads;
        this.movementWriter = movementWriter;
        this.domainEvents = domainEvents;
        this.ledger = ledger;
        this.allocations = allocations;
        this.counts = counts;
        this.visibility = visibility;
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
            String status, LocalDate from, LocalDate to) {
        return movementReads.listMovements(auth, potId, partyId, projectId, status, from, to);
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

    // ══════════════════════════════════════════════════════════════
    //  POST / VOID — the immutable accounting core
    // ══════════════════════════════════════════════════════════════

    /**
     * POST a DRAFT movement → IMMUTABLE POSTED. Sets posted_at/by.
     * For OUT/TRANSFER: enforces no-negative-balance guard on from_pot.
     *
     * OUT movements require either:
     *   (a) a linked COMPLETED PAYMENT_APPROVAL process instance, OR
     *   (b) caller is owner AND ?force=true is explicitly passed.
     * This prevents "naked" OUT posting bypassing the approval workflow.
     * IN/TRANSFER are not affected (no workflow required for v1).
     */
    @Transactional
    public PostResponse postMovement(Authentication auth, UUID id, boolean force) {
        AppUser me = cashAccess.currentUser(auth);
        cashAccess.requireCanPostOrVoid(auth, me, "CASH_POST");

        Map<String, Object> row = movementRows.fetchMovementForUpdate(id, me.getOrgId());
        String status = (String) row.get("status");
        // TASK 1 hardening: can't post a POSTED (already done) or VOID (dead).
        if ("POSTED".equals(status)) {
            throw new BusinessRuleException("POSTED_IMMUTABLE",
                    "Ce mouvement est déjà comptabilisé (POSTED). Il ne peut pas être re-posté.");
        }
        if ("VOID".equals(status)) {
            throw new BusinessRuleException("MOVEMENT_VOID",
                    "Un mouvement annulé (VOID) ne peut pas être comptabilisé. " +
                    "Créez un nouveau mouvement.");
        }
        if (!"DRAFT".equals(status)) {
            throw new BusinessRuleException("MOVEMENT_NOT_DRAFT",
                    "Seul un mouvement DRAFT peut être comptabilisé (POST). Statut actuel: " + status);
        }

        String type = (String) row.get("movement_type");
        UUID fromPotId = (UUID) row.get("from_pot_id");
        UUID toPotId = (UUID) row.get("to_pot_id");
        BigDecimal amount = (BigDecimal) row.get("amount");
        UUID projectId = (UUID) row.get("project_id");
        UUID processInstanceId = (UUID) row.get("process_instance_id");
        BigDecimal claimed = (BigDecimal) row.get("claimed_amount");
        BigDecimal assessedAmt = (BigDecimal) row.get("assessed_amount");

        // Naked-OUT guard: OUT must come from a completed workflow (or owner force)
        if ("OUT".equals(type)) {
            boolean hasCompletedProcess = false;
            if (processInstanceId != null) {
                Integer cnt = jdbc.queryForObject(
                        "select count(*) from process_instance where id = ? and status = 'COMPLETED'",
                        Integer.class, processInstanceId);
                hasCompletedProcess = cnt != null && cnt > 0;
            }
            if (!hasCompletedProcess && !force) {
                throw new BusinessRuleException("PAYMENT_REQUIRES_APPROVAL",
                        "Les sorties d'argent (OUT) doivent passer par le workflow PAYMENT_APPROVAL. " +
                        "Utilisez POST /api/cash/movements/submit-payment pour soumettre un paiement.");
            }
            if (force && !Boolean.TRUE.equals(me.getIsOwner())) {
                throw new BusinessRuleException("FORBIDDEN_FORCE",
                        "Le mode force nécessite OWNER");
            }
        }

        // V1.1 T4 (BR-X-07): above the company's limit, the author does not post their own movement.
        boolean ownPost = ledger.checkSelfPost(me, (UUID) row.get("created_by"), amount);
        allocations.checkAtPosting(me.getOrgId(), id);
        counts.checkBeforeFeeding(me, type, toPotId);

        // Negative balance guard for OUT / TRANSFER (pot row locked)
        BigDecimal fromPotBalanceAfter = null;
        if ("OUT".equals(type) || "TRANSFER".equals(type)) {
            fromPotBalanceAfter = requireSufficientBalance(fromPotId, me.getOrgId(), amount, true);
        }

        // V1.1 T2 (R3): a transfer to a box held by someone else waits for « Reçu »; number given now (F8).
        String newStatus = ledger.statusOnPost(type, toPotId, me.getId());
        String number = ledger.nextNumber(me.getOrgId(), ((Date) row.get("movement_date")).toLocalDate());
        jdbc.update("""
                update cash_movement set
                  status = ?, number = ?, posted_by = ?, posted_at = now()
                where id = ? and org_id = ?
                """, newStatus, number, me.getId(), id, me.getOrgId());

        audit.log("CASH_MOVEMENT_POSTED", "cash_movement", id,
                "{\"type\":\"" + type + "\",\"amount\":" + amount +
                (claimed != null ? ",\"claimedAmount\":" + claimed : "") +
                (assessedAmt != null ? ",\"assessedAmount\":" + assessedAmt : "") +
                (fromPotId != null ? ",\"fromPot\":\"" + fromPotId + "\"" : "") +
                (toPotId != null ? ",\"toPot\":\"" + toPotId + "\"" : "") +
                (force ? ",\"force\":true" : "") +
                (ownPost ? ",\"ownPost\":true" : "") +
                ",\"number\":\"" + number + "\",\"status\":\"" + newStatus + "\"" +
                "}");

        domainEvents.publish(me.getOrgId(), EventType.CASH_MOVEMENT_POSTED, "cash_movement", id, projectId,
                DomainEventService.payload("movementId", id, "movementType", type, "amount", amount,
                        "fromPotId", fromPotId, "toPotId", toPotId, "force", force ? "true" : null));

        return new PostResponse(id, newStatus, visibility.hiddenFromCaller(fromPotId) ? null : fromPotBalanceAfter);
    }

    /** Backward-compat overload — defaults force=false. */
    @Transactional
    public PostResponse postMovement(Authentication auth, UUID id) {
        return postMovement(auth, id, false);
    }

    /**
     * VOID a POSTED movement → VOID (immutable, ignored in balance), or cancel a sending still IN_TRANSIT.
     * D142 (`47` M1–M3, M6): never on a reversed movement or a reversal, never leaves the receiving box below zero,
     * above the company's limit only by the gérant.
     * Reason is required. Caller must be OWNER/FINANCE/DIRECTION.
     */
    @Transactional
    public MovementResponse voidMovement(Authentication auth, UUID id, VoidRequest req) {
        AppUser me = cashAccess.currentUser(auth);
        cashAccess.requireCanPostOrVoid(auth, me, "CASH_VOID");

        if (req == null || req.reason() == null || req.reason().isBlank()) {
            throw new BadRequestException("REASON_REQUIRED",
                    "Un motif d'annulation est obligatoire");
        }

        Map<String, Object> row = movementRows.fetchMovementForUpdate(id, me.getOrgId());
        String status = (String) row.get("status");
        boolean inTransit = "IN_TRANSIT".equals(status);
        if (!"POSTED".equals(status) && !inTransit) {
            throw new BusinessRuleException("MOVEMENT_NOT_POSTED",
                    "Seul un mouvement comptabilisé ou en transit peut être annulé.");
        }
        if (row.get("reverses_id") != null) {
            throw new BusinessRuleException("IS_REVERSAL",
                    "Ce mouvement est une contre-passation : il ne s'annule pas, saisissez plutôt le bon mouvement.");
        }
        if (ledger.isReversed(id)) {
            throw new BusinessRuleException("ALREADY_REVERSED",
                    "Ce mouvement a déjà été contre-passé : l'annuler en plus corrigerait deux fois.");
        }
        ledger.checkCorrection(me, (BigDecimal) row.get("amount"));
        // The money received leaves the box again: it must still be there.
        if (!inTransit && row.get("to_pot_id") != null) {
            BigDecimal arrived = row.get("received_amount") != null
                    ? (BigDecimal) row.get("received_amount") : (BigDecimal) row.get("amount");
            requireSufficientBalance((UUID) row.get("to_pot_id"), me.getOrgId(), arrived, true);
        }

        jdbc.update("""
                update cash_movement set
                  status = 'VOID', voided_by = ?, voided_at = now(), void_reason = ?
                where id = ? and org_id = ?
                """, me.getId(), req.reason().trim(), id, me.getOrgId());

        // Enriched audit (TASK 1 hardening) — include amount, movementType, pot,
        // and partyId so the timeline answers "what was voided, for how much,
        // from which caisse, to whom" without re-querying the movement.
        BigDecimal voidedAmount = (BigDecimal) row.get("amount");
        String voidedType = (String) row.get("movement_type");
        UUID fromPotId = (UUID) row.get("from_pot_id");
        UUID toPotId = (UUID) row.get("to_pot_id");
        UUID partyId = (UUID) row.get("party_id");
        UUID projectId = (UUID) row.get("project_id");
        audit.log("CASH_MOVEMENT_VOIDED", "cash_movement", id,
                "{\"reason\":\"" + jsonEscape(req.reason().trim()) + "\"" +
                ",\"voidedBy\":\"" + me.getId() + "\"" +
                (inTransit ? ",\"wasInTransit\":true" : "") +
                ",\"amount\":" + voidedAmount +
                ",\"movementType\":\"" + voidedType + "\"" +
                (fromPotId != null ? ",\"fromPotId\":\"" + fromPotId + "\"" : "") +
                (toPotId != null ? ",\"toPotId\":\"" + toPotId + "\"" : "") +
                (partyId != null ? ",\"partyId\":\"" + partyId + "\"" : "") +
                (projectId != null ? ",\"projectId\":\"" + projectId + "\"" : "") +
                "}");

        return getMovement(auth, id);
    }

    // ══════════════════════════════════════════════════════════════
    //  TASK 6 — REQUEST VOID (finance asks, owner voids)
    // ══════════════════════════════════════════════════════════════

    /**
     * POST /api/cash/movements/{id}/request-void
     *
     * <p>Finance (who can POST but NOT VOID) can request a void. This:
     * <ul>
     *   <li>Sets void_requested_at + void_request_reason on the movement;</li>
     *   <li>Audits CASH_VOID_REQUESTED with the reason + who requested;</li>
     *   <li>Does NOT void the movement — the owner still calls the existing
     *       void endpoint with their own reason.</li>
     * </ul>
     *
     * <p>Only works on POSTED movements (can't request void on a DRAFT or
     * already-VOID movement).
     *
     * <p>Permission: anyone with CASH_DRAFT can request (finance has it).
     * The owner sees the request on the movement detail and decides.
     */
    @Transactional
    public MovementResponse requestVoid(Authentication auth, UUID id, VoidRequestRequest req) {
        AppUser me = cashAccess.currentUser(auth);
        if (req == null || req.reason() == null || req.reason().isBlank()) {
            throw new BadRequestException("REASON_REQUIRED",
                    "Un motif de demande d'annulation est obligatoire");
        }

        Map<String, Object> row = movementRows.fetchMovementForUpdate(id, me.getOrgId());
        String status = (String) row.get("status");
        if (!"POSTED".equals(status)) {
            throw new BusinessRuleException("MOVEMENT_NOT_POSTED",
                    "Une demande d'annulation ne peut être faite que sur un mouvement POSTED. Statut actuel: " + status);
        }

        // Already requested? Allow re-request (updates the reason + timestamp).
        jdbc.update("""
                update cash_movement set
                  void_requested_at = now(),
                  void_request_reason = ?
                where id = ? and org_id = ?
                """, req.reason().trim(), id, me.getOrgId());

        audit.log("CASH_VOID_REQUESTED", "cash_movement", id,
                "{\"reason\":\"" + jsonEscape(req.reason().trim()) + "\"" +
                ",\"requestedBy\":\"" + me.getId() + "\"" +
                ",\"movementStatus\":\"POSTED\"}");

        return getMovement(auth, id);
    }

    // ══════════════════════════════════════════════════════════════
    //  PHASE 2 HOOK — auto-post a movement when a process completes
    // ══════════════════════════════════════════════════════════════

    /**
     * PHASE 2 entry point — called by ProcessService when a PAYMENT_APPROVAL
     * workflow reaches COMPLETED status. Flips the linked DRAFT movement to POSTED.
     *
     * The movement must already exist (created via submitPayment facade) and have
     * process_instance_id set to the process instance that just completed.
     *
     * Idempotent: if the movement is already POSTED, returns "POSTED" without
     * re-running the guards (so a retry after a partial failure is safe).
     *
     * If the movement is VOID (e.g. someone manually voided meanwhile), throws
     * BusinessRuleException — the caller (ProcessService.completeStep) will
     * see this and the @Transactional rollback will undo the step completion.
     *
     * @param movementId   the cash_movement.id to post
     * @param postedBy     the AppUser.id of the approver (typically the owner)
     * @return  "POSTED" on success
     */
    @Transactional
    public String onProcessCompletedPostMovement(UUID movementId, UUID postedBy) {
        // 1. Resolve poster's org (system call, no auth context)
        AppUser poster = users.findById(postedBy)
                .orElseThrow(() -> new IllegalStateException("Unknown poster: " + postedBy));
        UUID orgId = poster.getOrgId();

        // 2. Fetch movement with row lock
        Map<String, Object> row = movementRows.fetchMovementForUpdate(movementId, orgId);
        String status = (String) row.get("status");

        // 3. Idempotent: already POSTED → no-op
        if ("POSTED".equals(status)) {
            return "POSTED";
        }

        // 4. Must be DRAFT (VOID is a hard error — caller should not retry)
        if (!"DRAFT".equals(status)) {
            throw new BusinessRuleException("MOVEMENT_NOT_DRAFT",
                    "Le mouvement ne peut pas être POSTED automatiquement (statut actuel: " + status + ")");
        }

        String type = (String) row.get("movement_type");
        UUID fromPotId = (UUID) row.get("from_pot_id");
        UUID toPotId = (UUID) row.get("to_pot_id");
        BigDecimal amount = (BigDecimal) row.get("amount");
        String currency = (String) row.get("currency");
        BigDecimal claimed = (BigDecimal) row.get("claimed_amount");
        BigDecimal assessedAmt = (BigDecimal) row.get("assessed_amount");

        allocations.checkAtPosting(orgId, movementId);

        // 5. Negative balance guard for OUT / TRANSFER (same as manual post, pot row locked)
        if ("OUT".equals(type) || "TRANSFER".equals(type)) {
            requireSufficientBalance(fromPotId, orgId, amount, true);
        }

        // 6. Flip status → POSTED, with its number (V1.1, F8 series « OP »)
        String number = ledger.nextNumber(orgId, ((Date) row.get("movement_date")).toLocalDate());
        jdbc.update("""
                update cash_movement set
                  status = 'POSTED', number = ?, posted_by = ?, posted_at = now()
                where id = ? and org_id = ?
                """, number, postedBy, movementId, orgId);

        // 7. Audit (system-triggered, no auth context — use logAs)
        audit.logAs(orgId, postedBy, "CASH_MOVEMENT_POSTED", "cash_movement", movementId,
                "{\"type\":\"" + type + "\",\"amount\":" + amount +
                (claimed != null ? ",\"claimedAmount\":" + claimed : "") +
                (assessedAmt != null ? ",\"assessedAmount\":" + assessedAmt : "") +
                (fromPotId != null ? ",\"fromPot\":\"" + fromPotId + "\"" : "") +
                (toPotId != null ? ",\"toPot\":\"" + toPotId + "\"" : "") +
                ",\"autoPostedViaProcess\":true}");

        domainEvents.publish(orgId, EventType.CASH_MOVEMENT_POSTED, "cash_movement", movementId,
                (UUID) row.get("project_id"),
                DomainEventService.payload("movementId", movementId, "movementType", type, "amount", amount,
                        "fromPotId", fromPotId, "toPotId", toPotId, "autoPostedViaProcess", "true"));

        return "POSTED";
    }

    /**
     * V1.3 (D143): keeps the reason of a payment made without an invoice. The amount stays in « Sans facture ».
     * @return true when the beneficiary is a supplier, whose invoice is expected.
     */
    @Transactional
    public boolean noteSupplierWithoutInvoice(UUID movementId, UUID orgId, String reason) {
        if (blankToNull(reason) != null) {
            jdbc.update("update cash_movement set no_invoice_reason = ? where id = ? and org_id = ?",
                    reason.trim(), movementId, orgId);
        }
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from cash_movement m join party p on p.id = m.party_id
                                where m.id = ? and m.org_id = ? and p.type = 'SUPPLIER')
                """, Boolean.class, movementId, orgId));
    }

    /** V1.8 (D148): the photo of a cash voucher accepted from the site. Only while the payment waits for its approval. */
    @Transactional
    public void linkProof(UUID movementId, UUID orgId, UUID documentId) {
        if (jdbc.update("update cash_movement set document_id = ? where id = ? and org_id = ? and status = 'DRAFT'",
                documentId, movementId, orgId) > 0) {
            jdbc.update("insert into cash_movement_document (movement_id, document_id) values (?, ?) on conflict do nothing",
                    movementId, documentId);
        }
    }

    /**
     * Link a movement to a process instance (called by PaymentFacade after
     * starting a PAYMENT_APPROVAL workflow). Internal — no auth check, the
     * caller has already validated access.
     */
    @Transactional
    public void linkProcessInstance(UUID movementId, UUID processInstanceId, UUID orgId) {
        int updated = jdbc.update("""
                update cash_movement set process_instance_id = ?
                where id = ? and org_id = ? and status = 'DRAFT'
                """, processInstanceId, movementId, orgId);
        if (updated == 0) {
            // Movement vanished, isn't DRAFT, or wrong org — caller has a bug
            throw new BusinessRuleException("MOVEMENT_NOT_LINKABLE",
                    "Impossible de lier le mouvement au process (statut ou org mismatch)");
        }
    }

    /**
     * Handle the case where a PAYMENT_APPROVAL process was REJECTED.
     * Per spec: leave movement DRAFT, clear process_instance_id (so the user
     * can edit + resubmit), audit CASH_MOVEMENT_REJECTED. No status change.
     */
    @Transactional
    public void handleProcessRejected(UUID movementId, UUID orgId, UUID rejectedBy) {
        // Clear the link — movement goes back to "editable DRAFT, no workflow running"
        jdbc.update("""
                update cash_movement set process_instance_id = null
                where id = ? and org_id = ?
                """, movementId, orgId);

        // Audit (system-triggered — rejectedBy may not be the auth user if this
        // is called from ProcessService.rejectStep which has its own auth context,
        // but the auth.log() inside ProcessService already emitted STEP_REJECTED
        // and PROCESS_REJECTED. This is the cash-side audit trail.)
        audit.logAs(orgId, rejectedBy, "CASH_MOVEMENT_REJECTED", "cash_movement", movementId,
                "{\"reason\":\"process rejected\",\"rejectedBy\":\"" + rejectedBy + "\"}");
    }

    /**
     * Public read for subject_id resolution — used by ProcessService when
     * completing a step, to look up the movement tied to a process instance.
     * Returns the movement id if subject is CASH_MOVEMENT, else null.
     */
    public UUID findMovementIdForProcess(UUID processInstanceId, UUID orgId) {
        List<UUID> rows = jdbc.queryForList("""
                select id from cash_movement
                where process_instance_id = ? and org_id = ?
                limit 1
                """, UUID.class, processInstanceId, orgId);
        return rows.isEmpty() ? null : rows.get(0);
    }
}
