package tn.hydra.cash.forecast;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.cash.count.BalanceVisibility;
import tn.hydra.cash.forecast.ForecastItems.Item;
import tn.hydra.common.ExcelTable;
import tn.hydra.market.ExpectedMoney;
import tn.hydra.market.MarketComing;
import tn.hydra.subcontract.SubDues;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;
import tn.hydra.withholding.WithholdingQuery;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * T31 « Prévision » (docs/modules/cash/prevision-13-semaines.md, D162): the money of the next 13 weeks. It only reads: the accounts
 * (cash_pot_leg, like the dashboard), « À payer » (payable), the payments in their circuit, the tax calendar and the lines typed by a person.
 */
@Service
public class ForecastQuery {

    /** PV3. source: FACTURE, SUBCONTRACT (work validated, invoice not come), ORDER (signed, not invoiced: PV12), CIRCUIT, DATED, CLIENT, GUARANTEE, TAX or TYPED. refId: the invoice, the movement, the client market or the typed line it opens; null for a tax date.
     *  key names the line in a trial (PV11); movable: its date may be tried elsewhere; movedFrom: its real date, in a trial only.
     *  rule: how the date was found, for client money (T65, AA2); null otherwise. */
    public record Line(LocalDate date, int week, String source, String label, String who, BigDecimal in, BigDecimal out,
                       boolean late, boolean assumed, boolean noAmount, UUID refId, String key, boolean movable, LocalDate movedFrom, String rule) {

        Line(LocalDate date, int week, String source, String label, String who, BigDecimal in, BigDecimal out,
             boolean late, boolean assumed, boolean noAmount, UUID refId, boolean movable) {
            this(date, week, source, label, who, in, out, late, assumed, noAmount, refId, source + ":" + (refId == null ? label : refId) + ":" + date, movable, null, null);
        }
    }

    /** end: the balance at the end of the week; null without a start (a box to count first). */
    public record Week(int n, LocalDate from, LocalDate to, BigDecimal in, BigDecimal out, BigDecimal end) {}

    /** PV7. state: BELOW, NEAR or OK. weekOut: one average week of exits. */
    public record Low(BigDecimal amount, int week, LocalDate from, String state, BigDecimal minimum, BigDecimal weekOut) {}

    /** T65 (AA4): client money still to come that has no date, and why. It is in no week. */
    public record Undated(UUID marketId, String label, String who, BigDecimal amount, String why) {}

    /** What the page, the dashboard, the PDF and the alerts read. Counts are for the sentence.
     *  toPay: everything owed, the figure of the page « À payer » (T149); toPayLater: its part after these weeks.
     *  twice: typed entries on a chantier whose client money is read too (AA7); noMarkets: this person does not see the client markets (AA11). */
    public record Plan(LocalDate today, BigDecimal start, boolean countFirst, String oldestBank, LocalDate oldestStatement, BigDecimal minimum,
                       List<Week> weeks, List<Line> lines, Low low, int taxesWithoutAmount, int assumed, int late, int pastTyped, boolean anyIn,
                       List<Undated> undated, int twice, boolean noMarkets, BigDecimal toPay, BigDecimal toPayLater) {}

    public record Forecast(LocalDate today, List<String> sentence, boolean part, Plan plan, boolean canEdit, boolean canTaxes,
                           boolean defaultTaxes, List<Item> items) {}

    public static final int WEEKS = 13;
    /** PV3: an invoice without due date is placed this many days after its date (`52` N-06). */
    public static final int ASSUMED_DAYS = 30;
    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final BalanceVisibility visibility;
    private final TaxCalendar taxes;
    private final WithholdingQuery withholdings;
    private final ForecastItems items;
    private final MarketComing markets;
    private final SubDues dues;
    private final OrdersToCome orders;

    public ForecastQuery(JdbcTemplate jdbc, AppUserRepository users, BalanceVisibility visibility, TaxCalendar taxes, ForecastItems items, MarketComing markets, WithholdingQuery withholdings, SubDues dues, OrdersToCome orders) {
        this.dues = dues;
        this.orders = orders;
        this.withholdings = withholdings;
        this.jdbc = jdbc;
        this.users = users;
        this.visibility = visibility;
        this.taxes = taxes;
        this.items = items;
        this.markets = markets;
    }

