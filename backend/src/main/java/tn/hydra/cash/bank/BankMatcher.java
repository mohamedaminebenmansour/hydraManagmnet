package tn.hydra.cash.bank;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * V1.2 (D140, `15` §7.1): links a bank line to a HYDRA movement of the same account. Automatic only when sure:
 * same account, same signed amount, dates within {@link #AUTO_DAYS} days, and exactly one candidate on both sides.
 * The amount of a movement for the account is its leg in {@code cash_pot_leg} (+ in, − out), posted or in transit.
 */
@Component
public class BankMatcher {

    public static final int AUTO_DAYS = 7;
    public static final int PROPOSAL_DAYS = 31;

    public record Proposal(UUID movementId, String number, LocalDate movementDate, String label, BigDecimal amount,
                           String partyName, int daysApart) {}

    /** Candidate pairs (line, movement) of one account; the line is still open and the movement not linked. */
    private static final String PAIRS = """
            select l.id as line_id, g.movement_id
              from bank_line l
              join cash_pot_leg g on g.org_id = l.org_id and g.pot_id = l.pot_id and g.signed_amount = l.amount
                                 and g.status in ('POSTED', 'IN_TRANSIT')
                                 and abs(g.movement_date - l.op_date) <= %d
             where l.org_id = ? and l.pot_id = ? and l.status = 'UNMATCHED'
               and not exists (select 1 from bank_seen b where b.movement_id = g.movement_id and b.pot_id = g.pot_id)
            """;

    private final JdbcTemplate jdbc;

    public BankMatcher(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Links every sure pair of the account; returns how many lines were linked. */
    public int autoMatch(UUID org, UUID potId) {
        return jdbc.update("with c as (" + PAIRS.formatted(AUTO_DAYS) + """
                ), sure as (
                  select line_id, movement_id from c
                   where line_id in (select line_id from c group by line_id having count(*) = 1)
                     and movement_id in (select movement_id from c group by movement_id having count(*) = 1)
                )
                update bank_line b set status = 'MATCHED', movement_id = sure.movement_id, matched_auto = true,
                       matched_at = now()
                  from sure where b.id = sure.line_id
                """, org, potId);
    }

    /** Movements a person may link to this line: same account and amount, within a month, closest first. */
    public List<Proposal> proposals(UUID org, UUID lineId) {
        return jdbc.query("""
                select m.id, m.number, m.movement_date, m.label, g.signed_amount, p.name as party_name,
                       abs(g.movement_date - l.op_date) as days
                  from bank_line l
                  join cash_pot_leg g on g.org_id = l.org_id and g.pot_id = l.pot_id and g.signed_amount = l.amount
                                     and g.status in ('POSTED', 'IN_TRANSIT')
                  join cash_movement m on m.id = g.movement_id
                  left join party p on p.id = m.party_id
                 where l.org_id = ? and l.id = ? and abs(g.movement_date - l.op_date) <= ?
                   and not exists (select 1 from bank_seen b where b.movement_id = g.movement_id and b.pot_id = g.pot_id)
                 order by days, m.movement_date
                 limit 10
                """, (rs, i) -> new Proposal(rs.getObject(1, UUID.class), rs.getString(2),
                rs.getDate(3).toLocalDate(), rs.getString(4), rs.getBigDecimal(5), rs.getString(6), rs.getInt(7)),
                org, lineId, PROPOSAL_DAYS);
    }
}
