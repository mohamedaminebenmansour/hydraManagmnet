package tn.hydra.cash.movement;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.CashService.MovementResponse;
import tn.hydra.cash.CashService.PostResponse;
import tn.hydra.cash.CashService.VoidRequest;
import tn.hydra.cash.CashService.VoidRequestRequest;
import tn.hydra.cash.count.BalanceVisibility;
import tn.hydra.cash.count.CashCountRules;
import tn.hydra.cash.ledger.LedgerRules;
import tn.hydra.cash.ledger.PartnerTransfers;
import tn.hydra.cash.payable.AllocationService;
import tn.hydra.cash.rib.AccountCheck;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.event.DomainEventService;
import tn.hydra.event.EventType;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.util.Map;
import java.util.UUID;

import static tn.hydra.cash.movement.CashText.jsonEscape;

/**
 * Validates a movement, asks for its cancellation, cancels it (T14).
 * A validated movement is never edited: it is cancelled or reversed.
 */
@Service
public class MovementPosting {

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final CashAccess cashAccess;
    private final MovementRows movementRows;
    private final DomainEventService domainEvents;
    private final LedgerRules ledger;
    private final AllocationService allocations;
    private final CashCountRules counts;
    private final BalanceVisibility visibility;
    private final CashAccounts cashAccounts;
    private final MovementReads movementReads;
    private final ApprovalOfPayment approval;
    private final PartnerTransfers partners;
    private final AccountCheck accounts;

    public MovementPosting(JdbcTemplate jdbc, EventLogService audit, CashAccess cashAccess, MovementRows movementRows,
                           DomainEventService domainEvents, LedgerRules ledger, AllocationService allocations, CashCountRules counts,
                           BalanceVisibility visibility, CashAccounts cashAccounts, MovementReads movementReads, ApprovalOfPayment approval, PartnerTransfers partners, AccountCheck accounts) {
        this.accounts = accounts;
        this.partners = partners;
        this.approval = approval;
        this.jdbc = jdbc;
        this.audit = audit;
        this.cashAccess = cashAccess;
        this.movementRows = movementRows;
        this.domainEvents = domainEvents;
        this.ledger = ledger;
        this.allocations = allocations;
        this.counts = counts;
        this.visibility = visibility;
        this.cashAccounts = cashAccounts;
        this.movementReads = movementReads;
    }

    /**
     * POST a DRAFT movement → IMMUTABLE POSTED. Sets posted_at/by.
     * For OUT/TRANSFER: enforces no-negative-balance guard on from_pot.
     *
     * OUT movements require either:
     *   (a) the COMPLETED approval of this very payment ({@link ApprovalOfPayment}), OR
     *   (b) caller is owner AND ?force=true is explicitly passed.
     * This prevents "naked" OUT posting bypassing the approval workflow.
     * IN/TRANSFER are not affected (no workflow required for v1).
     */
    @Transactional
    public PostResponse postMovement(Authentication auth, UUID id, boolean force) {
        AppUser me = cashAccess.currentUser(auth);
        cashAccess.requireCanPostOrVoid(auth, me, "CASH_POST");

        Map<String, Object> row = movementRows.fetchMovementForUpdate(id, me.getOrgId());
        cashAccess.requireMoneyVisible(me, row);
        cashAccess.requireUse(me, "CASH_POST", (UUID) row.get("project_id"), (UUID) row.get("from_pot_id"), (UUID) row.get("to_pot_id"));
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
        if ("OUT".equals(type)) MoneyDay.require(((Date) row.get("movement_date")).toLocalDate());
        UUID fromPotId = (UUID) row.get("from_pot_id");
        UUID toPotId = (UUID) row.get("to_pot_id");
        BigDecimal amount = (BigDecimal) row.get("amount");
        UUID projectId = (UUID) row.get("project_id");
        UUID processInstanceId = (UUID) row.get("process_instance_id");
        BigDecimal claimed = (BigDecimal) row.get("claimed_amount");
        BigDecimal assessedAmt = (BigDecimal) row.get("assessed_amount");

        // Naked-OUT guard: OUT must come from a completed workflow (or owner force)
        if ("OUT".equals(type)) {
            boolean hasCompletedProcess = approval.completed(processInstanceId) && approval.fits(row, processInstanceId);
            if (!hasCompletedProcess && !force) {
                throw new BusinessRuleException("PAYMENT_REQUIRES_APPROVAL",
                        "Les sorties d'argent (OUT) doivent passer par le workflow PAYMENT_APPROVAL. " +
                        "Un paiement s'envoie en validation depuis « Payer ».");
            }
            if (force && !Boolean.TRUE.equals(me.getIsOwner())) {
                throw new BusinessRuleException("FORBIDDEN_FORCE",
                        "Le mode force nécessite OWNER");
            }
        }

        // V1.1 T4 (BR-X-07): above the company's limit, the author does not post their own movement.
        boolean ownPost = ledger.checkSelfPost(me, (UUID) row.get("created_by"), amount);
        if ("TRANSFER".equals(type)) partners.check(me, toPotId, amount);
        allocations.checkAtPosting(me.getOrgId(), id);
        counts.checkBeforeFeeding(me, type, toPotId);
        accounts.beforePosting(me, id, null);

        // Negative balance guard for OUT / TRANSFER (pot row locked)
        BigDecimal fromPotBalanceAfter = null;
        if ("OUT".equals(type) || "TRANSFER".equals(type)) {
            fromPotBalanceAfter = cashAccounts.requireSufficientBalance(fromPotId, me.getOrgId(), amount, true);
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
            cashAccounts.requireSufficientBalance((UUID) row.get("to_pot_id"), me.getOrgId(), arrived, true);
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

        return movementReads.getMovement(auth, id);
    }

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

        return movementReads.getMovement(auth, id);
    }
}
