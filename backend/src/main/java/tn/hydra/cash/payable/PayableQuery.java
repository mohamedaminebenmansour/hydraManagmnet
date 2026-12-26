package tn.hydra.cash.payable;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.common.AskedOnce;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.BadRequestException;
import tn.hydra.subcontract.SubDues;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * T149 (docs/modules/cash/a-payer.md, MP-05): « On doit ». The only Java reader of the view {@code payable} for a list or a total; « Tiers » and « Prévision »
 * join the same view, so the four pages cannot differ.
 */
@Service
public class PayableQuery {

    /** kind: INVOICE or SUBCONTRACT. due: LATE, WEEK (7 days), LATER or NONE (no due date). */
    public record Filter(UUID projectId, UUID supplierId, String kind, String due, String q) {}

    /** kind SUBCONTRACT: id is the contract, the paper has not come: the due date is the one that his contract says (T177), none when it says nothing;
     *  no net, no part already paid. note: where the due date comes from, or what it waits for. waitingClient: the part that waits for the client, 0 or null = none. */
    public record Row(String kind, UUID id, UUID projectId, String projectName, UUID supplierPartyId, String supplierName, String reference, LocalDate invoiceDate,
                      LocalDate dueDate, String dueBand, Integer daysLate, BigDecimal netToPay, BigDecimal paid, BigDecimal inProgress, BigDecimal leftToPay,
                      String note, BigDecimal waitingClient) {}

    /** waiting: the part of totalLeft whose invoice has not come. */
    public record Page(List<Row> items, long total, BigDecimal totalLeft, BigDecimal waiting, int page, int size) {}

    /** What is owed and due soon. oldest: the first due date. */
    public record Due(long count, BigDecimal left, LocalDate oldest) {}

    private static final Due NOTHING = new Due(0, BigDecimal.ZERO, null);
    private static final String JOIN = " v join project p on p.id = v.project_id left join party s on s.id = v.party_id";

    private final JdbcTemplate jdbc;
    private final SubDues dues;

    public PayableQuery(JdbcTemplate jdbc, SubDues dues) {
        this.jdbc = jdbc;
        this.dues = dues;
    }

    private static String from(AppUser me, Map<UUID, SubDues.Due> said, List<Object> args) { return " from " + SubDues.payable(me.getOrgId(), said, args) + JOIN; }

