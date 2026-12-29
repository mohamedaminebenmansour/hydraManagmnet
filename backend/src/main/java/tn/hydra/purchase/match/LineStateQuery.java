package tn.hydra.purchase.match;

import org.apache.poi.ss.usermodel.Cell;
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
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T23: « Rapprochement », the order lines with what was ordered, received and invoiced (view purchase_line_state). */
@Component
public class LineStateQuery {

    /** toInvoiceValue: received and not invoiced, at the price of the order; null without a price. */
    public record LineState(UUID bcLineId, UUID bcId, String order, String supplierName, String projectName, String itemName, String uom, BigDecimal ordered,
                       BigDecimal received, BigDecimal invoiced, BigDecimal toInvoice, BigDecimal unitPrice, BigDecimal toInvoiceValue, String state) {}

    public record Page(List<LineState> items, long total, BigDecimal toInvoiceValue, BigDecimal overValue, Map<String, Long> statusCounts, int page, int size) {}

    public record Filter(UUID projectId, UUID supplierId, String state, String q) {}

    /** State → the word of the screen and of the Excel file. */
    static final Map<String, String> STATES = new LinkedHashMap<>();
    static {
        STATES.put("OVER_INVOICE", "Facturé plus que reçu");
        STATES.put("SURPLUS", "Livré en trop, à décider");
        STATES.put("MISSING_FACTURE", "Reçu, à facturer");
        STATES.put("MISSING_BL", "Pas encore reçu");
        STATES.put("PARTIAL_RECEIVE", "Reçu en partie");
        STATES.put("QTY_MISMATCH", "Écart avec le stock");
        STATES.put("MATCHED", "Conforme");
    }

    private static final int EXPORT_LIMIT = 20_000;

    private static final String SELECT = """
            select s.bc_line_id, s.bc_id, coalesce(po.number, po.reference, 'Sans numéro') as doc, t.name as supplier, p.name as project, i.name as item,
                   s.uom, s.qty_ordered, s.received, s.invoiced, s.to_invoice, s.unit_price, s.to_invoice * s.unit_price as to_invoice_value, s.state
            """;

    private static final String FROM = """
             from purchase_line_state s join purchase_order po on po.id = s.bc_id join project p on p.id = po.project_id
             join stock_item i on i.id = s.item_id left join party t on t.id = po.supplier_party_id
            where s.org_id = ? and po.status::text in ('CONFIRMED', 'CLOSED')""";

    private static final String ORDER = " order by array_position(array['OVER_INVOICE','SURPLUS','QTY_MISMATCH','MISSING_FACTURE'], s.state), po.ordered_at desc, po.id, i.name, s.bc_line_id";

    private final JdbcTemplate jdbc;

    public LineStateQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Page page(AppUser me, Filter f, int page, int size) {
        if (page < 0) page = 0;
        if (size <= 0 || size > 200) size = 50;
        List<Object> args = new ArrayList<>();
        String where = where(me, f, true, args);
        Object[] sums = jdbc.queryForObject("""
                select count(*), coalesce(sum(s.to_invoice * s.unit_price), 0), coalesce(sum(greatest(s.invoiced - s.received, 0) * s.unit_price), 0)
                """ + FROM + where, (rs, i) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2), rs.getBigDecimal(3)}, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<LineState> items = jdbc.query(SELECT + FROM + where + ORDER + " limit ? offset ?", (rs, i) -> row(rs), pageArgs.toArray());

