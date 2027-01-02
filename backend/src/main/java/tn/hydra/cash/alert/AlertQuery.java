package tn.hydra.cash.alert;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.cash.alert.AccountStateQuery.Account;
import tn.hydra.cash.alert.AlertRules.Rule;
import tn.hydra.cash.bank.BankUnseenQuery;
import tn.hydra.cash.forecast.ForecastQuery;
import tn.hydra.cash.forecast.TaxCalendar;
import tn.hydra.cash.insight.FlowFilter;
import tn.hydra.cash.insight.SiteMoney;
import tn.hydra.subcontract.AccountQuery;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** The money alerts (T29, AL1 to AL6): calculated each time from the accounts and the movements, so a repaired one is gone. */
@Service
public class AlertQuery {

    /**
     * subject: an account, or a third party for ADVANCE. amount: what is missing, in excess or concerned; null when it has no amount.
     * upTo: the last day of the operations concerned, for the list that opens. who: one name; null = several persons may do it.
     * mine: shown on my home page. snoozed: postponed and not worse since.
     */
    public record Alert(AlertKind code, boolean red, UUID subject, String name, BigDecimal amount, long operations, LocalDate since, LocalDate upTo,
                        String who, boolean mine, boolean snoozed, Snooze snooze) {}

    public record Snooze(LocalDate until, String reason, String by) {}

    /** canSettle: may change the limits. canSnooze: may postpone any alert; else only mine. */
    public record State(List<Account> accounts, List<Alert> alerts, boolean canSnooze) {}

    /** One line of the home page. name and amount only when there is one. */
    public record HomeAlert(AlertKind code, boolean red, int count, String name, BigDecimal amount) {}

    /** others: for the gérant, the alerts that another person repairs (not shown one by one). */
    public record HomeWatch(List<HomeAlert> alerts, int others) {}

    private record Found(AlertKind code, UUID subject, String name, UUID holder, String holderName, BigDecimal amount, long operations, LocalDate since, LocalDate upTo) {}

    private record Person(UUID id, String name) {}

    private record Asleep(AlertKind code, UUID subject, BigDecimal amount, Snooze snooze) {}

    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final int ON_HOME = 5;

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final AccountStateQuery accounts;
    private final AlertRules rules;
    private final SiteMoney sites;
    private final ForecastQuery forecast;
    private final TaxCalendar taxes;
    private final AccountQuery subcontracts;

    public AlertQuery(JdbcTemplate jdbc, AppUserRepository users, AccountStateQuery accounts, AlertRules rules, SiteMoney sites,
                      ForecastQuery forecast, TaxCalendar taxes, AccountQuery subcontracts) {
        this.subcontracts = subcontracts;
        this.jdbc = jdbc;
        this.users = users;
        this.accounts = accounts;
        this.rules = rules;
        this.sites = sites;
        this.forecast = forecast;
        this.taxes = taxes;
    }

    AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }

    @Transactional(readOnly = true)
    public State state(Authentication auth) { return state(auth, null); }

    /** plan: the 13 weeks of this person, when the page already calculated them (T439: the dashboard made them twice). */
    @Transactional(readOnly = true)
    public State state(Authentication auth, ForecastQuery.Plan plan) {
        AppUser me = me(auth);
        List<Account> seen = accounts.list(auth, me);
        return new State(seen, alerts(me, seen, plan), Boolean.TRUE.equals(me.getIsOwner()) || can(auth, "BANK_RECONCILE"));
    }

    /** AL4. counting: the home page already asks this person to count a box. */
    @Transactional(readOnly = true)
    public HomeWatch home(Authentication auth, AppUser me, boolean counting) {
        List<Alert> all = alerts(me, accounts.list(auth, me), null).stream()
                .filter(a -> !a.snoozed() && !(counting && a.code() == AlertKind.NOT_COUNTED)).toList();
        Map<AlertKind, List<Alert>> mine = all.stream().filter(Alert::mine).collect(Collectors.groupingBy(Alert::code));
        List<HomeAlert> shown = mine.entrySet().stream().sorted(Map.Entry.comparingByKey()).limit(ON_HOME).map(e -> {
            Alert one = e.getValue().size() == 1 ? e.getValue().get(0) : null;
            return new HomeAlert(e.getKey(), e.getKey().red, e.getValue().size(), one == null ? null : one.name(), one == null ? null : one.amount());
        }).toList();
        // The gérant gets the red ones only (AL4), but must not read « tout est à jour » while others repair something: a count.
        long others = Boolean.TRUE.equals(me.getIsOwner()) ? all.stream().filter(a -> !a.mine()).count() : 0;
        return new HomeWatch(shown, (int) others);
    }

    private List<Alert> alerts(AppUser me, List<Account> seen, ForecastQuery.Plan plan) {
        Map<AlertKind, Rule> limits = rules.of(me.getOrgId());
        LocalDate today = LocalDate.now(TUNIS);
        List<Found> found = new ArrayList<>();
        for (Account a : seen) ofAccount(a, limits, today, found);
        Map<UUID, Account> byId = seen.stream().collect(Collectors.toMap(Account::id, a -> a));
        if (limits.get(AlertKind.UNSEEN).active()) unseen(me, byId, workingDaysBefore(today, limits.get(AlertKind.UNSEEN).days()).minusDays(1), found);
        if (limits.get(AlertKind.NO_PAPER).active()) noPaper(me, byId, today.minusDays(limits.get(AlertKind.NO_PAPER).days() + 1L), found);
        if (limits.get(AlertKind.ADVANCE).active()) advances(me, today.minusDays(limits.get(AlertKind.ADVANCE).days()), found);
        if (limits.get(AlertKind.SUB_ADVANCE).active()) subAdvances(me, found);
        if (limits.get(AlertKind.SITE_CASH).active()) siteCash(me, limits.get(AlertKind.SITE_CASH).threshold(), today, found);
        boolean bank = Boolean.TRUE.equals(jdbc.queryForObject("select hydra_has_permission(?, 'BANK_READ')", Boolean.class, me.getId()));
        // A1 is one alert: an account already under its minimum today says it first.
        if (bank && limits.get(AlertKind.FORECAST_LOW).active() && found.stream().noneMatch(f -> f.code() == AlertKind.LOW)) forecastLow(me, seen.stream().anyMatch(Account::countFirst), plan, found);
        if (bank && limits.get(AlertKind.TAX_DUE).active()) taxDue(me, today, limits.get(AlertKind.TAX_DUE).days(), found);
        if (found.isEmpty()) return List.of();

        List<Person> finance = finance(me);
        List<Asleep> asleep = asleep(me);
        return found.stream().filter(f -> limits.get(f.code()).active()).map(f -> alert(me, f, limits.get(f.code()), finance, asleep, today))
                .sorted(Comparator.comparing(Alert::code).thenComparing(a -> a.amount() == null ? BigDecimal.ZERO : a.amount().abs().negate()).thenComparing(Alert::name)).toList();
    }

    private static void ofAccount(Account a, Map<AlertKind, Rule> limits, LocalDate today, List<Found> found) {
        if (a.bank()) {
            if (a.gap() != null && a.gap().rest().signum() != 0) found.add(of(AlertKind.GAP, a, a.gap().rest(), a.lastCheck()));
            LocalDate last = a.lastCheck() != null ? a.lastCheck() : a.firstUse();
            if (last != null && last.isBefore(today.minusDays(limits.get(AlertKind.STATEMENT).days()))) found.add(of(AlertKind.STATEMENT, a, null, a.lastCheck()));
        } else if (a.firstUse() != null) {
            int days = a.countEveryDays() != null ? a.countEveryDays() : limits.get(AlertKind.NOT_COUNTED).days();
            LocalDate last = a.lastCheck() != null ? a.lastCheck() : a.firstUse();
            if (last.isBefore(today.minusDays(days))) found.add(of(AlertKind.NOT_COUNTED, a, null, a.lastCheck()));
        }
        if (a.balance() == null) return;
        if (!a.bank() && a.balance().signum() < 0) found.add(of(AlertKind.NEGATIVE, a, a.balance(), null));
        else if (a.minimum() != null && a.balance().compareTo(a.minimum()) < 0) found.add(of(AlertKind.LOW, a, a.balance().subtract(a.minimum()), null));
    }

    private static Found of(AlertKind code, Account a, BigDecimal amount, LocalDate since) {
        return new Found(code, a.id(), a.name(), a.holderId(), a.holderName(), amount, 0, since, null);
    }

    /** The same operations as « Non vues en banque » up to that day. */
    private void unseen(AppUser me, Map<UUID, Account> seen, LocalDate upTo, List<Found> found) {
        jdbc.query("select p.id, count(*), sum(g.signed_amount), min(m.movement_date)" + BankUnseenQuery.FROM + " and m.movement_date <= ? group by p.id",
                rs -> { add(found, AlertKind.UNSEEN, seen.get(rs.getObject(1, UUID.class)), rs.getBigDecimal(3), rs.getLong(2), rs.getDate(4), upTo); },
                me.getOrgId(), Date.valueOf(upTo));
    }

    /** The same lines as « Où va l'argent », « Comme Excel », filter « Sans pièce ». */
    private void noPaper(AppUser me, Map<UUID, Account> seen, LocalDate upTo, List<Found> found) {
        FlowFilter.Lines lines = new FlowFilter(null, upTo, null, null, null, FlowFilter.NO_PAPER, null).lines(me);
        jdbc.query("select coalesce(f.from_pot_id, f.to_pot_id), count(*), sum(f.amount), min(f.movement_date)" + lines.sql() + " group by 1",
                rs -> { add(found, AlertKind.NO_PAPER, seen.get(rs.getObject(1, UUID.class)), rs.getBigDecimal(3), rs.getLong(2), rs.getDate(4), upTo); }, lines.args());
    }

    private static void add(List<Found> found, AlertKind code, Account a, BigDecimal amount, long operations, Date since, LocalDate upTo) {
        if (a != null) found.add(new Found(code, a.id(), a.name(), a.holderId(), a.holderName(), a.countFirst() ? null : amount, operations, since.toLocalDate(), upTo));
    }

    /** What each person or company still owes us on its advances, and since when: what came back pays the oldest first. A subcontractor repays on his contract (T167, AV6). */
    private void advances(AppUser me, LocalDate before, List<Found> found) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select hydra_has_permission(?, 'BANK_READ')", Boolean.class, me.getId()))) return;
        jdbc.query("""
                with a as (select f.party_id, f.movement_id, f.movement_date, f.branch, f.amount from money_flow f
                            where f.org_id = ? and f.money_kind = 'ADVANCE' and f.party_id is not null and f.branch in ('IN', 'OUT')
                              and not exists (select 1 from cash_movement cm join sub_contract sc on sc.org_id = cm.org_id and sc.party_id = cm.party_id
                                               and sc.project_id = cm.project_id and sc.archived_at is null where cm.id = f.movement_id)),
                     back as (select party_id, coalesce(sum(amount) filter (where branch = 'IN'), 0) as total, sum(case branch when 'OUT' then amount else -amount end) as left_open
                                from a group by party_id),
                     given as (select party_id, movement_date, sum(amount) over (partition by party_id order by movement_date, movement_id) as so_far from a where branch = 'OUT')
                select t.id, t.name, b.left_open, min(g.movement_date) as since
                  from back b join given g on g.party_id = b.party_id and g.so_far > b.total join party t on t.id = b.party_id
                 where b.left_open > 0 group by t.id, t.name, b.left_open having min(g.movement_date) < ?
                """, rs -> {
            found.add(new Found(AlertKind.ADVANCE, rs.getObject(1, UUID.class), rs.getString(2), null, null, rs.getBigDecimal(3), 0, rs.getDate(4).toLocalDate(), null));
        }, me.getOrgId(), Date.valueOf(before));
    }

    /**
     * ST10: the contracts whose advance is above their cap, with the figures of « Sous-traitants » (AccountQuery), so the alert and the red line of the list never disagree.
     * amount: what is above the cap. Like the other advances, for who sees the bank; and only with the right to read the contracts, on their chantiers.
     */
    private void subAdvances(AppUser me, List<Found> found) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select hydra_has_permission(?, 'BANK_READ') and hydra_has_permission(?, 'SUBCONTRACT_READ')", Boolean.class, me.getId(), me.getId()))) return;
        for (AccountQuery.Standing s : subcontracts.standings(me)) {
            if (!s.account().aboveCap()) continue;
            found.add(new Found(AlertKind.SUB_ADVANCE, s.head().id(), s.head().partyName() + " · " + s.head().reference(), null, null,
                    s.account().advancePaid().subtract(s.account().advanceCap()), 0, s.lastPaid(), null));
        }
    }

    /**
     * TB8 (doc 50 A12): the chantiers in progress that paid more than they received, beyond the limit. Read with the sums of the dashboard
     * (SiteMoney), so the alert and the chantier line never disagree. amount: payé − encaissé. A person who does not see all the bank does not get it.
     */
    private void siteCash(AppUser me, BigDecimal limit, LocalDate today, List<Found> found) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select hydra_has_permission(?, 'BANK_READ')", Boolean.class, me.getId()))) return;
        Map<UUID, SiteMoney.Sums> money = sites.byProject(me, today);
        if (money.isEmpty()) return;
        jdbc.query("select p.id, p.name from project p where p.org_id = ? and p.kind = 'CHANTIER' and p.status = 'ACTIF'", rs -> {
            SiteMoney.Sums s = money.get(rs.getObject(1, UUID.class));
            BigDecimal missing = s == null ? null : s.balance().negate();
            if (missing != null && missing.compareTo(limit) > 0) {
                found.add(new Found(AlertKind.SITE_CASH, rs.getObject(1, UUID.class), rs.getString(2), null, null, missing, 0, null, null));
            }
        }, me.getOrgId());
    }

    /** PV8 (doc 50 A1): the forecast of this person goes under the minimums of its accounts (none set: no alert). subject: the company, since: the Monday of that week. */
    private void forecastLow(AppUser me, boolean countFirst, ForecastQuery.Plan plan, List<Found> found) {
        ForecastQuery.Low low = plan != null && plan.countFirst() == countFirst ? plan.low() : forecast.low(me, countFirst);
        if (low != null && low.minimum().signum() > 0 && "BELOW".equals(low.state())) {      // like LOW: without a minimum, no alert
            found.add(new Found(AlertKind.FORECAST_LOW, me.getOrgId(), "Prévision à 13 semaines", null, null, low.amount().subtract(low.minimum()), 0, low.from(), null));
        }
    }

    /** PV9 (doc 50 A13): one alert per date of the calendar the company saved, from today to today + days. Postponed per date: next month is another alert. */
    private void taxDue(AppUser me, LocalDate today, int days, List<Found> found) {
        TaxCalendar.Calendar calendar = taxes.read(me.getOrgId());
        if (calendar.defaults()) return;                      // dates not confirmed by the company: no alert on a guess
        for (TaxCalendar.Due d : TaxCalendar.dates(calendar.items(), today, today.plusDays(days))) {
            UUID subject = UUID.nameUUIDFromBytes((me.getOrgId() + "|" + d.label() + "|" + d.date()).getBytes(StandardCharsets.UTF_8));
            found.add(new Found(AlertKind.TAX_DUE, subject, d.label(), null, null, d.amount(), 0, d.date(), null));
        }
    }

    /** AL3 and AL6: who repairs it, and whether someone postponed it. */
    private static Alert alert(AppUser me, Found f, Rule rule, List<Person> finance, List<Asleep> asleep, LocalDate today) {
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        String who;
        boolean mine;
        if (rule.userId() != null) {
            who = rule.userName();
            mine = rule.userId().equals(me.getId());
        } else if (f.code().holders() && f.holder() != null) {
            who = f.holderName();
            mine = f.holder().equals(me.getId());
        } else if (finance.isEmpty() || f.code() == AlertKind.SITE_CASH) {      // TB8: a decision on a chantier is the gérant's
            who = "Le gérant";
            mine = owner;
        } else {
            who = finance.size() == 1 ? finance.get(0).name() : null;
            mine = finance.stream().anyMatch(p -> p.id().equals(me.getId()));
        }
        Asleep s = asleep.stream().filter(x -> x.code() == f.code() && x.subject().equals(f.subject())).findFirst().orElse(null);
        boolean worse = s != null && s.amount() != null && f.amount() != null && f.amount().abs().compareTo(s.amount().abs()) > 0;
        boolean snoozed = s != null && !worse && s.snooze().until().isAfter(today);
        return new Alert(f.code(), f.code().red, f.subject(), f.name(), f.amount(), f.operations(), f.since(), f.upTo(), who,
                mine || owner && f.code().red, snoozed, snoozed ? s.snooze() : null);
    }

    /** Who reconciles the bank, the gérant apart: in a small company this list is empty and the gérant gets everything. */
    private List<Person> finance(AppUser me) {
        return jdbc.query("""
                select distinct u.id, coalesce(u.full_name, u.email) as name from app_user u
                  join user_role r on r.user_id = u.id join role_permission p on p.role_id = r.role_id and p.permission_id = 'BANK_RECONCILE'
                 where u.org_id = ? and coalesce(u.is_active, true) and not coalesce(u.is_owner, false) order by 2
                """, (rs, i) -> new Person(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId());
    }

    private List<Asleep> asleep(AppUser me) {
        return jdbc.query("""
                select s.code, s.subject_id, s.amount, s.until_date, s.reason, coalesce(u.full_name, u.email) from money_alert_snooze s join app_user u on u.id = s.created_by
                 where s.org_id = ?
                """, (rs, i) -> new Asleep(AlertKind.valueOf(rs.getString(1)), rs.getObject(2, UUID.class), rs.getBigDecimal(3),
                new Snooze(rs.getDate(4).toLocalDate(), rs.getString(5), rs.getString(6))), me.getOrgId());
    }

    /** Saturday and Sunday off. Public holidays are not known here. */
    static LocalDate workingDaysBefore(LocalDate day, int days) {
        LocalDate d = day;
        for (int left = days; left > 0; ) {
            d = d.minusDays(1);
            if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY) left--;
        }
        return d;
    }

    static boolean can(Authentication auth, String permission) {
        return auth.getAuthorities().stream().anyMatch(a -> ("PERM_" + permission).equals(a.getAuthority()));
    }
}
