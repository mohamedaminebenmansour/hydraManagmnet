package tn.hydra.field;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.cash.count.BalanceVisibility;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T68 (docs/modules/field/ma-caisse.md MC1 to MC6): « Ma caisse », the boxes this person holds and what came in and out of them. Reads only.
 * A box must be held by the person AND pass {@code hydra_sees_pot}: the right to read other boxes gives nothing here.
 */
@Service
public class MyBoxQuery {

    /** untouched (T325): never counted and no money ever moved. toReceive: sent to the box, not received yet. Amounts are absent while the box must be counted first (D154). */
    public record MyBox(UUID id, String name, String siteName, BigDecimal left, BigDecimal waiting, BigDecimal toReceive, boolean countFirst,
                        Instant lastCountAt, boolean untouched, BigDecimal inDrawer, BigDecimal ownMoney) {}

    /**
     * amount: signed, as in the balance. transfer: money between two accounts; the other account is not named. onTheWay: sent, not received.
     * entryId: my ticket behind this line.
     */
    public record Line(UUID id, LocalDate date, String who, String label, BigDecimal amount, boolean transfer, boolean onTheWay, UUID entryId) {}

    public record LinePage(List<Line> items, long total, int page, int size, boolean countFirst) {}

    private static final int SIZE = 20;

    private static final String MINE = " p.org_id = ? and p.holder_id = ? and p.active and p.type not in ('BANK', 'CURRENT') and hydra_sees_pot(p.id, ?)";

    private final JdbcTemplate jdbc;
    private final MyTicketsQuery tickets;
    private final BalanceVisibility visibility;

    public MyBoxQuery(JdbcTemplate jdbc, MyTicketsQuery tickets, BalanceVisibility visibility) {
        this.jdbc = jdbc;
        this.tickets = tickets;
        this.visibility = visibility;
    }

    /** The two amounts of the home page, from the same query, so the two pages always agree. */
    @Transactional(readOnly = true)
    public List<MyBox> boxes(Authentication auth, AppUser me) {
        List<MyTicketsQuery.Box> amounts = tickets.boxes(auth, me);
        return jdbc.query("""
                select p.id, p.name, j.name,
                       (select coalesce(sum(m.amount), 0) from cash_movement m where m.org_id = p.org_id and m.to_pot_id = p.id and m.status = 'IN_TRANSIT'),
                       (select max(c.counted_at) from cash_count c where c.pot_id = p.id and c.status = 'COUNTED'),
                       not exists (select 1 from cash_pot_leg l where l.pot_id = p.id)
                  from cash_pot p left join project j on j.id = p.project_id
                 where""" + MINE + " order by p.name", (rs, i) -> {
            UUID id = rs.getObject(1, UUID.class);
            MyTicketsQuery.Box b = amounts.stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
            return new MyBox(id, rs.getString(2), rs.getString(3), b.left(), b.waiting(), b.countFirst() ? null : rs.getBigDecimal(4), b.countFirst(),
                    rs.getTimestamp(5) == null ? null : rs.getTimestamp(5).toInstant(), rs.getTimestamp(5) == null && rs.getBoolean(6), b.inDrawer(), b.ownMoney());
        }, me.getOrgId(), me.getId(), me.getId());
    }

    /** 404 for a box the person does not hold, whatever their rights. */
    void requireMine(AppUser me, UUID box) {
        if (jdbc.queryForList("select 1 from cash_pot p where p.id = ? and" + MINE, box, me.getOrgId(), me.getId(), me.getId()).isEmpty()) {
            throw new ResourceNotFoundException("POT_NOT_FOUND", "Caisse introuvable");
        }
    }

    /** What came in and out, newest first. Nothing before the count: the lines added up would give the balance. */
    @Transactional(readOnly = true)
    public LinePage lines(Authentication auth, AppUser me, UUID box, int page) {
        requireMine(me, box);
        int p = Math.max(page, 0);
        if (visibility.hidden(auth, box)) return new LinePage(List.of(), 0, p, SIZE, true);
        List<Line> items = jdbc.query("""
                select l.movement_id, l.movement_date, case when m.movement_type <> 'TRANSFER' then y.name end,
                       case when m.movement_type <> 'TRANSFER' then m.label end, l.signed_amount, m.movement_type = 'TRANSFER', l.status = 'IN_TRANSIT',
                       (select e.id from site_entry e where e.org_id = m.org_id and e.movement_id = m.id and e.author_id = ? limit 1)
                  from cash_pot_leg l join cash_movement m on m.id = l.movement_id left join party y on y.id = m.party_id
                 where l.pot_id = ? and l.org_id = ?
                 order by l.movement_date desc, m.created_at desc, m.id limit ? offset ?
                """, (rs, i) -> new Line(rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class), rs.getString(3), rs.getString(4), rs.getBigDecimal(5),
                rs.getBoolean(6), rs.getBoolean(7), rs.getObject(8, UUID.class)), me.getId(), box, me.getOrgId(), SIZE, (long) p * SIZE);
        long total = jdbc.queryForObject("select count(*) from cash_pot_leg where pot_id = ? and org_id = ?", Long.class, box, me.getOrgId());
        return new LinePage(items, total, p, SIZE, false);
    }
}
