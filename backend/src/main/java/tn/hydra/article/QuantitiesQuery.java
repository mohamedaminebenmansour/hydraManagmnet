package tn.hydra.article;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.article.QuantityGaps.Gap;
import tn.hydra.article.QuantityGaps.Part;
import tn.hydra.common.ExcelTable;
import tn.hydra.market.MarketQuery;
import tn.hydra.subcontract.AccountQuery;
import tn.hydra.subcontract.DueQuantities;
import tn.hydra.subcontract.SiteWorkQuery;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * T158 (docs/modules/project/quantites.md): bordereau, done, due to subcontractors and billed, side by side. It only reads what the pages of the bordereau, of the
 * contracts and of the market already calculate, so each column is the one of its page (TQ1).
 */
@Service
public class QuantitiesQuery {

    /** What this person may see: a column without its right is null everywhere. */
    public record Sight(boolean prices, boolean done, boolean due, boolean billed) {}

    /** articleId null: a line of a contract without article (TQ7). due null: nothing, or not comparable (TQ5); dueAmount counts it all the same. */
    public record Row(UUID articleId, String articleNo, String designation, String lot, String unit, BigDecimal planned, BigDecimal plannedAmount, BigDecimal done,
                      BigDecimal due, BigDecimal dueAmount, BigDecimal billed, BigDecimal billedAmount, List<Gap> gaps) {}

    public record Totals(BigDecimal planned, BigDecimal due, BigDecimal billed) {}

    /** market: false = no client market this person sees, so nothing is billed yet. withVat: contracts whose prices include the tax (TQ9). */
    public record Page(List<Row> rows, Totals totals, boolean seesDone, boolean seesDue, boolean seesBilled, boolean seesPrices, boolean market, List<String> withVat) {}

    private record Article(UUID id, String no, String designation, String lot, String unit, BigDecimal quantity, BigDecimal price, boolean active) {}

    private record HisLine(DueQuantities.Due due, AccountQuery.Line line) {}

    private final JdbcTemplate jdbc;
    private final MarketQuery markets;
    private final DueQuantities dues;

    public QuantitiesQuery(JdbcTemplate jdbc, MarketQuery markets, DueQuantities dues) {
        this.jdbc = jdbc;
        this.markets = markets;
        this.dues = dues;
    }

    /** only: one article (its page), null = the chantier. The caller has checked that this person reads the chantier. */
    @Transactional(readOnly = true)
    public Page page(AppUser me, UUID projectId, UUID only, Sight sees) {
        List<MarketQuery.Side> sides = sees.billed() ? markets.sides(me, projectId) : List.of();
        List<DueQuantities.Due> contracts = sees.due() ? dues.of(me, projectId) : List.of();
        Map<UUID, BigDecimal> done = sees.done() ? done(me, projectId) : Map.of();
        Map<UUID, List<HisLine>> his = new HashMap<>();
        List<HisLine> without = new ArrayList<>();
        for (DueQuantities.Due d : contracts) for (AccountQuery.Line l : d.lines()) {
            if (l.articleId() == null) { if (l.done().signum() > 0) without.add(new HisLine(d, l)); }
            else his.computeIfAbsent(l.articleId(), k -> new ArrayList<>()).add(new HisLine(d, l));
        }
        List<Row> rows = new ArrayList<>();
        for (Article a : articles(me, projectId)) {
            if (only != null && !only.equals(a.id())) continue;
            Row r = row(a, sides, his.getOrDefault(a.id(), List.of()), done, sees);
            if (a.active() && a.quantity() != null || some(r.done()) || some(r.dueAmount()) || some(r.billed())) rows.add(r);
        }
        if (only == null) for (HisLine h : without) {
            rows.add(new Row(null, h.line().code(), h.line().designation(), null, h.line().unit(), null, null, null, h.line().done(), h.line().doneAmount(), null, null,
                    List.of(new Gap("NO_ARTICLE", "wait", null, "Cette ligne du contrat de " + h.due().head().partyName() + " n'a pas d'article du bordereau : HYDRA ne peut pas comparer.", "CONTRAT",
                            h.due().head().id()))));
        }
        return new Page(rows, new Totals(sees.prices() ? sum(rows, Row::plannedAmount) : null, sees.due() ? sum(rows, Row::dueAmount) : null,
                sees.prices() && !sides.isEmpty() ? sum(rows, Row::billedAmount) : null), sees.done(), sees.due(), sees.billed(), sees.prices(), !sides.isEmpty(),
                contracts.stream().filter(d -> !"HT".equals(d.head().priceBasis())).map(d -> d.head().partyName() + " (" + d.head().reference() + ")").toList());
    }

