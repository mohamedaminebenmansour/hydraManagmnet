package tn.hydra.cash.dashboard;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.market.MarketPosition;
import tn.hydra.market.MarketPosition.Position;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T43 (docs/modules/cash/tableaux-de-bord.md TB10, TB11): what the client owes and the margin of a chantier. HT with HT, and the same days on both
 * sides: the works billed up to the last décompte, minus the costs dated up to that day. Later costs are given apart, never subtracted.
 */
@Service
public class ClientMargin {

    /**
     * amount = worksHt − cost. percent: of the works billed. costAfter: dated after asOf. since: the first day counted when the market has a starting
     * position (T55, SD9), null otherwise: HYDRA does not know the costs before it.
     */
    public record Margin(BigDecimal amount, Integer percent, BigDecimal cost, BigDecimal costAfter, LocalDate asOf, LocalDate since) {}

    /** margin is null without COST_READ on this chantier, or before the first décompte issued in HYDRA; atEnd then too. */
    public record Client(Position position, Margin margin, Forecast atEnd) {}

    /**
     * T244 (TB13): what the chantier leaves if the rest of the works costs what the billed works cost. A rule of three, never a promise: the screen says « prévision ».
     * works: the works it is about, those before a starting position are not known. done: their part already billed, in percent.
     */
    public record Forecast(BigDecimal amount, Integer percent, BigDecimal works, BigDecimal cost, int done) {}

    /** Under this part of the works, the first pipes bought would say a loss that is not there. */
    static final int ENOUGH = 10;

    /** T39: a part of the cost of the margin, not rounded. key: the article, null when nobody said it. */
    public record Spent(String place, String lot, String key, String label, boolean subcontract, BigDecimal cost) {}

    private final JdbcTemplate jdbc;
    private final MarketPosition markets;

    public ClientMargin(JdbcTemplate jdbc, MarketPosition markets) {
        this.jdbc = jdbc;
        this.markets = markets;
    }

    /** By chantier; empty without MARKET_READ. */
    @Transactional(readOnly = true)
    public Map<UUID, Client> byProject(Authentication auth, AppUser me) {
        Map<UUID, Client> out = new LinkedHashMap<>();
        if (!CompanyDashboardQuery.can(auth, "MARKET_READ")) return out;
        boolean costs = CompanyDashboardQuery.can(auth, "COST_READ");
        Map<UUID, Position> positions = markets.byProject(me);
        Map<UUID, Map<LocalDate, BigDecimal>> spent = costs && positions.values().stream().anyMatch(p -> p.decomptes() > 0) ? costs(me) : Map.of();
        positions.forEach((project, p) -> {
            Margin m = costs && p.decomptes() > 0 ? margin(me, p, spent.getOrDefault(project, Map.of())) : null;
            out.put(project, new Client(p, m, m == null ? null : atEnd(p, m.cost())));
        });
        return out;
    }

    /** VI-6: every cost of the company by chantier and by day, read once: each chantier has its own last day. Exact, never rounded here. */
    private Map<UUID, Map<LocalDate, BigDecimal>> costs(AppUser me) {
        Map<UUID, Map<LocalDate, BigDecimal>> out = new HashMap<>();
        jdbc.query("select project_id, doc_date, sum(cost) from cost_part where org_id = ? and project_id is not null and doc_date is not null and cost is not null group by 1, 2",
                rs -> { out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new HashMap<>()).put(rs.getObject(2, LocalDate.class), rs.getBigDecimal(3)); }, me.getOrgId());
        return out;
    }

    private Margin margin(AppUser me, Position p, Map<LocalDate, BigDecimal> costs) {
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        if (!owner && !Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_project(?, ?, 'COST_READ')", Boolean.class, p.projectId(), me.getId()))) {
            return null;
        }
        BigDecimal works = p.openedHt() == null ? p.worksHt() : p.worksHt().subtract(p.openedHt()), before = BigDecimal.ZERO, after = BigDecimal.ZERO;
        for (Map.Entry<LocalDate, BigDecimal> day : costs.entrySet()) {
            if (p.openedOn() != null && !day.getKey().isAfter(p.openedOn())) continue;
            if (day.getKey().isAfter(p.asOf())) after = after.add(day.getValue());
            else before = before.add(day.getValue());
        }
        return of(works, before, after, p.asOf(), p.openedOn() == null ? null : p.openedOn().plusDays(1));
    }

    /** T39: the costs of margin(), the same days, cut by what they were bought for. */
    List<Spent> spent(AppUser me, Position p) {
        Date day = Date.valueOf(p.asOf()), start = p.openedOn() == null ? null : Date.valueOf(p.openedOn());
        return jdbc.query("""
                select place, lot, article_key, min(article_label), kind = 'SUBCONTRACT', sum(cost)
                  from cost_part where org_id = ? and project_id = ? and doc_date <= ? and (?::date is null or doc_date > ?::date) and cost <> 0
                 group by 1, 2, 3, 5 order by 1, 2, 3, 5
                """, (rs, i) -> new Spent(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5), rs.getBigDecimal(6)), me.getOrgId(), p.projectId(), day, start, start);
    }

    /** The amount of the market typed on the chantier; without it, the total HT of the client's contract (T125). Null when nobody wrote either. */
    static BigDecimal worth(BigDecimal typed, Client client) {
        if (typed != null && typed.signum() > 0 || client == null || client.position().marketHt() == null || client.position().marketHt().signum() <= 0) return typed;
        return client.position().marketHt();
    }

    /** Null when it would say nothing true: no amount of the market, no cost, less than a tenth billed, or everything billed already. */
    static Forecast atEnd(Position p, BigDecimal cost) {
        if (p.marketHt() == null || cost.signum() <= 0) return null;
        BigDecimal before = p.openedHt() == null ? BigDecimal.ZERO : p.openedHt(), works = p.marketHt().subtract(before), billed = p.worksHt().subtract(before);
        if (works.signum() <= 0 || billed.signum() <= 0 || billed.compareTo(works) >= 0) return null;
        int done = billed.multiply(BigDecimal.valueOf(100)).divide(works, 0, RoundingMode.DOWN).intValue();
        if (done < ENOUGH) return null;
        BigDecimal total = cost.multiply(works).divide(billed, 3, RoundingMode.HALF_UP), left = works.subtract(total).setScale(3, RoundingMode.HALF_UP);
        return new Forecast(left, left.multiply(BigDecimal.valueOf(100)).divide(works, 0, RoundingMode.HALF_UP).intValue(), works.setScale(3, RoundingMode.HALF_UP), total, done);
    }

    static Margin of(BigDecimal worksHt, BigDecimal cost, BigDecimal costAfter, LocalDate asOf, LocalDate since) {
        BigDecimal c = cost.setScale(3, RoundingMode.HALF_UP), amount = worksHt.subtract(c).setScale(3, RoundingMode.HALF_UP);
        Integer percent = worksHt.signum() <= 0 ? null : amount.multiply(BigDecimal.valueOf(100)).divide(worksHt, 0, RoundingMode.HALF_UP).intValue();
        return new Margin(amount, percent, c, costAfter.setScale(3, RoundingMode.HALF_UP), asOf, since);
    }
}
