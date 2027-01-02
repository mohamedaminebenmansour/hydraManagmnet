package tn.hydra.cash.movement;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.ledger.LedgerRules;
import tn.hydra.cash.payable.AllocationService;
import tn.hydra.cash.rib.AccountCheck;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.event.DomainEventService;
import tn.hydra.event.EventType;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static tn.hydra.cash.movement.CashText.blankToNull;

/**
 * The payment seen by the approval circuit: linked, accepted (then validated), refused (T14).
 * Called by the workflow only, never by a screen.
 */
@Service
public class MovementApproval {

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final MovementRows movementRows;
    private final DomainEventService domainEvents;
    private final LedgerRules ledger;
    private final AllocationService allocations;
    private final CashAccounts cashAccounts;
    private final ApprovalOfPayment approval;
    private final ControlGate gate;
    private final AccountCheck accounts;

    public MovementApproval(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit, MovementRows movementRows,
                            DomainEventService domainEvents, LedgerRules ledger, AllocationService allocations, CashAccounts cashAccounts, ApprovalOfPayment approval, ControlGate gate, AccountCheck accounts) {
        this.accounts = accounts;
        this.gate = gate;
        this.approval = approval;
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
        this.movementRows = movementRows;
        this.domainEvents = domainEvents;
        this.ledger = ledger;
        this.allocations = allocations;
        this.cashAccounts = cashAccounts;
    }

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
        accounts.beforePosting(poster, movementId, word(row, postedBy));

        // 5. Negative balance guard for OUT / TRANSFER (same as manual post, pot row locked)
        if ("OUT".equals(type) || "TRANSFER".equals(type)) {
            cashAccounts.requireSufficientBalance(fromPotId, orgId, amount, true);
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

    /** D351: the same payment as the one asked, and nothing else. */
    @Transactional
    public String postApproved(UUID movementId, UUID instanceId, UUID by) {
        UUID orgId = users.findById(by).orElseThrow(() -> new IllegalStateException("Unknown poster: " + by)).getOrgId();
        if (!approval.fits(movementRows.fetchMovementForUpdate(movementId, orgId), instanceId)) {
            throw new BusinessRuleException("PAYMENT_CHANGED",
                    "Ce paiement n'est plus celui qui a été demandé (montant, bénéficiaire ou chantier) : retirez la demande, corrigez, puis envoyez-la de nouveau.");
        }
        alone(orgId, movementId, instanceId, by);
        return onProcessCompletedPostMovement(movementId, by);
    }

    /** What this person wrote with the yes that ends the circuit, or null. */
    private String word(Map<String, Object> movement, UUID by) {
        return jdbc.queryForList("select s.comment from process_step_instance s where s.instance_id = ? and s.completed_by = ? and s.comment is not null order by s.completed_at desc nulls last limit 1",
                String.class, movement.get("process_instance_id"), by).stream().findFirst().orElse(null);
    }

    /** T431 (FF12): the same person asked, said every yes and pays. A small company may have one person: what happens is its choice. The reason is the word written with the last yes. */
    private void alone(UUID orgId, UUID movementId, UUID instanceId, UUID by) {
        record Paid(BigDecimal amount, UUID project) {}
        jdbc.query("""
                select m.amount, m.project_id from cash_movement m where m.id = ? and m.org_id = ? and m.movement_type = 'OUT' and m.created_by = ?
                   and not exists (select 1 from process_step_instance s where s.instance_id = ? and s.completed_by is not null and s.completed_by <> ?)
                """, (rs, i) -> new Paid(rs.getBigDecimal(1), rs.getObject(2, UUID.class)), movementId, orgId, by, instanceId, by).stream().findFirst().ifPresent(p -> {
            String why = jdbc.queryForList("select s.comment from process_step_instance s where s.instance_id = ? and s.comment is not null order by s.completed_at desc nulls last limit 1", String.class, instanceId).stream().findFirst().orElse(null);
            gate.pass(users.findById(by).orElseThrow(), "cash_movement", movementId, p.project(), List.of(new ControlGate.Found(Control.PAY_ALONE, p.amount(),
                    "La même personne a demandé, approuvé et payé. Une autre personne doit valider, ou un mot dit pourquoi.")), why);
        });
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
                                where m.id = ? and m.org_id = ? and p.type = 'SUPPLIER'
                                  and m.amount > (select coalesce(sum(a.amount), 0) from payment_allocation a where a.movement_id = m.id))
                """, Boolean.class, movementId, orgId));
    }

    /**
     * V1.8 (D148), T293: a photo of a cash voucher accepted from the site. The first one is the paper of the payment, the others stay beside it.
     * It may arrive after the payment is validated: it is added, it never takes the place of a paper already judged.
     */
    @Transactional
    public void linkProof(UUID movementId, UUID orgId, UUID documentId) {
        if (jdbc.update("insert into cash_movement_document (movement_id, document_id) select id, ? from cash_movement where id = ? and org_id = ? on conflict do nothing",
                documentId, movementId, orgId) > 0) {
            jdbc.update("update cash_movement set document_id = ? where id = ? and document_id is null", documentId, movementId);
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
        approval.remember(movementId, processInstanceId, orgId);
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
                "{\"reason\":\"refusé dans le circuit\",\"rejectedBy\":\"" + rejectedBy + "\"}");
    }

    /** The request was taken back before the approval: a draft again, and nobody « refused » it. */
    public void handleProcessWithdrawn(UUID movementId, UUID orgId, UUID by) {
        jdbc.update("update cash_movement set process_instance_id = null where id = ? and org_id = ? and status = 'DRAFT'", movementId, orgId);
        audit.logAs(orgId, by, "CASH_MOVEMENT_WITHDRAWN", "cash_movement", movementId, "{}");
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
