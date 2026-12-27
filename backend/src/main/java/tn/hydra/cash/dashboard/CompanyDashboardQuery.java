package tn.hydra.cash.dashboard;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.cash.ledger.CurrentAccounts;
import tn.hydra.cash.alert.AlertKind;
import tn.hydra.cash.alert.AlertQuery;
import tn.hydra.cash.alert.AlertRules;
import tn.hydra.cash.count.BalanceVisibility;
import tn.hydra.cash.dashboard.DashboardWords.Period;
import tn.hydra.cash.forecast.ForecastQuery;
import tn.hydra.cash.forecast.ForecastWords;
import tn.hydra.cash.insight.FlowQuery;
import tn.hydra.cash.insight.SiteMoney;
import tn.hydra.common.ExcelTable;
import tn.hydra.process.MyActionsService;
import tn.hydra.cash.payable.PayableQuery;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.function.Function;

/**
 * T30 « Tableau de bord » of the company (docs/modules/cash/tableaux-de-bord.md §4.1, D161). It only reads, and every figure is asked to the
 * query of the page behind it: the accounts (cash_pot_leg), the tree (money_flow through SiteMoney), « À payer », « Mes actions », the alerts.
 */
@Service
public class CompanyDashboardQuery {

    /** TB6. available = banks + boxes + road; absent when a box must be counted first. weOwe (D180): current accounts, never deducted from available. accountsBefore: banks + boxes at the end of last month. */
    public record Money(BigDecimal available, BigDecimal banks, BigDecimal boxes, BigDecimal road, BigDecimal accountsBefore, LocalDate beforeDay,
                        String oldestBank, LocalDate oldestStatement, boolean countFirst, BigDecimal weOwe) {}

    /** TB3: this month up to today, and the same days of the month before. */
    public record Month(LocalDate from, LocalDate to, LocalDate beforeFrom, LocalDate beforeTo, BigDecimal in, BigDecimal inBefore,
                        BigDecimal out, BigDecimal outBefore) {}

    /** Late invoices and invoices due within 7 days; absent without the right to pay. */
    public record ToPay(BigDecimal amount, long invoices, long late) {}

    /** T57 (PS7): the part of the money paid this month that a document explains. percent: null when nothing was paid; before: the same days of the month before. */
    public record Sources(Integer percent, Integer before, BigDecimal sourced, BigDecimal explained, BigDecimal missing, long count) {}

    public record Watch(int red, int orange) {}

    /** TB7. One action waiting for me; the ids open it like a line of « Mes actions ». */
    public record Decision(String type, String label, String project, BigDecimal amount, Instant since, boolean late,
                           UUID stepInstanceId, UUID instanceId, UUID subjectId) {}

    /** One chantier in progress. committed, cost and margin (T43, null when unknown) are HT, in and out TTC (TB5). alert: A12 (TB8), snoozed apart. */
    public record Site(UUID id, String name, String client, BigDecimal market, BigDecimal committed, BigDecimal cost, BigDecimal in,
                       BigDecimal out, BigDecimal balance, boolean alert, boolean snoozed, BigDecimal margin) {}

    /** T43 (TB10): what the clients still have to pay on the issued décomptes and advances; the markets paid in full or in advance are not in it. */
    public record Owed(BigDecimal amount, int markets) {}

    /**
     * part: this person sees only a part of the money (FlowQuery.seesAll); the figures are those of that part.
     * owed: null without MARKET_READ or without any client market (« pas encore suivi »).
     * low and weeks: T31, the point bas and the 13 ends of week of « Prévision »; low null without a start (a box to count first).
     */
    public record Company(LocalDate today, List<String> sentence, boolean part, Money money, Month month, ToPay toPay, Watch watch,
                          List<Decision> decisions, int decisionCount, List<Site> sites, BigDecimal siteLimit, boolean seesCost,
                          ForecastQuery.Low low, List<ForecastQuery.Week> weeks, Owed owed, Sources sources) {}

