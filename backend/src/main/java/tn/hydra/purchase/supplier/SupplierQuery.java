package tn.hydra.purchase.supplier;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.purchase.price.KnownPriceQuery;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * T247 « Nos fournisseurs » (docs/modules/purchase/fournisseurs.md): what each supplier really did over a period, from the orders, the deliveries and the prices already in HYDRA.
 * Facts, never a mark: who buys decides. Only the chantiers of the person.
 */
@Service
public class SupplierQuery {

    /** judged: orders with a promised day that can be judged; late: of them, not complete on that day. up: articles dearer than the last time; most: the biggest rise, in percent. */
    public record Row(UUID supplierId, String supplier, String phone, long orders, BigDecimal ordered, long judged, long late, long lines, long refused, long compared, long up, BigDecimal most, String mostItem) {}

    /** ordered: HT, of every supplier found. */
    public record Page(List<Row> items, long total, int page, int size, LocalDate from, LocalDate to, BigDecimal ordered) {}

    /** fact: LATE, REFUSED or DEARER. */
    public record Filter(LocalDate from, LocalDate to, UUID projectId, String fact, String q) {}

    private static final int LINES = 10000;
    private static final String MAY = " and (? or hydra_sees_project(h.project_id, ?, 'PURCHASE_READ')) and (?::uuid is null or h.project_id = ?::uuid) ";
    private static final String DELIVERED = "coalesce(b.delivered_on, (b.received_at at time zone 'Africa/Tunis')::date)";

