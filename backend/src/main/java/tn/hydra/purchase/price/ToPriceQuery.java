package tn.hydra.purchase.price;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * T37 A8, « À valoriser »: what was delivered without an ordered price and is not invoiced yet. An order with a price is not here:
 * « Rapprochement » already counts it. Invoices are taken off the oldest deliveries first.
 */
@Component
public class ToPriceQuery {

    /** quantity: delivered and not invoiced. knownPrice: the price of the same supplier in force on the day of the delivery, only shown. */
    public record Line(UUID lineId, UUID deliveryId, String delivery, LocalDate receivedOn, String order, String supplierName, String projectName,
                       String itemName, String uom, BigDecimal quantity, BigDecimal unitPrice, BigDecimal value, BigDecimal knownPrice,
                       String knownFrom, LocalDate knownOn, String state) {}

    /** pricedValue: sum of the filtered lines that have a price. noPrice and priced: the same filters, whatever the state. */
    public record Page(List<Line> items, long total, BigDecimal pricedValue, long noPrice, long priced, int page, int size) {}

    public record Waiting(long count, LocalDate oldest) {}

    public record Filter(UUID projectId, UUID supplierId, String state, String q) {}

    static final String NO_PRICE = "NO_PRICE", PRICED = "PRICED";
    private static final int EXPORT_LIMIT = 20_000;

    /** left_qty: an order without price is invoiced as a whole, so its invoiced quantity covers the first deliveries. The surplus: the rule of hydra_delivery_line_due, joined and not called line by line. */
    private static final String LINES = """
            with delivered as (
              select d.id, b.id as bl_id, coalesce(b.reference, 'Sans numéro') as bl_ref, b.received_at, coalesce(b.delivered_on, (b.received_at at time zone 'Africa/Tunis')::date) as day, b.project_id, d.item_id, d.uom, d.unit_price,
                     coalesce(b.supplier_party_id, po.supplier_party_id) as supplier_id, coalesce(po.number, po.reference) as doc,
                     case when d.bc_line_id is null then d.qty_received - (select coalesce(sum(x.qty), 0) from facture_line x
                                 join facture f on f.id = x.facture_id and f.status = 'VALIDATED' where x.bl_line_id = d.id)
                          else least(d.qty_received - coalesce(w.quantity, 0), sum(d.qty_received - coalesce(w.quantity, 0)) over (partition by d.bc_line_id order by b.received_at, d.id) - s.invoiced) end as left_qty
                from bon_livraison_line d join bon_livraison b on b.id = d.bon_livraison_id and b.status = 'POSTED'
                left join delivery_surplus w on w.line_id = d.id and w.decision is distinct from 'KEEP'
                left join purchase_line_state s on s.bc_line_id = d.bc_line_id
                left join purchase_order po on po.id = s.bc_id
               where d.org_id = ? and (d.bc_line_id is null or s.unit_price is null)
            ), line as (
              select l.*, case when l.unit_price is null then 'NO_PRICE' else 'PRICED' end as state from delivered l
               where l.left_qty > 0 and l.unit_price is distinct from 0
            )
            """;

    private static final String FROM = """
             from line l join project p on p.id = l.project_id join stock_item i on i.id = l.item_id left join party t on t.id = l.supplier_id
            """;

    /** The rule of {@link KnownPriceQuery}, on the day of the delivery: same supplier, article and unit, in a chantier this person sees. */
    private static final String KNOWN = " left join lateral (select k.price, k.doc, k.day from " + KnownPriceQuery.PRICES
            + " where k.org_id = p.org_id and k.supplier_id = l.supplier_id and k.item_id = l.item_id and lower(trim(k.uom)) = lower(trim(l.uom))" + KnownPriceQuery.SEEN
            + " order by " + KnownPriceQuery.IN_FORCE.formatted("l.day") + " limit 1) k on true";

    private final JdbcTemplate jdbc;

    public ToPriceQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Page page(AppUser me, Filter f, int page, int size) {
        if (page < 0) page = 0;
        if (size <= 0 || size > 200) size = 50;
        List<Object> args = new ArrayList<>(List.of(me.getOrgId()));
        String where = where(me, f, args);
        // Both counts ignore the state, so the two choices of the screen always show their number.
        Object[] n = jdbc.queryForObject(LINES + """
                select count(*) filter (where l.state = 'NO_PRICE'), count(*) filter (where l.state = 'PRICED'), coalesce(sum(round(l.left_qty * l.unit_price, 3)), 0)
                """ + FROM + where, (rs, i) -> new Object[] {rs.getLong(1), rs.getLong(2), rs.getBigDecimal(3)}, args.toArray());
        long noPrice = (Long) n[0], priced = (Long) n[1];
        String state = state(f);
        long total = state == null ? noPrice + priced : NO_PRICE.equals(state) ? noPrice : priced;
        BigDecimal value = NO_PRICE.equals(state) ? BigDecimal.ZERO : (BigDecimal) n[2];
        return new Page(lines(me, f, size, (long) page * size), total, value, noPrice, priced, page, size);
    }