    static final List<String> DECISIONS = List.of("CASH_MOVEMENT", "PURCHASE_ORDER", "BANK_APPROVAL", "MONEY_CHECK", "PARTY_RIB", "CASH_GAP");
    static final int DECISIONS_SHOWN = 5;
    /** Counted up to this number for the sentence; beyond, « 200 décisions » is already the message. */
    static final int DECISIONS_COUNTED = 200;
    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private final JdbcTemplate jdbc;
    private final FlowQuery flows;
    private final SiteMoney money;
    private final AlertQuery alerts;
    private final AlertRules rules;
    private final MyActionsService actions;
    private final PayableQuery owed;
    private final BalanceVisibility visibility;
    private final ForecastQuery forecast;
    private final ClientMargin clients;

    private final CurrentAccounts currents;

    public CompanyDashboardQuery(JdbcTemplate jdbc, FlowQuery flows, SiteMoney money, AlertQuery alerts, AlertRules rules,
                                 MyActionsService actions, PayableQuery owed, BalanceVisibility visibility, ForecastQuery forecast, ClientMargin clients, CurrentAccounts currents) {
        this.currents = currents;
        this.clients = clients;
        this.jdbc = jdbc;
        this.flows = flows;
        this.money = money;
        this.alerts = alerts;
        this.rules = rules;
        this.actions = actions;
        this.owed = owed;
        this.visibility = visibility;
        this.forecast = forecast;
    }

    @Transactional(readOnly = true)
    public Company read(Authentication auth) {
        AppUser me = flows.me(auth);
        LocalDate today = LocalDate.now(TUNIS);
        Period p = Period.of(today);
        Money m = money(auth, me, today);
        SiteMoney.Sums now = money.total(me, p.from(), p.to()), before = money.total(me, p.beforeFrom(), p.beforeTo());
        Month month = new Month(p.from(), p.to(), p.beforeFrom(), p.beforeTo(), now.in(), before.in(), now.out(), before.out());
        SiteMoney.Sources paid = money.sources(me, p.from(), p.to());
        Sources sources = new Sources(paid.percent(), money.sources(me, p.beforeFrom(), p.beforeTo()).percent(), paid.sourced(), paid.explained(), paid.missing(), paid.count());
        ToPay toPay = can(auth, "CASH_SUBMIT") ? toPay(me) : null;
        List<AlertQuery.Alert> all = alerts.state(auth).alerts();
        List<AlertQuery.Alert> awake = all.stream().filter(a -> !a.snoozed()).toList();
        Watch watch = new Watch((int) awake.stream().filter(AlertQuery.Alert::red).count(), (int) awake.stream().filter(a -> !a.red()).count());
        List<MyActionsService.Action> waiting = actions.biggest(auth, DECISIONS, DECISIONS_COUNTED);
        List<Decision> decisions = waiting.stream().limit(DECISIONS_SHOWN)
                .map(a -> new Decision(a.subjectType(), a.subjectLabel(), a.projectName(), a.subjectAmount(), a.startedAt(), a.late(),
                        a.stepInstanceId(), a.instanceId(), a.subjectId())).toList();
        boolean seesCost = can(auth, "COST_READ");
        Map<UUID, ClientMargin.Client> markets = clients.byProject(auth, me);
        List<Site> sites = sites(me, today, all, seesCost, markets);
        Owed owed = owed(markets);

        List<String> shortSites = sites.stream().filter(s -> s.alert() && !s.snoozed()).map(Site::name).toList();
        List<String> sentence = DashboardWords.company(new DashboardWords.CompanyFacts(m.available(), m.countFirst(), m.oldestBank(), m.oldestStatement(),
                m.oldestBank() != null, waiting.size(), decisions.isEmpty() ? null : decisions.getFirst().amount(),
                toPay == null ? null : toPay.amount(), toPay == null ? 0 : toPay.late(), watch.red(), shortSites, today));
        ForecastQuery.Plan plan = forecast.plan(auth);
        if (plan.low() != null && !"OK".equals(plan.low().state())) {             // T31: said when it needs a look, like the alerts
            sentence = new ArrayList<>(sentence);
            sentence.add(Math.min(1, sentence.size()), ForecastWords.low(plan.low()));
        }
        if (owed != null && owed.amount().signum() > 0) {
            sentence = new ArrayList<>(sentence);
            sentence.add(DashboardWords.owed(owed.amount(), owed.markets()));
        }
        String loss = DashboardWords.losses(sites.stream().filter(s -> markets.get(s.id()) != null && markets.get(s.id()).atEnd() != null && markets.get(s.id()).atEnd().amount().signum() < 0)
                .collect(Collectors.toMap(Site::name, s -> markets.get(s.id()).atEnd().amount(), BigDecimal::min)));
        if (loss != null) {
            sentence = new ArrayList<>(sentence);
            sentence.add(loss);
        }
        return new Company(today, sentence, !flows.seesAll(me), m, month, toPay, watch, decisions, waiting.size(), sites, rules.siteLimit(me.getOrgId()), seesCost,
                plan.low(), plan.weeks(), owed, sources);
    }