    private static Row row(Article a, List<MarketQuery.Side> sides, List<HisLine> his, Map<UUID, BigDecimal> done, Sight sees) {
        String key = a.id().toString();
        BigDecimal billed = null, amount = null, draft = BigDecimal.ZERO, site = null;
        UUID market = null;
        for (MarketQuery.Side s : sides) {
            billed = billed == null ? BigDecimal.ZERO : billed;
            amount = amount == null ? BigDecimal.ZERO : amount;
            if (market == null) market = s.head().id();
            for (MarketQuery.Line l : s.lines()) {
                if (!key.equals(l.key())) continue;
                billed = billed.add(l.done());
                amount = amount.add(l.doneAmount());
                if (l.draft() != null) draft = draft.add(l.draft());
                market = s.head().id();
            }
            if (!s.site().isEmpty()) site = s.site().getOrDefault(key, BigDecimal.ZERO);
        }
        BigDecimal laid = done.getOrDefault(a.id(), sees.done() ? BigDecimal.ZERO : null);
        if (!sees.done()) site = null;
        else if (sides.isEmpty() && !done.isEmpty()) site = laid;                       // no market: what the site accepted, without a starting position
        List<Part> parts = parts(a, his);
        BigDecimal due = parts.isEmpty() || parts.stream().anyMatch(p -> p.quantity() == null) ? null : parts.stream().map(Part::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean writes = sides.stream().anyMatch(MarketQuery.Side::write);
        return new Row(a.id(), a.no(), a.designation(), a.lot(), a.unit(), a.active() ? a.quantity() : null,
                sees.prices() && a.active() && a.quantity() != null && a.price() != null ? money(a.quantity().multiply(a.price())) : null, laid, due,
                his.isEmpty() ? null : his.stream().map(h -> h.line().doneAmount()).reduce(BigDecimal.ZERO, BigDecimal::add), billed, sees.prices() ? amount : null,
                QuantityGaps.of(new QuantityGaps.Facts(a.unit(), a.active() ? a.quantity() : null, site, parts, billed, draft, market, writes)));
    }

    /** One part per contract: one line in the same unit is compared; two lines, or another unit, are not (TQ5, the same rule as QT3). A line with nothing done yet adds nothing. */
    private static List<Part> parts(Article a, List<HisLine> his) {
        Map<UUID, List<HisLine>> by = his.stream().collect(Collectors.groupingBy(h -> h.due().head().id(), java.util.LinkedHashMap::new, Collectors.toList()));
        List<Part> out = new ArrayList<>();
        by.values().forEach(lines -> {
            DueQuantities.Due d = lines.getFirst().due();
            AccountQuery.Line l = lines.getFirst().line();
            boolean alone = lines.size() == 1 && SiteWorkQuery.unit(l.unit()).equals(SiteWorkQuery.unit(a.unit()));
            if (alone) out.add(new Part(d.head().id(), d.head().partyName(), l.done(), d.seen().get(l.id()), l.draft(), d.write()));
            else if (lines.stream().anyMatch(x -> x.line().done().signum() > 0)) out.add(new Part(d.head().id(), d.head().partyName(), null, null, null, false));
        });
        return out;
    }

    /** « Exporter Excel »: the rows of the page, one line of sentences each, and the totals. */
    @Transactional(readOnly = true)
    public byte[] export(AppUser me, UUID projectId, Sight sees) {
        Page p = page(me, projectId, null, sees);
        List<Object[]> rows = new ArrayList<>();
        for (Row r : p.rows()) {
            rows.add(new Object[] {r.articleNo(), r.designation(), r.unit(), r.planned(), r.done(), r.due(), r.billed(), r.plannedAmount(), r.dueAmount(), r.billedAmount(),
                    r.gaps().stream().map(Gap::text).collect(Collectors.joining(" "))});
        }
        rows.add(new Object[] {"Total", null, null, null, null, null, null, p.totals().planned(), p.totals().due(), p.totals().billed(), null});
        return ExcelTable.write("Quantités", new String[] {"N°", "Article", "Unité", "Bordereau", "Fait et accepté", "Dû aux sous-traitants", "Facturé au client", "Bordereau HT",
                "Dû aux sous-traitants (prix des contrats)", "Facturé HT", "Écarts"}, rows);
    }

    /** Every article of the chantier with its line of today, or its last one when it left the bordereau. */
    private List<Article> articles(AppUser me, UUID projectId) {
        return jdbc.query("""
                select a.id, l.article_no, l.designation, b.lot, coalesce(l.unit, l.unit_raw, ''), l.quantity, l.unit_price, l.status = 'ACTIVE'
                  from project_article a
                  join lateral (select x.*, v.status, v.version_no from bordereau_line x join bordereau_version v on v.id = x.version_id
                                 where x.org_id = a.org_id and x.article_id = a.id order by v.status = 'ACTIVE' desc, v.version_no desc limit 1) l on true
                  left join (select distinct on (article_key) article_key, lot from bordereau_article where org_id = ? and project_id = ? order by article_key) b on b.article_key = a.id::text
                 where a.org_id = ? and a.project_id = ? order by l.status = 'ACTIVE' desc, l.sort_order, l.id
                """, (rs, i) -> new Article(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getBoolean(8)),
                me.getOrgId(), projectId, me.getOrgId(), projectId);
    }

    /** The same sum as « Fait et accepté » on the page of the article. */
    private Map<UUID, BigDecimal> done(AppUser me, UUID projectId) {
        Map<UUID, BigDecimal> out = new HashMap<>();
        jdbc.query("select article_id, sum(done_quantity) from site_work_done where org_id = ? and project_id = ? and article_id is not null group by article_id",
                rs -> { out.put(rs.getObject(1, UUID.class), rs.getBigDecimal(2)); }, me.getOrgId(), projectId);
        return out;
    }

    private static boolean some(BigDecimal v) { return v != null && v.signum() != 0; }

    private static BigDecimal money(BigDecimal v) { return v.setScale(3, RoundingMode.HALF_UP); }

    private static BigDecimal sum(List<Row> rows, java.util.function.Function<Row, BigDecimal> part) {
        return rows.stream().map(part).filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
