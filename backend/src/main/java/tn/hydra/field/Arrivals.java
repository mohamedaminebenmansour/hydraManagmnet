package tn.hydra.field;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * T372 (docs/modules/field/arrivee.md AR1 to AR5): « C'est arrivé ». The orders that a chantier waits for, and what the site said of a
 * truck. The site proposes, the office writes what is received: nothing here moves the stock.
 */
@Component
public class Arrivals {

    /** What the site may say; anything else is left out, never refused. */
    private static final Set<String> WORDS = Set.of("ALL", "MISSING", "DAMAGED");
    /** The phone shows a short list, the first awaited first. */
    private static final int MOST = 20;

    /** An order with something still to come. Never a price. */
    public record Awaited(UUID id, String label, String supplier, LocalDate expected, List<Line> lines) {}

    /** left: what is still to come. */
    public record Line(String item, BigDecimal left, String unit) {}

    /** What the site said. order: its number and its supplier, null when the site named none. */
    public record Arrival(String said, UUID orderId, String order, @JsonInclude(JsonInclude.Include.NON_NULL) Problem problem) {}

    /** T391: the signalement made from « il manque » or « abîmé ». has: who has it; told: who was told too. */
    public record Problem(UUID id, boolean open, String has, String told, String answer) {}

    private final JdbcTemplate jdbc;

    public Arrivals(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** By chantier of the company; the caller keeps the chantiers of this person only. */
    public Map<UUID, List<Awaited>> awaited(AppUser me) {
        Map<UUID, Map<UUID, Awaited>> out = new HashMap<>();
        jdbc.query("""
                select po.project_id, po.id, coalesce(po.number, po.reference, 'Commande') as label, t.name as supplier, po.expected_at, i.name as item, l.uom, l.qty_left
                  from purchase_order po join lateral (select x.item_id, x.uom, x.created_at, x.id, x.qty_ordered - hydra_line_received(x.id) as qty_left
                                                         from purchase_order_line x where x.purchase_order_id = po.id) l on l.qty_left > 0
                  join stock_item i on i.id = l.item_id left join party t on t.id = po.supplier_party_id
                 where po.org_id = ? and po.status = 'CONFIRMED' and po.project_id is not null order by po.expected_at nulls last, po.created_at, po.id, l.created_at, l.id
                """, rs -> {
            Map<UUID, Awaited> site = out.computeIfAbsent(rs.getObject(1, UUID.class), p -> new LinkedHashMap<>());
            UUID id = rs.getObject(2, UUID.class);
            if (!site.containsKey(id) && site.size() == MOST) return;
            site.computeIfAbsent(id, o -> awaited(rs)).lines().add(new Line(rs.getString("item"), plain(rs.getBigDecimal("qty_left")), rs.getString("uom")));
        }, me.getOrgId());
        Map<UUID, List<Awaited>> lists = new HashMap<>();
        out.forEach((site, orders) -> lists.put(site, List.copyOf(orders.values())));
        return lists;
    }

    /** 100 and not 1E+2 in the answer. */
    private static BigDecimal plain(BigDecimal v) { return new BigDecimal(v.stripTrailingZeros().toPlainString()); }

    private static Awaited awaited(ResultSet rs) {
        try {
            return new Awaited(rs.getObject("id", UUID.class), rs.getString("label"), rs.getString("supplier"), rs.getObject("expected_at", LocalDate.class), new ArrayList<>());
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** AR2: a truck is never stopped. An order closed meanwhile is kept; one of another chantier or company is left out, and the entry still comes in. */
    UUID known(AppUser me, UUID project, UUID order) {
        return order == null || jdbc.queryForList("select 1 from purchase_order where id = ? and org_id = ? and project_id = ?", order, me.getOrgId(), project).isEmpty() ? null : order;
    }

    static String word(String said) { return said != null && WORDS.contains(said) ? said : null; }

    /** Null: the site said nothing of it, like the office and an application of before. */
    Arrival of(AppUser me, UUID entry) {
        return jdbc.query("""
                select e.arrived, po.id, concat_ws(' — ', coalesce(po.number, po.reference, 'Commande'), t.name), k.id, k.status not in ('RESOLVED', 'CLOSED', 'CANCELLED'), coalesce(h.full_name, h.email),
                       (select string_agg(coalesce(u.full_name, u.email), ', ') from ticket_told x join app_user u on u.id = x.user_id where x.ticket_id = k.id), k.resolution_note
                  from site_entry e left join delivery_problem d on d.entry_id = e.id left join ticket k on k.id = d.ticket_id left join app_user h on h.id = k.assigned_to
                  left join purchase_order po on po.id = e.asked_order_id left join party t on t.id = po.supplier_party_id
                 where e.id = ? and e.org_id = ? and (e.arrived is not null or e.asked_order_id is not null)
                """, (rs, i) -> new Arrival(rs.getString(1), rs.getObject(2, UUID.class), rs.getObject(2) == null ? null : rs.getString(3),
                rs.getObject(4) == null ? null : new Problem(rs.getObject(4, UUID.class), rs.getBoolean(5), rs.getString(6), rs.getString(7), rs.getString(8))), entry, me.getOrgId()).stream().findFirst().orElse(null);
    }
}
