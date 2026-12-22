package tn.hydra.purchase;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * T74 (docs/modules/purchase/receptions.md): the list « Réceptions » behind the shared filter bar, and above it what should have arrived. One filter gives one WHERE,
 * for the page, the count per state and the Excel file. No price: who receives does not always read the orders.
 */
@Service
public class ReceptionQuery {

    public record Filter(String q, String status, UUID projectId, LocalDate from, LocalDate to) {}

    /** order: the legal number of the order, else its reference. */
    public record Row(UUID id, String reference, String order, String supplierName, UUID projectId, String projectName, String locationName, String status, LocalDate receivedAt, long lines) {}

    public record Page(List<Row> items, long total, int page, int size, Map<String, Long> statuses) {}

    /** late: days after the planned day, 0 today. */
    public record Expected(UUID id, String order, String supplierName, String projectName, LocalDate expectedAt, int late) {}

    /** The oldest first; total counts them all. */
    public record Waiting(List<Expected> items, long total) {}

    private static final Set<String> STATUSES = Set.of("DRAFT", "POSTED", "CANCELLED");
    private static final int SHOWN = 5;
    private static final String DAY = "(coalesce(bl.received_at, bl.created_at) at time zone 'Africa/Tunis')::date";
    private static final String FROM = """
             from bon_livraison bl join project p on p.id = bl.project_id left join purchase_order po on po.id = bl.bc_id
             left join party s on s.id = bl.supplier_party_id left join stock_location l on l.id = bl.location_id
            """;

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public ReceptionQuery(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public Page list(Authentication auth, Filter f, int page, int size) {
        AppUser me = me(auth);
        int p = Math.max(page, 0), s = size <= 0 || size > 200 ? 50 : size;
        Map<String, Long> statuses = new LinkedHashMap<>();
        List<Object> all = new ArrayList<>();
        String open = where(me, new Filter(f.q(), null, f.projectId(), f.from(), f.to()), all);
        jdbc.query("select bl.status::text, count(*)" + FROM + open + " group by bl.status", rs -> { statuses.put(rs.getString(1), rs.getLong(2)); }, all.toArray());
        long total = blank(f.status()) ? statuses.values().stream().mapToLong(Long::longValue).sum() : statuses.getOrDefault(f.status(), 0L);
        return new Page(rows(me, f, " limit " + s + " offset " + (long) p * s), total, p, s, statuses);
    }

    @Transactional(readOnly = true)
    public byte[] export(Authentication auth, Filter f) {
        List<Object[]> lines = rows(me(auth), f, " limit 10000").stream().map(r -> new Object[] {r.receivedAt(), r.reference(), r.order(), r.supplierName(), r.projectName(), r.locationName(),
                r.lines(), switch (r.status()) { case "DRAFT" -> "Brouillon"; case "POSTED" -> "Réceptionné"; default -> "Annulé"; }}).toList();
        return ExcelTable.write("Réceptions", new String[] {"Date", "N° du bon", "Commande", "Fournisseur", "Chantier", "Lieu", "Lignes", "État"}, lines);
    }

    /** Orders planned today or before and not fully received (D155), on the chantiers where this person receives. The same ones as the home page. */
    @Transactional(readOnly = true)
    public Waiting expected(Authentication auth) {
        AppUser me = me(auth);
        List<Object> args = new ArrayList<>(List.of(me.getOrgId()));
        String visible = "";
        if (!Boolean.TRUE.equals(me.getIsOwner())) {
            visible = " and hydra_sees_project(po.project_id, ?, 'STOCK_MOVE')";
            args.add(me.getId());
        }
        String where = " from purchase_order po join project p on p.id = po.project_id left join party s on s.id = po.supplier_party_id where po.org_id = ?" + visible + PurchaseOrderListService.TO_RECEIVE;
        Long total = jdbc.queryForObject("select count(*)" + where, Long.class, args.toArray());
        List<Expected> items = jdbc.query("select po.id, coalesce(po.number, po.reference) as label, s.name as supplier, p.name as project, po.expected_at, current_date - po.expected_at as late"
                        + where + " order by po.expected_at, po.id limit " + SHOWN,
                (rs, i) -> new Expected(rs.getObject("id", UUID.class), rs.getString("label"), rs.getString("supplier"), rs.getString("project"), rs.getDate("expected_at").toLocalDate(),
                        rs.getInt("late")), args.toArray());
        return new Waiting(items, total == null ? 0 : total);
    }

    private List<Row> rows(AppUser me, Filter f, String tail) {
        List<Object> args = new ArrayList<>();
        String where = where(me, f, args);
        return jdbc.query("select bl.id, bl.reference, coalesce(po.number, po.reference) as order_label, s.name as supplier, p.id as project_id, p.name as project, l.name as location, bl.status::text as status, "
                + DAY + " as day, (select count(*) from bon_livraison_line x where x.bon_livraison_id = bl.id) as lines" + FROM + where + " order by day desc, bl.created_at desc, bl.id" + tail,
                (rs, i) -> row(rs), args.toArray());
    }

    private static Row row(ResultSet rs) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getString("reference"), rs.getString("order_label"), rs.getString("supplier"), rs.getObject("project_id", UUID.class),
                rs.getString("project"), rs.getString("location"), rs.getString("status"), rs.getDate("day").toLocalDate(), rs.getLong("lines"));
    }

    private static String where(AppUser me, Filter f, List<Object> args) {
        StringBuilder w = new StringBuilder(" where bl.org_id = ?");
        args.add(me.getOrgId());
        if (!Boolean.TRUE.equals(me.getIsOwner())) {
            w.append(" and hydra_sees_project(bl.project_id, ?, 'STOCK_VIEW')");
            args.add(me.getId());
        }
        if (!blank(f.status())) {
            if (!STATUSES.contains(f.status())) throw new BadRequestException("FILTER_UNKNOWN", "Filtre inconnu : " + f.status());
            w.append(" and bl.status::text = ?");
            args.add(f.status());
        }
        if (f.projectId() != null) { w.append(" and bl.project_id = ?"); args.add(f.projectId()); }
        if (f.from() != null) { w.append(" and ").append(DAY).append(" >= ?"); args.add(Date.valueOf(f.from())); }
        if (f.to() != null) { w.append(" and ").append(DAY).append(" <= ?"); args.add(Date.valueOf(f.to())); }
        if (!blank(f.q())) {
            w.append(" and lower(concat_ws(' ', bl.reference, po.number, po.reference, s.name, p.name, l.name)) like ?");
            args.add("%" + f.q().trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        return w.toString();
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new AccessDeniedException("Unknown user"));
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
