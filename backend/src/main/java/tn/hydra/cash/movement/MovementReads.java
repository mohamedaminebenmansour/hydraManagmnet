package tn.hydra.cash.movement;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.cash.CashService.MovementDetailResponse;
import tn.hydra.cash.CashService.MovementResponse;
import tn.hydra.cash.CashService.MovementTimeline;
import tn.hydra.cash.CashService.MovementTimelineEvent;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.purchase.PurchaseOrderService;
import tn.hydra.user.AppUser;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static tn.hydra.cash.movement.CashText.toInstant;

/**
 * Reads movements: one, its detail, its history, the lists (T14). Writes nothing.
 */
@Service
public class MovementReads {

    private final JdbcTemplate jdbc;
    private final PurchaseOrderService purchaseOrders;
    private final CashAccess cashAccess;
    private final MovementRows movementRows;

    public MovementReads(JdbcTemplate jdbc, PurchaseOrderService purchaseOrders, CashAccess cashAccess, MovementRows movementRows) {
        this.jdbc = jdbc;
        this.purchaseOrders = purchaseOrders;
        this.cashAccess = cashAccess;
        this.movementRows = movementRows;
    }

    /** Single movement by id — must be in caller's org + caller must have project access. */
    public MovementResponse getMovement(Authentication auth, UUID id) {
        AppUser me = cashAccess.currentUser(auth);
        Map<String, Object> row = movementRows.fetchMovementForRead(id, me.getOrgId());
        cashAccess.requireMoneyVisible(me, row);
        return MovementRows.toMovementResponse(row);
    }