    @Transactional(readOnly = true)
    public Forecast read(Authentication auth) {
        AppUser me = me(auth);
        Plan p = plan(me, visibility.hidesOne(auth), LocalDate.now(TUNIS));
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        boolean part = !owner && !Boolean.TRUE.equals(jdbc.queryForObject(
                "select not exists (select 1 from cash_pot p where p.org_id = ? and p.active and not hydra_sees_pot(p.id, ?))", Boolean.class, me.getOrgId(), me.getId()));
        return new Forecast(p.today(), ForecastWords.sentence(p), part, p, can(auth, "CASH_SUBMIT"), can(auth, "ORG_SETTINGS"),
                taxes.read(me.getOrgId()).defaults(), items.list(me));
    }

    /** PV7 for the alerts: null without a start, and without a minimum on an account: there is no alert then, so the 13 weeks are not calculated (T439, the home page). */
    @Transactional(readOnly = true)
    public Low low(AppUser me, boolean countFirst) {
        if (((BigDecimal) start(me, Boolean.TRUE.equals(me.getIsOwner()), LocalDate.now(TUNIS))[3]).signum() <= 0) return null;
        return plan(me, countFirst, LocalDate.now(TUNIS)).low();
    }

    /** PV11 « essayer une autre date »: the same forecast with some lines in another week. It reads, calculates and keeps nothing. */
    @Transactional(readOnly = true)
    public ForecastTrial.Trial attempt(Authentication auth, List<ForecastTrial.Move> moves) {
        Plan tried = ForecastTrial.apply(plan(auth), moves);
        return new ForecastTrial.Trial(ForecastWords.sentence(tried), tried);
    }

    @Transactional(readOnly = true)
    public Plan plan(Authentication auth) {
        return plan(me(auth), visibility.hidesOne(auth), LocalDate.now(TUNIS));
    }

    /** « Exporter Excel »: the weeks and the lines, the same as the page. */
    @Transactional(readOnly = true)
    public byte[] export(Authentication auth) {
        Plan p = plan(auth);
        List<Object[]> weeks = new ArrayList<>(p.weeks().stream().map(w -> new Object[] {w.n(), w.from(), w.to(), w.in(), w.out(), w.end(),
                p.low() != null && p.low().week() == w.n() ? "Point bas" : null}).toList());
        weeks.add(new Object[] {"Total", null, null, sum(p.weeks(), true), sum(p.weeks(), false), null, null});
        List<Object[]> lines = p.lines().stream().map(l -> new Object[] {l.date(), l.week(), ForecastWords.source(l.source()), l.label(), l.who(), l.in(), l.out(),
                ForecastWords.note(l)}).toList();
        Map<String, ExcelTable.Table> sheets = new LinkedHashMap<>();
        sheets.put("Semaines", new ExcelTable.Table(new String[] {"Semaine", "Du", "Au", "Entrées", "Sorties", "Fin de semaine", "Note"}, weeks));
        sheets.put("Lignes", new ExcelTable.Table(new String[] {"Date", "Semaine", "Source", "Libellé", "Tiers / chantier", "Entrée", "Sortie", "Note"}, lines));
        List<Object[]> undated = new ArrayList<>(p.undated().stream().map(u -> new Object[] {u.label(), u.who(), u.amount(), u.why()}).toList());
        undated.add(new Object[] {"Total", null, undatedSum(p), null});
        sheets.put("Sans date", new ExcelTable.Table(new String[] {"Argent attendu", "Client / chantier", "Montant", "Pourquoi"}, undated));
        return ExcelTable.write(sheets);
    }

