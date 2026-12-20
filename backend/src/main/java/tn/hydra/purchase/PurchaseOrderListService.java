package tn.hydra.purchase;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.exception.BadRequestException;
import tn.hydra.purchase.domain.PurchaseOrderStatus;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * F6 (FB-01…07): the BC list behind the shared filter bar. One filter object → one WHERE clause, used for the page,
 * the count per status and the Excel export, so the export always gives exactly the filtered rows.
 * The client never sends SQL or column names: the sort is read from an allow-list (FB-07).
 * Visibility = F5 rule ({@code hydra_sees_project}, D133). Permission PURCHASE_READ is checked by the controller.
 */
@Service
public class PurchaseOrderListService {

    /** What the filter bar sends. Every field is optional. {@code sort} = key of {@link #SORTS}, « - » = descending. */
    public record BcFilter(String q, List<String> status, UUID projectId, LocalDate from, LocalDate to, String sort,
                           boolean toReceive) {
        public BcFilter(String q, List<String> status, UUID projectId, LocalDate from, LocalDate to, String sort) {
            this(q, status, projectId, from, to, sort, false);
        }
    }

    /** Orders expected today or before and not fully received: how many, the oldest date, the order when there is one. */
    public record ToReceive(long count, long late, LocalDate oldest, UUID onlyId) {}

    /**
     * D155: « à recevoir ». The quantities decide, not the status: an order stays CONFIRMED after its last delivery until
     * somebody closes it. Only posted deliveries count.
     */
    static final String TO_RECEIVE = " " + """
            and po.status = 'CONFIRMED' and po.expected_at <= current_date and exists (
               select 1 from purchase_order_line tl where tl.purchase_order_id = po.id and tl.qty_ordered > (
                 select coalesce(sum(bl.qty_received), 0) from bon_livraison_line bl join bon_livraison b on b.id = bl.bon_livraison_id
                  where bl.bc_line_id = tl.id and b.status = 'POSTED'))""";

    public record BcRow(UUID id, String reference, UUID projectId, String projectName, UUID supplierPartyId,
                        String supplierName, String status, LocalDate orderedAt, LocalDate expectedAt,
                        int lineCount, String number) {
        /** Row without a legal number (drafts, and the F6 callers). */
        public BcRow(UUID id, String reference, UUID projectId, String projectName, UUID supplierPartyId,
                     String supplierName, String status, LocalDate orderedAt, LocalDate expectedAt, int lineCount) {
            this(id, reference, projectId, projectName, supplierPartyId, supplierName, status, orderedAt, expectedAt,
                    lineCount, null);
        }
    }

    /** {@code statusCounts}: rows per status with every filter except the status itself (FB-03). */
    public record BcSearchPage(List<BcRow> items, long total, int page, int size, Map<String, Long> statusCounts) {}

    static final int EXPORT_LIMIT = 10_000;

    static final Map<String, String> SORTS = Map.of(
            "date", "po.ordered_at",
            "reference", "po.reference",
            "number", "po.number",
            "supplier", "party.name",
            "project", "p.name",
            "status", "po.status::text",
            "expected", "po.expected_at");

    private static final String FROM = """
             from purchase_order po
             join project p on p.id = po.project_id
             left join party on party.id = po.supplier_party_id
            """;

