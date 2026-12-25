package tn.hydra.home;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.cash.count.BalanceVisibility;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;

/**
 * The money block of the home page: totals of the accounts this person sees, from the view that gives every balance
 * ({@code cash_pot_leg}). An amount the person may not read is absent, never zero.
 */
@Service
public class HomeMoneyQuery {

    /** countFirst: a box must be counted before its balance is read (D154), so the total of the boxes is absent too. */
    public record Money(BigDecimal banks, BigDecimal boxes, boolean countFirst, BigDecimal inTransit, BigDecimal toPay, BigDecimal owed) {}

    private final JdbcTemplate jdbc;
    private final BalanceVisibility visibility;

    public HomeMoneyQuery(JdbcTemplate jdbc, BalanceVisibility visibility) {
        this.jdbc = jdbc;
        this.visibility = visibility;
    }

    /** toPay: left to pay within 7 days, already calculated for the « À payer » lines; null without that right. owed: everything on « À payer », the same total (T149). */
    @Transactional(readOnly = true)
    public Money read(Authentication auth, AppUser me, BigDecimal toPay, BigDecimal owed) {
        boolean countFirst = visibility.hidesOne(auth);
        return jdbc.queryForObject("""
                with mine as (select id, type from cash_pot where org_id = ? and type <> 'CURRENT' and active and hydra_sees_pot(id, ?)),
                     sums as (select p.type = 'BANK' as bank, coalesce(sum(l.signed_amount), 0) as total
                                from mine p left join cash_pot_leg l on l.pot_id = p.id group by 1)
                select (select total from sums where bank), (select total from sums where not bank),
                       (select coalesce(sum(m.amount), 0) from cash_movement m
                         where m.org_id = ? and m.status = 'IN_TRANSIT'
                           and (m.from_pot_id in (select id from mine) or m.to_pot_id in (select id from mine)))
                """, (rs, i) -> new Money(rs.getBigDecimal(1), countFirst ? null : rs.getBigDecimal(2), countFirst,
                rs.getBigDecimal(3), toPay, owed), me.getOrgId(), me.getId(), me.getOrgId());
    }
}
