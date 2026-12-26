package tn.hydra.cash.payable;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.cash.PaymentFacade;
import tn.hydra.cash.voucher.PaymentModes;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.purchase.FactureQuery;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * V1.3 (D143): « À payer ». The treasurer pays an invoice from the list; it goes through the normal payment visa
 * ({@link PaymentFacade}), the gérant approves. « Sans facture »: suppliers paid with no invoice yet, until linked.
 */
@Service
public class PayableService {

    static final String PERMISSION = "CASH_SUBMIT";

    /** amount: what is left when empty. */
    public record PayRequest(UUID fromPotId, BigDecimal amount, LocalDate movementDate, String paymentMode,
                             String paymentRef, String note, PaymentModes.Choice mode) {
        @com.fasterxml.jackson.annotation.JsonCreator
        public PayRequest {}

        /** Before V1.9 (the family of the mode only). */
        public PayRequest(UUID fromPotId, BigDecimal amount, LocalDate movementDate, String paymentMode,
                          String paymentRef, String note) {
            this(fromPotId, amount, movementDate, paymentMode, paymentRef, note, null);
        }
    }

    public record LinkRequest(UUID factureId) {}

    public record LinkResult(UUID movementId, UUID factureId, BigDecimal amount) {}

    public record UninvoicedRow(UUID movementId, String number, LocalDate date, UUID supplierId, String supplierName,
                                UUID projectId, String projectName, String potName, BigDecimal amount,
                                BigDecimal notInvoiced, String reason, String state) {}

    public record UninvoicedPage(List<UninvoicedRow> items, long total, BigDecimal totalAmount, int page, int size) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final FactureQuery factures;
    private final PaymentFacade payments;
    private final AllocationService allocations;
    private final PayableQuery owed;

    public PayableService(JdbcTemplate jdbc, AppUserRepository users, FactureQuery factures, PaymentFacade payments,
                          AllocationService allocations, PayableQuery owed) {
        this.owed = owed;
        this.jdbc = jdbc;
        this.users = users;
        this.factures = factures;
        this.payments = payments;
        this.allocations = allocations;
    }

    public PayableQuery.Page toPay(Authentication auth, PayableQuery.Filter f, int page, int size) {
        return owed.list(me(auth), PERMISSION, f, page, size);
    }

    public byte[] exportToPay(Authentication auth, PayableQuery.Filter f) {
        return owed.export(me(auth), PERMISSION, f);
    }

    @Transactional
    public PaymentFacade.SubmitPaymentResponse pay(Authentication auth, UUID factureId, PayRequest req) {
        AppUser me = me(auth);
        if (req == null || req.fromPotId() == null) {
            throw new BadRequestException("POT_REQUIRED", "Choisissez le compte ou la caisse qui paie.");
        }
        Map<String, Object> f = visibleFacture(me, factureId);
        BigDecimal amount = req.amount() != null ? req.amount()
                : factures.balance(me.getOrgId(), factureId).leftToPay();
        if (amount == null || amount.signum() <= 0) {
            throw new BadRequestException("AMOUNT_INVALID", "Le montant à payer doit être supérieur à zéro.");
        }
        String reference = (String) f.get("reference");
        return payments.submitPayment(auth, new PaymentFacade.SubmitPaymentRequest(
                req.fromPotId(), amount, req.movementDate() == null ? LocalDate.now() : req.movementDate(),
                (UUID) f.get("project_id"), (UUID) f.get("supplier_party_id"),
                "Facture " + (reference == null ? "" : reference), req.note(), null, null, null,
                req.paymentMode(), req.paymentRef(), null, null, reference, (UUID) f.get("bc_id"), factureId,
                null, req.mode()));
    }

    @Transactional
    public LinkResult link(Authentication auth, UUID movementId, LinkRequest req) {
        AppUser me = me(auth);
        if (req == null || req.factureId() == null) {
            throw new BadRequestException("FACTURE_REQUIRED", "Choisissez la facture à lier.");
        }
        visibleFacture(me, req.factureId());
        requireMovementVisible(me, movementId);
        return new LinkResult(movementId, req.factureId(), allocations.link(me, movementId, req.factureId()));
    }

