package tn.hydra.purchase.quote;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Reads the needs and compares their quotes; only « Vérifié » quotes are compared (docs/modules/purchase/devis.md DV2, DV7). */
@Component
public class PriceRequestQuery {

    /** quotes: checked, so compared. drafts: received and not verified yet. */
    public record Row(UUID id, String object, UUID projectId, String projectName, LocalDate neededOn, String state, int items, int quotes, int drafts, LocalDate createdOn) {}

    public record Page(List<Row> items, long total, int page, int size) {}

    public record Filter(List<UUID> projectId, List<String> state, String q) {}

    public record Request(UUID id, String object, UUID projectId, String projectName, LocalDate neededOn, boolean cancelled, int version, List<Comparison.Need> lines) {}

    public record Draft(UUID id, String supplier, String number) {}

    public record Compared(Request request, List<Comparison.Column> columns, Comparison.Split split, List<Draft> drafts) {}

    private static final Set<String> STATES = Set.of("OPEN", "CANCELLED");
    private static final int EXPORT_LIMIT = 20_000;
    private static final String FROM = " from price_request r join project p on p.id = r.project_id";

    private final JdbcTemplate jdbc;
    private final QuoteAccess access;

    public PriceRequestQuery(JdbcTemplate jdbc, QuoteAccess access) {
        this.jdbc = jdbc;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, Filter f, int page, int size) {
        int s = size <= 0 || size > 200 ? 50 : size, n = Math.max(page, 0);
        List<Object> args = new ArrayList<>();
        String where = where(me, f, args);
        Long total = jdbc.queryForObject("select count(*)" + FROM + where, Long.class, args.toArray());
        return new Page(rows(where, args, s, (long) n * s), total == null ? 0 : total, n, s);
    }

    @Transactional(readOnly = true)
    public byte[] export(AppUser me, Filter f) {
        List<Object> args = new ArrayList<>();
        String where = where(me, f, args);
        return ExcelTable.write("Besoins", new String[] {"Besoin", "Chantier", "Nécessaire le", "État", "Articles", "Devis vérifiés", "Devis en brouillon"},
                rows(where, args, EXPORT_LIMIT, 0).stream().map(r -> new Object[] {r.object(), r.projectName(), r.neededOn(), "OPEN".equals(r.state()) ? "En cours" : "Annulé", r.items(), r.quotes(), r.drafts()}).toList());
    }

    @Transactional(readOnly = true)
    public Request one(AppUser me, UUID id) {
        List<Comparison.Need> lines = jdbc.query("""
                select l.id, l.item_id, i.name, i.uom, l.quantity from price_request_line l join stock_item i on i.id = l.item_id where l.request_id = ? and l.org_id = ? order by l.position, i.name
                """, (rs, n) -> new Comparison.Need(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getBigDecimal(5).stripTrailingZeros()), id, me.getOrgId());
        return jdbc.query("select r.id, r.object, r.project_id, p.name, r.needed_on, r.cancelled_at is not null, r.version" + FROM + " where r.id = ? and r.org_id = ?",
                (rs, n) -> new Request(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getObject(5, LocalDate.class), rs.getBoolean(6), rs.getInt(7), lines),
                id, me.getOrgId()).stream().findFirst().filter(r -> access.sees(me, r.projectId(), QuoteAccess.READ)).orElseThrow(PriceRequestQuery::notFound);
    }