    public Page list(AppUser me, String permission, Filter f, int page, int size) {
        int at = Math.max(page, 0), n = size <= 0 || size > 200 ? 50 : size;
        List<Object> args = new ArrayList<>();
        Map<UUID, SubDues.Due> said = dues.of(me);
        String where = from(me, said, args) + where(me, permission, f, args);
        Object[] t = jdbc.queryForObject("select count(*), coalesce(sum(v.left_to_pay), 0), coalesce(sum(v.left_to_pay) filter (where v.kind = 'SUBCONTRACT'), 0)" + where,
                (rs, i) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2), rs.getBigDecimal(3)}, args.toArray());
        return new Page(rows(said, where, args, " limit " + n + " offset " + (long) at * n), (Long) t[0], (BigDecimal) t[1], (BigDecimal) t[2], at, n);
    }

    public byte[] export(AppUser me, String permission, Filter f) {
        List<Object> args = new ArrayList<>();
        Map<UUID, SubDues.Due> said = dues.of(me);
        List<Object[]> lines = rows(said, from(me, said, args) + where(me, permission, f, args), args, " limit 20000").stream().map(r -> new Object[] {
                "INVOICE".equals(r.kind()) ? "Facture" : "Travail validé, facture à recevoir", r.reference(), r.supplierName(), r.projectName(), r.invoiceDate(), r.dueDate(),
                r.netToPay(), r.paid(), r.inProgress(), r.leftToPay(), r.note()}).toList();
        return ExcelTable.write("À payer", new String[] {"Document", "N°", "Fournisseur ou sous-traitant", "Chantier", "Date", "Échéance", "Net à payer", "Payé", "En validation", "Reste à payer", "Pourquoi cette échéance"}, lines);
    }

    /** Late, or due within 7 days: the lines of « Accueil » and the figure of the dashboard. band null: all that is owed. */
    public Due due(AppUser me, String permission, String band) {
        Map<String, Due> all = AskedOnce.inThisPage(PayableQuery.class, "dues", List.of(me.getId(), permission), () -> dues(me, permission));
        return all.entrySet().stream().filter(e -> band == null || band.equals(e.getKey())).map(Map.Entry::getValue).reduce(NOTHING, (a, b) ->
                new Due(a.count() + b.count(), a.left().add(b.left()), a.oldest() == null || b.oldest() != null && b.oldest().isBefore(a.oldest()) ? b.oldest() : a.oldest()));
    }

    /** By band, the same limits as the filter: one question for the three figures of a page. */
    private Map<String, Due> dues(AppUser me, String permission) {
        List<Object> args = new ArrayList<>();
        String where = from(me, dues.of(me), args) + where(me, permission, new Filter(null, null, null, null, null), args);
        Map<String, Due> out = new HashMap<>();
        jdbc.query("select case when v.due_date is null then 'NONE' when v.due_date < current_date then 'LATE' when v.due_date <= current_date + 7 then 'WEEK' else 'LATER' end,"
                + " count(*), coalesce(sum(v.left_to_pay), 0), min(v.due_date)" + where + " group by 1",
                rs -> { out.put(rs.getString(1), new Due(rs.getLong(2), rs.getBigDecimal(3), day(rs, 4))); }, args.toArray());
        return Map.copyOf(out);
    }

    private List<Row> rows(Map<UUID, SubDues.Due> said, String where, List<Object> args, String tail) {
        return jdbc.query("select v.kind, v.id, v.project_id, p.name as project_name, v.party_id, s.name as party_name, v.reference, v.doc_date, v.due_date, current_date - v.due_date as days_late,"
                + " v.net_to_pay, v.paid, v.in_progress, v.left_to_pay" + where + " order by v.due_date nulls last, v.doc_date, v.id" + tail, (rs, i) -> {
            Integer late = rs.getObject("days_late", Integer.class);
            SubDues.Due from = said.get(rs.getObject("id", UUID.class));
            return new Row(rs.getString("kind"), rs.getObject("id", UUID.class), rs.getObject("project_id", UUID.class), rs.getString("project_name"), rs.getObject("party_id", UUID.class),
                    rs.getString("party_name"), rs.getString("reference"), day(rs, 8), day(rs, 9), band(late), late, rs.getBigDecimal("net_to_pay"), rs.getBigDecimal("paid"),
                    rs.getBigDecimal("in_progress"), rs.getBigDecimal("left_to_pay"), from == null ? null : from.note(), from == null ? null : from.waiting());
        }, args.toArray());
    }

    private static String where(AppUser me, String permission, Filter f, List<Object> args) {
        StringBuilder w = new StringBuilder(" where v.org_id = ?");
        args.add(me.getOrgId());
        if (!Boolean.TRUE.equals(me.getIsOwner())) {
            w.append(" and v.project_id in (with mine as materialized (select x.id from project x where x.org_id = ? and hydra_sees_project(x.id, ?, ?)) select id from mine)");
            args.add(me.getOrgId());
            args.add(me.getId());
            args.add(permission);
        }
        if (f.projectId() != null) { w.append(" and v.project_id = ?"); args.add(f.projectId()); }
        if (f.supplierId() != null) { w.append(" and v.party_id = ?"); args.add(f.supplierId()); }
        if (!blank(f.kind())) { w.append(" and v.kind = ?"); args.add(f.kind().trim()); }
        if (!blank(f.due())) {
            w.append(switch (f.due().trim().toUpperCase(Locale.ROOT)) {
                case "LATE" -> " and v.due_date < current_date";
                case "WEEK" -> " and v.due_date between current_date and current_date + 7";
                case "LATER" -> " and v.due_date > current_date + 7";
                case "NONE" -> " and v.due_date is null";
                default -> throw new BadRequestException("DUE_UNKNOWN", "Échéance inconnue : " + f.due());
            });
        }
        if (!blank(f.q())) {
            w.append(" and lower(concat_ws(' ', v.reference, s.name)) like ?");
            args.add("%" + f.q().trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        return w.toString();
    }

    /** Same limits as the filter. */
    private static String band(Integer daysLate) {
        return daysLate == null ? "NONE" : daysLate > 0 ? "LATE" : daysLate >= -7 ? "WEEK" : "LATER";
    }

    private static LocalDate day(ResultSet rs, int column) throws SQLException {
        Date d = rs.getDate(column);
        return d == null ? null : d.toLocalDate();
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