    Plan plan(AppUser me, boolean countFirst, LocalDate today) {
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate end = monday.plusWeeks(WEEKS).minusDays(1);
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        Object[] head = start(me, owner, today);
        BigDecimal start = countFirst ? null : (BigDecimal) head[0];

        List<Line> lines = new ArrayList<>();
        BigDecimal[] owed = owed(me, owner, today, monday, end, lines);
        // PV12: not owed yet, so never in « toPay ».
        for (OrdersToCome.Order o : orders.of(me, today)) {
            if (!o.day().isAfter(end)) lines.add(new Line(o.day(), week(o.day(), today, monday), "ORDER", "Commande sans facture " + o.reference(), who(o.supplier(), o.project()), null, o.ttc(), false, true, false, o.id(),
                    "ORDER:" + o.id(), true, null, o.rule()));
        }
        circuit(me, owner, today, monday, end, lines);
        dated(me, owner, today, monday, end, lines);
        YearMonth counted = YearMonth.of(2000, 1);
        for (TaxCalendar.Due d : taxes.dates(me.getOrgId(), today, end)) {
            BigDecimal known = BigDecimal.ZERO;
            // T101: nobody typed the monthly return, but the tax already withheld on payments is known. A typed amount is the whole return: nothing is added to it.
            if (d.amount() == null && d.label().toLowerCase(Locale.ROOT).contains("retenue")) {
                YearMonth last = YearMonth.from(d.date()).minusMonths(1);
                known = withholdings.leftBetween(me.getOrgId(), counted, last);
                counted = last.plusMonths(1);
            }
            lines.add(new Line(d.date(), week(d.date(), today, monday), "TAX", known.signum() > 0 ? d.label() + " : retenues déjà gardées" : d.label(), null, null,
                    d.amount() == null ? known : d.amount(), false, false, d.amount() == null, null, false));
        }
        List<Item> typed = items.list(me);
        typed(typed, today, monday, end, lines);
        List<ExpectedMoney.Expected> coming = markets.all(me, today);
        List<Undated> undated = clients(coming, today, monday, end, lines);
        Set<UUID> sites = coming.stream().map(ExpectedMoney.Expected::projectId).collect(Collectors.toSet());
        int twice = (int) typed.stream().filter(t -> "IN".equals(t.direction()) && t.projectId() != null && sites.contains(t.projectId())).count();
        return assemble(new Plan(today, start, countFirst, (String) head[1], (LocalDate) head[2], (BigDecimal) head[3],
                List.of(), List.of(), null, 0, 0, 0, 0, false, undated, twice, !markets.seesMarkets(me), owed[0], owed[1]), lines);
    }

    /** Lines → weeks, point bas and counts; the start and the accounts come from `base`. The real forecast and a trial (PV11) use the same sum. */
    static Plan assemble(Plan base, List<Line> found) {
        LocalDate today = base.today();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<Line> lines = new ArrayList<>(found);
        lines.sort(Comparator.comparing(Line::week).thenComparing(Line::date).thenComparing(l -> order(l.source())).thenComparing(Line::label));

        List<Week> weeks = new ArrayList<>();
        BigDecimal running = base.start();
        for (int n = 1; n <= WEEKS; n++) {
            int w = n;
            BigDecimal in = lines.stream().filter(l -> l.week() == w && l.in() != null).map(Line::in).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal out = lines.stream().filter(l -> l.week() == w && l.out() != null).map(Line::out).reduce(BigDecimal.ZERO, BigDecimal::add);
            running = running == null ? null : running.add(in).subtract(out);
            weeks.add(new Week(n, n == 1 ? today : monday.plusWeeks(n - 1), monday.plusWeeks(n).minusDays(1), in, out, running));
        }
        return new Plan(today, base.start(), base.countFirst(), base.oldestBank(), base.oldestStatement(), base.minimum(), weeks, lines, low(weeks, base.minimum()),
                (int) lines.stream().filter(Line::noAmount).count(), (int) lines.stream().filter(l -> l.assumed() && !"ORDER".equals(l.source())).count(),
                (int) lines.stream().filter(l -> l.late() && !"TYPED".equals(l.source())).count(),
                (int) lines.stream().filter(l -> l.late() && "TYPED".equals(l.source())).count(),
                lines.stream().anyMatch(l -> l.in() != null && l.in().signum() > 0), base.undated(), base.twice(), base.noMarkets(), base.toPay(), base.toPayLater());
    }

