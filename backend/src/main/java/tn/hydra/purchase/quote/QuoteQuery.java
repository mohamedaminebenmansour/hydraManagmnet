package tn.hydra.purchase.quote;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Reads the quotes: the list, its Excel file, one quote with what does not fall right (docs/modules/purchase/devis.md). */
@Component
public class QuoteQuery {

    public record Row(UUID id, String number, LocalDate quotedOn, LocalDate validUntil, boolean expired, UUID supplierId, String supplierName, UUID projectId, String projectName,
                      UUID requestId, String requestObject, String state, String transport, BigDecimal totalHt, int lines, int toLink, boolean paper) {}

    /** totalHt: of every filtered quote that is a draft or checked; a replaced or cancelled paper is no offer. */
    public record Page(List<Row> items, long total, int page, int size, BigDecimal totalHt) {}

    public record Filter(List<UUID> projectId, List<UUID> supplierId, List<String> state, String q) {}

    public record Line(UUID id, String reference, String words, UUID itemId, String itemName, String itemUnit, BigDecimal factor, BigDecimal quantity, String unit, BigDecimal unitPrice,
                       BigDecimal discountPct, BigDecimal vatRate, BigDecimal printedTotal, BigDecimal totalHt) {}

    /** twin: another quote of this supplier with the same number in the same year. gaps: DV3. correctedBy: the open or checked version that follows this one. */
    public record Quote(UUID id, UUID projectId, String projectName, UUID supplierId, String supplierName, String supplierBlocked, UUID requestId, String requestObject, String number,
                        LocalDate quotedOn, LocalDate validUntil, boolean expired, BigDecimal discountPct, String transport, BigDecimal transportAmount, Integer deliveryDays,
                        Integer paymentDays, BigDecimal printedTotal, BigDecimal totalHt, String note, UUID documentId, String readBy, String state, String gapReason, String cancelReason,
                        UUID replacesId, UUID correctedBy, UUID twin, String checkedBy, int version, boolean mayWrite, List<Line> lines, List<QuoteRules.Gap> gaps) {}

    private static final Set<String> STATES = Set.of("DRAFT", "CHECKED", "REPLACED", "CANCELLED", "EXPIRED");
    static final String TODAY = "(now() at time zone 'Africa/Tunis')::date";
    private static final int EXPORT_LIMIT = 20_000;

    private static final String FROM = """
             from supplier_quote d join party t on t.id = d.supplier_id join project p on p.id = d.project_id left join price_request r on r.id = d.request_id
            """;

    private final JdbcTemplate jdbc;
    private final QuoteAccess access;
    private final PaperFiles papers;

