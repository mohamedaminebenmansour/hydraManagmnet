package tn.hydra.cash.count;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import tn.hydra.cash.CashService.BalanceResponse;

import java.util.UUID;

/**
 * D154: who must count a cash box does not read its balance first, otherwise they copy it. Hidden from the holder when
 * the count is due, and from the person asked for a surprise count. The holder is never told about a surprise count
 * (D144), so nothing changes on their screen. Never hidden from the gérant.
 */
@Component
public class BalanceVisibility {

    private static final String HIDDEN = """
            select exists (
              select 1 from cash_pot p join app_user u on u.org_id = p.org_id and lower(u.email) = lower(?)
               where p.type <> 'BANK' and not coalesce(u.is_owner, false)
                 and (p.holder_id = u.id and p.count_every_days is not null
                      and greatest(p.count_since, (select max(c.counted_at) from cash_count c
                                                    where c.pot_id = p.id and c.status = 'COUNTED'))
                          < now() - p.count_every_days * interval '1 day'
                      or exists (select 1 from cash_count q
                                  where q.pot_id = p.id and q.status = 'REQUESTED' and q.assigned_to = u.id))
            """;

    private final JdbcTemplate jdbc;

    public BalanceVisibility(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean hidden(Authentication auth, UUID potId) {
        if (auth == null || potId == null) return false;
        return Boolean.TRUE.equals(jdbc.queryForObject(HIDDEN + " and p.id = ?)", Boolean.class, auth.getName(), potId));
    }

    /** T19: this person must count some box first, so a total of the boxes is not shown either: it would give the answer. */
    public boolean hidesOne(Authentication auth) {
        return Boolean.TRUE.equals(jdbc.queryForObject(HIDDEN + ")", Boolean.class, auth.getName()));
    }

    /** Same question for the person whose request is running (refusal messages that would say the balance). */
    public boolean hiddenFromCaller(UUID potId) {
        return hidden(SecurityContextHolder.getContext().getAuthentication(), potId);
    }

    /** The balance as this person may read it: every amount is absent, never zero, when it is hidden. */
    public BalanceResponse mask(Authentication auth, BalanceResponse b) {
        return hidden(auth, b.potId())
                ? new BalanceResponse(b.potId(), null, b.currency(), null, null, null, null, null, true) : b;
    }
}
