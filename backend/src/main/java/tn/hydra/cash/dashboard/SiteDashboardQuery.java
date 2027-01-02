package tn.hydra.cash.dashboard;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.cash.alert.AlertKind;
import tn.hydra.cash.alert.AlertQuery;
import tn.hydra.cash.alert.AlertRules;
import tn.hydra.cash.dashboard.DashboardWords.Period;
import tn.hydra.cash.insight.FlowQuery;
import tn.hydra.cash.insight.SiteMoney;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.project.ClientPrices;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T30 dashboard of one chantier (docs/modules/cash/tableaux-de-bord.md §4.2). Each figure needs its own right on this chantier, else it is
 * absent (null), never 0: Engagé and Coût with COST_READ (from cost_part, like « Coûts »), the money with CASH_READ (money_flow, like the tree).
 */
@Service
public class SiteDashboardQuery {

    /** One month: in, out, the month (in − out), and the running total since the first operation of the chantier. */
    public record MonthRow(String month, BigDecimal in, BigDecimal out, BigDecimal net, BigDecimal running) {}

    /** seesCost / seesMoney: which half of the figures this person may read. inBefore / outBefore: the same days of last month (TB3).
     * account (T43): the client market of the chantier and its margin; null without MARKET_READ or without a market.
     * state (T72): where the chantier is, and what is wrong on it. */
    public record Board(UUID id, String name, String client, String status, LocalDate today, List<String> sentence, boolean seesCost, boolean seesMoney,
                        BigDecimal market, BigDecimal committed, Integer committedPercent, BigDecimal cost,
                        BigDecimal in, BigDecimal out, BigDecimal advanced, BigDecimal balance,
                        LocalDate from, LocalDate beforeFrom, LocalDate beforeTo, BigDecimal inMonth, BigDecimal inBefore, BigDecimal outMonth, BigDecimal outBefore,
                        List<MonthRow> months, boolean alert, BigDecimal siteLimit, ClientMargin.Client account, SiteStateQuery.State state) {}

    static final int MONTHS = 6;

    private final JdbcTemplate jdbc;
    private final FlowQuery flows;
    private final SiteMoney money;
    private final AlertQuery alerts;
    private final AlertRules rules;
    private final ClientMargin clients;
    private final SiteStateQuery states;

    public SiteDashboardQuery(JdbcTemplate jdbc, FlowQuery flows, SiteMoney money, AlertQuery alerts, AlertRules rules, ClientMargin clients, SiteStateQuery states) {
        this.states = states;
        this.clients = clients;
        this.jdbc = jdbc;
        this.flows = flows;
        this.money = money;
        this.alerts = alerts;
        this.rules = rules;
    }

    @Transactional(readOnly = true)
    public Board read(Authentication auth, UUID projectId) {
        AppUser me = flows.me(auth);
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        List<Map<String, Object>> found = jdbc.queryForList("""
                select p.name, p.client_name, p.status, p.contract_value,
                       ? or hydra_sees_project(p.id, ?, 'COST_READ') as cost_ok, ? or hydra_sees_project(p.id, ?, 'CASH_READ') as cash_ok
                  from project p where p.id = ? and p.org_id = ? and p.kind = 'CHANTIER' and (? or hydra_sees_project(p.id, ?, 'PROJECT_READ'))
                """, owner, me.getId(), owner, me.getId(), projectId, me.getOrgId(), owner, me.getId());
        if (found.isEmpty()) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        Map<String, Object> p = found.getFirst();
        boolean seesCost = can(auth, "COST_READ") && Boolean.TRUE.equals(p.get("cost_ok"));
        boolean seesMoney = can(auth, "CASH_READ") && Boolean.TRUE.equals(p.get("cash_ok"));
        LocalDate today = LocalDate.now(CompanyDashboardQuery.TUNIS);
        Period period = Period.of(today);
        boolean seesPrice = ClientPrices.seen(auth);
        ClientMargin.Client account = clients.byProject(auth, me).get(projectId);
        BigDecimal market = seesPrice ? ClientMargin.worth((BigDecimal) p.get("contract_value"), account) : null;

        BigDecimal committed = null, cost = null;
        Integer percent = null;
        if (seesCost) {
            Map<String, Object> c = jdbc.queryForMap("select coalesce(sum(committed), 0) as committed, coalesce(sum(cost), 0) as cost from cost_part where org_id = ? and project_id = ?",
                    me.getOrgId(), projectId);
            committed = (BigDecimal) c.get("committed");
            cost = (BigDecimal) c.get("cost");
            percent = market == null || market.signum() <= 0 ? null : committed.multiply(BigDecimal.valueOf(100)).divide(market, 0, RoundingMode.HALF_UP).intValue();
        }

        SiteMoney.Sums all = null;
        List<MonthRow> months = List.of();
        SiteMoney.Sums now = null, before = null;
        boolean alert = false;
        if (seesMoney) {
            Map<YearMonth, SiteMoney.Sums> byMonth = money.months(me, projectId, today);
            months = months(byMonth);
            all = byMonth.values().stream().reduce(SiteMoney.Sums.ZERO, (a, b) -> new SiteMoney.Sums(a.in().add(b.in()), a.out().add(b.out()), a.advanced().add(b.advanced())));
            now = byMonth.getOrDefault(YearMonth.from(today), SiteMoney.Sums.ZERO);
            before = money.total(me, projectId, period.beforeFrom(), period.beforeTo());
            alert = alerts.state(auth).alerts().stream().anyMatch(a -> a.code() == AlertKind.SITE_CASH && projectId.equals(a.subject()) && !a.snoozed());
        }
        BigDecimal limit = rules.siteLimit(me.getOrgId());
        List<String> sentence = new ArrayList<>(DashboardWords.site(all == null ? null : all.in(), all == null ? null : all.out(), market, percent, seesCost && seesPrice, limit, alert));
        if (account != null) sentence.addAll(DashboardWords.client(account, !seesMoney ? null : jdbc.queryForObject("select coalesce(sum(left_to_pay), 0) from payable where org_id = ? and project_id = ?", BigDecimal.class, me.getOrgId(), projectId)));
        return new Board(projectId, (String) p.get("name"), (String) p.get("client_name"), (String) p.get("status"), today,
                sentence,
                seesCost, seesMoney, market, committed, percent, cost,
                all == null ? null : all.in(), all == null ? null : all.out(), all == null ? null : money.stillOut(me, projectId, today, all.advanced()), all == null ? null : all.balance(),
                period.from(), period.beforeFrom(), period.beforeTo(), now == null ? null : now.in(), before == null ? null : before.in(),
                now == null ? null : now.out(), before == null ? null : before.out(), months, alert, limit, account,
                states.read(auth, me, projectId, today, account == null ? null : account.position(), seesMoney, alert));
    }

    /** The last six months, with the running total since the first operation of the chantier. */
    static List<MonthRow> months(Map<YearMonth, SiteMoney.Sums> byMonth) {
        List<MonthRow> rows = new ArrayList<>();
        BigDecimal running = BigDecimal.ZERO;
        for (Map.Entry<YearMonth, SiteMoney.Sums> e : byMonth.entrySet()) {
            BigDecimal net = e.getValue().balance();
            running = running.add(net);
            rows.add(new MonthRow(e.getKey().toString(), e.getValue().in(), e.getValue().out(), net, running));
        }
        return rows.subList(Math.max(0, rows.size() - MONTHS), rows.size());
    }

    private static boolean can(Authentication auth, String permission) {
        return CompanyDashboardQuery.can(auth, permission);
    }
}
