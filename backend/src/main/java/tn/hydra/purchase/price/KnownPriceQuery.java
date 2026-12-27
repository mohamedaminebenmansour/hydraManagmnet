package tn.hydra.purchase.price;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * T37 A9: the price a supplier already gave for an article, from a confirmed order or a validated invoice. The price in force on a
 * day is the last one before it, or the first one after it when there is none. Same unit only. It is shown, never applied alone.
 */
@Component
public class KnownPriceQuery {

    /** sameDay: ordered or invoiced on the very day asked, the case where two prices need an explanation. */
    public record KnownPrice(UUID itemId, String uom, BigDecimal price, String document, LocalDate day, boolean sameDay) {}

    /** except: the order being written or read, which must not be compared with itself. */
    public record Ask(UUID supplierId, List<UUID> itemIds, LocalDate on, UUID except) {}

    static final int MAX_ITEMS = 100;

    /** Every price a supplier gave, one row per line (D183: the only place that says it). order_id: an invoice of an order repeats its prices. */
    public static final String PRICES = """
            (select h.org_id, h.supplier_party_id as supplier_id, h.id as order_id, h.project_id, o.item_id, o.uom, o.unit_price as price,
                    coalesce(h.number, h.reference) as doc, h.ordered_at as day, h.created_at
               from purchase_order_line o join purchase_order h on h.id = o.purchase_order_id
              where h.status::text in ('CONFIRMED', 'CLOSED') and o.unit_price > 0
             union all
             select h.org_id, h.supplier_party_id, h.bc_id, h.project_id, o.item_id, o.uom, o.unit_price, h.reference, h.invoice_date, h.created_at
               from facture_line o join facture h on h.id = o.facture_id
              where h.status = 'VALIDATED' and o.unit_price > 0 and o.uom is not null) k
            """;

    /** Two values: the person is the gérant, and who they are. */
    public static final String SEEN = " and (? or hydra_sees_project(k.project_id, ?, 'PURCHASE_READ'))";

    /** The order that puts the price in force on a day first; the day is written twice. */
    static final String IN_FORCE = "(k.day <= %1$s) desc, abs(k.day - %1$s), k.created_at desc";

    private final JdbcTemplate jdbc;

    public KnownPriceQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** T164: the last price of an item in its own unit, whoever sold it. For a rule of the server only: never shown to who may not read prices. */
    public Optional<BigDecimal> last(UUID org, UUID itemId, String uom) {
        return jdbc.queryForList("select k.price from " + PRICES + " where k.org_id = ? and k.item_id = ? and lower(trim(k.uom)) = lower(trim(?)) order by k.day desc, k.created_at desc limit 1",
                BigDecimal.class, org, itemId, uom).stream().findFirst();
    }

    public List<KnownPrice> of(AppUser me, Ask ask) {
        List<UUID> items = ask.itemIds().stream().distinct().limit(MAX_ITEMS).toList();
        if (items.isEmpty()) return List.of();
        LocalDate on = ask.on() == null ? LocalDate.now() : ask.on();
        String marks = items.stream().map(i -> "?").collect(Collectors.joining(","));
        List<Object> args = new ArrayList<>(List.of(on, me.getOrgId(), ask.supplierId()));
        args.addAll(items);
        String except = "";
        if (ask.except() != null) { except = " and k.order_id is distinct from ?"; args.add(ask.except()); }
        args.add(Boolean.TRUE.equals(me.getIsOwner()));
        args.add(me.getId());
        args.add(on);
        args.add(on);
        return jdbc.query("select distinct on (k.item_id, lower(trim(k.uom))) k.item_id, k.uom, k.price, k.doc, k.day, k.day = ?::date as same_day from " + PRICES
                + " where k.org_id = ? and k.supplier_id = ? and k.item_id in (" + marks + ")" + except + SEEN
                + " order by k.item_id, lower(trim(k.uom)), " + IN_FORCE.formatted("?::date"),
                (rs, i) -> new KnownPrice(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getString(4),
                        rs.getObject(5, LocalDate.class), rs.getBoolean(6)), args.toArray());
    }
}
