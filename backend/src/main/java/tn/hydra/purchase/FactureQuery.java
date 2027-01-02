package tn.hydra.purchase;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * V1.3 (R7, D143): supplier invoices with what is paid, in progress and left, for two screens: « Factures » (all) and
 * « À payer » (validated, something left, the oldest due date first). Filters, pagination, total of the filtered rows
 * and the Excel export of exactly those rows. The caller gives the permission that decides which chantiers are seen.
 */
@Service
public class FactureQuery {

    /** toPay: only validated invoices with something left. due: LATE, WEEK (7 days), LATER or NONE (no due date). */
    public record Filter(UUID projectId, UUID supplierId, String status, String due, LocalDate from, LocalDate to,
                         String q, boolean toPay) {}

    public record FactureListRow(UUID id, UUID projectId, String projectName, UUID supplierPartyId, String supplierName,
                                 UUID bcId, String bcReference, String status, String reference, LocalDate invoiceDate,
                                 LocalDate dueDate, String dueBand, Integer daysLate, BigDecimal amountTtc,
                                 BigDecimal netToPay, BigDecimal paid, BigDecimal inProgress, BigDecimal leftToPay,
                                 int lineCount) {}

    /** totalAmount: TTC of the filtered rows (cancelled count 0); totalLeft: what is left on the validated ones. */
    public record FacturePage(List<FactureListRow> items, long total, BigDecimal totalAmount, BigDecimal totalLeft,
                              int page, int size) {}

    public record Balance(BigDecimal netToPay, BigDecimal paid, BigDecimal inProgress, BigDecimal leftToPay) {}

    /** state: PAID, IN_PROGRESS or NONE (draft, refused, cancelled or reversed). withheld: the tax kept on it, settled too (T101). */
    public record Payment(UUID movementId, String number, LocalDate date, String paymentMode, BigDecimal amount,
                          String state, boolean byBank, LocalDate seenOn, BigDecimal withheld) {}

    /** T451: a credit note of this invoice, as a positive amount (what it takes off). */
    public record Credit(UUID id, String reference, LocalDate date, BigDecimal amount) {}

    /**
     * What is left on the invoices of the subcontractors, each contract read once. With « facture_balance » PostgreSQL believes that reading a contract again costs nothing,
     * and may do it for every invoice: minutes for 1,000 invoices. The first argument is the company.
     */
    private static final String LEFTS = """
            with lefts as materialized (select x.facture_id, x.left_to_pay from sub_contract c cross join lateral hydra_sub_lefts(c.id, null) x where c.org_id = ?)
            """;

    /** The same reading as « facture_balance ». */
    private static final String LEFT = "case when f.sub_contract_id is not null then l.left_to_pay else b.net_to_pay - b.paid - b.in_progress end";

    private static final String SELECT = """
            select f.id, f.project_id, p.name as project_name, f.supplier_party_id, s.name as supplier_name,
                   f.bc_id, po.reference as bc_reference, f.status, f.reference, f.invoice_date, f.due_date,
                   (current_date - f.due_date) as days_late, f.amount_ttc,
                   b.net_to_pay, b.paid, b.in_progress, """ + LEFT + """
                    as left_to_pay,
                   (select count(*) from facture_line fl where fl.facture_id = f.id) as line_count
            """;

    private static final String FROM = """
             from facture f
             join project p on p.id = f.project_id
             join facture_paid b on b.facture_id = f.id
             left join lefts l on l.facture_id = f.id
             left join party s on s.id = f.supplier_party_id
             left join purchase_order po on po.id = f.bc_id
            """;

    private final JdbcTemplate jdbc;

    public FactureQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** How many, without reading a line: « Accueil » shows a count only. */
    public long count(AppUser me, String visibilityPermission, Filter f) {
        List<Object> args = new ArrayList<>();
        String where = where(me, visibilityPermission, f, args);
        return jdbc.queryForObject(LEFTS + "select count(*) " + FROM + where, Long.class, args.toArray());
    }