    /** The chantiers as Excel: the same lines and the same total as the page (TB1). */
    @Transactional(readOnly = true)
    public byte[] exportSites(Authentication auth) {
        Company c = read(auth);
        List<Object[]> rows = new ArrayList<>(c.sites().stream().map(s -> new Object[] {s.name(), s.client(), s.market(), s.committed(), s.cost(),
                s.in(), s.out(), s.balance(), s.margin(), s.alert() ? "Payé plus qu'encaissé" : "En ordre"}).toList());
        rows.add(new Object[] {"Total", null, sum(c.sites(), Site::market), sum(c.sites(), Site::committed), sum(c.sites(), Site::cost), sum(c.sites(), Site::in),
                sum(c.sites(), Site::out), sum(c.sites(), Site::balance), sum(c.sites(), Site::margin), null});
        return ExcelTable.write("Chantiers", new String[] {"Chantier", "Client", "Marché", "Engagé HT", "Coût HT", "Encaissé TTC", "Payé TTC",
                "Encaissé − payé", "Marge HT au dernier décompte", "État"}, rows);
    }

    /** TB9: the Monday summary, from the very figures of the page. */
    @Transactional(readOnly = true)
    public byte[] monday(Authentication auth) {
        Company c = read(auth);
        UUID org = flows.me(auth).getOrgId();
        String name = jdbc.query("""
                select coalesce(nullif(trim(c.raison_sociale), ''), o.name) from organization o left join company_profile c on c.org_id = o.id where o.id = ?
                """, (rs, i) -> rs.getString(1), org).stream().findFirst().orElse(null);
        return MondayPdf.write(name, c, LocalDateTime.now(TUNIS));
    }

    private Money money(Authentication auth, AppUser me, LocalDate today) {
        boolean countFirst = visibility.hidesOne(auth);
        LocalDate beforeDay = YearMonth.from(today).minusMonths(1).atEndOfMonth();
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        BigDecimal weOwe = currents.owed(me);
        return jdbc.queryForObject("""
                with mine as (select id, type, name, org_id from cash_pot where org_id = ? and type <> 'CURRENT' and active and (? or hydra_sees_pot(id, ?))),
                     sums as (select coalesce(sum(l.signed_amount) filter (where p.type = 'BANK'), 0) as banks,
                                     coalesce(sum(l.signed_amount) filter (where p.type <> 'BANK'), 0) as boxes,
                                     coalesce(sum(l.signed_amount) filter (where l.movement_date <= ?), 0) as before
                                from mine p left join cash_pot_leg l on l.pot_id = p.id),
                     oldest as (select p.name, (select max(s.last_date) from bank_statement s where s.org_id = p.org_id and s.pot_id = p.id) as last_date
                                  from mine p where p.type = 'BANK' order by 2 nulls first, 1 limit 1)
                select s.banks, s.boxes, s.before,
                       (select coalesce(sum(m.amount), 0) from cash_movement m where m.org_id = ? and m.status = 'IN_TRANSIT'
                           and (m.from_pot_id in (select id from mine) or m.to_pot_id in (select id from mine))) as road,
                       (select name from oldest), (select last_date from oldest)
                  from sums s
                """, (rs, i) -> {
            BigDecimal banks = rs.getBigDecimal(1), boxes = rs.getBigDecimal(2), road = rs.getBigDecimal(4);
            Date last = rs.getDate(6);
            return new Money(countFirst ? null : banks.add(boxes).add(road), banks, countFirst ? null : boxes, road, countFirst ? null : rs.getBigDecimal(3),
                    beforeDay, rs.getString(5), last == null ? null : last.toLocalDate(), countFirst, weOwe);
        }, me.getOrgId(), owner, me.getId(), Date.valueOf(beforeDay), me.getOrgId());
    }

