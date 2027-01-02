package tn.hydra.cost;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * V1.7 (D147, docs/modules/couts.md): costs of a chantier by lot, and the expenses behind each figure. Reads the views
 * of V75, where every document is counted once. The same filter serves the page, its totals and its Excel file.
 */
@Service
public class CostQuery {

    private static final Set<String> PLACES = Set.of("LOT", "SITE", "OUT", "COMPANY", "TODO");
    private static final Set<String> KINDS = Set.of("BC", "FACTURE", "SUBCONTRACT", "MOVEMENT");

    /** market: selling price of the lot in the active bordereau (null = not in it); it is not a cost budget. */
    public record LotRow(String place, String lot, BigDecimal market, BigDecimal committed, BigDecimal cost, BigDecimal paid,
                         BigDecimal marketLeft, Integer committedPercent, long documents) {}

    /** assignedPercent / articlePercent: share of the cost that has a place / an article. */
    public record Summary(UUID projectId, String projectName, String projectKind, boolean hasBordereau, List<LotRow> rows,
                          LotRow total, Integer assignedPercent, Integer articlePercent, long toAssign,
                          BigDecimal toAssignAmount, long unpricedOrders) {}

    public record Filter(UUID projectId, String place, String lot, String nature, String kind, String q) {}

    public record PartRow(String kind, UUID id, String reference, LocalDate date, String partyName, UUID projectId,
                          String projectName, String place, String lot, String article, String nature, BigDecimal percent,
                          boolean inherited, BigDecimal committed, BigDecimal cost, BigDecimal paid) {}

    public record PartPage(List<PartRow> items, long total, BigDecimal totalCommitted, BigDecimal totalCost,
                           BigDecimal totalPaid, int page, int size) {}

    private record Totals(BigDecimal cost, BigDecimal assigned, BigDecimal withArticle, long toAssign, BigDecimal toAssignAmount,
                          long unpriced, long documents, BigDecimal committed, BigDecimal paid, BigDecimal written) {}

    private final JdbcTemplate jdbc;

