package tn.hydra.field;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.cash.count.BalanceVisibility;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * T56 (docs/modules/field/mes-tickets.md MA1 to MA6): « Mes tickets, mon avance » of the home page. My cash tickets by state, each number asked
 * to the list it opens, and for each box I hold the money not justified yet. Nothing about anybody else's tickets or boxes.
 */
@Service
public class MyTicketsQuery {

    /** amount: the sum written on these tickets. */
    public record Count(long count, BigDecimal amount) {}

    /**
     * left: money of the box that no accepted ticket explains yet. waiting: my tickets of this chantier sent but not counted yet.
     * inDrawer (T451, CF1): what must be in the box now, left less waiting, never below zero. ownMoney: what the holder paid above the box, or null.
     * countFirst: the box must be counted before its balance is read (D154), so the amounts are absent.
     */
    public record Box(UUID id, String name, BigDecimal left, BigDecimal waiting, boolean countFirst, BigDecimal inDrawer, BigDecimal ownMoney) {
        static Box of(UUID id, String name, BigDecimal left, BigDecimal waiting, boolean hidden) {
            if (hidden) return new Box(id, name, null, null, true, null, null);
            BigDecimal now = left.subtract(waiting);
            return new Box(id, name, left, waiting, false, now.max(BigDecimal.ZERO.min(left)), now.signum() < 0 && left.signum() >= 0 ? now.negate() : null);
        }
    }

    /** accepted: this month only. toFix: refused and not sent again. */
    public record Mine(Count toFix, Count waiting, Count accepted, List<Box> boxes) {}

    private final JdbcTemplate jdbc;
    private final SiteEntryQuery entries;
    private final BalanceVisibility visibility;

    public MyTicketsQuery(JdbcTemplate jdbc, SiteEntryQuery entries, BalanceVisibility visibility) {
        this.jdbc = jdbc;
        this.entries = entries;
        this.visibility = visibility;
    }

    /** Empty for a person who holds no box and has no ticket to follow: an empty card helps nobody. */
    @Transactional(readOnly = true)
    public Optional<Mine> read(Authentication auth, AppUser me) {
        Mine mine = new Mine(count(me, "TO_FIX"), count(me, "PENDING"), count(me, "ACCEPTED_MONTH"), boxes(auth, me));
        boolean nothing = mine.boxes().isEmpty() && mine.toFix().count() + mine.waiting().count() + mine.accepted().count() == 0;
        return nothing ? Optional.empty() : Optional.of(mine);
    }

    private Count count(AppUser me, String status) {
        SiteEntryQuery.EntryPage p = entries.list(me, new SiteEntryQuery.Filter(null, status, "CASH", "mine", null), 0, 1);
        return new Count(p.total(), p.totalAmount());
    }

    /** A ticket is counted when its payment is posted: until then (to check, or waiting for a visa) it is « waiting ». */
    List<Box> boxes(Authentication auth, AppUser me) {
        return jdbc.query("""
                select p.id, p.name,
                       coalesce((select sum(l.signed_amount) from cash_pot_leg l where l.pot_id = p.id), 0),
                       hydra_box_waiting(p.id)
                  from cash_pot p
                 where p.org_id = ? and p.holder_id = ? and p.active and p.type not in ('BANK', 'CURRENT') order by p.name
                """, (rs, i) -> {
            UUID id = rs.getObject(1, UUID.class);
            boolean hidden = visibility.hidden(auth, id);
            return Box.of(id, rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4), hidden);
        }, me.getOrgId(), me.getId());
    }
}