    public QuoteQuery(JdbcTemplate jdbc, QuoteAccess access, PaperFiles papers) {
        this.jdbc = jdbc;
        this.access = access;
        this.papers = papers;
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, Filter f, int page, int size) {
        int s = size <= 0 || size > 200 ? 50 : size, n = Math.max(page, 0);
        List<Object> args = new ArrayList<>();
        String where = where(me, f, args);
        Object[] sums = jdbc.queryForObject("select count(*), coalesce(sum(d.total_ht) filter (where d.state in ('DRAFT', 'CHECKED')), 0)" + FROM + where,
                (rs, i) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2)}, args.toArray());
        return new Page(rows(where, args, s, (long) n * s), (Long) sums[0], n, s, (BigDecimal) sums[1]);
    }

    @Transactional(readOnly = true)
    public byte[] export(AppUser me, Filter f) {
        List<Object> args = new ArrayList<>();
        String where = where(me, f, args);
        return ExcelTable.write("Devis", new String[] {"Numéro", "Date", "Valable jusqu'au", "Fournisseur", "Chantier", "Besoin", "État", "Transport", "Total HT sans transport", "Lignes", "Lignes non reliées"},
                rows(where, args, EXPORT_LIMIT, 0).stream().map(r -> new Object[] {r.number(), r.quotedOn(), r.validUntil(), r.supplierName(), r.projectName(), r.requestObject(), word(r.state()),
                        transportWord(r.transport()), r.totalHt(), r.lines(), r.toLink()}).toList());
    }

    @Transactional(readOnly = true)
    public Quote one(AppUser me, UUID id) {
        Quote q = jdbc.query("""
                select d.*, p.name as project, t.name as supplier, t.blocked_reason, r.object, coalesce(u.full_name, u.email) as checker, d.valid_until <
                """ + TODAY + """
                 as expired, (select n.id from supplier_quote n where n.replaces_id = d.id and n.state <> 'CANCELLED') as corrected_by,
                       (select w.id from supplier_quote w where w.org_id = d.org_id and w.supplier_id = d.supplier_id and w.id <> d.id and w.state in ('DRAFT', 'CHECKED')
                           and w.id is distinct from d.replaces_id and w.replaces_id is distinct from d.id and lower(trim(w.number)) = lower(trim(d.number))
                           and extract(year from w.quoted_on) = extract(year from d.quoted_on) order by w.created_at limit 1) as twin
                """ + FROM + " left join app_user u on u.id = d.checked_by where d.id = ? and d.org_id = ?", (rs, n) -> quote(rs, lines(id)), id, me.getOrgId())
                .stream().findFirst().filter(x -> access.sees(me, x.projectId(), QuoteAccess.READ)).orElseThrow(QuoteQuery::notFound);
        return may(q, me);
    }

    @Transactional(readOnly = true)
    public DownloadFile paper(AppUser me, UUID id) {
        UUID document = one(me, id).documentId();
        if (document == null) throw new ResourceNotFoundException("FILE_NOT_FOUND", "Ce devis n'a pas de papier joint.");
        return papers.open(me.getOrgId(), document);
    }

    static ResourceNotFoundException notFound() { return new ResourceNotFoundException("QUOTE_NOT_FOUND", "Devis introuvable."); }

    static String word(String state) {
        return switch (state) { case "DRAFT" -> "Brouillon"; case "CHECKED" -> "Vérifié"; case "REPLACED" -> "Remplacé"; default -> "Annulé"; };
    }

    static String transportWord(String t) {
        return switch (t) { case "INCLUDED" -> "Inclus"; case "EXTRA" -> "En plus"; default -> "Non précisé"; };
    }

    private List<Row> rows(String where, List<Object> before, int limit, long offset) {
        List<Object> args = new ArrayList<>(before);
        args.add(limit);
        args.add(offset);
        return jdbc.query("select d.id, d.number, d.quoted_on, d.valid_until, coalesce(d.valid_until < " + TODAY + ", false), d.supplier_id, t.name, d.project_id, p.name, d.request_id, r.object, d.state, d.transport, d.total_ht, l.n, l.free, d.document_id is not null"
                + FROM + " left join lateral (select count(*) as n, count(*) filter (where x.item_id is null or x.factor is null) as free from supplier_quote_line x where x.quote_id = d.id) l on true"
                + where + " order by coalesce(d.quoted_on, d.created_at::date) desc, d.created_at desc, d.id limit ? offset ?",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, LocalDate.class), rs.getObject(4, LocalDate.class), rs.getBoolean(5), rs.getObject(6, UUID.class),
                        rs.getString(7), rs.getObject(8, UUID.class), rs.getString(9), rs.getObject(10, UUID.class), rs.getString(11), rs.getString(12), rs.getString(13), rs.getBigDecimal(14),
                        rs.getInt(15), rs.getInt(16), rs.getBoolean(17)), args.toArray());
    }

    private static String where(AppUser me, Filter f, List<Object> args) {
        StringBuilder w = new StringBuilder(" where d.org_id = ? and (? or hydra_sees_project(d.project_id, ?, 'PURCHASE_READ'))");
        args.addAll(List.of(me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId()));
        in(w, args, "d.project_id", f.projectId());
        in(w, args, "d.supplier_id", f.supplierId());
        if (f.state() != null && !f.state().isEmpty()) {
            if (!STATES.containsAll(f.state())) throw new BadRequestException("INVALID_STATUS", "Statut inconnu.");
            w.append(" and (d.state in (").append(marks(f.state().size())).append(")");
            args.addAll(f.state());
            if (f.state().contains("EXPIRED")) w.append(" or (d.state = 'CHECKED' and d.valid_until < ").append(TODAY).append(")");
            w.append(")");
        }
        search(w, args, f.q(), "coalesce(d.number, '') || ' ' || t.name || ' ' || p.name || ' ' || coalesce(r.object, '')",
                " or exists (select 1 from supplier_quote_line x left join stock_item i on i.id = x.item_id where x.quote_id = d.id and lower(coalesce(x.reference, '') || ' ' || coalesce(x.words, '') || ' ' || coalesce(i.name, '')) like ?)");
        return w.toString();
    }

    static void in(StringBuilder w, List<Object> args, String column, List<UUID> ids) {
        if (ids == null || ids.isEmpty()) return;
        w.append(" and ").append(column).append(" in (").append(marks(ids.size())).append(")");
        args.addAll(ids);
    }

    /** or: another place to look in, with one mark for the same words. */
    static void search(StringBuilder w, List<Object> args, String q, String words, String or) {
        if (q == null || q.isBlank()) return;
        String like = "%" + q.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        w.append(" and (lower(").append(words).append(") like ?").append(or).append(")");
        args.add(like);
        args.add(like);
    }

    private static String marks(int n) { return String.join(",", java.util.Collections.nCopies(n, "?")); }

    private List<Line> lines(UUID quote) {
        return jdbc.query("select l.*, i.name, i.uom from supplier_quote_line l left join stock_item i on i.id = l.item_id where l.quote_id = ? order by l.position, l.id", (rs, n) -> {
            BigDecimal q = rs.getBigDecimal("quantity"), price = rs.getBigDecimal("unit_price"), discount = rs.getBigDecimal("discount_pct");
            return new Line(rs.getObject("id", UUID.class), rs.getString("reference"), rs.getString("words"), rs.getObject("item_id", UUID.class), rs.getString("name"), rs.getString("uom"),
                    rs.getBigDecimal("factor"), q, rs.getString("unit"), price, discount, rs.getBigDecimal("vat_rate"), rs.getBigDecimal("printed_total"), QuoteRules.lineTotal(q, price, discount));
        }, quote);
    }

    private static Quote quote(ResultSet rs, List<Line> lines) throws SQLException {
        BigDecimal discount = rs.getBigDecimal("discount_pct"), extra = rs.getBigDecimal("transport_amount"), printed = rs.getBigDecimal("printed_total");
        List<QuoteRules.Gap> gaps = QuoteRules.gaps(lines.stream().map(l -> new QuoteRules.Amounts(l.quantity(), l.unitPrice(), l.discountPct(), l.printedTotal())).toList(), discount, extra, printed);
        return new Quote(rs.getObject("id", UUID.class), rs.getObject("project_id", UUID.class), rs.getString("project"), rs.getObject("supplier_id", UUID.class), rs.getString("supplier"),
                rs.getString("blocked_reason"), rs.getObject("request_id", UUID.class), rs.getString("object"), rs.getString("number"), rs.getObject("quoted_on", LocalDate.class),
                rs.getObject("valid_until", LocalDate.class), rs.getBoolean("expired"), discount, rs.getString("transport"), extra, rs.getObject("delivery_days", Integer.class),
                rs.getObject("payment_days", Integer.class), printed, rs.getBigDecimal("total_ht"), rs.getString("note"), rs.getObject("document_id", UUID.class), rs.getString("read_by"),
                rs.getString("state"), rs.getString("gap_reason"), rs.getString("cancel_reason"), rs.getObject("replaces_id", UUID.class), rs.getObject("corrected_by", UUID.class),
                rs.getObject("twin", UUID.class), rs.getString("checker"), rs.getInt("version"), false, lines, gaps);
    }

    private Quote may(Quote q, AppUser me) {
        boolean write = Boolean.TRUE.equals(jdbc.queryForObject("select ? or hydra_has_permission(?, 'PURCHASE_WRITE')", Boolean.class, Boolean.TRUE.equals(me.getIsOwner()), me.getId()))
                && access.sees(me, q.projectId(), QuoteAccess.WRITE);
        return new Quote(q.id(), q.projectId(), q.projectName(), q.supplierId(), q.supplierName(), q.supplierBlocked(), q.requestId(), q.requestObject(), q.number(), q.quotedOn(), q.validUntil(),
                q.expired(), q.discountPct(), q.transport(), q.transportAmount(), q.deliveryDays(), q.paymentDays(), q.printedTotal(), q.totalHt(), q.note(), q.documentId(), q.readBy(), q.state(),
                q.gapReason(), q.cancelReason(), q.replacesId(), q.correctedBy(), q.twin(), q.checkedBy(), q.version(), write, q.lines(), q.gaps());
    }
}
