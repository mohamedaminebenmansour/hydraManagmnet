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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * T43 (docs/modules/cash/tableaux-de-bord.md TB10, TB11): what the client owes and the margin of a chantier. HT with HT, and the same days on both
 * sides: the works billed up to the last décompte, minus the costs dated up to that day. Later costs are given apart, never subtracted.
 */
@Service
public class ClientMargin {

    /** amount = worksHt − cost. percent: of the works billed. costAfter: dated after asOf. */
    public record Margin(BigDecimal amount, Integer percent, BigDecimal cost, BigDecimal costAfter, LocalDate asOf) {}

    /** margin is null without COST_READ on this chantier, or before the first issued décompte. */
    public record Client(Position position, Margin margin) {}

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
        markets.byProject(me).forEach((project, p) -> out.put(project, new Client(p, costs && p.asOf() != null ? margin(me, p) : null)));
        return out;
    }

    private Margin margin(AppUser me, Position p) {
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        if (!owner && !Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_project(?, ?, 'COST_READ')", Boolean.class, p.projectId(), me.getId()))) {
            return null;
        }
        Date day = Date.valueOf(p.asOf());
        return jdbc.queryForObject("""
                select coalesce(sum(cost) filter (where doc_date <= ?), 0), coalesce(sum(cost) filter (where doc_date > ?), 0)
                  from cost_part where org_id = ? and project_id = ?
                """, (rs, i) -> of(p.worksHt(), rs.getBigDecimal(1), rs.getBigDecimal(2), p.asOf()), day, day, me.getOrgId(), p.projectId());
    }

    static Margin of(BigDecimal worksHt, BigDecimal cost, BigDecimal costAfter, LocalDate asOf) {
        BigDecimal c = cost.setScale(3, RoundingMode.HALF_UP), amount = worksHt.subtract(c).setScale(3, RoundingMode.HALF_UP);
        Integer percent = worksHt.signum() <= 0 ? null : amount.multiply(BigDecimal.valueOf(100)).divide(worksHt, 0, RoundingMode.HALF_UP).intValue();
        return new Margin(amount, percent, c, costAfter.setScale(3, RoundingMode.HALF_UP), asOf);
    }
}
