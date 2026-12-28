package tn.hydra.cash.count;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.cash.ledger.LedgerRules;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T350 (docs/modules/cash/README.md): the small missing amounts of a cash count, accepted without a decision. One of them says nothing; their total does.
 * Money in excess is never taken off: missing and surplus stay apart (ESP-04).
 */
@Service
public class SmallGaps {

    static final int DAYS = 30;

    /** One box and the person who held it. */
    public record Row(UUID potId, String potName, UUID holderId, String holderName, int counts, BigDecimal missing) {}

    /** limit: above this total of 30 days, for a box or a person, the next one waits for a decision. */
    public record Page(List<Row> items, LocalDate from, LocalDate to, BigDecimal total, BigDecimal limit) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final LedgerRules rules;

    SmallGaps(JdbcTemplate jdbc, AppUserRepository users, LedgerRules rules) {
        this.jdbc = jdbc;
        this.users = users;
        this.rules = rules;
    }

    /** With this one, the 30 days pass the limit of the company for the box or for the person. Counted again after each decision of a person: that person saw them. */
    boolean above(UUID org, UUID pot, UUID holder, BigDecimal missing) {
        BigDecimal before = jdbc.queryForObject("""
                select greatest(coalesce(sum(-g.amount) filter (where g.pot_id = k.pot), 0), coalesce(sum(-g.amount) filter (where g.holder_id = k.holder), 0))
                  from (select ?::uuid as pot, ?::uuid as holder) k
                  left join cash_gap g on g.org_id = ? and g.automatic and g.amount < 0 and g.created_at > now() - ? * interval '1 day'
                       and g.created_at > coalesce((select max(d.decided_at) from cash_gap d where d.org_id = g.org_id and d.status = 'DECIDED' and not d.automatic
                                                       and (d.pot_id = k.pot or d.holder_id = k.holder)), '-infinity')
                """, BigDecimal.class, pot, holder, org, DAYS);
        return before.add(missing).compareTo(rules.smallGapTotal(org)) > 0;
    }

    Page page(Authentication auth, UUID pot, LocalDate from, LocalDate to) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
        LocalDate last = to == null ? LocalDate.now() : to, first = from == null ? last.minusDays(DAYS) : from;
        List<Row> rows = jdbc.query("""
                select g.pot_id, p.name, g.holder_id, coalesce(h.full_name, h.email), count(*), sum(-g.amount)
                  from cash_gap g join cash_pot p on p.id = g.pot_id left join app_user h on h.id = g.holder_id
                 where g.org_id = ? and g.automatic and g.amount < 0 and g.created_at >= ?::date and g.created_at < ?::date + 1
                   and (?::uuid is null or g.pot_id = ?::uuid) and (? or hydra_sees_pot(g.pot_id, ?))
                 group by g.pot_id, p.name, g.holder_id, h.full_name, h.email order by 6 desc, 2
                """, (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getInt(5), rs.getBigDecimal(6)),
                me.getOrgId(), first.toString(), last.toString(), pot, pot, Boolean.TRUE.equals(me.getIsOwner()), me.getId());
        return new Page(rows, first, last, rows.stream().map(Row::missing).reduce(BigDecimal.ZERO, BigDecimal::add), rules.smallGapTotal(me.getOrgId()));
    }
}