    public CostQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The caller has checked that the chantier is visible. */
    public Summary summary(AppUser me, UUID projectId, String nature) {
        String n = blank(nature);
        Map<String, Object> project = jdbc.queryForMap("""
                select p.name, p.kind, exists (select 1 from bordereau_version v where v.project_id = p.id and v.status = 'ACTIVE') as bq
                  from project p where p.id = ? and p.org_id = ?
                """, projectId, me.getOrgId());
        List<LotRow> rows = jdbc.query("""
                with market as (select lot, sum(amount) as amount, min(sort_order) as pos from bordereau_article
                                 where org_id = ? and project_id = ? group by lot),
                     spent as (select place, lot, sum(committed) as committed, sum(cost) as cost, sum(paid) as paid,
                                      count(distinct id) as docs
                                 from cost_part where org_id = ? and project_id = ? and (?::text is null or nature = ?)
                                group by place, lot)
                select coalesce(s.place, 'LOT') as place, coalesce(s.lot, m.lot) as lot, m.amount as market,
                       coalesce(s.committed, 0) as committed, coalesce(s.cost, 0) as cost, coalesce(s.paid, 0) as paid,
                       coalesce(s.docs, 0) as docs
                  from market m full join spent s on s.lot = m.lot
                 order by case coalesce(s.place, 'LOT') when 'LOT' then 1 when 'SITE' then 2 when 'COMPANY' then 2
                                                        when 'OUT' then 3 else 4 end, m.pos nulls last, 2
                """, (rs, i) -> lot(rs.getString("place"), rs.getString("lot"), rs.getBigDecimal("market"),
                        rs.getBigDecimal("committed"), rs.getBigDecimal("cost"), rs.getBigDecimal("paid"), rs.getLong("docs")),
                me.getOrgId(), projectId, me.getOrgId(), projectId, n, n);
        // A share is asked of all that is written: money taken back from a subcontractor is a cost below zero, and a share of the sum could pass 100 % (T439).
        Totals t = jdbc.queryForObject("""
                select coalesce(sum(cost), 0), coalesce(sum(abs(cost)) filter (where place <> 'TODO'), 0),
                       coalesce(sum(abs(cost)) filter (where article_key is not null), 0),
                       count(distinct id) filter (where place = 'TODO'),
                       coalesce(sum(greatest(cost, committed)) filter (where place = 'TODO'), 0),
                       count(distinct id) filter (where unpriced), count(distinct id),
                       coalesce(sum(committed), 0), coalesce(sum(paid), 0),
                       coalesce(sum(abs(cost)), 0)
                  from cost_part where org_id = ? and project_id = ? and (?::text is null or nature = ?)
                """, (rs, i) -> new Totals(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getLong(4),
                        rs.getBigDecimal(5), rs.getLong(6), rs.getLong(7), rs.getBigDecimal(8), rs.getBigDecimal(9), rs.getBigDecimal(10)),
                me.getOrgId(), projectId, n, n);
        boolean bordereau = Boolean.TRUE.equals(project.get("bq"));
        BigDecimal market = bordereau ? rows.stream().map(LotRow::market).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add) : null;
        return new Summary(projectId, (String) project.get("name"), (String) project.get("kind"), bordereau, rows,
                lot("TOTAL", null, market, t.committed(), t.cost(), t.paid(), t.documents()),
                percent(t.assigned(), t.written()), percent(t.withArticle(), t.written()), t.toAssign(), money(t.toAssignAmount()), t.unpriced());
    }

    public byte[] exportSummary(AppUser me, UUID projectId, String nature) {
        Summary s = summary(me, projectId, nature);
        List<Object[]> rows = new ArrayList<>();
        for (LotRow r : s.rows()) rows.add(cells(r));
        rows.add(cells(s.total()));
        return ExcelTable.write("Coûts par lot", new String[] {"Lot", "Marché HT (prix de vente)", "Engagé", "Réalisé", "Payé",
                "Marché − engagé", "% du marché engagé", "Documents"}, rows);
    }

    /** How many, without the sums and without a line: « Accueil » shows a count only. */
    public long count(AppUser me, Filter f) {
        List<Object> args = new ArrayList<>();
        String where = where(me, f, args);
        return jdbc.queryForObject("select count(*) " + FROM + where, Long.class, args.toArray());
    }

    public PartPage parts(AppUser me, Filter f, int page, int size) {
        if (page < 0) page = 0;
        if (size <= 0 || size > 200) size = 50;
        List<Object> args = new ArrayList<>();
        String where = where(me, f, args);
        Object[] t = jdbc.queryForObject(
                "select count(*), coalesce(sum(c.committed), 0), coalesce(sum(c.cost), 0), coalesce(sum(c.paid), 0) " + FROM + where,
                (rs, i) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4)}, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        return new PartPage(read(where + ORDER + " limit ? offset ?", pageArgs), (Long) t[0], money((BigDecimal) t[1]),
                money((BigDecimal) t[2]), money((BigDecimal) t[3]), page, size);
    }

    public byte[] exportParts(AppUser me, Filter f) {
        List<Object> args = new ArrayList<>();
        String where = where(me, f, args);
        List<Object[]> rows = read(where + ORDER + " limit 20000", args).stream().map(r -> new Object[] {r.date(), kindLabel(r.kind()),
                r.reference(), r.partyName(), r.projectName(), placeLabel(r.place(), r.lot()), r.article(), natureLabel(r.nature()),
                r.percent(), r.committed(), r.cost(), r.paid()}).toList();
        return ExcelTable.write("Dépenses", new String[] {"Date", "Document", "N°", "Tiers", "Chantier", "Lot", "Article", "Nature",
                "Part %", "Engagé", "Réalisé", "Payé"}, rows);
    }

    /** The parts are made once, then looked at (VI-6): joined directly, PostgreSQL made them again for each chantier. */
    private static final String FROM = """
             from (with once as materialized (select * from cost_part where org_id = ? and (?::uuid is null or project_id = ?)) select * from once) c
             join project p on p.id = c.project_id left join party t on t.id = c.party_id
            """;
    private static final String ORDER = " order by c.doc_date desc, c.id, c.lot nulls last, c.article_key nulls last, c.percent desc";

    private List<PartRow> read(String tail, List<Object> args) {
        return jdbc.query("select c.*, p.name as project_name, t.name as party_name " + FROM + tail, (rs, i) -> new PartRow(
                rs.getString("kind"), rs.getObject("id", UUID.class), rs.getString("reference"),
                rs.getDate("doc_date").toLocalDate(), rs.getString("party_name"), rs.getObject("project_id", UUID.class),
                rs.getString("project_name"), rs.getString("place"), rs.getString("lot"), rs.getString("article_label"),
                rs.getString("nature"), rs.getBigDecimal("percent"), rs.getBoolean("inherited"),
                money(rs.getBigDecimal("committed")), money(rs.getBigDecimal("cost")), money(rs.getBigDecimal("paid"))), args.toArray());
    }

    private static String where(AppUser me, Filter f, List<Object> args) {
        StringBuilder w = new StringBuilder(" where true");
        args.addAll(Arrays.asList(me.getOrgId(), f.projectId(), f.projectId()));        // FROM
        if (!Boolean.TRUE.equals(me.getIsOwner())) {
            w.append(" and hydra_sees_project(c.project_id, ?, 'COST_READ')");
            args.add(me.getId());
        }
        one(w, args, "place", f.place(), PLACES);
        one(w, args, "kind", f.kind(), KINDS);
        one(w, args, "nature", f.nature(), CostKeyService.NATURES.keySet());
        if (blank(f.lot()) != null) { w.append(" and c.lot = ?"); args.add(f.lot()); }
        if (blank(f.q()) != null) {
            w.append(" and (lower(coalesce(c.reference, '')) like ? or lower(coalesce(t.name, '')) like ? or lower(coalesce(c.article_label, '')) like ?)");
            String like = "%" + f.q().trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            for (int i = 0; i < 3; i++) args.add(like);
        }
        return w.toString();
    }

    private static void one(StringBuilder w, List<Object> args, String column, String value, Set<String> allowed) {
        if (blank(value) == null) return;
        if (!allowed.contains(value)) throw new BadRequestException("FILTER_UNKNOWN", "Filtre inconnu : " + value);
        w.append(" and c.").append(column).append(" = ?");
        args.add(value);
    }

    private static LotRow lot(String place, String lot, BigDecimal market, BigDecimal committed, BigDecimal cost, BigDecimal paid, long docs) {
        return new LotRow(place, lot, money(market), money(committed), money(cost), money(paid),
                market == null ? null : money(market.subtract(committed)), percent(committed, market), docs);
    }

    private static Object[] cells(LotRow r) {
        return new Object[] {placeLabel(r.place(), r.lot()), r.market(), r.committed(), r.cost(), r.paid(), r.marketLeft(),
                r.committedPercent(), r.documents()};
    }

    /** null when there is nothing to compare with: « 0 % » would be a lie. */
    static Integer percent(BigDecimal part, BigDecimal whole) {
        return whole == null || whole.signum() <= 0 ? null
                : part.multiply(BigDecimal.valueOf(100)).divide(whole, 0, RoundingMode.HALF_UP).intValue();
    }

    private static BigDecimal money(BigDecimal a) {
        return a == null ? null : a.setScale(3, RoundingMode.HALF_UP);
    }

    static String placeLabel(String place, String lot) {
        return switch (place) {
            case "LOT" -> lot;
            case "SITE" -> "Frais de chantier";
            case "OUT" -> "Hors bordereau";
            case "COMPANY" -> "Siège (frais généraux)";
            case "TOTAL" -> "Total";
            default -> "À imputer";
        };
    }

    public static String kindLabel(String kind) {
        return switch (kind) {
            case "BC" -> "Bon de commande";
            case "FACTURE" -> "Facture";
            case "SUBCONTRACT" -> "Travaux d'un sous-traitant";
            default -> "Paiement sans facture";
        };
    }

    public static String natureLabel(String nature) {
        return nature == null ? null : CostKeyService.NATURES.getOrDefault(nature, nature);
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
