package tn.hydra.cash.atend;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.cash.atend.FinalCostPapers.Paper;
import tn.hydra.cash.dashboard.ClientMargin;
import tn.hydra.cash.dashboard.ClientMargin.Client;
import tn.hydra.cash.dashboard.ClientMargin.Forecast;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.market.MarketAccess;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T413 (docs/modules/cost/cout-a-la-fin.md): what a chantier will have cost at its end, in four parts that open their papers. */
@Service
public class FinalCost {

    /** QP7: what was said for a month, and the copy of the other figures that day. total: the four parts. margin: null without a market. */
    public record Month(LocalDate month, BigDecimal spent, BigDecimal ordered, BigDecimal left, BigDecimal extra, BigDecimal total, BigDecimal works, BigDecimal margin, BigDecimal ruleCost,
                        String note, String why, String by, LocalDate on) {}

    /**
     * left: null when nobody said it: then total is « at least » and margin is null. toSayAgain: said for another month. since: spent or ordered more since it was said.
     * works: of the market, after a starting position; null without a market. opened: the day of that position. rule: TB13, beside. whyFrom: the sum of the last month that is not this one:
     * saying a sum that moved by 1 % or more from it asks why.
     */
    public record Page(UUID projectId, String projectName, LocalDate today, UUID marketId, LocalDate opened, BigDecimal spent, BigDecimal ordered, BigDecimal left, BigDecimal extra,
                       BigDecimal total, BigDecimal works, BigDecimal margin, Integer percent, Month said, boolean toSayAgain, BigDecimal since, Forecast rule, List<Paper> orders, List<Paper> extras,
                       List<Month> months, BigDecimal whyFrom, boolean canSay) {}

    public record Word(BigDecimal amount, String note, String why) {}

    private static final String SAY = "COST_ASSIGN";

    private final JdbcTemplate jdbc;
    private final ClientMargin margins;
    private final FinalCostPapers papers;

    public FinalCost(JdbcTemplate jdbc, ClientMargin margins, FinalCostPapers papers) {
        this.jdbc = jdbc;
        this.margins = margins;
        this.papers = papers;
    }

    @Transactional(readOnly = true)
    public Page page(Authentication auth, AppUser me, UUID project) {
        String name = require(me, project);
        LocalDate today = LocalDate.now(MarketAccess.TUNIS);
        Client client = margins.byProject(auth, me).get(project);
        LocalDate opened = client == null ? null : client.position().openedOn();
        BigDecimal works = client == null || client.position().marketHt() == null ? null
                : FinalCostPapers.money(client.position().openedHt() == null ? client.position().marketHt() : client.position().marketHt().subtract(client.position().openedHt()));
        List<Paper> orders = papers.ordered(me, project, today), extras = papers.extras(me, project);
        BigDecimal spent = papers.spent(me, project, opened), ordered = FinalCostPapers.sum(orders), extra = FinalCostPapers.sum(extras);
        List<Month> months = months(me, project);
        Month said = months.isEmpty() ? null : months.getFirst();
        LocalDate month = today.withDayOfMonth(1);
        BigDecimal left = said == null ? null : said.left(), total = spent.add(ordered).add(extra).add(left == null ? BigDecimal.ZERO : left);
        BigDecimal margin = works == null || left == null ? null : works.subtract(total);
        BigDecimal since = said == null ? BigDecimal.ZERO : spent.add(ordered).subtract(said.spent()).subtract(said.ordered()).max(BigDecimal.ZERO);
        return new Page(project, name, today, client == null ? null : client.position().marketId(), opened, spent, ordered, left, extra, total, works, margin,
                margin == null || works.signum() <= 0 ? null : margin.multiply(BigDecimal.valueOf(100)).divide(works, 0, RoundingMode.HALF_UP).intValue(), said,
                said != null && !said.month().equals(month), since, client == null ? null : client.atEnd(), orders, extras, months,
                months.stream().filter(m -> !m.month().equals(month)).findFirst().map(Month::total).orElse(null), maySay(me, project));
    }

