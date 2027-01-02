package tn.hydra.cash.payable;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.subcontract.SubDues;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * T75 (docs/modules/cash/tiers.md): the list « Tiers », the ones we owe first. « À payer » is the sum of the page « À payer » for this party: the same view (payable, T149),
 * the same documents, the same right (CASH_SUBMIT) on the same chantiers. Without that right the amounts are absent, never 0.
 */
@Service
public class PartyListQuery {

    /** state: ACTIVE, BLOCKED or INACTIVE. owed: only those with an invoice to pay. todo: only the suppliers and subcontractors with something missing. */
    public record Filter(String q, String type, String state, boolean owed, boolean todo) {}

    /** oldest: the first due date of the invoices still to pay. late: that date is passed. */
    public record Row(UUID id, String name, String type, String phone, String taxId, String state, BigDecimal owed, Long invoices, LocalDate oldest, boolean late,
                      boolean supplier, boolean sub, String sells, String missing) {}

    public record Page(List<Row> items, long total, int page, int size, BigDecimal totalOwed, Map<String, Long> states, boolean seesOwed) {}

    private static final String STATE = "case when not p.active then 'INACTIVE' when p.blocked_at is not null then 'BLOCKED' else 'ACTIVE' end";

    /** « À compléter » (FR4): what is still asked of a supplier or a subcontractor. The RIB only when the company refuses transfers without one. */
    private static final String MISSING = """
            (case when p.active and (p.is_supplier or p.is_sub) then nullif(concat_ws(', ', case when p.tax_id is null then 'Matricule fiscal' end, case when p.phone is null then 'Téléphone' end,
                  case when exists (select 1 from company_profile c where c.org_id = p.org_id and c.require_rib)
                        and not exists (select 1 from party_rib r where r.org_id = p.org_id and r.party_id = p.id and r.status = 'ACTIVE') then 'RIB validé' end), '') end)""";

    private record Built(String from, List<Object> args) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    private final SubDues dues;

    public PartyListQuery(JdbcTemplate jdbc, AppUserRepository users, SubDues dues) {
        this.dues = dues;
        this.jdbc = jdbc;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public Page list(Authentication auth, Filter f, int page, int size) {
        AppUser me = me(auth);
        boolean sees = seesOwed(auth);
        int p = Math.max(page, 0), s = size <= 0 || size > 200 ? 50 : size;
        Map<String, Long> states = new LinkedHashMap<>();
        Built all = build(me, sees, new Filter(f.q(), f.type(), null, f.owed(), f.todo()));
        jdbc.query("select state, count(*) from (" + all.from() + ") x group by state", rs -> { states.put(rs.getString(1), rs.getLong(2)); }, all.args().toArray());
        Built b = build(me, sees, f);
        Object[] t = {0L, null};                                                      // the totals come with the lines: what is owed is calculated once (T439)
        List<Row> rows = rows(b, " limit " + s + " offset " + (long) p * s, t);
        if (rows.isEmpty() && p > 0) rows(b, " limit 1", t);
        return new Page(rows, (Long) t[0], p, s, (BigDecimal) t[1], states, sees);
    }

    @Transactional(readOnly = true)
    public byte[] export(Authentication auth, Filter f) {
        List<Object[]> lines = rows(build(me(auth), seesOwed(auth), f), " limit 20000", new Object[2]).stream().map(r -> new Object[] {r.name(), typeWord(r), r.phone(), r.taxId(),
                r.sells(), r.owed(), r.oldest(), stateWord(r.state()), r.missing()}).toList();
        return ExcelTable.write("Tiers", new String[] {"Nom", "Type", "Téléphone", "Matricule fiscal", "Ce qu'il vend", "À payer", "Première échéance", "État", "À compléter"}, lines);
    }

    private List<Row> rows(Built b, String tail, Object[] totals) {
        return jdbc.query("select x.*, count(*) over () as all_count, sum(x.owed) over () as all_owed from (" + b.from() + ") x order by x.owed desc nulls last, lower(x.name), x.id" + tail, (rs, i) -> {
            if (i == 0) { totals[0] = rs.getLong("all_count"); totals[1] = rs.getBigDecimal("all_owed"); }
            Date oldest = rs.getDate("oldest");
            return new Row(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("type"), rs.getString("phone"), rs.getString("tax_id"), rs.getString("state"),
                    rs.getBigDecimal("owed"), rs.getObject("invoices", Long.class), oldest == null ? null : oldest.toLocalDate(), rs.getBoolean("late"),
                    rs.getBoolean("is_supplier"), rs.getBoolean("is_sub"), rs.getString("sells"), rs.getString("missing"));
        }, b.args().toArray());
    }

    private Built build(AppUser me, boolean sees, Filter f) {
        List<Object> args = new ArrayList<>();
        StringBuilder w = new StringBuilder("select p.id, p.name, p.type, p.phone, p.tax_id, p.is_supplier, p.is_sub, p.sells, " + STATE + " as state, " + MISSING + " as missing, ");
        if (sees) {
            w.append("coalesce(o.owed, 0) as owed, coalesce(o.n, 0) as invoices, o.oldest, coalesce(o.oldest < current_date, false) as late from party p left join (");
            w.append("select v.party_id as party, sum(v.left_to_pay) as owed, count(*) as n, min(v.due_date) as oldest from ").append(SubDues.payable(dues.of(me), args)).append(" v")
                    .append(" where v.org_id = ?");
            args.add(me.getOrgId());
            if (!Boolean.TRUE.equals(me.getIsOwner())) {
                w.append(" and hydra_sees_project(v.project_id, ?, '" + PayableService.PERMISSION + "')");
                args.add(me.getId());
            }
            w.append(" group by v.party_id) o on o.party = p.id");
        } else {
            w.append("null::numeric as owed, null::bigint as invoices, null::date as oldest, false as late from party p");
        }
        w.append(" where p.org_id = ? and p.merged_into is null");
        args.add(me.getOrgId());
        if (!blank(f.type())) { w.append(switch (f.type().trim()) { case "SUPPLIER" -> " and p.is_supplier"; case "SUB" -> " and p.is_sub"; default -> " and not p.is_supplier and not p.is_sub"; }); }
        if (!blank(f.state())) { w.append(" and " + STATE + " = ?"); args.add(f.state().trim()); }
        if (f.owed() && sees) w.append(" and o.owed > 0");
        if (f.todo()) w.append(" and " + MISSING + " is not null");
        if (!blank(f.q())) {
            w.append(" and lower(concat_ws(' ', p.name, p.phone, p.tax_id, p.sells, p.contact_name)) like ?");
            args.add("%" + f.q().trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        return new Built(w.toString(), args);
    }

    private static String typeWord(Row r) {
        return r.supplier() && r.sub() ? "Fournisseur et sous-traitant" : r.supplier() ? "Fournisseur" : r.sub() ? "Sous-traitant" : "Autre";
    }

    private static String stateWord(String state) {
        return switch (state) { case "ACTIVE" -> "Actif"; case "BLOCKED" -> "Bloqué"; default -> "Inactif"; };
    }

    private static boolean seesOwed(Authentication auth) {
        return auth.getAuthorities().stream().anyMatch(a -> ("PERM_" + PayableService.PERMISSION).equals(a.getAuthority()));
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new AccessDeniedException("Unknown user"));
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