    /** PV7: the lowest end of week, the first one when two are equal, against the minimums of the accounts. */
    static Low low(List<Week> weeks, BigDecimal minimum) {
        Week lowest = null;
        for (Week w : weeks) if (w.end() != null && (lowest == null || w.end().compareTo(lowest.end()) < 0)) lowest = w;
        if (lowest == null) return null;
        BigDecimal weekOut = sum(weeks, false).divide(BigDecimal.valueOf(weeks.size()), 3, RoundingMode.HALF_UP);
        BigDecimal above = lowest.end().subtract(minimum);
        String state = above.signum() < 0 ? "BELOW" : above.compareTo(weekOut) < 0 ? "NEAR" : "OK";
        return new Low(lowest.end(), lowest.n(), lowest.from(), state, minimum, weekOut);
    }

    /** PV2 and TB6: banks + boxes + road, dated today or before; the oldest statement; the minimums of these accounts (PV7). */
    private Object[] start(AppUser me, boolean owner, LocalDate today) {
        return jdbc.queryForObject("""
                with mine as (select id, type, name, org_id from cash_pot where org_id = ? and type <> 'CURRENT' and active and (? or hydra_sees_pot(id, ?))),
                     oldest as (select p.name, (select max(s.last_date) from bank_statement s where s.org_id = p.org_id and s.pot_id = p.id) as last_date
                                  from mine p where p.type = 'BANK' order by 2 nulls first, 1 limit 1)
                select (select coalesce(sum(l.signed_amount), 0) from cash_pot_leg l join mine p on p.id = l.pot_id
                         where l.movement_date <= ? or l.status = 'IN_TRANSIT')
                     + (select coalesce(sum(m.amount), 0) from cash_movement m where m.org_id = ? and m.status = 'IN_TRANSIT'
                         and (m.from_pot_id in (select id from mine) or m.to_pot_id in (select id from mine))),
                       (select name from oldest), (select last_date from oldest),
                       (select coalesce(sum(s.threshold), 0) from money_alert_setting s join mine p on p.id = s.pot_id where s.org_id = ? and s.code = 'LOW')
                """, (rs, i) -> new Object[] {rs.getBigDecimal(1), rs.getString(2), rs.getDate(3) == null ? null : rs.getDate(3).toLocalDate(), rs.getBigDecimal(4)},
                me.getOrgId(), owner, me.getId(), Date.valueOf(today), me.getOrgId(), me.getOrgId());
    }

    /** « À payer » (T149): each document at its due date, else the day that his contract says (T177), else at its date + 30 days (PV3), the past in week 1 (PV4). Returns all that is owed, and the part after these weeks. */
    private BigDecimal[] owed(AppUser me, boolean owner, LocalDate today, LocalDate monday, LocalDate end, List<Line> lines) {
        BigDecimal[] sum = {BigDecimal.ZERO, BigDecimal.ZERO};
        Map<UUID, SubDues.Due> said = this.dues.of(me);
        jdbc.query("""
                select v.id, v.reference, v.doc_date, v.due_date, v.left_to_pay, s.name, p.name, v.kind = 'INVOICE'
                  from payable v join project p on p.id = v.project_id left join party s on s.id = v.party_id
                 where v.org_id = ? and (? or hydra_sees_project(v.project_id, ?, 'CASH_READ'))
                """, rs -> {
            Date due = rs.getDate(4);
            BigDecimal left = rs.getBigDecimal(5);
            LocalDate date = due != null ? due.toLocalDate() : rs.getDate(3).toLocalDate().plusDays(ASSUMED_DAYS);
            boolean invoice = rs.getBoolean(8);
            sum[0] = sum[0].add(left);
            SubDues.Due contract = due == null ? said.get(rs.getObject(1, UUID.class)) : null;
            if (contract != null) {
                sum[1] = sum[1].add(parts(contract, left, date, today, monday, end, (invoice ? "Facture " : "Travail validé, facture à recevoir : ") + rs.getString(2),
                        invoice ? "FACTURE" : "SUBCONTRACT", who(rs.getString(6), rs.getString(7)), lines));
                return;
            }
            if (date.isAfter(end)) {
                sum[1] = sum[1].add(left);
                return;
            }
            lines.add(new Line(date, week(date, today, monday), invoice ? "FACTURE" : "SUBCONTRACT", (invoice ? "Facture " : "Travail validé, facture à recevoir : ") + rs.getString(2),
                    who(rs.getString(6), rs.getString(7)), null, left, date.isBefore(today), due == null, false, rs.getObject(1, UUID.class), true));
        }, me.getOrgId(), owner, me.getId());
        return sum;
    }