    public FacturePage list(AppUser me, String visibilityPermission, Filter f, int page, int size) {
        if (page < 0) page = 0;
        if (size <= 0 || size > 200) size = 50;
        List<Object> args = new ArrayList<>();
        String where = where(me, visibilityPermission, f, args);
        Object[] t = jdbc.queryForObject(LEFTS + """
                select count(*), coalesce(sum(f.amount_ttc) filter (where f.status <> 'CANCELLED'), 0),
                       coalesce(sum(""" + LEFT + """
                       ) filter (where f.status = 'VALIDATED'), 0)
                """ + FROM + where, (rs, i) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2), rs.getBigDecimal(3)},
                args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<FactureListRow> items = jdbc.query(LEFTS + SELECT + FROM + where + order(f) + " limit ? offset ?",
                (rs, i) -> row(rs), pageArgs.toArray());
        return new FacturePage(items, (Long) t[0], (BigDecimal) t[1], (BigDecimal) t[2], page, size);
    }

    public byte[] export(AppUser me, String visibilityPermission, Filter f) {
        List<Object> args = new ArrayList<>();
        String where = where(me, visibilityPermission, f, args);
        return workbook(jdbc.query(LEFTS + SELECT + FROM + where + order(f) + " limit 20000", (rs, i) -> row(rs), args.toArray()),
                f.toPay() ? "À payer" : "Factures");
    }

    public Balance balance(UUID orgId, UUID factureId) {
        List<Balance> r = jdbc.query("""
                select net_to_pay, paid, in_progress, left_to_pay from facture_balance where facture_id = ? and org_id = ?
                """, (rs, i) -> new Balance(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3),
                rs.getBigDecimal(4)), factureId, orgId);
        return r.isEmpty() ? null : r.get(0);
    }

    public List<Payment> payments(UUID orgId, UUID factureId) {
        return jdbc.query("""
                select a.movement_id, m.number, m.movement_date, m.payment_mode, a.amount, a.state, p.type = 'BANK', b.seen_on, coalesce(w.amount, 0)
                  from payment_allocation_state a join cash_movement m on m.id = a.movement_id
                  left join payment_withholding w on w.movement_id = a.movement_id and w.facture_id = a.facture_id
                  left join cash_pot p on p.id = m.from_pot_id
                  left join bank_seen b on b.movement_id = m.id and b.pot_id = p.id
                 where a.facture_id = ? and a.org_id = ? order by m.movement_date, m.created_at
                """, (rs, i) -> new Payment(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(),
                rs.getString(4), rs.getBigDecimal(5), rs.getString(6), rs.getBoolean(7),
                rs.getDate(8) == null ? null : rs.getDate(8).toLocalDate(), rs.getBigDecimal(9)), factureId, orgId);
    }

    public List<Credit> credits(UUID orgId, UUID factureId) {
        return jdbc.query("select id, reference, invoice_date, -amount_ttc from facture where credit_of = ? and org_id = ? and status = 'VALIDATED' order by invoice_date, created_at",
                (rs, i) -> new Credit(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getBigDecimal(4)), factureId, orgId);
    }

    /** T459: the invoice that this one replaces (before), or the one that replaced it. reason: what was wrong. */
    public record Version(UUID id, String reference, BigDecimal amountTtc, String reason, String by, java.time.Instant at) {}

    public Version version(UUID orgId, UUID factureId, boolean before) {
        return jdbc.query("select o.id, o.reference, o.amount_ttc, n.correct_reason, u.full_name, n.created_at from facture n join facture o on o.id = " + (before ? "n.corrects_id" : "n.id")
                        + " left join app_user u on u.id = n.created_by where " + (before ? "n.id" : "n.corrects_id") + " = ? and n.org_id = ?",
                (rs, i) -> new Version(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant()), factureId, orgId).stream().findFirst().orElse(null);
    }

    private static String order(Filter f) {
        return f.toPay() ? " order by f.due_date nulls last, f.invoice_date, f.id"
                : " order by f.invoice_date desc, f.created_at desc, f.id";
    }

    private static String where(AppUser me, String permission, Filter f, List<Object> args) {
        StringBuilder w = new StringBuilder(" where f.org_id = ?");
        args.add(me.getOrgId());       // of LEFTS
        args.add(me.getOrgId());
        if (!Boolean.TRUE.equals(me.getIsOwner())) {
            w.append(" and hydra_sees_project(f.project_id, ?, ?)");
            args.add(me.getId());
            args.add(permission);
        }
        if (f.toPay()) w.append(" and f.status = 'VALIDATED' and " + LEFT + " > 0");
        if (f.projectId() != null) { w.append(" and f.project_id = ?"); args.add(f.projectId()); }
        if (f.supplierId() != null) { w.append(" and f.supplier_party_id = ?"); args.add(f.supplierId()); }
        if (f.status() != null && !f.status().isBlank()) {
            String s = f.status().trim().toUpperCase(Locale.ROOT);
            if (!List.of("DRAFT", "VALIDATED", "CANCELLED").contains(s)) {
                throw new BadRequestException("INVALID_STATUS", "Statut inconnu : " + f.status());
            }
            w.append(" and f.status = ?");
            args.add(s);
        }
        if (f.due() != null && !f.due().isBlank()) {
            switch (f.due().trim().toUpperCase(Locale.ROOT)) {
                case "LATE" -> w.append(" and f.due_date < current_date");
                case "WEEK" -> w.append(" and f.due_date between current_date and current_date + 7");
                case "LATER" -> w.append(" and f.due_date > current_date + 7");
                case "NONE" -> w.append(" and f.due_date is null");
                default -> throw new BadRequestException("DUE_UNKNOWN", "Échéance inconnue : " + f.due());
            }
        }
        if (f.from() != null) { w.append(" and f.invoice_date >= ?"); args.add(Date.valueOf(f.from())); }
        if (f.to() != null) { w.append(" and f.invoice_date <= ?"); args.add(Date.valueOf(f.to())); }
        if (f.q() != null && !f.q().isBlank()) {
            w.append(" and (lower(coalesce(f.reference, '')) like ? or lower(coalesce(s.name, '')) like ?)");
            String like = "%" + f.q().trim().toLowerCase(Locale.ROOT)
                    .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            args.add(like);
            args.add(like);
        }
        return w.toString();
    }

    /** Same limits as the filter: late, in the next 7 days, later, no due date. */
    static String band(Integer daysLate) {
        return daysLate == null ? "NONE" : daysLate > 0 ? "LATE" : daysLate >= -7 ? "WEEK" : "LATER";
    }

    private static FactureListRow row(ResultSet rs) throws SQLException {
        Date due = rs.getDate("due_date");
        Integer late = due == null ? null : Integer.valueOf(rs.getInt("days_late"));
        return new FactureListRow(rs.getObject("id", UUID.class), rs.getObject("project_id", UUID.class),
                rs.getString("project_name"), rs.getObject("supplier_party_id", UUID.class), rs.getString("supplier_name"),
                rs.getObject("bc_id", UUID.class), rs.getString("bc_reference"), rs.getString("status"),
                rs.getString("reference"), rs.getDate("invoice_date").toLocalDate(),
                due == null ? null : due.toLocalDate(), band(late), late, rs.getBigDecimal("amount_ttc"),
                rs.getBigDecimal("net_to_pay"), rs.getBigDecimal("paid"), rs.getBigDecimal("in_progress"),
                rs.getBigDecimal("left_to_pay"), rs.getInt("line_count"));
    }

    static byte[] workbook(List<FactureListRow> rows, String sheetName) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(sheetName);
            CellStyle date = wb.createCellStyle();
            date.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("dd/mm/yyyy"));
            CellStyle money = wb.createCellStyle();
            money.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("#,##0.000"));
            String[] head = {"N° facture", "Fournisseur", "Chantier", "Date", "Échéance", "État", "Montant TTC",
                    "Net à payer", "Payé", "En cours", "Reste à payer"};
            Row h = sheet.createRow(0);
            for (int i = 0; i < head.length; i++) h.createCell(i).setCellValue(head[i]);
            int r = 1;
            for (FactureListRow f : rows) {
                Row x = sheet.createRow(r++);
                x.createCell(0).setCellValue(f.reference() == null ? "" : f.reference());
                x.createCell(1).setCellValue(f.supplierName() == null ? "" : f.supplierName());
                x.createCell(2).setCellValue(f.projectName());
                day(x.createCell(3), f.invoiceDate(), date);
                day(x.createCell(4), f.dueDate(), date);
                x.createCell(5).setCellValue(switch (f.status()) {
                    case "DRAFT" -> "Brouillon";
                    case "CANCELLED" -> "Annulée";
                    default -> "Validée";
                });
                BigDecimal[] amounts = {f.amountTtc(), f.netToPay(), f.paid(), f.inProgress(), f.leftToPay()};
                for (int i = 0; i < amounts.length; i++) {
                    if (amounts[i] == null) continue;
                    Cell c = x.createCell(6 + i);
                    c.setCellValue(amounts[i].doubleValue());
                    c.setCellStyle(money);
                }
            }
            sheet.createFreezePane(0, 1);
            int[] widths = {18, 30, 26, 12, 12, 12, 14, 14, 14, 14, 14};
            for (int i = 0; i < widths.length; i++) sheet.setColumnWidth(i, widths[i] * 256);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void day(Cell c, LocalDate d, CellStyle style) {
        if (d == null) return;
        c.setCellValue(d);
        c.setCellStyle(style);
    }
}
