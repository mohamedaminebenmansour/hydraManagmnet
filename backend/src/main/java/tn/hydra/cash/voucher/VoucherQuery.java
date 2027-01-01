package tn.hydra.cash.voucher;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.cash.PaymentMode;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** V1.9: « Bons pour paiement », filtered by the server, with the total of the filtered rows and Excel. */
@Service
public class VoucherQuery {

    /** tab: ALL, TODO (paid, something is missing) or NONE (paid to a third party without any bon). */
    public record Filter(String tab, UUID projectId, UUID partyId, String state, LocalDate from, LocalDate to, String q) {}

    public record Row(UUID movementId, String number, String paymentNumber, LocalDate date, String beneficiary, UUID projectId,
                      String projectName, String label, String mode, BigDecimal amount, String state, List<String> missing, String replaces) {}

    /** totalAmount: refused and cancelled bons do not count. */
    public record Page(List<Row> items, long total, BigDecimal totalAmount, int page, int size) {}

    private static final int MAX_EXPORT = 20_000;
    private static final String ORDER = " order by m.movement_date desc, v.number desc nulls last, m.id";
    private static final Map<String, String> STATES = Map.of("PENDING", "À valider", "PAID", "Payé", "REFUSED", "Refusé",
            "CANCELLED", "Annulé");
    private static final Map<String, String> MISSING = Map.of("SIGNED", "Bon signé", "BANK", "Ligne de la banque",
            "DOCUMENT", "Justificatif", "INVOICE", "Facture");

    private final JdbcTemplate jdbc;

    public VoucherQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** How many, without reading a line: « Accueil » shows a count only. */
    public long count(AppUser me, Filter f) {
        List<Object> args = new ArrayList<>();
        String sql = sql(me, f, args);
        return jdbc.queryForObject("select count(*) from (" + sql + ") x", Long.class, args.toArray());
    }

    public Page list(AppUser me, Filter f, int page, int size) {
        List<Object> args = new ArrayList<>();
        String sql = sql(me, f, args);
        Object[] t = jdbc.queryForObject("""
                select count(*), coalesce(sum(amount) filter (where state in ('PENDING', 'PAID')), 0) from (""" + sql + ") x",
                (rs, i) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2)}, args.toArray());
        int p = Math.max(page, 0);
        int s = size <= 0 || size > 200 ? 50 : size;
        args.add(s);
        args.add((long) p * s);
        return new Page(jdbc.query(sql + ORDER + " limit ? offset ?", (rs, i) -> row(rs), args.toArray()),
                (Long) t[0], (BigDecimal) t[1], p, s);
    }

    public byte[] export(AppUser me, Filter f) {
        List<Object> args = new ArrayList<>();
        String sql = sql(me, f, args) + ORDER + " limit " + MAX_EXPORT;
        List<Object[]> rows = new ArrayList<>();
        for (Row r : jdbc.query(sql, (rs, i) -> row(rs), args.toArray())) {
            rows.add(new Object[] {r.number(), r.date(), r.beneficiary(), r.projectName(), r.label(), r.mode(), r.amount(),
                    STATES.get(r.state()), r.missing().stream().map(MISSING::get).collect(Collectors.joining(", ")), r.paymentNumber(), r.replaces()});
        }
        return ExcelTable.write("Bons pour paiement", new String[] {"N° du bon", "Date", "Bénéficiaire", "Projet", "Désignation",
                "Mode de paiement", "Montant", "État", "Manque", "N° de l'opération", "Remplace le bon"}, rows);
    }

    private static String sql(AppUser me, Filter f, List<Object> args) {
        boolean none = "NONE".equals(f.tab());
        StringBuilder s = new StringBuilder("""
                select m.id, v.number, m.number as payment_number, m.movement_date, coalesce(y.name, m.label) as beneficiary,
                       m.project_id, p.name as project_name, m.label, case when v.movement_id is null then m.payment_mode else v.mode_label end as mode, m.amount,
                       coalesce(v.state, 'PAID') as state, coalesce(v.missing, '{}') as missing,
                       (select coalesce(o.own_number, o.number) from payment_voucher n join payment_voucher o on o.id = n.replaces_id where n.movement_id = m.id) as replaces
                  from cash_movement m
                  left join payment_voucher_state v on v.movement_id = m.id
                  left join project p on p.id = m.project_id
                  left join party y on y.id = m.party_id
                 where m.org_id = ?
                """);
        args.add(me.getOrgId());
        if (none) {
            // Paid to somebody outside the company, with neither a HYDRA bon nor the number of a paper one.
            s.append("""
                     and v.movement_id is null and m.movement_type = 'OUT' and m.status = 'POSTED' and m.money_kind = 'REAL'
                     and m.party_id is not null and coalesce(trim(m.voucher_no), '') = '' and m.reverses_id is null
                     and not exists (select 1 from cash_movement r where r.reverses_id = m.id)
                    """);
        } else {
            s.append(" and v.movement_id is not null");
            if ("TODO".equals(f.tab())) s.append(" and cardinality(v.missing) > 0");
        }
        if (!Boolean.TRUE.equals(me.getIsOwner())) {
            s.append(" and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)");
            args.add(me.getId());
        }
        if (f.projectId() != null) { s.append(" and m.project_id = ?"); args.add(f.projectId()); }
        if (f.partyId() != null) { s.append(" and m.party_id = ?"); args.add(f.partyId()); }
        if (!none && f.state() != null && !f.state().isBlank()) {
            if (!STATES.containsKey(f.state())) throw new BadRequestException("STATE_INVALID", "État inconnu : " + f.state());
            s.append(" and v.state = ?");
            args.add(f.state());
        }
        if (f.from() != null) { s.append(" and m.movement_date >= ?"); args.add(Date.valueOf(f.from())); }
        if (f.to() != null) { s.append(" and m.movement_date <= ?"); args.add(Date.valueOf(f.to())); }
        if (f.q() != null && !f.q().isBlank()) {
            String like = "%" + f.q().trim().toLowerCase(Locale.ROOT)
                    .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            s.append(" and (lower(coalesce(v.number, '')) like ? or lower(coalesce(m.number, '')) like ?"
                    + " or lower(coalesce(y.name, '')) like ? or lower(coalesce(m.label, '')) like ?)");
            for (int i = 0; i < 4; i++) args.add(like);
        }
        return s.toString();
    }

    /** Without a bon only the family of the mode is known. */
    private static String mode(ResultSet rs) throws SQLException {
        String mode = rs.getString("mode");
        return mode == null || rs.getString("number") != null ? mode : PaymentMode.from(mode).label();
    }

    private static Row row(ResultSet rs) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getString("number"), rs.getString("payment_number"),
                rs.getDate("movement_date").toLocalDate(), rs.getString("beneficiary"), rs.getObject("project_id", UUID.class),
                rs.getString("project_name"), rs.getString("label"), mode(rs), rs.getBigDecimal("amount"),
                rs.getString("state"), List.of((String[]) rs.getArray("missing").getArray()), rs.getString("replaces"));
    }
}