    /** For the home page: how many lines have no price, and since when. Same lines and same rights as the page behind it. */
    public Waiting waiting(AppUser me) {
        List<Object> args = new ArrayList<>(List.of(me.getOrgId()));
        return jdbc.queryForObject(LINES + "select count(*), min(l.day) from line l where l.state = 'NO_PRICE'" + seen(me, "PURCHASE_READ", args),
                (rs, i) -> new Waiting(rs.getLong(1), rs.getObject(2, LocalDate.class)), args.toArray());
    }

    public byte[] export(AppUser me, Filter f) {
        return workbook(lines(me, f, EXPORT_LIMIT, 0));
    }

    /** One line this person may price, whatever its state; empty when it is not on the list or not visible. */
    boolean canPrice(AppUser me, UUID lineId) {
        List<Object> args = new ArrayList<>(List.of(me.getOrgId()));
        String seen = seen(me, "PURCHASE_WRITE", args);
        args.add(lineId);
        Integer n = jdbc.queryForObject(LINES + "select count(*) from line l where true" + seen + " and l.id = ?", Integer.class, args.toArray());
        return n != null && n > 0;
    }

    private List<Line> lines(AppUser me, Filter f, int limit, long offset) {
        List<Object> args = new ArrayList<>(List.of(me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId()));
        String where = where(me, f, args);
        String state = state(f);
        if (state != null) { where += " and l.state = ?"; args.add(state); }
        args.add(limit);
        args.add(offset);
        return jdbc.query(LINES + """
                select l.id, l.bl_id, l.bl_ref, l.day, l.doc, t.name as supplier, p.name as project,
                       i.name as item, l.uom, l.left_qty, l.unit_price, round(l.left_qty * l.unit_price, 3) as value, k.price, k.doc as k_doc, k.day as k_day, l.state
                """ + FROM + KNOWN + where + " order by l.state, l.received_at, l.id limit ? offset ?",
                (rs, i) -> new Line(rs.getObject("id", UUID.class), rs.getObject("bl_id", UUID.class), rs.getString("bl_ref"), rs.getObject("day", LocalDate.class),
                        rs.getString("doc"), rs.getString("supplier"), rs.getString("project"), rs.getString("item"), rs.getString("uom"),
                        rs.getBigDecimal("left_qty"), rs.getBigDecimal("unit_price"), rs.getBigDecimal("value"), rs.getBigDecimal("price"),
                        rs.getString("k_doc"), rs.getObject("k_day", LocalDate.class), rs.getString("state")), args.toArray());
    }

    private static String state(Filter f) {
        if (f.state() == null || f.state().isBlank()) return null;
        String s = f.state().trim();
        if (!NO_PRICE.equals(s) && !PRICED.equals(s)) throw new BadRequestException("INVALID_STATUS", "Statut inconnu : " + s);
        return s;
    }

    private static String seen(AppUser me, String permission, List<Object> args) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return "";
        args.add(me.getId());
        args.add(permission);
        return " and hydra_sees_project(l.project_id, ?, ?)";
    }

    private static String where(AppUser me, Filter f, List<Object> args) {
        StringBuilder w = new StringBuilder(" where true").append(seen(me, "PURCHASE_READ", args));
        if (f.projectId() != null) { w.append(" and l.project_id = ?"); args.add(f.projectId()); }
        if (f.supplierId() != null) { w.append(" and l.supplier_id = ?"); args.add(f.supplierId()); }
        if (f.q() != null && !f.q().isBlank()) {
            String like = "%" + f.q().trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            w.append(" and (lower(i.name) like ? or lower(l.bl_ref) like ? or lower(coalesce(l.doc, '')) like ? or lower(coalesce(t.name, '')) like ?)");
            for (int i = 0; i < 4; i++) args.add(like);
        }
        return w.toString();
    }

    static byte[] workbook(List<Line> rows) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("À valoriser");
            String[] head = {"Réception", "Reçu le", "Commande", "Fournisseur", "Chantier", "Article", "Unité", "État", "Quantité", "Prix noté HT", "Valeur HT", "Prix connu HT"};
            Row h = sheet.createRow(0);
            for (int i = 0; i < head.length; i++) h.createCell(i).setCellValue(head[i]);
            int r = 1;
            for (Line x : rows) {
                Row line = sheet.createRow(r++);
                String[] words = {x.delivery(), x.receivedOn() == null ? "" : x.receivedOn().toString(), x.order(), x.supplierName(), x.projectName(), x.itemName(), x.uom(),
                        PRICED.equals(x.state()) ? "Prix noté" : "Sans prix"};
                for (int i = 0; i < words.length; i++) line.createCell(i).setCellValue(words[i] == null ? "" : words[i]);
                BigDecimal[] numbers = {x.quantity(), x.unitPrice(), x.value(), x.knownPrice()};
                for (int i = 0; i < numbers.length; i++) if (numbers[i] != null) line.createCell(8 + i).setCellValue(numbers[i].doubleValue());
            }
            sheet.createFreezePane(0, 1);
            for (int i = 0; i < head.length; i++) sheet.setColumnWidth(i, (i > 2 && i < 6 ? 28 : 16) * 256);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
