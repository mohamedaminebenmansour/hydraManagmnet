package tn.hydra.cash.movement;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/** An approval belongs to one payment (D351): the amount, the person and the chantier it was asked for. A posted payment is never posted again, so it serves once. */
@Component
class ApprovalOfPayment {

    private final JdbcTemplate jdbc;

    ApprovalOfPayment(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** Kept when the circuit starts. */
    void remember(UUID movement, UUID instance, UUID org) {
        jdbc.update("update process_instance i set asked_amount = m.amount, asked_party_id = m.party_id from cash_movement m where i.id = ? and i.org_id = ? and m.id = ? and m.org_id = i.org_id",
                instance, org, movement);
    }

    /** row: the payment, as {@link MovementRows} reads it. */
    boolean fits(Map<String, Object> row, UUID instance) {
        return instance != null && instance.equals(row.get("process_instance_id")) && Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from process_instance where id = ? and org_id = ? and subject_type = 'CASH_MOVEMENT' and subject_id = ?
                                  and asked_amount = ? and asked_party_id is not distinct from ? and project_id is not distinct from ?)
                """, Boolean.class, instance, row.get("org_id"), row.get("id"), row.get("amount"), row.get("party_id"), row.get("project_id")));
    }

    boolean completed(UUID instance) {
        return instance != null && Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from process_instance where id = ? and status = 'COMPLETED')", Boolean.class, instance));
    }
}