    /** T177: each part in the week that his contract gives. A part that waits for a client without a date stays at the usual 30 days, « échéance supposée »: money owed is never left out. */
    private static BigDecimal parts(SubDues.Due d, BigDecimal left, LocalDate assumed, LocalDate today, LocalDate monday, LocalDate end, String label, String source, String who, List<Line> lines) {
        BigDecimal later = BigDecimal.ZERO, rest = left;
        for (int i = 0; i < d.parts().size(); i++) {
            SubDues.Part p = d.parts().get(i);
            BigDecimal amount = i == d.parts().size() - 1 ? rest : p.amount();       // the parts are exactly what is left
            rest = rest.subtract(amount);
            boolean guess = p.due() == null && p.expected() == null;
            LocalDate date = p.due() != null ? p.due() : p.expected() != null ? p.expected() : assumed;
            if (date.isAfter(end)) later = later.add(amount);
            else lines.add(new Line(date, week(date, today, monday), source, label, who, null, amount, date.isBefore(today), guess, false, d.id(), source + ":" + d.id() + ":" + i, true, null, p.why()));
        }
        return later;
    }

    /** Payments waiting for their visa (draft in a running circuit), the same as IN_PROGRESS of payment_allocation_state. Transfers count nothing. */
    private void circuit(AppUser me, boolean owner, LocalDate today, LocalDate monday, LocalDate end, List<Line> lines) {
        jdbc.query("""
                select m.id, coalesce(m.label, m.number, 'Paiement'), m.movement_date, m.amount, m.from_pot_id is not null, t.name, p.name
                  from cash_movement m join process_instance i on i.id = m.process_instance_id and i.status = 'RUNNING'
                  left join party t on t.id = m.party_id left join project p on p.id = m.project_id
                 where m.org_id = ? and m.status = 'DRAFT' and (m.from_pot_id is null) <> (m.to_pot_id is null) and m.movement_date <= ?
                   and (? or hydra_sees_pot(coalesce(m.from_pot_id, m.to_pot_id), ?))
                """, rs -> {
            LocalDate date = rs.getDate(3).toLocalDate();
            boolean out = rs.getBoolean(5);
            lines.add(new Line(date, week(date, today, monday), "CIRCUIT", rs.getString(2), who(rs.getString(6), rs.getString(7)),
                    out ? null : rs.getBigDecimal(4), out ? rs.getBigDecimal(4) : null, date.isBefore(today), false, false, rs.getObject(1, UUID.class), true));
        }, me.getOrgId(), Date.valueOf(end), owner, me.getId());
    }

    /** PV2: operations posted with a date after today, by movement, so that a transfer between two accounts of the company counts nothing. */
    private void dated(AppUser me, boolean owner, LocalDate today, LocalDate monday, LocalDate end, List<Line> lines) {
        jdbc.query("""
                select l.movement_id, coalesce(m.label, m.number, 'Opération'), min(l.movement_date), sum(l.signed_amount), t.name, p.name
                  from cash_pot_leg l join cash_movement m on m.id = l.movement_id
                  left join party t on t.id = m.party_id left join project p on p.id = m.project_id
                 where l.org_id = ? and l.status = 'POSTED' and l.movement_date > ? and l.movement_date <= ?
                   and l.pot_id in (select id from cash_pot where org_id = ? and type <> 'CURRENT' and active and (? or hydra_sees_pot(id, ?)))
                 group by l.movement_id, m.label, m.number, t.name, p.name having sum(l.signed_amount) <> 0
                """, rs -> {
            LocalDate date = rs.getDate(3).toLocalDate();
            BigDecimal signed = rs.getBigDecimal(4);
            lines.add(new Line(date, week(date, today, monday), "DATED", rs.getString(2), who(rs.getString(5), rs.getString(6)),
                    signed.signum() > 0 ? signed : null, signed.signum() < 0 ? signed.negate() : null, false, false, false, rs.getObject(1, UUID.class), false));
        }, me.getOrgId(), Date.valueOf(today), Date.valueOf(end), me.getOrgId(), owner, me.getId());
    }

