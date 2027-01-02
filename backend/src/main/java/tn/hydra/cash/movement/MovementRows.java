package tn.hydra.cash.movement;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.cash.CashService.MovementDetailResponse;
import tn.hydra.cash.CashService.MovementResponse;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static tn.hydra.cash.movement.CashText.toInstant;

/**
 * One movement read from the database, and its translation for the screens (T14).
 */
@Service
public class MovementRows {

    private final JdbcTemplate jdbc;

    public MovementRows(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Fetch one movement row with lock (FOR UPDATE) — for post/void/attach. */
    public Map<String, Object> fetchMovementForUpdate(UUID id, UUID orgId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select id, org_id, movement_type, amount, currency, movement_date,
                       from_pot_id, to_pot_id, project_id, party_id, label, note, status,
                       process_instance_id, created_by, created_at, posted_by, posted_at,
                       voided_by, voided_at, void_reason,
                       claimed_amount, assessed_amount, variance_reason, document_id,
                       payment_mode, payment_ref, voucher_no, nature, invoice_ref,
                       bc_id, facture_id, money_kind, number, received_amount, reverses_id
                from cash_movement
                where id = ? and org_id = ?
                for update
                """, id, orgId);
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("MOVEMENT_NOT_FOUND",
                    "Mouvement introuvable");
        }
        return rows.get(0);
    }

    public Map<String, Object> fetchMovementForRead(UUID id, UUID orgId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select id, org_id, movement_type, amount, currency, movement_date,
                       from_pot_id, to_pot_id, project_id, party_id, label, note, status,
                       process_instance_id, created_by, created_at, posted_by, posted_at,
                       voided_by, voided_at, void_reason,
                       claimed_amount, assessed_amount, variance_reason, document_id,
                       payment_mode, payment_ref, voucher_no, nature, invoice_ref,
                       bc_id, hydra_invoice_now(facture_id) as facture_id, money_kind, number, received_amount, reverses_id
                from cash_movement
                where id = ? and org_id = ?
                """, id, orgId);
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("MOVEMENT_NOT_FOUND",
                    "Mouvement introuvable");
        }
        return rows.get(0);
    }

    public static MovementResponse toMovementResponse(Map<String, Object> row) {
        return new MovementResponse(
                (UUID) row.get("id"),
                (UUID) row.get("org_id"),
                (String) row.get("movement_type"),
                (BigDecimal) row.get("amount"),
                (String) row.get("currency"),
                ((Date) row.get("movement_date")).toLocalDate(),
                (UUID) row.get("from_pot_id"),
                (UUID) row.get("to_pot_id"),
                (UUID) row.get("project_id"),
                (UUID) row.get("party_id"),
                (String) row.get("label"),
                (String) row.get("note"),
                (String) row.get("status"),
                (UUID) row.get("process_instance_id"),
                (UUID) row.get("created_by"),
                toInstant(row.get("created_at")),
                (UUID) row.get("posted_by"),
                toInstant(row.get("posted_at")),
                (UUID) row.get("voided_by"),
                toInstant(row.get("voided_at")),
                (String) row.get("void_reason"),
                (BigDecimal) row.get("claimed_amount"),
                (BigDecimal) row.get("assessed_amount"),
                (String) row.get("variance_reason"),
                (UUID) row.get("document_id"),
                // V26 enriched fields
                (String) row.get("payment_mode"),
                (String) row.get("payment_ref"),
                (String) row.get("voucher_no"),
                (String) row.get("nature"),
                (String) row.get("invoice_ref"),
                (UUID) row.get("bc_id"),
                (UUID) row.get("facture_id"),
                (String) row.get("money_kind"),
                (String) row.get("number"),
                (BigDecimal) row.get("received_amount"),
                (UUID) row.get("reverses_id")
        );
    }

    /** Mapper for the richer response — uses JOIN'd columns (from_pot_name, etc.). */
    public static MovementDetailResponse toMovementDetailResponse(Map<String, Object> row,
                                                                   java.util.List<String> materialWarnings,
                                                                   AppUser viewer) {
        UUID holder = (UUID) row.get("to_pot_holder_id");
        boolean canConfirm = "IN_TRANSIT".equals(row.get("status")) && viewer != null
                && (viewer.getId().equals(holder) || Boolean.TRUE.equals(viewer.getIsOwner()));
        Object movementDateObj = row.get("movement_date");
        LocalDate movementDate = movementDateObj == null ? null
                : (movementDateObj instanceof Date d ? d.toLocalDate()
                    : LocalDate.parse(movementDateObj.toString()));
        return new MovementDetailResponse(
                (UUID) row.get("id"),
                (UUID) row.get("org_id"),
                (String) row.get("movement_type"),
                (BigDecimal) row.get("amount"),
                (String) row.get("currency"),
                movementDate,
                (UUID) row.get("from_pot_id"),
                (String) row.get("from_pot_name"),
                (UUID) row.get("to_pot_id"),
                (String) row.get("to_pot_name"),
                (UUID) row.get("project_id"),
                (String) row.get("project_name"),
                (UUID) row.get("party_id"),
                (String) row.get("party_name"),
                (String) row.get("party_type"),
                (String) row.get("label"),
                (String) row.get("note"),
                (String) row.get("status"),
                (UUID) row.get("process_instance_id"),
                (UUID) row.get("created_by"),
                toInstant(row.get("created_at")),
                (UUID) row.get("posted_by"),
                (String) row.get("posted_by_name"),
                toInstant(row.get("posted_at")),
                (UUID) row.get("voided_by"),
                (String) row.get("voided_by_name"),
                toInstant(row.get("voided_at")),
                (String) row.get("void_reason"),
                (BigDecimal) row.get("claimed_amount"),
                (BigDecimal) row.get("assessed_amount"),
                (String) row.get("variance_reason"),
                (UUID) row.get("document_id"),
                (String) row.get("document_name"),
                // V26 enriched fields
                (String) row.get("payment_mode"),
                (String) row.get("payment_ref"),
                (String) row.get("voucher_no"),
                (String) row.get("nature"),
                (String) row.get("invoice_ref"),
                // V28 (TASK 6) — void request flag
                toInstant(row.get("void_requested_at")),
                (String) row.get("void_request_reason"),
                (UUID) row.get("bc_id"),
                (String) row.get("bc_reference"),
                (UUID) row.get("facture_id"),
                (String) row.get("facture_reference"),
                materialWarnings != null ? materialWarnings : java.util.List.of(),
                (String) row.get("money_kind"),
                (String) row.get("number"),
                (BigDecimal) row.get("received_amount"),
                toInstant(row.get("received_at")),
                (UUID) row.get("reverses_id"),
                (String) row.get("reverses_number"),
                (UUID) row.get("reversed_by_id"),
                (String) row.get("reversed_by_number"),
                canConfirm
        );
    }
}