    /** QP4, QP7: one figure of a person, with the copy of the others. The same words twice are one. */
    @Transactional
    public Page say(Authentication auth, AppUser me, UUID project, Word w) {
        require(me, project);
        if (!maySay(me, project)) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        if (w == null || w.amount() == null || w.amount().signum() < 0 || w.amount().scale() > 3 || w.amount().precision() - w.amount().scale() > 15) {
            throw new BusinessRuleException("LEFT_TO_BUY_INVALID", "Écrivez un montant, 0 s'il ne reste rien à acheter.");
        }
        String note = text(w.note(), 1), why = text(w.why(), 3);
        jdbc.queryForList("select pg_advisory_xact_lock(hashtext(?))", "final-cost:" + project);
        Page now = page(auth, me, project);
        BigDecimal total = now.spent().add(now.ordered()).add(now.extra()).add(w.amount());
        if (moved(now.whyFrom(), total) && why == null) {
            throw new BusinessRuleException("WHY_NEEDED", "Le coût à la fin a changé depuis le mois dernier. Dites pourquoi en une phrase.");
        }
        Month last = now.said();
        if (last != null && !now.toSayAgain() && last.left().compareTo(w.amount()) == 0 && last.total().compareTo(total) == 0
                && java.util.Objects.equals(last.note(), note) && java.util.Objects.equals(last.why(), why)) return now;
        jdbc.update("""
                insert into final_cost_word (org_id, project_id, month, left_to_buy, note, why, spent, ordered, extra, works, rule_cost, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, me.getOrgId(), project, now.today().withDayOfMonth(1), w.amount(), note, why, now.spent(), now.ordered(), now.extra(), now.works(), now.rule() == null ? null : now.rule().cost(), me.getId());
        return page(auth, me, project);
    }

    /** QP7: 1 % or more, from the month before. */
    static boolean moved(BigDecimal before, BigDecimal now) {
        return before != null && now.subtract(before).abs().multiply(BigDecimal.valueOf(100)).compareTo(before.abs()) >= 0 && now.compareTo(before) != 0;
    }

    @Transactional(readOnly = true)
    public byte[] export(Authentication auth, AppUser me, UUID project) {
        Page p = page(auth, me, project);
        List<Object[]> parts = new ArrayList<>();
        parts.add(new Object[] {"Dépensé", p.spent()});
        parts.add(new Object[] {"Commandé, pas facturé", p.ordered()});
        parts.add(new Object[] {p.left() == null ? "Reste à acheter : pas dit" : "Reste à acheter, dit pour " + YearMonth.from(p.said().month()), p.left()});
        parts.add(new Object[] {"Travaux en plus sans réponse", p.extra()});
        parts.add(new Object[] {p.left() == null ? "Au moins" : "Coût à la fin (prévision)", p.total()});
        if (p.works() != null) parts.add(new Object[] {"Travaux du marché", p.works()});
        if (p.margin() != null) parts.add(new Object[] {"Reste pour nous (prévision)", p.margin()});
        if (p.rule() != null) parts.add(new Object[] {"Pour comparer, règle de trois : coût", p.rule().cost()});
        List<Object[]> lines = new ArrayList<>();
        for (Paper x : p.orders()) lines.add(line(x));
        for (Paper x : p.extras()) lines.add(line(x));
        lines.add(new Object[] {"Total", null, null, null, null, p.ordered().add(p.extra()), null});
        Map<String, ExcelTable.Table> sheets = new LinkedHashMap<>();
        sheets.put("Quatre parts", new ExcelTable.Table(new String[] {"Part", "Montant HT"}, parts));
        sheets.put("Papiers", new ExcelTable.Table(new String[] {"Quoi", "Papier", "Tiers", "Jour", "En tout HT", "Reste à venir HT", "Note"}, lines));
        sheets.put("Mois par mois", new ExcelTable.Table(new String[] {"Mois", "Dépensé", "Commandé", "Reste à acheter", "Travaux en plus", "Coût à la fin", "Reste pour nous", "Règle de trois", "Pourquoi", "Note", "Dit par", "Le"},
                p.months().stream().map(m -> new Object[] {YearMonth.from(m.month()).toString(), m.spent(), m.ordered(), m.left(), m.extra(), m.total(), m.margin(), m.ruleCost(), m.why(), m.note(), m.by(), m.on()}).toList()));
        return ExcelTable.write(sheets);
    }

    private static Object[] line(Paper x) {
        return new Object[] {switch (x.kind()) { case "ORDER" -> "Commande"; case "CONTRACT" -> "Contrat"; default -> "Travail en plus"; }, x.reference(), x.who(), x.day(), x.worth(), x.amount(),
                "NO_PRICE".equals(x.why()) ? "sans prix : pas compté" : "NOT_SIGNED".equals(x.why()) ? "pas signé : pas compté" : null};
    }

    /** The last word of each month, the newest first. */
    private List<Month> months(AppUser me, UUID project) {
        return jdbc.query("""
                select distinct on (w.month) w.month, w.spent, w.ordered, w.left_to_buy, w.extra, w.works, w.rule_cost, w.note, w.why, coalesce(u.full_name, u.email), (w.created_at at time zone 'Africa/Tunis')::date
                  from final_cost_word w join app_user u on u.id = w.created_by where w.org_id = ? and w.project_id = ? order by w.month desc, w.created_at desc
                """, (rs, n) -> {
            BigDecimal total = rs.getBigDecimal(2).add(rs.getBigDecimal(3)).add(rs.getBigDecimal(4)).add(rs.getBigDecimal(5)), works = rs.getBigDecimal(6);
            return new Month(rs.getObject(1, LocalDate.class), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5), total, works, works == null ? null : works.subtract(total),
                    rs.getBigDecimal(7), rs.getString(8), rs.getString(9), rs.getString(10), rs.getObject(11, LocalDate.class));
        }, me.getOrgId(), project);
    }

    /** QP9: a chantier of the company, seen with the three rights; otherwise it does not exist for this person. */
    private String require(AppUser me, UUID project) {
        return jdbc.queryForList("""
                select p.name from project p where p.id = ? and p.org_id = ? and p.kind = 'CHANTIER'
                   and (? or hydra_sees_project(p.id, ?, 'MARKET_READ') and hydra_sees_project(p.id, ?, 'COST_READ') and hydra_sees_project(p.id, ?, 'CLIENT_PRICE_READ'))
                """, String.class, project, me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId(), me.getId(), me.getId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable."));
    }

    private boolean maySay(AppUser me, UUID project) {
        return Boolean.TRUE.equals(me.getIsOwner()) || Boolean.TRUE.equals(jdbc.queryForObject("select hydra_has_permission(?, ?) and hydra_sees_project(?, ?, ?)", Boolean.class, me.getId(), SAY, project, me.getId(), SAY));
    }

    private static String text(String s, int least) {
        if (s == null || s.isBlank()) return null;
        String t = s.trim();
        if (t.length() < least || t.length() > 300) throw new BusinessRuleException("TEXT_LENGTH", "Écrivez une phrase, 300 lettres au plus.");
        return t;
    }
}