    /** The same two lists as the home page: late, then due within 7 days (HomeQuery.payable). */
    private ToPay toPay(AppUser me) {
        BigDecimal amount = BigDecimal.ZERO;
        long count = 0, late = 0;
        for (String due : List.of("LATE", "WEEK")) {
            PayableQuery.Due p = owed.due(me, "CASH_SUBMIT", due);
            amount = amount.add(p.left());
            count += p.count();
            if ("LATE".equals(due)) late = p.count();
        }
        return new ToPay(amount, count, late);
    }

    /** Chantiers in progress that this person may open; the worst first (the lowest encaissé − payé). */
    private List<Site> sites(AppUser me, LocalDate today, List<AlertQuery.Alert> all, boolean seesCost, Map<UUID, ClientMargin.Client> markets) {
        Map<UUID, SiteMoney.Sums> sums = money.byProject(me, today);
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        return jdbc.query("""
                select p.id, p.name, p.client_name, p.contract_value, coalesce(c.committed, 0) as committed, coalesce(c.cost, 0) as cost
                  from project p
                  left join (select project_id, sum(committed) as committed, sum(cost) as cost from cost_part where org_id = ? group by project_id) c on c.project_id = p.id
                 where p.org_id = ? and p.kind = 'CHANTIER' and p.status = 'ACTIF' and (? or hydra_sees_project(p.id, ?, 'PROJECT_READ'))
                """, (rs, i) -> {
            UUID id = rs.getObject("id", UUID.class);
            SiteMoney.Sums s = sums.getOrDefault(id, SiteMoney.Sums.ZERO);
            AlertQuery.Alert a = all.stream().filter(x -> x.code() == AlertKind.SITE_CASH && id.equals(x.subject())).findFirst().orElse(null);
            ClientMargin.Client market = markets.get(id);
            return new Site(id, rs.getString("name"), rs.getString("client_name"), ClientMargin.worth(rs.getBigDecimal("contract_value"), market),
                    seesCost ? rs.getBigDecimal("committed") : null, seesCost ? rs.getBigDecimal("cost") : null, s.in(), s.out(), s.balance(),
                    a != null, a != null && a.snoozed(), market == null || market.margin() == null ? null : market.margin().amount());
        }, me.getOrgId(), me.getOrgId(), owner, me.getId()).stream()
                .sorted(Comparator.comparing(Site::balance).thenComparing(Site::name)).toList();
    }

    static Owed owed(Map<UUID, ClientMargin.Client> markets) {
        if (markets.isEmpty()) return null;
        List<BigDecimal> left = markets.values().stream().map(c -> c.position().left()).filter(v -> v.signum() > 0).toList();
        return new Owed(left.stream().reduce(BigDecimal.ZERO, BigDecimal::add), left.size());
    }

    private static BigDecimal sum(List<Site> sites, Function<Site, BigDecimal> f) {
        return sites.stream().map(f).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    static boolean can(Authentication auth, String permission) {
        return auth.getAuthorities().stream().anyMatch(a -> ("PERM_" + permission).equals(a.getAuthority()));
    }
}
