package tn.hydra.cash.bank;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * D154: is the money of this bank line already in HYDRA? One movement of the same amount, or 2 to 6 whose sum is the
 * amount (a grouped transfer), on the same account, within a month, that no bank line has shown yet. Only a
 * suggestion: a person decides. Smallest group first, then the closest dates.
 */
@Component
public class BankGroupFinder {

    static final int DAYS = 30;
    static final int MAX_PARTS = 6;
    private static final int MAX_CANDIDATES = 40;
    private static final int MAX_STEPS = 300_000;

    private final JdbcTemplate jdbc;

    public BankGroupFinder(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Empty when nothing already entered explains the line. */
    public List<BankMatcher.Proposal> find(UUID org, UUID lineId) {
        List<BankMatcher.Proposal> all = jdbc.query("""
                select m.id, m.number, m.movement_date, m.label, g.signed_amount, p.name,
                       abs(g.movement_date - l.op_date) as days
                  from bank_line l
                  join cash_pot_leg g on g.org_id = l.org_id and g.pot_id = l.pot_id
                                     and sign(g.signed_amount) = sign(l.amount) and abs(g.signed_amount) <= abs(l.amount)
                                     and abs(g.movement_date - l.op_date) <= ?
                  join cash_movement m on m.id = g.movement_id and m.reverses_id is null
                  left join party p on p.id = m.party_id
                 where l.org_id = ? and l.id = ?
                   and not exists (select 1 from bank_seen b where b.movement_id = m.id and b.pot_id = l.pot_id)
                   and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
                 order by days, m.movement_date, m.id
                 limit ?
                """, (rs, i) -> new BankMatcher.Proposal(rs.getObject(1, UUID.class), rs.getString(2),
                rs.getDate(3).toLocalDate(), rs.getString(4), rs.getBigDecimal(5), rs.getString(6), rs.getInt(7)),
                DAYS, org, lineId, MAX_CANDIDATES);
        if (all.isEmpty()) return all;
        BigDecimal target = jdbc.queryForObject("select abs(amount) from bank_line where id = ?", BigDecimal.class, lineId);
        return pick(millimes(all.stream().map(p -> p.amount().abs()).toList()), target.movePointRight(3).longValueExact())
                .stream().map(all::get).toList();
    }

    private static long[] millimes(List<BigDecimal> amounts) {
        return amounts.stream().mapToLong(a -> a.movePointRight(3).longValueExact()).toArray();
    }

    /** Positions of the smallest group whose sum is the target; the order of the amounts is the order of preference. */
    static List<Integer> pick(long[] amounts, long target) {
        int[] steps = {0};
        for (int size = 1; size <= Math.min(MAX_PARTS, amounts.length); size++) {
            List<Integer> found = new ArrayList<>();
            if (search(amounts, target, size, 0, found, steps)) return found;
        }
        return List.of();
    }

    private static boolean search(long[] amounts, long left, int size, int from, List<Integer> found, int[] steps) {
        if (size == 0) return left == 0;
        if (left <= 0) return false;
        for (int i = from; i <= amounts.length - size; i++) {
            if (++steps[0] > MAX_STEPS) return false;
            if (amounts[i] > left) continue;
            found.add(i);
            if (search(amounts, left - amounts[i], size - 1, i + 1, found, steps)) return true;
            found.remove(found.size() - 1);
        }
        return false;
    }
}