    private static final String FROM = """
            with o as (
              select h.id, h.supplier_party_id as supplier_id, h.expected_at, l.id as line_id, l.qty_ordered, l.qty_ordered * coalesce(l.unit_price, 0) as amount,
                     (select coalesce(sum(r.qty_received), 0) from bon_livraison_line r join bon_livraison b on b.id = r.bon_livraison_id
                       where r.bc_line_id = l.id and b.status = 'POSTED' and\s""" + DELIVERED + """
                       <= h.expected_at) as in_time
                from purchase_order h join purchase_order_line l on l.purchase_order_id = h.id
               where h.org_id = ? and h.status::text in ('CONFIRMED', 'CLOSED') and coalesce(h.ordered_at, h.created_at::date) between ? and ?""" + MAY + """
              ),
            orders as (
              select id, supplier_id, sum(amount) as amount, case when expected_at is null then null when bool_and(in_time >= qty_ordered) then false when expected_at < ? then true end as late
                from o group by id, supplier_id, expected_at),
            bought as (select supplier_id, count(*) as orders, sum(amount) as amount, count(late) as judged, count(*) filter (where late) as late from orders group by supplier_id),
            came as (
              select h.supplier_party_id as supplier_id, count(*) as lines, count(*) filter (where coalesce(r.refused, 0) > 0) as refused
                from bon_livraison h join bon_livraison_line r on r.bon_livraison_id = h.id
               where h.org_id = ? and h.status = 'POSTED' and h.supplier_party_id is not null and coalesce(h.delivered_on, (h.received_at at time zone 'Africa/Tunis')::date) between ? and ?""" + MAY + """
               group by h.supplier_party_id),
            seen as (
              select h.*, lower(trim(h.uom)) as unit, row_number() over (partition by h.supplier_id, h.item_id, lower(trim(h.uom)) order by h.day desc, h.created_at desc) as nth
                from (select k.* from\s""" + KnownPriceQuery.PRICES + """
               where k.org_id = ? and k.supplier_id is not null and k.day <= ?) h where true""" + MAY + """
              ),
            rise as (
              select n.supplier_id, n.item_id, round((n.price - p.price) * 100 / p.price, 1) as percent
                from seen n join lateral (select x.price from seen x where x.supplier_id = n.supplier_id and x.item_id = n.item_id and x.unit = n.unit and x.nth > 1
                                                       order by (x.day < ?) desc, case when x.day < ? then x.nth end, x.nth desc limit 1) p on true
               where n.nth = 1 and n.day >= ?),
            dear as (
              select r.supplier_id, count(*) as compared, count(*) filter (where r.percent > 0) as up, max(r.percent) filter (where r.percent > 0) as most,
                     (array_agg(i.name order by r.percent desc, i.name) filter (where r.percent > 0))[1] as most_item from rise r join stock_item i on i.id = r.item_id group by r.supplier_id),
            z as (
              select t.id, t.name, t.phone, coalesce(b.orders, 0) as orders, coalesce(b.amount, 0) as amount, coalesce(b.judged, 0) as judged, coalesce(b.late, 0) as late, coalesce(c.lines, 0) as lines,
                     coalesce(c.refused, 0) as refused, coalesce(d.compared, 0) as compared, coalesce(d.up, 0) as up, d.most, d.most_item
                from party t left join bought b on b.supplier_id = t.id left join came c on c.supplier_id = t.id left join dear d on d.supplier_id = t.id
               where t.org_id = ? and (b.supplier_id is not null or c.supplier_id is not null or d.supplier_id is not null))
            """;

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public SupplierQuery(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public Page page(Authentication auth, Filter asked, int page, int size) {
        Filter f = period(asked);
        List<Object> args = args(me(auth), f);
        String where = where(f, args);
        int p = Math.max(page, 0), s = Math.clamp(size, 1, 200);
        List<Row> rows = rows(where, args, " limit " + s + " offset " + (long) p * s);
        return jdbc.queryForObject(FROM + "select count(*), coalesce(sum(amount), 0) from z" + where, (rs, i) -> new Page(rows, rs.getLong(1), p, s, f.from(), f.to(), rs.getBigDecimal(2)), args.toArray());
    }

    @Transactional(readOnly = true)
    public byte[] excel(Authentication auth, Filter asked) {
        Filter f = period(asked);
        List<Object> args = args(me(auth), f);
        List<Row> rows = rows(where(f, args), args, " limit " + LINES);
        List<Object[]> lines = new ArrayList<>(rows.stream().map(r -> new Object[] {r.supplier(), r.phone(), r.orders(), r.ordered(), r.judged(), r.late(), r.lines(), r.refused(), r.compared(), r.up(), r.most(), r.mostItem()}).toList());
        lines.add(new Object[] {"Total", null, rows.stream().mapToLong(Row::orders).sum(), rows.stream().map(Row::ordered).reduce(BigDecimal.ZERO, BigDecimal::add), null, null, null, null, null, null, null, null});
        return ExcelTable.write("Nos fournisseurs", new String[] {"Fournisseur", "Téléphone", "Commandes", "Commandé HT", "Commandes avec une date promise", "En retard", "Lignes reçues", "Lignes avec un refus", "Prix comparés", "Prix en hausse",
                "Plus forte hausse (%)", "Article"}, lines);
    }

    private List<Row> rows(String where, List<Object> args, String limit) {
        return jdbc.query(FROM + "select * from z" + where + " order by amount desc, name, id" + limit, (rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("phone"), rs.getLong("orders"),
                rs.getBigDecimal("amount"), rs.getLong("judged"), rs.getLong("late"), rs.getLong("lines"), rs.getLong("refused"), rs.getLong("compared"), rs.getLong("up"), rs.getBigDecimal("most"), rs.getString("most_item")), args.toArray());
    }

    private static List<Object> args(AppUser me, Filter f) {
        Date from = Date.valueOf(f.from()), to = Date.valueOf(f.to());
        List<Object> may = Arrays.asList(Boolean.TRUE.equals(me.getIsOwner()), me.getId(), f.projectId(), f.projectId()), out = new ArrayList<>();
        out.addAll(List.of(me.getOrgId(), from, to));
        out.addAll(may);
        out.add(Date.valueOf(LocalDate.now(ZoneId.of("Africa/Tunis"))));
        out.addAll(List.of(me.getOrgId(), from, to));
        out.addAll(may);
        out.addAll(List.of(me.getOrgId(), to));
        out.addAll(may);
        out.addAll(List.of(from, from, from, me.getOrgId()));
        return out;
    }

    private static String where(Filter f, List<Object> args) {
        String fact = f.fact() == null ? "" : switch (f.fact()) { case "LATE" -> " and late > 0"; case "REFUSED" -> " and refused > 0"; case "DEARER" -> " and up > 0"; default -> ""; };
        if (f.q() == null || f.q().isBlank()) return " where true" + fact;
        args.add(f.q().trim().toLowerCase(Locale.ROOT));
        return " where true" + fact + " and position(? in lower(name)) > 0";
    }

    /** Without a period: the last twelve months. */
    private static Filter period(Filter f) {
        LocalDate to = f.to() == null ? LocalDate.now(ZoneId.of("Africa/Tunis")) : f.to(), from = f.from() == null ? to.minusYears(1).plusDays(1) : f.from();
        return new Filter(from, to, f.projectId(), f.fact(), f.q());
    }

    private AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Utilisateur introuvable")); }
}
