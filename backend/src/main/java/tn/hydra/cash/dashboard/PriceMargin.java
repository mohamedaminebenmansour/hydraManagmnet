package tn.hydra.cash.dashboard;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.cash.dashboard.ClientMargin.Client;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.market.SoldByArticle;
import tn.hydra.market.SoldByArticle.Sold;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * T39 (docs/modules/market/marge-par-prix.md): the margin of a chantier, price by price. It cuts the margin already shown (ClientMargin) in lines: the same works, the
 * same costs, the same days. What is bought without an article stays on lines of its own, so the lines always add up to that margin.
 */
@Service
public class PriceMargin {

    /**
     * kind: ARTICLE, LOT (bought for a lot, no article said), SITE (for the whole chantier), TODO (nobody said for what). key: the article, null for the others.
     * subPrice: HT, the dearest contract of this article, null when nobody has it or when the units differ (otherUnit). contracts: how many.
     * ahead: what the contracts cost more than the client pays, on the quantities of the contracts. A forecast, null when nothing is dearer.
     * sold, sub, ours, left: the figures of the days counted, null before the first décompte. sub: the subcontractors; ours: everything else we buy.
     */
    public record Row(String kind, String key, String articleNo, String label, String unit, String lot, BigDecimal price, boolean provisional, BigDecimal subPrice, int contracts, boolean otherUnit,
                      BigDecimal ahead, BigDecimal quantity, BigDecimal sold, BigDecimal sub, BigDecimal ours, BigDecimal left, Integer percent, String state) {}

    public record Sum(BigDecimal sold, BigDecimal sub, BigDecimal ours, BigDecimal left) {
        static Sum of(List<Row> rows) { return new Sum(sum(rows, Row::sold), sum(rows, Row::sub), sum(rows, Row::ours), sum(rows, Row::left)); }
    }

    /**
     * margin: the one of the dashboard, null before the first décompte. losing, lost: the prices that lose money and how much. dearer, ahead: bought dearer than sold.
     * apart: the costs without an article; todo: those nobody said for what. noCost: sold, and not one cost linked to them (PX7). found: the sum of the lines found by the filters. market: false when the chantier has no client market.
     */
    public record Page(List<Row> items, int total, int page, int size, UUID projectId, boolean market, UUID marketId, ClientMargin.Margin margin, int losing, BigDecimal lost, int dearer, BigDecimal ahead,
                       BigDecimal apart, BigDecimal todo, int noCost, BigDecimal noCostSold, Sum found, List<String> lots) {}

    public record Filter(UUID projectId, String state, String lot, String q) {}

    private record Bought(BigDecimal price, int contracts, boolean otherUnit, BigDecimal ahead) {}

    private static final List<String> ORDER = List.of("LOSS", "DEARER", "UNSOLD", "TODO", "SHARED", "OK", "NO_COST", "NOTHING");
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(3);

    private final JdbcTemplate jdbc;
    private final ClientMargin margins;
    private final SoldByArticle solds;

    public PriceMargin(JdbcTemplate jdbc, ClientMargin margins, SoldByArticle solds) {
        this.jdbc = jdbc;
        this.margins = margins;
        this.solds = solds;
    }

