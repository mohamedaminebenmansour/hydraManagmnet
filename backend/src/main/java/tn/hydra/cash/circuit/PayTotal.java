package tn.hydra.cash.circuit;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * What a limit is compared with (D138): this payment, and the others to the same person on the same chantier 30 days before or after it. Ten payments of 900 are
 * one payment of 9 000. The rule of the orders ({@code PurchaseOrderApproval.cumulative}), for the money.
 */
@Service
public class PayTotal {

    static final int DAYS = 30;

    /** A payment that left and was not taken back, or that waits for its approval. m: the payment. */
    static final String COUNTS = """
            m.movement_type = 'OUT' and m.reverses_id is null
            and (m.status = 'POSTED' and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
                 or m.status = 'DRAFT' and exists (select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING'))
            """;

    private final JdbcTemplate jdbc;

    public PayTotal(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** except: this payment itself, or the one it replaces. */
    public BigDecimal with(UUID orgId, UUID projectId, UUID partyId, BigDecimal amount, LocalDate day, UUID except) {
        if (partyId == null || projectId == null || amount == null || day == null) return amount;
        return amount.add(jdbc.queryForObject("select coalesce(sum(m.amount), 0) from cash_movement m where m.org_id = ? and m.project_id = ? and m.party_id = ?"
                + " and m.id is distinct from ? and m.movement_date between ?::date - " + DAYS + " and ?::date + " + DAYS + " and " + COUNTS,
                BigDecimal.class, orgId, projectId, partyId, except, day, day));
    }

    /** Two payments to the same person sent at the same moment wait for each other, so the second one counts the first. Until the end of the transaction. */
    public void lock(UUID orgId, UUID projectId, UUID partyId) {
        if (partyId != null) jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))::text", "pay-total|" + orgId + "|" + projectId + "|" + partyId);
    }
}