    record Where(String sql, List<Object> args) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public PurchaseOrderListService(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    public BcSearchPage search(Authentication auth, BcFilter f, int page, int size) {
        AppUser me = me(auth);
        if (page < 0) page = 0;
        if (size <= 0 || size > 200) size = 50;
        Where w = where(f, me, true);

        List<Object> args = new ArrayList<>(w.args());
        args.add(size);
        args.add((long) page * size);
        List<BcRow> items = jdbc.query(select() + FROM + w.sql() + orderBy(f.sort()) + " limit ? offset ?",
                (rs, i) -> row(rs), args.toArray());
        Long total = jdbc.queryForObject("select count(*)" + FROM + w.sql(), Long.class, w.args().toArray());

        Where noStatus = where(f, me, false);
        Map<String, Long> counts = new LinkedHashMap<>();
        for (PurchaseOrderStatus s : PurchaseOrderStatus.values()) counts.put(s.name(), 0L);
        jdbc.query("select po.status::text as status, count(*) as n" + FROM + noStatus.sql() + " group by po.status",
                rs -> { counts.put(rs.getString("status"), rs.getLong("n")); }, noStatus.args().toArray());

        return new BcSearchPage(items, total == null ? 0 : total, page, size, counts);
    }

    /** Same rows as the list filtered « à recevoir ». Without PURCHASE_READ: the orders this person may receive (T16). */
    public ToReceive toReceive(AppUser me, boolean readsOrders) {
        List<Object> args = new ArrayList<>(List.of(me.getOrgId()));
        String visible = "";
        if (!Boolean.TRUE.equals(me.getIsOwner())) {
            visible = " and hydra_sees_project(po.project_id, ?, ?)";
            args.add(me.getId());
            args.add(readsOrders ? "PURCHASE_READ" : "STOCK_MOVE");
        }
        return jdbc.queryForObject("""
                select count(*), count(*) filter (where po.expected_at < current_date), min(po.expected_at), (array_agg(po.id))[1]
                  from purchase_order po where po.org_id = ?""" + visible + TO_RECEIVE, (rs, i) -> {
            Date oldest = rs.getDate(3);
            return new ToReceive(rs.getLong(1), rs.getLong(2), oldest == null ? null : oldest.toLocalDate(),
                    rs.getLong(1) == 1 ? rs.getObject(4, UUID.class) : null);
        }, args.toArray());
    }

    /** Same filter, same rows, no page: the « Exporter Excel » file (at most {@value #EXPORT_LIMIT} rows). */
    public byte[] export(Authentication auth, BcFilter f) {
        AppUser me = me(auth);
        Where w = where(f, me, true);
        List<Object> args = new ArrayList<>(w.args());
        args.add(EXPORT_LIMIT);
        List<BcRow> rows = jdbc.query(select() + FROM + w.sql() + orderBy(f.sort()) + " limit ?",
                (rs, i) -> row(rs), args.toArray());
        return workbook(rows);
    }

    // ── filter → SQL (package-private for BcFilterTest) ─────────────────────────────────────────

    Where where(BcFilter f, AppUser me, boolean withStatus) {
        StringBuilder sql = new StringBuilder(" where po.org_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(me.getOrgId());
        if (!Boolean.TRUE.equals(me.getIsOwner())) {
            sql.append(" and hydra_sees_project(po.project_id, ?, 'PURCHASE_READ')");
            args.add(me.getId());
        }
        if (f.q() != null && !f.q().isBlank()) {
            String like = "%" + f.q().trim().toLowerCase(Locale.ROOT)
                    .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            sql.append(" and (lower(coalesce(po.reference, '')) like ? or lower(coalesce(party.name, '')) like ?"
                    + " or lower(p.name) like ? or lower(coalesce(po.number, '')) like ?)");
            args.add(like);
            args.add(like);
            args.add(like);
            args.add(like);
        }
        if (withStatus && f.status() != null && !f.status().isEmpty()) {
            List<String> valid = new ArrayList<>();
            for (String s : f.status()) valid.add(status(s));
            sql.append(" and po.status::text in (").append(String.join(",", valid.stream().map(x -> "?").toList()))
                    .append(")");
            args.addAll(valid);
        }
        if (f.projectId() != null) {
            sql.append(" and po.project_id = ?");
            args.add(f.projectId());
        }
        if (f.from() != null) {
            sql.append(" and po.ordered_at >= ?");
            args.add(Date.valueOf(f.from()));
        }
        if (f.to() != null) {
            sql.append(" and po.ordered_at <= ?");
            args.add(Date.valueOf(f.to()));
        }
        if (f.toReceive()) sql.append(TO_RECEIVE);
        return new Where(sql.toString(), args);
    }

    static String orderBy(String sort) {
        String key = sort == null || sort.isBlank() ? "-date" : sort.trim();
        boolean desc = key.startsWith("-");
        String column = SORTS.get(desc ? key.substring(1) : key);
        if (column == null) throw new BadRequestException("SORT_UNKNOWN", "Tri inconnu : " + key);
        String dir = desc ? " desc nulls last" : " asc nulls last";
        return " order by " + column + dir + ", po.created_at desc, po.id";
    }

    private static String status(String s) {
        try {
            return PurchaseOrderStatus.valueOf(s.trim().toUpperCase(Locale.ROOT)).name();
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("STATUS_UNKNOWN", "Statut inconnu : " + s);
        }
    }

    private static String select() {
        return """
                select po.id, po.reference, po.number, po.project_id, p.name as project_name, po.supplier_party_id,
                       party.name as supplier_name, po.status::text as status, po.ordered_at, po.expected_at,
                       (select count(*) from purchase_order_line l where l.purchase_order_id = po.id) as line_count
                """;
    }

    private static BcRow row(java.sql.ResultSet rs) throws java.sql.SQLException {
        Date ordered = rs.getDate("ordered_at");
        Date expected = rs.getDate("expected_at");
        return new BcRow(rs.getObject("id", UUID.class), rs.getString("reference"),
                rs.getObject("project_id", UUID.class), rs.getString("project_name"),
                rs.getObject("supplier_party_id", UUID.class), rs.getString("supplier_name"),
                rs.getString("status"), ordered == null ? null : ordered.toLocalDate(),
                expected == null ? null : expected.toLocalDate(), rs.getInt("line_count"), rs.getString("number"));
    }

    private static final Map<String, String> STATUS_FR = Map.of(
            "DRAFT", "Brouillon", "PENDING_APPROVAL", "En visa", "CONFIRMED", "Confirmé", "CANCELLED", "Annulé",
            "CLOSED", "Clôturé");

    static byte[] workbook(List<BcRow> rows) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Commandes");
            CreationHelper helper = wb.getCreationHelper();
            CellStyle date = wb.createCellStyle();
            date.setDataFormat(helper.createDataFormat().getFormat("dd/mm/yyyy"));
            String[] head = {"Référence", "Fournisseur", "Chantier", "Statut", "Lignes", "Date de commande",
                    "Livraison prévue", "N°"};
            Row h = sheet.createRow(0);
            for (int i = 0; i < head.length; i++) h.createCell(i).setCellValue(head[i]);
            int r = 1;
            for (BcRow b : rows) {
                Row x = sheet.createRow(r++);
                x.createCell(0).setCellValue(b.reference() == null ? "" : b.reference());
                x.createCell(1).setCellValue(b.supplierName() == null ? "" : b.supplierName());
                x.createCell(2).setCellValue(b.projectName() == null ? "" : b.projectName());
                x.createCell(3).setCellValue(STATUS_FR.getOrDefault(b.status(), b.status()));
                x.createCell(4).setCellValue(b.lineCount());
                if (b.orderedAt() != null) {
                    x.createCell(5).setCellValue(b.orderedAt());
                    x.getCell(5).setCellStyle(date);
                }
                if (b.expectedAt() != null) {
                    x.createCell(6).setCellValue(b.expectedAt());
                    x.getCell(6).setCellStyle(date);
                }
                x.createCell(7).setCellValue(b.number() == null ? "" : b.number());
            }
            sheet.createFreezePane(0, 1);
            int[] widths = {18, 30, 30, 14, 8, 16, 16, 16};   // fixed: autoSize needs fonts on the server
            for (int i = 0; i < widths.length; i++) sheet.setColumnWidth(i, widths[i] * 256);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }
}
