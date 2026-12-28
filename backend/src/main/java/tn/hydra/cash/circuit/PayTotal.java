package tn.hydra.cash.circuit;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * What a limit is compared with (D138): this payment, and the others to the same person on the same chantier 30 days before or after it, and all those to come (D354). Ten payments of 900 are
 * one payment of 9 000. A payment without a name is added to the others without a name, of the same kind of cost: an empty name is not a way round the limit.
 * The rule of the orders ({@code PurchaseOrderApproval.cumulative}), for the money.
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

    /** The payments of one person; or, asked without a name, those of the same kind of cost. o: the other payment, m: this one. */
    static final String SAME = """
            (o.party_id = m.party_id or m.party_id is null and o.party_id is null and o.process_instance_id is not null and o.nature is not distinct from m.nature)
            """;

    /** 30 days around this payment; and what is still to come is one total with the last 30 days, however far its date is. o: the other payment, %s: the day of this one. */
    static final String NEAR = "(o.movement_date between %1$s - " + DAYS + " and %1$s + " + DAYS + " or o.movement_date > current_date or %1$s > current_date and o.movement_date >= current_date - " + DAYS + ")";

    private final JdbcTemplate jdbc;

    public PayTotal(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** except: this payment itself, or the one it replaces. */
    public BigDecimal with(UUID orgId, UUID projectId, UUID partyId, String nature, BigDecimal amount, LocalDate day, UUID except) {
        if (projectId == null || amount == null || day == null) return amount;
        return amount.add(jdbc.queryForObject("select coalesce(sum(o.amount), 0) from cash_movement o, (select ?::uuid as party_id, ?::text as nature, ?::date as day) m where o.org_id = ? and o.project_id = ? and " + SAME
                + " and o.id is distinct from ? and " + NEAR.formatted("m.day") + " and " + COUNTS.replace("m.", "o."),
                BigDecimal.class, partyId, blank(nature), day, orgId, projectId, except));
    }

    /** Two payments to the same person sent at the same moment wait for each other, so the second one counts the first. Until the end of the transaction. */
    public void lock(UUID orgId, UUID projectId, UUID partyId) {
        jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))::text", "pay-total|" + orgId + "|" + projectId + "|" + partyId);
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