        Map<String, Long> counts = new LinkedHashMap<>();
        STATES.keySet().forEach(s -> counts.put(s, 0L));
        List<Object> all = new ArrayList<>();
        String anyState = where(me, f, false, all);
        jdbc.query("select s.state, count(*)" + FROM + anyState + " group by s.state", rs -> { counts.put(rs.getString(1), rs.getLong(2)); }, all.toArray());
        return new Page(items, (Long) sums[0], (BigDecimal) sums[1], (BigDecimal) sums[2], counts, page, size);
    }

    /** The lines of one order, in its own order. The caller has checked the right to read it. */
    public List<LineState> ofOrder(UUID orgId, UUID bcId) {
        return jdbc.query(SELECT + """
                 from purchase_line_state s join purchase_order po on po.id = s.bc_id join project p on p.id = po.project_id
                 join stock_item i on i.id = s.item_id left join party t on t.id = po.supplier_party_id
                 join purchase_order_line l on l.id = s.bc_line_id
                where s.org_id = ? and s.bc_id = ? order by l.created_at, l.id
                """, (rs, i) -> row(rs), orgId, bcId);
    }

    public byte[] export(AppUser me, Filter f) {
        List<Object> args = new ArrayList<>();
        String where = where(me, f, true, args);
        return workbook(jdbc.query(SELECT + FROM + where + ORDER + " limit " + EXPORT_LIMIT, (rs, i) -> row(rs), args.toArray()));
    }

    public static String word(String state) { return STATES.getOrDefault(state, state); }

    private static String where(AppUser me, Filter f, boolean withState, List<Object> args) {
        StringBuilder w = new StringBuilder();
        args.add(me.getOrgId());
        if (!Boolean.TRUE.equals(me.getIsOwner())) {
            w.append(" and hydra_sees_project(po.project_id, ?, 'PURCHASE_READ')");
            args.add(me.getId());
        }
        if (f.projectId() != null) { w.append(" and po.project_id = ?"); args.add(f.projectId()); }
        if (f.supplierId() != null) { w.append(" and po.supplier_party_id = ?"); args.add(f.supplierId()); }
        if (withState && f.state() != null && !f.state().isBlank()) {
            List<String> states = List.of(f.state().trim().split(","));
            if (!STATES.keySet().containsAll(states)) throw new BadRequestException("INVALID_STATUS", "Statut inconnu : " + f.state());
            w.append(" and s.state in (").append(String.join(",", states.stream().map(s -> "?").toList())).append(")");
            args.addAll(states);
        }
        if (f.q() != null && !f.q().isBlank()) {
            String like = "%" + f.q().trim().toLowerCase(java.util.Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            w.append(" and (lower(i.name) like ? or lower(coalesce(po.number, '')) like ? or lower(coalesce(po.reference, '')) like ? or lower(coalesce(t.name, '')) like ?)");
            for (int i = 0; i < 4; i++) args.add(like);
        }
        return w.toString();
    }

    private static LineState row(ResultSet rs) throws SQLException {
        return new LineState(rs.getObject("bc_line_id", UUID.class), rs.getObject("bc_id", UUID.class), rs.getString("doc"), rs.getString("supplier"),
                rs.getString("project"), rs.getString("item"), rs.getString("uom"), rs.getBigDecimal("qty_ordered"), rs.getBigDecimal("received"),
                rs.getBigDecimal("invoiced"), rs.getBigDecimal("to_invoice"), rs.getBigDecimal("unit_price"), rs.getBigDecimal("to_invoice_value"), rs.getString("state"));
    }

    static byte[] workbook(List<LineState> rows) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Rapprochement");
            String[] head = {"Commande", "Fournisseur", "Chantier", "Article", "Unité", "Commandé", "Reçu", "Facturé", "À facturer", "Prix commandé", "Valeur à facturer", "État"};
            Row h = sheet.createRow(0);
            for (int i = 0; i < head.length; i++) h.createCell(i).setCellValue(head[i]);
            int r = 1;
            for (LineState x : rows) {
                Row line = sheet.createRow(r++);
                String[] words = {x.order(), x.supplierName(), x.projectName(), x.itemName(), x.uom()};
                for (int i = 0; i < words.length; i++) line.createCell(i).setCellValue(words[i] == null ? "" : words[i]);
                BigDecimal[] numbers = {x.ordered(), x.received(), x.invoiced(), x.toInvoice(), x.unitPrice(), x.toInvoiceValue()};
                for (int i = 0; i < numbers.length; i++) {
                    if (numbers[i] == null) continue;
                    Cell c = line.createCell(5 + i);
                    c.setCellValue(numbers[i].doubleValue());
                }
                line.createCell(11).setCellValue(word(x.state()));
            }
            sheet.createFreezePane(0, 1);
            int[] widths = {18, 28, 26, 32, 10, 12, 12, 12, 12, 14, 18, 24};
            for (int i = 0; i < widths.length; i++) sheet.setColumnWidth(i, widths[i] * 256);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
