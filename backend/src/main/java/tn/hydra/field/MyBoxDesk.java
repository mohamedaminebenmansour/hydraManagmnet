package tn.hydra.field;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.cash.count.BalanceVisibility;
import tn.hydra.cash.count.CashCountService;
import tn.hydra.cash.count.CashGapService;
import tn.hydra.cash.ledger.TransitService;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T99 (D224, docs/modules/field/ma-caisse.md MC7 to MC10): what the holder does on the box he answers for: receive, count, sign, explain.
 * The rules stay in the cash services; this class only checks that the box is his, and that the thing belongs to this box.
 */
@Service
public class MyBoxDesk {

    /** amount: absent while the box must be counted first (D154). */
    public record Arrival(UUID id, LocalDate sentOn, BigDecimal amount) {}

    /** handover: the box was given to me with this amount. Otherwise somebody else counted my box. */
    public record ToSign(UUID id, String number, LocalDate countedOn, String countedBy, BigDecimal counted, BigDecimal expected, boolean handover) {}

    /** transit: missing from money that was sent. explanation: mine, already written. */
    public record Gap(UUID id, LocalDate openedOn, BigDecimal amount, boolean transit, String explanation) {}

    public record Todo(List<Arrival> arrivals, List<ToSign> toSign, List<Gap> gaps) {}

    private final JdbcTemplate jdbc;
    private final MyBoxQuery boxes;
    private final BalanceVisibility visibility;
    private final TransitService transit;
    private final CashCountService counts;
    private final CashGapService gaps;

    public MyBoxDesk(JdbcTemplate jdbc, MyBoxQuery boxes, BalanceVisibility visibility, TransitService transit, CashCountService counts, CashGapService gaps) {
        this.jdbc = jdbc;
        this.boxes = boxes;
        this.visibility = visibility;
        this.transit = transit;
        this.counts = counts;
        this.gaps = gaps;
    }

    @Transactional(readOnly = true)
    public Todo todo(Authentication auth, AppUser me, UUID box) {
        boxes.requireMine(me, box);
        boolean hidden = visibility.hidden(auth, box);
        List<Arrival> arrivals = jdbc.query("""
                select id, coalesce(posted_at::date, movement_date), amount from cash_movement
                 where org_id = ? and to_pot_id = ? and status = 'IN_TRANSIT' order by 2, id
                """, (rs, i) -> new Arrival(rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class), hidden ? null : rs.getBigDecimal(3)),
                me.getOrgId(), box);
        if (hidden) return new Todo(arrivals, List.of(), List.of());
        List<ToSign> toSign = jdbc.query("""
                select c.id, c.number, c.counted_at::date, coalesce(u.full_name, u.email), c.counted_amount, c.expected_amount,
                       c.handover_to = ? and c.handover_signed_at is null as handover
                  from cash_count c join app_user u on u.id = c.counted_by
                 where c.org_id = ? and c.pot_id = ? and c.status = 'COUNTED'
                   and (c.handover_to = ? and c.handover_signed_at is null
                        or c.holder_id = ? and c.counted_by <> ? and c.signed_at is null)
                 order by c.counted_at
                """, (rs, i) -> new ToSign(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, LocalDate.class), rs.getString(4),
                rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBoolean(7)), me.getId(), me.getOrgId(), box, me.getId(), me.getId(), me.getId());
        List<Gap> open = jdbc.query("""
                select id, created_at::date, amount, source = 'TRANSIT', explanation from cash_gap
                 where org_id = ? and pot_id = ? and holder_id = ? and status = 'OPEN' order by created_at
                """, (rs, i) -> new Gap(rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class), rs.getBigDecimal(3), rs.getBoolean(4), rs.getString(5)),
                me.getOrgId(), box, me.getId());
        return new Todo(arrivals, toSign, open);
    }

    @Transactional
    public void receive(Authentication auth, AppUser me, UUID box, UUID movement, TransitService.ConfirmRequest req) {
        boxes.requireMine(me, box);
        belongs("select 1 from cash_movement where id = ? and to_pot_id = ? and org_id = ?", movement, box, me, "Envoi d'argent introuvable");
        transit.receive(auth, movement, req);
    }

    @Transactional
    public CashCountService.CountResult count(Authentication auth, AppUser me, UUID box, CashCountService.CountRequest req) {
        boxes.requireMine(me, box);
        return counts.count(auth, box, req);
    }

    @Transactional
    public void sign(Authentication auth, AppUser me, UUID box, UUID count, CashCountService.SignRequest req) {
        boxes.requireMine(me, box);
        belongs("select 1 from cash_count where id = ? and pot_id = ? and org_id = ?", count, box, me, "Comptage introuvable");
        counts.sign(auth, count, req);
    }

    @Transactional
    public void explain(Authentication auth, AppUser me, UUID box, UUID gap, CashGapService.ExplainRequest req) {
        boxes.requireMine(me, box);
        belongs("select 1 from cash_gap where id = ? and pot_id = ? and org_id = ?", gap, box, me, "Écart introuvable");
        gaps.explain(auth, gap, req);
    }

    private void belongs(String sql, UUID id, UUID box, AppUser me, String message) {
        if (jdbc.queryForList(sql, id, box, me.getOrgId()).isEmpty()) throw new ResourceNotFoundException("NOT_FOUND", message);
    }
}
