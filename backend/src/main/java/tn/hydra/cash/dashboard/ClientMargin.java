package tn.hydra.cash.dashboard;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.AskedOnce;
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

    /** margin is null without COST_READ on this chantier, or before the first décompte issued in HYDRA. */
    public record Client(Position position, Margin margin) {}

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
        Map<UUID, Map<LocalDate, Day>> spent = costs && positions.values().stream().anyMatch(p -> p.decomptes() > 0) ? costs(me) : Map.of();
        positions.forEach((project, p) -> out.put(project, new Client(p, costs && p.decomptes() > 0 ? margin(me, p, spent.getOrDefault(project, Map.of())) : null)));
        return out;
    }

    /** What was promised and what was spent. */
    record Day(BigDecimal committed, BigDecimal cost) {}

    /** VI-6 and VI-8: every cost of the company by chantier and by day (null: no date), read once for a page: each chantier has its own last day. Exact, never rounded here. */
    Map<UUID, Map<LocalDate, Day>> costs(AppUser me) {
        return AskedOnce.inThisPage(ClientMargin.class, "costs", List.of(me.getId()), () -> {
            Map<UUID, Map<LocalDate, Day>> out = new HashMap<>();
            jdbc.query("select project_id, doc_date, coalesce(sum(committed), 0), coalesce(sum(cost), 0) from cost_part where org_id = ? and project_id is not null group by 1, 2",
                    rs -> { out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new HashMap<>()).put(rs.getObject(2, LocalDate.class), new Day(rs.getBigDecimal(3), rs.getBigDecimal(4))); },
                    me.getOrgId());
            return out;
        });
    }

    private Margin margin(AppUser me, Position p, Map<LocalDate, Day> costs) {
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        if (!owner && !Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_project(?, ?, 'COST_READ')", Boolean.class, p.projectId(), me.getId()))) {
            return null;
        }
        BigDecimal works = p.openedHt() == null ? p.worksHt() : p.worksHt().subtract(p.openedHt()), before = BigDecimal.ZERO, after = BigDecimal.ZERO;
        for (Map.Entry<LocalDate, Day> day : costs.entrySet()) {
            if (day.getKey() == null) continue;
            if (p.openedOn() != null && !day.getKey().isAfter(p.openedOn())) continue;
            if (day.getKey().isAfter(p.asOf())) after = after.add(day.getValue().cost());
            else before = before.add(day.getValue().cost());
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

    static Margin of(BigDecimal worksHt, BigDecimal cost, BigDecimal costAfter, LocalDate asOf, LocalDate since) {
        BigDecimal c = cost.setScale(3, RoundingMode.HALF_UP), amount = worksHt.subtract(c).setScale(3, RoundingMode.HALF_UP);
        Integer percent = worksHt.signum() <= 0 ? null : amount.multiply(BigDecimal.valueOf(100)).divide(worksHt, 0, RoundingMode.HALF_UP).intValue();
        return new Margin(amount, percent, c, costAfter.setScale(3, RoundingMode.HALF_UP), asOf, since);
    }
}