    /**
     * Richer GET — single movement with pot names, party name, project name,
     * postedBy name, voidedBy name. One JOINed query, no client-side N+1.
     */
    public MovementDetailResponse getMovementDetail(Authentication auth, UUID id) {
        AppUser me = cashAccess.currentUser(auth);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select m.id, m.org_id, m.movement_type, m.amount, m.currency, m.movement_date,
                       m.from_pot_id, fp.name as from_pot_name,
                       m.to_pot_id,   tp.name as to_pot_name,
                       m.project_id,  p.name as project_name,
                       m.party_id,    py.name as party_name, py.type as party_type,
                       m.label, m.note, m.status, m.process_instance_id,
                       m.claimed_amount, m.assessed_amount, m.variance_reason,
                       m.document_id, drv.file_name as document_name,
                       m.created_by,  m.created_at,
                       m.posted_by,   pbu.full_name as posted_by_name,  m.posted_at,
                       m.voided_by,   vu.full_name as voided_by_name,   m.voided_at,
                       m.void_reason, m.void_requested_at, m.void_request_reason,
                       m.payment_mode, m.payment_ref, m.voucher_no, m.nature, m.invoice_ref,
                       m.bc_id, bc.reference as bc_reference,
                       fac.id as facture_id, fac.reference as facture_reference,
                       m.money_kind, m.number, m.received_amount, m.received_at, m.reverses_id,
                       (select r.number from cash_movement r where r.id = m.reverses_id) as reverses_number,
                       (select r.id from cash_movement r where r.reverses_id = m.id) as reversed_by_id,
                       (select r.number from cash_movement r where r.reverses_id = m.id) as reversed_by_number,
                       tp.holder_id as to_pot_holder_id
                from cash_movement m
                left join cash_pot fp  on fp.id = m.from_pot_id
                left join cash_pot tp  on tp.id = m.to_pot_id
                left join project  p   on p.id  = m.project_id
                left join party    py  on py.id  = m.party_id
                left join app_user pbu on pbu.id = m.posted_by
                left join app_user vu  on vu.id  = m.voided_by
                left join document d   on d.id  = m.document_id
                left join lateral (
                    select r.file_name from document_revision r
                    where r.document_id = d.id
                    order by r.created_at desc
                    limit 1
                ) drv on m.document_id is not null
                left join purchase_order bc on bc.id = m.bc_id
                left join facture fac on fac.id = hydra_invoice_now(m.facture_id)
                where m.id = ? and m.org_id = ?
                """, id, me.getOrgId());
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("MOVEMENT_NOT_FOUND", "Mouvement introuvable");
        }
        Map<String, Object> row = rows.get(0);
        cashAccess.requireMoneyVisible(me, row);
        // Part 4.2 — compute material warnings if bc_id is set
        java.util.List<String> materialWarnings = java.util.List.of();
        UUID bcId = (UUID) row.get("bc_id");
        if (bcId != null) {
            materialWarnings = purchaseOrders.warningsToShow(auth, bcId);
        }
        return MovementRows.toMovementDetailResponse(row, materialWarnings, me);
    }

    /**
     * Movement timeline — ordered audit events for this movement.
     *
     * TASK 2 — "Merge event_log + process step completions ordered by time."
     *
     * Three event sources are UNIONED (all on event_log, joined to app_user
     * for the actor name, ordered by created_at asc):
     *
     *   (1) Direct cash_movement events — CASH_MOVEMENT_CREATED,
     *       CASH_MOVEMENT_SUBMITTED, CASH_MOVEMENT_POSTED, CASH_MOVEMENT_VOIDED
     *       (entity_type='cash_movement', entity_id=movementId).
     *
     *   (2) Process-instance lifecycle events for the PAYMENT_APPROVAL workflow
     *       whose subject is this movement — PROCESS_STARTED, PROCESS_COMPLETED,
     *       PROCESS_REJECTED, PROCESS_CANCELLED
     *       (entity_type='process_instance', pi.subject_type='CASH_MOVEMENT',
     *        pi.subject_id=movementId).
     *
     *   (3) Process-step events for every step of that workflow — STEP_STARTED,
     *       STEP_COMPLETED, STEP_REJECTED — so the owner can see exactly who
     *       approved what and when (entity_type='process_step_instance', joined
     *       through process_step_instance → process_instance → subject_id).
     *
     * All three queries resolve actor name in the same JOIN, so the merge is
     * a single SQL round-trip with zero client-side N+1.
     */
    public MovementTimeline getMovementTimeline(Authentication auth, UUID movementId) {
        AppUser me = cashAccess.currentUser(auth);
        // Validate movement exists + caller has access (reuses fetchMovementForRead)
        Map<String, Object> movement = movementRows.fetchMovementForRead(movementId, me.getOrgId());
        cashAccess.requireMoneyVisible(me, movement);

        // Fetch the snapshot fields (pot names, party name, project name)
        MovementDetailResponse snapshot = getMovementDetail(auth, movementId);

        // Merge: direct movement events + whole-process events + step events.
        // Each branch carries its own "source" tag so the UI can render
        // cash vs process rows distinctly if desired.
        List<Map<String, Object>> eventRows = jdbc.queryForList("""
                -- (1) Direct cash_movement events
                select el.action, el.created_at, el.user_id, u.full_name, el.details,
                       'cash_movement' as source
                from event_log el
                left join app_user u on u.id = el.user_id
                where el.entity_type = 'cash_movement' and el.entity_id = ?

                union all

                -- (2) Whole-process lifecycle events for the linked workflow
                select el.action, el.created_at, el.user_id, u.full_name, el.details,
                       'process_instance' as source
                from event_log el
                left join app_user u on u.id = el.user_id
                join process_instance pi on pi.id = el.entity_id
                where el.entity_type = 'process_instance'
                  and pi.subject_type = 'CASH_MOVEMENT'
                  and pi.subject_id = ?

                union all

                -- (3) Process-step events (STEP_STARTED / STEP_COMPLETED / STEP_REJECTED)
                -- joined through process_step_instance (instance_id) → process_instance (subject)
                select el.action, el.created_at, el.user_id, u.full_name, el.details,
                       'process_step' as source
                from event_log el
                left join app_user u on u.id = el.user_id
                join process_step_instance psi on psi.id = el.entity_id
                join process_instance pi on pi.id = psi.instance_id
                where el.entity_type = 'process_step_instance'
                  and pi.subject_type = 'CASH_MOVEMENT'
                  and pi.subject_id = ?

                order by created_at asc
                """, movementId, movementId, movementId);

        List<MovementTimelineEvent> events = eventRows.stream()
                .map(r -> new MovementTimelineEvent(
                        (String) r.get("action"),
                        toInstant(r.get("created_at")),
                        (UUID) r.get("user_id"),
                        (String) r.get("full_name"),
                        r.get("details") == null ? null : r.get("details").toString(),
                        (String) r.get("source")
                ))
                .toList();

        return new MovementTimeline(
                movementId,
                snapshot.movementType(),
                snapshot.amount(),
                snapshot.currency(),
                snapshot.claimedAmount(),
                snapshot.assessedAmount(),
                snapshot.varianceReason(),
                snapshot.status(),
                snapshot.fromPotName(),
                snapshot.toPotName(),
                snapshot.partyName(),
                snapshot.projectName(),
                snapshot.processInstanceId(),
                snapshot.documentId(),
                snapshot.documentName(),
                // V26 enriched fields (snapshot from getMovementDetail above)
                snapshot.paymentMode(),
                snapshot.paymentRef(),
                snapshot.voucherNo(),
                snapshot.nature(),
                snapshot.invoiceRef(),
                events
        );
    }

    /**
     * List movements with optional filters:
     *   potId      — from_pot_id OR to_pot_id = ?
     *   partyId    — party_id = ?
     *   projectId  — project_id = ?
     *   status     — DRAFT | POSTED | VOID
     *   from / to  — movement_date range (ISO yyyy-MM-dd)
     */
    public List<MovementResponse> listMovements(
            Authentication auth, UUID potId, UUID partyId, UUID projectId,
            String status, LocalDate from, LocalDate to, Integer size, int skip) {

        AppUser me = cashAccess.currentUser(auth);
        // If projectId filter, enforce project access
        if (projectId != null) cashAccess.requireProjectAccess(me, projectId);

        StringBuilder sql = new StringBuilder("""
                select id, org_id, movement_type, amount, currency, movement_date,
                       from_pot_id, to_pot_id, project_id, party_id, label, note, status,
                       process_instance_id, created_by, created_at, posted_by, posted_at,
                       voided_by, voided_at, void_reason,
                       claimed_amount, assessed_amount, variance_reason, document_id,
                       payment_mode, payment_ref, voucher_no, nature, invoice_ref, number, received_amount
                from cash_movement
                where org_id = ?
                """);
        List<Object> args = new ArrayList<>();
        args.add(me.getOrgId());

        if (potId != null) {
            sql.append(" and (from_pot_id = ? or to_pot_id = ?)");
            args.add(potId); args.add(potId);
        }
        if (partyId != null) {
            sql.append(" and party_id = ?");
            args.add(partyId);
        }
        if (projectId != null) {
            sql.append(" and project_id = ?");
            args.add(projectId);
        }
        if (status != null && !status.isBlank()) {
            sql.append(" and status = ?");
            args.add(status.trim().toUpperCase());
        }
        if (from != null) {
            sql.append(" and movement_date >= ?");
            args.add(Date.valueOf(from));
        }
        if (to != null) {
            sql.append(" and movement_date <= ?");
            args.add(Date.valueOf(to));
        }
        sql.append(" and hydra_sees_money(project_id, from_pot_id, to_pot_id, created_by, ?)");
        args.add(me.getId());
        sql.append(" order by movement_date desc, created_at desc, id");
        if (size != null) {
            sql.append(" limit ? offset ?");
            args.add(Math.clamp(size, 1, 500)); args.add(Math.max(0, skip));
        }

        return jdbc.queryForList(sql.toString(), args.toArray())
                .stream()
                .map(MovementRows::toMovementResponse)
                .toList();
    }

    /**
     * Richer list — same filters as listMovements, but returns MovementDetailResponse
     * with JOIN'd names. The frontend typically wants this version to avoid N+1
     * fetches per row.
     */
    public List<MovementDetailResponse> listMovementsDetail(
            Authentication auth, UUID potId, UUID partyId, UUID projectId,
            String status, LocalDate from, LocalDate to) {

        AppUser me = cashAccess.currentUser(auth);
        if (projectId != null) cashAccess.requireProjectAccess(me, projectId);

        StringBuilder sql = new StringBuilder("""
                select m.id, m.org_id, m.movement_type, m.amount, m.currency, m.movement_date,
                       m.from_pot_id, fp.name as from_pot_name,
                       m.to_pot_id,   tp.name as to_pot_name,
                       m.project_id,  p.name as project_name,
                       m.party_id,    py.name as party_name, py.type as party_type,
                       m.label, m.note, m.status, m.process_instance_id,
                       m.claimed_amount, m.assessed_amount, m.variance_reason,
                       m.document_id, d.title as document_name,
                       m.created_by,  m.created_at,
                       m.posted_by,   pbu.full_name as posted_by_name,  m.posted_at,
                       m.voided_by,   vu.full_name as voided_by_name,   m.voided_at,
                       m.void_reason, m.void_requested_at, m.void_request_reason,
                       m.payment_mode, m.payment_ref, m.voucher_no, m.nature, m.invoice_ref,
                       m.bc_id, bc.reference as bc_reference,
                       fac.id as facture_id, fac.reference as facture_reference,
                       m.money_kind, m.number, m.received_amount, m.received_at, m.reverses_id,
                       (select r.number from cash_movement r where r.id = m.reverses_id) as reverses_number,
                       (select r.id from cash_movement r where r.reverses_id = m.id) as reversed_by_id,
                       (select r.number from cash_movement r where r.reverses_id = m.id) as reversed_by_number,
                       tp.holder_id as to_pot_holder_id
                from cash_movement m
                left join cash_pot fp  on fp.id = m.from_pot_id
                left join cash_pot tp  on tp.id = m.to_pot_id
                left join project  p   on p.id  = m.project_id
                left join party    py  on py.id  = m.party_id
                left join app_user pbu on pbu.id = m.posted_by
                left join app_user vu  on vu.id  = m.voided_by
                left join document d   on d.id  = m.document_id
                left join purchase_order bc on bc.id = m.bc_id
                left join facture fac on fac.id = hydra_invoice_now(m.facture_id)
                where m.org_id = ?
                """);
        List<Object> args = new ArrayList<>();
        args.add(me.getOrgId());

        if (potId != null) {
            sql.append(" and (m.from_pot_id = ? or m.to_pot_id = ?)");
            args.add(potId); args.add(potId);
        }
        if (partyId != null) {
            sql.append(" and m.party_id = ?");
            args.add(partyId);
        }
        if (projectId != null) {
            sql.append(" and m.project_id = ?");
            args.add(projectId);
        }
        if (status != null && !status.isBlank()) {
            sql.append(" and m.status = ?");
            args.add(status.trim().toUpperCase());
        }
        if (from != null) {
            sql.append(" and m.movement_date >= ?");
            args.add(Date.valueOf(from));
        }
        if (to != null) {
            sql.append(" and m.movement_date <= ?");
            args.add(Date.valueOf(to));
        }
        sql.append(" and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)");
        args.add(me.getId());
        sql.append(" order by m.movement_date desc, m.created_at desc");

        return jdbc.queryForList(sql.toString(), args.toArray())
                .stream()
                .map(row -> MovementRows.toMovementDetailResponse(row, java.util.List.of(), me))
                .toList();
    }
}
