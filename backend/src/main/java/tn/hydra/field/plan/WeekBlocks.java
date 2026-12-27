package tn.hydra.field.plan;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.user.AppUser;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T234 (docs/modules/field/semaine.md SW-5): what HYDRA already knows and that can stop the work of a week: a machine down, a stop still open, a request without its answer,
 * a delivery expected and not received. The chantier is already checked by {@link WeekPlan}. Read where it is written; each line only for who sees it on its own page.
 */
@Service
public class WeekBlocks {

    /** kind: MACHINE, STOP, REQUEST, DELIVERY. since: started, needed or expected on this day. late: that day is past. */
    public record Block(String kind, UUID id, String what, LocalDate since, boolean late) {}

    private final JdbcTemplate jdbc;

    public WeekBlocks(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Block> of(AppUser me, UUID site, LocalDate from, LocalDate to) {
        LocalDate today = LocalDate.now(WeekPlan.TUNIS);
        if (to.isBefore(today)) return List.of();                                     // a week that is over: its causes are said on its tasks
        UUID org = me.getOrgId(), who = me.getId();
        return jdbc.query("""
                select 'MACHINE' as kind, b.resource_id as id, r.name || ' : ' || b.what as what, b.started_on as since, true as late, 1 as rank from machine_breakdown b join site_resource r on r.id = b.resource_id
                 where b.org_id = ? and b.project_id = ? and b.repaired_on is null and hydra_has_permission(?, 'MACHINE_READ')
                union all
                select 'STOP', s.id, c.label || coalesce(' : ' || s.place, ''), s.started_on, true, 2 from mkt_stop s join mkt_stop_cause c on c.id = s.cause_id
                 where s.org_id = ? and s.project_id = ? and s.ended_on is null and s.cancelled_at is null and s.started_on <= ?
                union all
                select 'REQUEST', q.id, q.what, q.needed_on, q.needed_on < ?, 3 from site_request q
                 where q.org_id = ? and q.project_id = ? and q.status = 'PENDING' and coalesce(q.needed_on, ?) <= ? and (q.asked_by = ? or hydra_has_permission(?, 'FIELD_CHECK'))
                union all
                select 'DELIVERY', o.id, coalesce(o.number, o.reference, 'Commande') || coalesce(' — ' || y.name, ''), o.expected_at, o.expected_at < ?, 4 from purchase_order o left join party y on y.id = o.supplier_party_id
                 where o.org_id = ? and o.project_id = ? and o.status = 'CONFIRMED' and o.expected_at <= ? and hydra_has_permission(?, 'STOCK_VIEW')
                   and exists (select 1 from purchase_order_line l where l.purchase_order_id = o.id and l.qty_ordered > coalesce((select sum(v.qty_received) from bon_livraison_line v
                       join bon_livraison d on d.id = v.bon_livraison_id where v.bc_line_id = l.id and d.status = 'POSTED'), 0))
                order by rank, since nulls last, what limit 20
                """, (rs, i) -> new Block(rs.getString("kind"), rs.getObject("id", UUID.class), rs.getString("what"), rs.getDate("since") == null ? null : rs.getDate("since").toLocalDate(), rs.getBoolean("late")),
                org, site, who, org, site, Date.valueOf(to), Date.valueOf(today), org, site, Date.valueOf(from), Date.valueOf(to), who, who, Date.valueOf(today), org, site, Date.valueOf(to), who);
    }
}