    /** PX6: a chantier of the company, seen with both rights; otherwise it does not exist for this person. */
    void require(AppUser me, UUID projectId) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from project p where p.id = ? and p.org_id = ? and p.kind = 'CHANTIER'
                                  and (? or hydra_sees_project(p.id, ?, 'MARKET_READ') and hydra_sees_project(p.id, ?, 'COST_READ')))
                """, Boolean.class, projectId, me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId(), me.getId()))) {
            throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        }
    }

    @Transactional(readOnly = true)
    public Page page(Authentication auth, AppUser me, Filter f, int page, int size) {
        Client client = margins.byProject(auth, me).get(f.projectId());
        List<Row> all = client == null ? List.of() : rows(me, client), found = all.stream().filter(r -> matches(r, f)).toList();
        int s = Math.clamp(size, 1, 200), p = Math.max(0, page);
        List<Row> losing = all.stream().filter(r -> "LOSS".equals(r.state())).toList(), dearer = all.stream().filter(r -> r.ahead() != null).toList();
        List<Row> blind = all.stream().filter(r -> "NO_COST".equals(r.state())).toList();
        return new Page(found.stream().skip((long) p * s).limit(s).toList(), found.size(), p, s, f.projectId(), client != null, client == null ? null : client.position().marketId(),
                client == null ? null : client.margin(), losing.size(), sum(losing, Row::left).negate(), dearer.size(), sum(dearer, Row::ahead),
                sum(all.stream().filter(r -> r.key() == null).toList(), Row::left).negate(),
                sum(all.stream().filter(r -> "TODO".equals(r.state())).toList(), Row::left).negate(), blind.size(), sum(blind, Row::sold), Sum.of(found), all.stream().map(Row::lot).filter(l -> l != null).distinct().sorted().toList());
    }

    @Transactional(readOnly = true)
    public byte[] export(Authentication auth, AppUser me, Filter f) {
        Client client = margins.byProject(auth, me).get(f.projectId());
        List<Row> found = client == null ? List.of() : rows(me, client).stream().filter(r -> matches(r, f)).toList();
        Sum t = Sum.of(found);
        List<Object[]> rows = new ArrayList<>(found.stream().map(r -> new Object[] {r.articleNo(), r.label(), r.lot(), r.unit(), r.price(), r.subPrice(), r.quantity(), r.sold(), r.sub(), r.ours(), r.left(),
                r.percent(), word(r.state()), r.ahead()}).toList());
        rows.add(new Object[] {"Total", null, null, null, null, null, null, t.sold(), t.sub(), t.ours(), t.left(), null, null, null});
        return ExcelTable.write("Marge par prix", new String[] {"N°", "Prix", "Lot", "Unité", "Prix client HT", "Prix sous-traitant HT", "Quantité facturée", "Vendu HT", "Sous-traitants HT",
                "Nos achats HT", "Reste HT", "Reste %", "État", "Perte prévue sur les contrats HT"}, rows);
    }

    private List<Row> rows(AppUser me, Client client) {
        UUID project = client.position().projectId();
        List<ClientMargin.Spent> spent = client.margin() == null ? List.of() : margins.spent(me, client.position());
        Map<String, List<ClientMargin.Spent>> byArticle = new LinkedHashMap<>();
        spent.stream().filter(x -> x.key() != null).forEach(x -> byArticle.computeIfAbsent(x.key(), k -> new ArrayList<>()).add(x));
        Map<String, String> lots = new HashMap<>();
        jdbc.query("select article_key, min(lot) from bordereau_article where org_id = ? and project_id = ? and article_key is not null group by 1", rs -> { lots.put(rs.getString(1), rs.getString(2)); },
                me.getOrgId(), project);
        Map<String, Bought> bought = bought(me, project);
        Cut cut = new Cut(client.margin() != null);
        List<Row> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Sold s : solds.of(me, client.position().marketId())) {
            seen.add(s.key());
            out.add(article(cut, s, lots.get(s.key()), bought.get(s.key()), byArticle.getOrDefault(s.key(), List.of())));
        }
        // An article bought and no longer in the bordereau, then what has no article.
        byArticle.forEach((key, l) -> {
            if (!seen.contains(key)) out.add(cut.row("ARTICLE", key, null, l.getFirst().label(), l.getFirst().lot(), l, "UNSOLD"));
        });
        Map<String, List<ClientMargin.Spent>> others = new LinkedHashMap<>();
        spent.stream().filter(x -> x.key() == null).forEach(x -> others.computeIfAbsent("LOT".equals(x.place()) ? "LOT" + x.lot() : "TODO".equals(x.place()) ? "TODO" : "SITE", k -> new ArrayList<>()).add(x));
        others.forEach((k, l) -> {
            if (k.startsWith("LOT")) out.add(cut.row("LOT", null, null, "Acheté pour tout le lot", l.getFirst().lot(), l, "SHARED"));
            else if ("TODO".equals(k)) out.add(cut.row("TODO", null, null, "Dépenses à imputer", null, l, "TODO"));
            else out.add(cut.row("SITE", null, null, "Acheté pour tout le chantier", null, l, "SHARED"));
        });
        out.sort(Comparator.comparingInt((Row r) -> ORDER.indexOf(r.state())).thenComparing(r -> r.left() == null ? ZERO : r.left()).thenComparing(Row::label));
        return out;
    }

    private static Row article(Cut cut, Sold s, String lot, Bought b, List<ClientMargin.Spent> spent) {
        BigDecimal subPrice = b == null || b.otherUnit() ? null : b.price(), ahead = s.provisional() || b == null || b.ahead() == null || b.ahead().signum() <= 0 ? null : b.ahead();
        BigDecimal sold = cut.open ? s.amount().setScale(3, RoundingMode.HALF_UP) : null, sub = cut.sub(spent), ours = cut.ours(spent), left = sold == null ? null : sold.subtract(sub).subtract(ours);
        boolean spentAny = sold != null && sub.add(ours).signum() != 0;
        String state = sold != null && sold.signum() != 0 && left.signum() < 0 ? "LOSS" : ahead != null ? "DEARER" : sold != null && sold.signum() == 0 && spentAny ? "UNSOLD" : spentAny ? "OK" : sold != null && sold.signum() != 0 ? "NO_COST" : "NOTHING";
        return new Row("ARTICLE", s.key(), s.articleNo(), s.designation(), s.unit(), lot, s.price(), s.provisional(), subPrice, b == null ? 0 : b.contracts(), b != null && b.otherUnit(), ahead, s.quantity(),
                sold, sub, ours, left, "NO_COST".equals(state) ? null : percent(left, sold), state);          // PX7: 100 % would be a promise
    }

    private static Integer percent(BigDecimal left, BigDecimal sold) {
        return left == null || sold.signum() <= 0 ? null : left.multiply(BigDecimal.valueOf(100)).divide(sold, 0, RoundingMode.HALF_UP).intValue();
    }

    /** Costs have shares (30 % of an invoice): the sum is rounded, not each line, so the lines add up to the margin to the millime. */
    private static final class Cut {
        private final boolean open;
        private BigDecimal exact = BigDecimal.ZERO, given = ZERO;

        Cut(boolean open) { this.open = open; }

        BigDecimal sub(List<ClientMargin.Spent> l) { return next(l, true); }

        BigDecimal ours(List<ClientMargin.Spent> l) { return next(l, false); }

        private BigDecimal next(List<ClientMargin.Spent> l, boolean subcontract) {
            if (!open) return null;
            exact = exact.add(l.stream().filter(x -> x.subcontract() == subcontract).map(ClientMargin.Spent::cost).reduce(BigDecimal.ZERO, BigDecimal::add));
            BigDecimal upTo = exact.setScale(3, RoundingMode.HALF_UP), one = upTo.subtract(given);
            given = upTo;
            return one;
        }

        Row row(String kind, String key, String no, String label, String lot, List<ClientMargin.Spent> l, String state) {
            BigDecimal sub = sub(l), ours = ours(l);
            return new Row(kind, key, no, label, null, lot, null, false, null, 0, false, null, null, ZERO, sub, ours, sub.add(ours).negate(), null, state);
        }
    }

    /** The prices of the contracts, HT, for the articles they name. ahead: only the lines dearer than the client, on the quantity of the contract with its avenants. */
    private Map<String, Bought> bought(AppUser me, UUID project) {
        Map<String, Bought> out = new HashMap<>();
        jdbc.query("""
                select x.key, max(x.ht), count(distinct x.contract_id), bool_or(not x.same), round(sum(case when x.same and x.ht > x.client then (x.ht - x.client) * x.quantity end), 3)
                  from (select l.article_id::text as key, l.contract_id, b.unit_price as client,
                               round(case when c.price_basis = 'TTC' then l.unit_price / (1 + c.vat_rate / 100) else l.unit_price end, 3) as ht,
                               l.quantity + coalesce((select sum(d.quantity_delta) from sub_amendment_line d where d.contract_line_id = l.id), 0) as quantity,
                               lower(translate(l.unit, ' ³²', '32')) = lower(translate(coalesce(b.unit, b.unit_raw, l.unit), ' ³²', '32')) as same
                          from sub_contract c join sub_contract_line l on l.contract_id = c.id
                          join bordereau_line b on b.article_id = l.article_id and b.org_id = l.org_id join bordereau_version v on v.id = b.version_id and v.status = 'ACTIVE' and v.project_id = c.project_id
                         where c.org_id = ? and c.project_id = ? and c.archived_at is null and b.unit_price is not null) x group by 1
                """, rs -> { out.put(rs.getString(1), new Bought(rs.getBigDecimal(2), rs.getInt(3), rs.getBoolean(4), rs.getBigDecimal(5))); }, me.getOrgId(), project);
        return out;
    }

    private static boolean matches(Row r, Filter f) {
        if (f.state() != null && !f.state().isBlank() && !f.state().equals(r.state())) return false;
        if (f.lot() != null && !f.lot().isBlank() && !f.lot().equals(r.lot())) return false;
        String text = plain(String.join(" ", r.articleNo() == null ? "" : r.articleNo(), r.label() == null ? "" : r.label(), r.lot() == null ? "" : r.lot()));
        return f.q() == null || java.util.Arrays.stream(plain(f.q()).trim().split("\\s+")).allMatch(text::contains);
    }

    private static String plain(String s) { return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT); }

    private static BigDecimal sum(List<Row> rows, java.util.function.Function<Row, BigDecimal> f) {
        return rows.stream().map(f).filter(v -> v != null).reduce(ZERO, BigDecimal::add);
    }

    static String word(String state) {
        return switch (state) {
            case "LOSS" -> "Perd de l'argent";
            case "DEARER" -> "Acheté plus cher que vendu";
            case "UNSOLD" -> "Dépensé, pas encore vendu";
            case "TODO" -> "À imputer";
            case "SHARED" -> "Dépense commune";
            case "OK" -> "Gagne";
            case "NO_COST" -> "Aucun coût écrit";
            default -> "Pas commencé";
        };
    }
}
