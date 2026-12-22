package tn.hydra.purchase.price;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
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

    private final JdbcTemplate jdbc;

    public KnownPriceQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<KnownPrice> of(AppUser me, Ask ask) {
        List<UUID> items = ask.itemIds().stream().distinct().limit(MAX_ITEMS).toList();
        if (items.isEmpty()) return List.of();
        LocalDate on = ask.on() == null ? LocalDate.now() : ask.on();
        String marks = items.stream().map(i -> "?").collect(Collectors.joining(","));
        List<Object> args = new ArrayList<>();
        args.add(on);
        args.add(me.getOrgId());
        args.add(ask.supplierId());
        args.addAll(items);
        String except = "";
        if (ask.except() != null) { except = " and h.id <> ?"; args.add(ask.except()); }
        args.add(me.getOrgId());
        args.add(ask.supplierId());
        args.addAll(items);
        // An invoice of the order asked repeats its prices: it says nothing new.
        String exceptInvoice = "";
        if (ask.except() != null) { exceptInvoice = " and h.bc_id is distinct from ?"; args.add(ask.except()); }
        args.add(Boolean.TRUE.equals(me.getIsOwner()));
        args.add(me.getId());
        args.add(on);
        args.add(on);
        return jdbc.query("""
                select distinct on (k.item_id, lower(trim(k.uom))) k.item_id, k.uom, k.price, k.doc, k.day, k.day = ?::date as same_day
                  from (
                    select o.item_id, o.uom, o.unit_price as price, coalesce(h.number, h.reference) as doc, h.ordered_at as day, h.project_id, h.created_at
                      from purchase_order_line o join purchase_order h on h.id = o.purchase_order_id
                     where h.org_id = ? and h.supplier_party_id = ? and h.status::text in ('CONFIRMED', 'CLOSED') and o.unit_price > 0
                       and o.item_id in (%1$s)%2$s
                    union all
                    select o.item_id, o.uom, o.unit_price, h.reference, h.invoice_date, h.project_id, h.created_at
                      from facture_line o join facture h on h.id = o.facture_id
                     where h.org_id = ? and h.supplier_party_id = ? and h.status = 'VALIDATED' and o.unit_price > 0 and o.uom is not null
                       and o.item_id in (%1$s)%3$s
                  ) k
                 where ? or hydra_sees_project(k.project_id, ?, 'PURCHASE_READ')
                 order by k.item_id, lower(trim(k.uom)), (k.day <= ?::date) desc, abs(k.day - ?::date), k.created_at desc
                """.formatted(marks, except, exceptInvoice),
                (rs, i) -> new KnownPrice(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getString(4),
                        rs.getObject(5, LocalDate.class), rs.getBoolean(6)), args.toArray());
    }
}