    public UninvoicedPage withoutInvoice(Authentication auth, UUID projectId, UUID supplierId, String q, int page, int size) {
        AppUser me = me(auth);
        if (page < 0) page = 0;
        if (size <= 0 || size > 200) size = 50;
        List<Object> args = new ArrayList<>();
        String from = uninvoiced(me, projectId, supplierId, q, args);
        Object[] t = jdbc.queryForObject("select count(*), coalesce(sum(not_invoiced), 0) from (" + from + ") x",
                (rs, i) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2)}, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        return new UninvoicedPage(rows(from + " limit ? offset ?", pageArgs), (Long) t[0], (BigDecimal) t[1], page, size);
    }

    public byte[] exportWithoutInvoice(Authentication auth, UUID projectId, UUID supplierId, String q) {
        List<Object> args = new ArrayList<>();
        String sql = uninvoiced(me(auth), projectId, supplierId, q, args);
        return workbook(rows(sql + " limit 20000", args));
    }

    /** Supplier payments, validated or in approval, with a part that no invoice explains. Oldest first. */
    private static String uninvoiced(AppUser me, UUID projectId, UUID supplierId, String q, List<Object> args) {
        StringBuilder s = new StringBuilder("""
                select m.id, m.number, m.movement_date, m.party_id, py.name as supplier_name, m.project_id,
                       p.name as project_name, pot.name as pot_name, m.amount, m.amount - a.linked as not_invoiced,
                       m.no_invoice_reason, case when m.status = 'POSTED' then 'PAID' else 'IN_PROGRESS' end as state
                  from cash_movement m
                  join party py on py.id = m.party_id and py.type = 'SUPPLIER'
                  left join project p on p.id = m.project_id
                  left join cash_pot pot on pot.id = m.from_pot_id
                  cross join lateral (select coalesce(sum(x.amount), 0) as linked
                                        from payment_allocation x where x.movement_id = m.id) a
                 where m.org_id = ? and m.movement_type = 'OUT' and m.money_kind = 'REAL' and m.reverses_id is null
                   and m.amount > a.linked
                   and not exists (select 1 from cash_movement r where r.reverses_id = m.id)
                   and (m.status = 'POSTED' or m.status = 'DRAFT' and exists (
                         select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING'))
                """);
        args.add(me.getOrgId());
        if (!Boolean.TRUE.equals(me.getIsOwner())) {
            s.append(" and (m.project_id is null and hydra_has_permission(?, 'BANK_READ') or m.project_id in (with mine as materialized"
                    + " (select x.id from project x where x.org_id = ? and hydra_sees_project(x.id, ?, '" + PERMISSION + "')) select id from mine))");    // VI-6
            args.add(me.getId());
            args.add(me.getOrgId());
            args.add(me.getId());
        }
        if (projectId != null) { s.append(" and m.project_id = ?"); args.add(projectId); }
        if (supplierId != null) { s.append(" and m.party_id = ?"); args.add(supplierId); }
        if (q != null && !q.isBlank()) {
            s.append(" and (lower(py.name) like ? or lower(coalesce(m.number, '')) like ? or lower(coalesce(m.label, '')) like ?)");
            String like = "%" + q.trim().toLowerCase(Locale.ROOT)
                    .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            for (int i = 0; i < 3; i++) args.add(like);
        }
        return s.append(" order by m.movement_date, m.id").toString();
    }

    private List<UninvoicedRow> rows(String sql, List<Object> args) {
        return jdbc.query(sql, (rs, i) -> new UninvoicedRow(rs.getObject("id", UUID.class), rs.getString("number"),
                rs.getDate("movement_date").toLocalDate(), rs.getObject("party_id", UUID.class),
                rs.getString("supplier_name"), rs.getObject("project_id", UUID.class), rs.getString("project_name"),
                rs.getString("pot_name"), rs.getBigDecimal("amount"), rs.getBigDecimal("not_invoiced"),
                rs.getString("no_invoice_reason"), rs.getString("state")), args.toArray());
    }

    private Map<String, Object> visibleFacture(AppUser me, UUID factureId) {
        List<Map<String, Object>> r = jdbc.queryForList("""
                select reference, project_id, supplier_party_id, bc_id from facture where id = ? and org_id = ?
                """, factureId, me.getOrgId());
        if (r.isEmpty() || !sees(me, (UUID) r.get(0).get("project_id"))) {
            throw new ResourceNotFoundException("FACTURE_NOT_FOUND", "Facture introuvable");
        }
        return r.get(0);
    }

    private void requireMovementVisible(AppUser me, UUID movementId) {
        List<Map<String, Object>> r = jdbc.queryForList(
                "select project_id from cash_movement where id = ? and org_id = ?", movementId, me.getOrgId());
        if (r.isEmpty() || r.get(0).get("project_id") != null && !sees(me, (UUID) r.get(0).get("project_id"))) {
            throw new ResourceNotFoundException("MOVEMENT_NOT_FOUND", "Paiement introuvable");
        }
    }

    private boolean sees(AppUser me, UUID projectId) {
        return Boolean.TRUE.equals(me.getIsOwner()) || Boolean.TRUE.equals(jdbc.queryForObject(
                "select hydra_sees_project(?, ?, ?)", Boolean.class, projectId, me.getId(), PERMISSION));
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }

    static byte[] workbook(List<UninvoicedRow> rows) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Sans facture");
            CellStyle date = wb.createCellStyle();
            date.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("dd/mm/yyyy"));
            CellStyle money = wb.createCellStyle();
            money.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("#,##0.000"));
            String[] head = {"Opération", "Date", "Fournisseur", "Chantier", "Compte", "Montant payé", "Sans facture",
                    "Motif", "État"};
            Row h = sheet.createRow(0);
            for (int i = 0; i < head.length; i++) h.createCell(i).setCellValue(head[i]);
            int n = 1;
            for (UninvoicedRow r : rows) {
                Row x = sheet.createRow(n++);
                x.createCell(0).setCellValue(text(r.number()));
                x.createCell(1).setCellValue(r.date());
                x.getCell(1).setCellStyle(date);
                x.createCell(2).setCellValue(text(r.supplierName()));
                x.createCell(3).setCellValue(text(r.projectName()));
                x.createCell(4).setCellValue(text(r.potName()));
                x.createCell(5).setCellValue(r.amount().doubleValue());
                x.getCell(5).setCellStyle(money);
                x.createCell(6).setCellValue(r.notInvoiced().doubleValue());
                x.getCell(6).setCellStyle(money);
                x.createCell(7).setCellValue(text(r.reason()));
                x.createCell(8).setCellValue("PAID".equals(r.state()) ? "Payé" : "En validation");
            }
            sheet.createFreezePane(0, 1);
            int[] widths = {16, 12, 30, 26, 20, 14, 14, 40, 14};
            for (int i = 0; i < widths.length; i++) sheet.setColumnWidth(i, widths[i] * 256);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String text(String s) {
        return s == null ? "" : s;
    }
}
