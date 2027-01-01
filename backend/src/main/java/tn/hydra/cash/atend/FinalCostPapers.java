package tn.hydra.cash.atend;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.market.extra.ExtraQuery;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** T413 (QP2, QP3, QP6): the papers behind the parts of the cost at the end. It only reads. */
@Service
public class FinalCostPapers {

    /**
     * kind: ORDER, CONTRACT or EXTRA. amount: what is still to come, null when it cannot be said (no price, not signed). worth: the whole paper. why: NO_PRICE, NOT_SIGNED or null.
     */
    public record Paper(String kind, UUID id, String reference, String who, LocalDate day, BigDecimal worth, BigDecimal amount, String why) {}

    private final JdbcTemplate jdbc;
    private final ExtraQuery extras;

    public FinalCostPapers(JdbcTemplate jdbc, ExtraQuery extras) {
        this.jdbc = jdbc;
        this.extras = extras;
    }

    /** QP2. opened: the day of the starting position, null without one. */
    BigDecimal spent(AppUser me, UUID project, LocalDate opened) {
        Date after = opened == null ? null : Date.valueOf(opened);
        return money(jdbc.queryForObject("select coalesce(sum(cost), 0) from cost_part where org_id = ? and project_id = ? and (?::date is null or doc_date > ?::date)",
                BigDecimal.class, me.getOrgId(), project, after, after));
    }

    /** QP3: the orders, then the contracts. Nothing left and nothing to say: not in the list. */
    List<Paper> ordered(AppUser me, UUID project, LocalDate today) {
        List<Paper> out = new ArrayList<>(jdbc.query("""
                select o.id, coalesce(o.reference, 'Commande'), t.name, o.ordered_at, o.asked * p.share, round(o.left_ht * p.share, 3), o.unpriced
                  from (select id, sum(percent) / 100 as share from cost_part where org_id = ? and project_id = ? and kind = 'BC' group by id) p
                  join order_left o on o.id = p.id left join party t on t.id = o.party_id
                 where o.org_id = ? and (o.left_ht > 0 or o.unpriced) order by o.ordered_at, o.reference
                """, (rs, n) -> new Paper("ORDER", rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class), money(rs.getBigDecimal(5)),
                rs.getBigDecimal(6), rs.getBoolean(7) ? "NO_PRICE" : null), me.getOrgId(), project, me.getOrgId()));
        out.addAll(jdbc.query("""
                select c.id, c.reference, t.name, coalesce(c.signed_on, c.created_at::date), c.signed_on is not null, round(w.worth / v.part, 3), round(w.rest / v.part, 3)
                  from sub_contract c join party t on t.id = c.party_id
                 cross join lateral (select case when c.price_basis = 'HT' then 1 else 1 + hydra_sub_vat(c.id, c.vat_rate, ?::date) / 100 end as part) v
                 cross join lateral (select coalesce(sum(q.asked * l.unit_price), 0) as worth, coalesce(sum(greatest(q.asked - q.done, 0) * l.unit_price), 0) as rest
                                       from sub_contract_line l
                                      cross join lateral (select l.quantity + coalesce((select sum(d.quantity_delta) from sub_amendment_line d where d.contract_line_id = l.id), 0) as asked,
                                                                 coalesce((select sum(x.quantity) from sub_attachment_line x join sub_attachment a on a.id = x.attachment_id
                                                                            where x.contract_line_id = l.id and a.status = 'VALIDATED' and a.archived_at is null), 0) as done) q
                                      where l.contract_id = c.id) w
                 where c.org_id = ? and c.project_id = ? and c.archived_at is null and c.received_on is null and w.rest > 0 order by 4, 2
                """, (rs, n) -> new Paper("CONTRACT", rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class), rs.getBigDecimal(6),
                rs.getBoolean(5) ? rs.getBigDecimal(7) : null, rs.getBoolean(5) ? null : "NOT_SIGNED"), Date.valueOf(today), me.getOrgId(), project));
        return out;
    }

    /** QP6: done, and the client has not said yes. */
    List<Paper> extras(AppUser me, UUID project) {
        return extras.waiting(me, project).stream().map(r -> new Paper("EXTRA", r.id(), r.what(), r.askedBy(), r.day(), r.amount(), r.amount(), r.amount() == null ? "NO_PRICE" : null)).toList();
    }

    static BigDecimal sum(List<Paper> papers) { return money(papers.stream().map(Paper::amount).filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add)); }

    static BigDecimal money(BigDecimal v) { return v.setScale(3, RoundingMode.HALF_UP); }
}