    /** T65 (AA2, AA4): the client bills, retentions and blocked cautions with a date go to their week; the others are returned. */
    private static List<Undated> clients(List<ExpectedMoney.Expected> coming, LocalDate today, LocalDate monday, LocalDate end, List<Line> lines) {
        List<Undated> undated = new ArrayList<>();
        for (ExpectedMoney.Expected e : coming) {
            LocalDate date = e.when().date();
            if (date == null) {
                undated.add(new Undated(e.marketId(), e.label(), e.who(), e.amount(), e.when().why()));
            } else if (!date.isAfter(end)) {
                boolean bill = e.kind() == ExpectedMoney.Kind.BILL || e.kind() == ExpectedMoney.Kind.ADVANCE;
                String source = bill ? "CLIENT" : "GUARANTEE";
                lines.add(new Line(date, week(date, today, monday), source, e.label(), e.who(), e.amount(), null, false, false, false, e.marketId(),
                        source + ":" + e.marketId() + ":" + (e.refId() == null ? e.kind() : e.refId()) + ":" + date, true, null, e.when().why()));
            }
        }
        return undated;
    }

    /** PV3, PV4: the typed lines; a monthly one counts its coming dates only, a single one passed goes to week 1. */
    private static void typed(List<Item> items, LocalDate today, LocalDate monday, LocalDate end, List<Line> lines) {
        for (Item it : items) {
            if (it.repeatUntil() == null) {
                if (it.dueDate().isAfter(end)) continue;
                boolean passed = it.dueDate().isBefore(today);
                lines.add(typedLine(it, it.dueDate(), week(it.dueDate(), today, monday), passed));
                continue;
            }
            for (int k = 0; ; k++) {
                LocalDate d = it.dueDate().plusMonths(k);
                if (d.isAfter(end) || d.isAfter(it.repeatUntil())) break;
                if (!d.isBefore(today)) lines.add(typedLine(it, d, week(d, today, monday), false));
            }
        }
    }

    private static Line typedLine(Item it, LocalDate d, int week, boolean passed) {
        boolean in = "IN".equals(it.direction());
        return new Line(d, week, "TYPED", it.label(), it.projectName(), in ? it.amount() : null, in ? null : it.amount(), passed, false, false, it.id(), it.repeatUntil() == null);
    }

    /** PV1, PV4: week 1 is the current one and takes the past. */
    static int week(LocalDate d, LocalDate today, LocalDate monday) {
        return d.isBefore(today) ? 1 : (int) (ChronoUnit.DAYS.between(monday, d) / 7) + 1;
    }

    private static int order(String source) {
        return List.of("DATED", "CIRCUIT", "CLIENT", "GUARANTEE", "FACTURE", "SUBCONTRACT", "ORDER", "TAX", "TYPED").indexOf(source);
    }

    private static String who(String party, String project) {
        if (party == null) return project;
        return project == null ? party : party + " · " + project;
    }

    static BigDecimal sum(List<Week> weeks, boolean in) {
        return weeks.stream().map(in ? Week::in : Week::out).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    static BigDecimal undatedSum(Plan p) {
        return p.undated().stream().map(Undated::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }

    static boolean can(Authentication auth, String permission) {
        return auth.getAuthorities().stream().anyMatch(a -> ("PERM_" + permission).equals(a.getAuthority()));
    }
}