    @Transactional(readOnly = true)
    public Compared compare(AppUser me, UUID id) {
        Request r = one(me, id);
        Map<UUID, List<Comparison.OfferLine>> lines = new HashMap<>();
        jdbc.query("""
                select l.quote_id, l.item_id, l.factor, l.quantity, l.unit_price, l.discount_pct from supplier_quote_line l join supplier_quote d on d.id = l.quote_id
                 where d.org_id = ? and d.request_id = ? and d.state = 'CHECKED' order by l.position
                """, rs -> {
            lines.computeIfAbsent(rs.getObject(1, UUID.class), x -> new ArrayList<>())
                    .add(new Comparison.OfferLine(rs.getObject(2, UUID.class), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6)));
        }, me.getOrgId(), id);
        List<Comparison.Offer> offers = jdbc.query("""
                select d.id, d.supplier_id, t.name, d.number, d.quoted_on, d.valid_until, d.discount_pct, case d.transport when 'INCLUDED' then 0 else d.transport_amount end, d.delivery_days, d.payment_days
                  from supplier_quote d join party t on t.id = d.supplier_id where d.org_id = ? and d.request_id = ? and d.state = 'CHECKED' order by t.name, d.created_at
                """, (rs, n) -> new Comparison.Offer(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getObject(5, LocalDate.class),
                rs.getObject(6, LocalDate.class), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getObject(9, Integer.class), rs.getObject(10, Integer.class),
                lines.getOrDefault(rs.getObject(1, UUID.class), List.of())), me.getOrgId(), id);
        List<Draft> drafts = jdbc.query("select d.id, t.name, d.number from supplier_quote d join party t on t.id = d.supplier_id where d.org_id = ? and d.request_id = ? and d.state = 'DRAFT' order by t.name",
                (rs, n) -> new Draft(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), me.getOrgId(), id);
        LocalDate today = jdbc.queryForObject("select " + QuoteQuery.TODAY, LocalDate.class);
        Comparison.Result c = Comparison.of(r.lines(), offers, r.neededOn(), today);
        return new Compared(r, c.columns(), c.split(), drafts);
    }

    /** One row per material, two columns per quote, then the sums. */
    @Transactional(readOnly = true)
    public byte[] exportComparison(AppUser me, UUID id) {
        Compared c = compare(me, id);
        List<String> head = new ArrayList<>(List.of("Article", "Unité", "Quantité"));
        for (Comparison.Column x : c.columns()) {
            head.add(x.supplier() + " — prix HT");
            head.add(x.supplier() + " — coût HT");
        }
        List<Object[]> rows = new ArrayList<>();
        for (Comparison.Need n : c.request().lines()) {
            List<Object> row = new ArrayList<>(List.of(n.item(), n.unit(), n.quantity()));
            for (Comparison.Column x : c.columns()) {
                var cell = x.cells().stream().filter(y -> y.needId().equals(n.id())).findFirst();
                row.add(cell.map(Comparison.Cell::price).orElse(null));
                row.add(cell.map(Comparison.Cell::cost).orElse(null));
            }
            rows.add(row.toArray());
        }
        Map<String, java.util.function.Function<Comparison.Column, Object>> sums = new LinkedHashMap<>();
        sums.put("Transport HT", x -> x.transport() == null ? "Non connu" : x.transport());
        sums.put("Total HT", Comparison.Column::total);
        sums.put("Articles manquants", Comparison.Column::missing);
        sums.put("Livraison (jours)", Comparison.Column::deliveryDays);
        sums.put("Paiement (jours)", Comparison.Column::paymentDays);
        sums.put("Valable jusqu'au", Comparison.Column::validUntil);
        sums.forEach((label, read) -> {
            List<Object> row = new ArrayList<>(java.util.Arrays.asList(label, null, null));
            for (Comparison.Column x : c.columns()) {
                row.add(null);
                row.add(read.apply(x));
            }
            rows.add(row.toArray());
        });
        return ExcelTable.write("Comparaison", head.toArray(String[]::new), rows);
    }

    static ResourceNotFoundException notFound() { return new ResourceNotFoundException("NEED_NOT_FOUND", "Besoin introuvable."); }

    private List<Row> rows(String where, List<Object> before, int limit, long offset) {
        List<Object> args = new ArrayList<>(before);
        args.add(limit);
        args.add(offset);
        return jdbc.query("""
                select r.id, r.object, r.project_id, p.name, r.needed_on, case when r.cancelled_at is null then 'OPEN' else 'CANCELLED' end,
                       (select count(*) from price_request_line l where l.request_id = r.id), q.checked, q.drafts, (r.created_at at time zone 'Africa/Tunis')::date
                """ + FROM + " left join lateral (select count(*) filter (where d.state = 'CHECKED') as checked, count(*) filter (where d.state = 'DRAFT') as drafts from supplier_quote d where d.request_id = r.id) q on true"
                + where + " order by r.cancelled_at is not null, r.created_at desc, r.id limit ? offset ?",
                (rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getObject(5, LocalDate.class), rs.getString(6),
                        rs.getInt(7), rs.getInt(8), rs.getInt(9), rs.getObject(10, LocalDate.class)), args.toArray());
    }

    private static String where(AppUser me, Filter f, List<Object> args) {
        StringBuilder w = new StringBuilder(" where r.org_id = ? and (? or hydra_sees_project(r.project_id, ?, 'PURCHASE_READ'))");
        args.addAll(List.of(me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId()));
        QuoteQuery.in(w, args, "r.project_id", f.projectId());
        if (f.state() != null && !f.state().isEmpty()) {
            if (!STATES.containsAll(f.state())) throw new BadRequestException("INVALID_STATUS", "Statut inconnu.");
            if (f.state().size() == 1) w.append(" and r.cancelled_at is ").append(f.state().contains("OPEN") ? "null" : "not null");
        }
        QuoteQuery.search(w, args, f.q(), "r.object || ' ' || p.name",
                " or exists (select 1 from price_request_line l join stock_item i on i.id = l.item_id where l.request_id = r.id and lower(i.name) like ?)");
        return w.toString();
    }
}
