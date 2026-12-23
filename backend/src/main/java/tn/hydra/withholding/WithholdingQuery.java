package tn.hydra.withholding;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** T101, T102 (docs/modules/cash/retenue-a-la-source.md RS10, RS11): what is owed to the State month by month, and the certificates to give. Always calculated, never stored. */
@Component
public class WithholdingQuery {

    /** state: PAID or IN_PROGRESS (waits for its visa: not owed yet). certificate null: not made yet; late: after certificateBy. */
    public record Line(UUID id, UUID movementId, String number, LocalDate date, UUID partyId, String party, String taxId, String project, UUID factureId, String invoice, String rule, BigDecimal rate,
                       BigDecimal settled, BigDecimal base, BigDecimal amount, String reason, String state, UUID certificateId, String certificate, LocalDate certificateOn,
                       LocalDate certificateBy, boolean late) {}

    /** One payment to the State, or the part of it for this month. */
    public record Settlement(UUID id, UUID movementId, String number, LocalDate date, String label, BigDecimal amount, boolean waiting) {}

    /** withheld: on validated payments. waiting: payments not validated yet. left: withheld − paid; negative when a payment was cancelled after. state: WAITING, DUE, LATE or DONE. */
    public record Month(String month, LocalDate dueOn, int payments, BigDecimal withheld, BigDecimal waiting, BigDecimal paid, BigDecimal left, String state, List<Settlement> settlements) {}

    /** A certificate given whose payments changed after: written on the paper, and what its living payments keep now. month: of its payments. */
    public record WrongPaper(UUID id, UUID partyId, String party, String taxId, String month, String number, LocalDate issuedOn, BigDecimal written, BigDecimal now) {}

    /** dueDay: the day of the monthly return in the tax calendar. */
    public record Register(int dueDay, BigDecimal left, int toCertify, List<Month> months, List<Line> lines, List<WrongPaper> wrong) {}

    /** free: what no month took yet. */
    public record Candidate(UUID movementId, String number, LocalDate date, String party, String label, BigDecimal amount, BigDecimal free, boolean waiting) {}

    /** certificate null: not made yet. */
    public record OnPayment(String rule, BigDecimal rate, BigDecimal settled, BigDecimal base, BigDecimal amount, BigDecimal expected, String reason, BigDecimal net, String certificate, LocalDate certificateOn) {}

    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final int USUAL_DAY = 28;

    /** Same meaning of « living » as payment_allocation_state (V70). */
    static final String LIVING = """
             m.reverses_id is null and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
             and (m.status = 'POSTED' or m.status = 'DRAFT' and exists (select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING'))
            """;

    private final JdbcTemplate jdbc;

    public WithholdingQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public Register register(UUID org) {
        LocalDate today = LocalDate.now(TUNIS);
        int day = dueDay(org);
        List<Line> lines = lines(org, today);
        Map<YearMonth, List<Settlement>> settled = settlements(org);
        TreeMap<YearMonth, List<Line>> byMonth = new TreeMap<>();
        for (Line l : lines) if (l.amount().signum() > 0) byMonth.computeIfAbsent(YearMonth.from(l.date()), k -> new ArrayList<>()).add(l);
        settled.keySet().forEach(m -> byMonth.computeIfAbsent(m, k -> new ArrayList<>()));
        List<Month> months = byMonth.descendingMap().entrySet().stream().map(e -> month(e.getKey(), day, e.getValue(), settled.getOrDefault(e.getKey(), List.of()), today)).toList();
        BigDecimal left = months.stream().map(Month::left).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Register(day, left, (int) lines.stream().filter(l -> toCertify(l)).count(), months, lines, wrong(org));
    }

    /** RS11: a payment cancelled after its certificate. The paper of the supplier and TEJ say too much: it is said until someone cancels the certificate. */
    private List<WrongPaper> wrong(UUID org) {
        return jdbc.query("""
                select c.id, c.party_id, y.name, y.tax_id, to_char(max(w.movement_date), 'YYYY-MM'), c.number, c.issued_on, c.amount, coalesce(sum(w.amount) filter (where w.state <> 'NONE'), 0)
                  from withholding_certificate c join payment_withholding_state w on w.certificate_id = c.id join party y on y.id = c.party_id
                 where c.org_id = ? and c.direction = 'GIVEN' and c.cancelled_at is null
                 group by c.id, y.id having c.amount <> coalesce(sum(w.amount) filter (where w.state <> 'NONE'), 0) order by c.issued_on desc
                """, (rs, n) -> new WrongPaper(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                rs.getObject(7, LocalDate.class), rs.getBigDecimal(8), rs.getBigDecimal(9)), org);
    }

    static boolean toCertify(Line l) { return "PAID".equals(l.state()) && l.amount().signum() > 0 && l.certificateId() == null; }

    /** The tax kept on one payment, for who may see this payment: its page and its visa. Null when there is none. */
    @Transactional(readOnly = true)
    public OnPayment onPayment(AppUser me, UUID movement) {
        return jdbc.query("""
                select w.name, w.rate, w.settled, w.base, w.amount, w.expected, w.reason, m.amount as net, c.number, c.issued_on
                  from payment_withholding w join cash_movement m on m.id = w.movement_id left join withholding_certificate c on c.id = w.certificate_id and c.cancelled_at is null
                 where w.movement_id = ? and w.org_id = ? and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)
                """, (rs, n) -> new OnPayment(rs.getString("name"), rs.getBigDecimal("rate").stripTrailingZeros(), rs.getBigDecimal("settled"), rs.getBigDecimal("base"), rs.getBigDecimal("amount"),
                rs.getBigDecimal("expected"), rs.getString("reason"), rs.getBigDecimal("net"), rs.getString("number"), rs.getObject("issued_on", LocalDate.class)), movement, me.getOrgId(), me.getId())
                .stream().findFirst().orElse(null);
    }

    /** For the forecast: owed for these months, both included. */
    @Transactional(readOnly = true)
    public BigDecimal leftBetween(UUID org, YearMonth from, YearMonth to) {
        return register(org).months().stream().filter(m -> !YearMonth.parse(m.month()).isBefore(from) && !YearMonth.parse(m.month()).isAfter(to)).map(m -> m.left().max(BigDecimal.ZERO))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** What is still owed for one month. */
    @Transactional(readOnly = true)
    public BigDecimal left(UUID org, YearMonth month) {
        return register(org).months().stream().filter(m -> m.month().equals(month.toString())).map(Month::left).findFirst().orElse(BigDecimal.ZERO);
    }

    private static Month month(YearMonth m, int day, List<Line> lines, List<Settlement> settlements, LocalDate today) {
        BigDecimal withheld = sum(lines, "PAID"), waiting = sum(lines, "IN_PROGRESS");
        BigDecimal paid = settlements.stream().map(Settlement::amount).reduce(BigDecimal.ZERO, BigDecimal::add), left = withheld.subtract(paid);
        LocalDate due = Withholding.dueOn(m, day);
        String state = left.signum() > 0 ? due.isBefore(today) ? "LATE" : "DUE" : withheld.signum() == 0 && waiting.signum() > 0 ? "WAITING" : "DONE";
        return new Month(m.toString(), due, (int) lines.stream().filter(l -> "PAID".equals(l.state())).count(), withheld, waiting, paid, left, state, settlements);
    }

    private static BigDecimal sum(List<Line> lines, String state) {
        return lines.stream().filter(l -> state.equals(l.state())).map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private List<Line> lines(UUID org, LocalDate today) {
        return jdbc.query("""
                select w.id, w.movement_id, m.number, w.movement_date, w.party_id, y.name as party, y.tax_id, p.name as project, w.facture_id, f.reference, w.name, w.rate, w.settled, w.base, w.amount,
                       w.reason, w.state, c.id as certificate_id, c.number as certificate, c.issued_on
                  from payment_withholding_state w join cash_movement m on m.id = w.movement_id left join party y on y.id = w.party_id left join project p on p.id = w.project_id
                  left join facture f on f.id = w.facture_id left join withholding_certificate c on c.id = w.certificate_id and c.cancelled_at is null
                 where w.org_id = ? and w.state <> 'NONE' order by w.movement_date desc, m.created_at desc
                """, (rs, n) -> {
            LocalDate date = rs.getObject("movement_date", LocalDate.class), by = YearMonth.from(date).plusMonths(1).atEndOfMonth();
            UUID certificate = rs.getObject("certificate_id", UUID.class);
            boolean late = certificate == null && by.isBefore(today) && "PAID".equals(rs.getString("state")) && rs.getBigDecimal("amount").signum() > 0;
            return new Line(rs.getObject("id", UUID.class), rs.getObject("movement_id", UUID.class), rs.getString("number"), date, rs.getObject("party_id", UUID.class), rs.getString("party"),
                    rs.getString("tax_id"), rs.getString("project"), rs.getObject("facture_id", UUID.class), rs.getString("reference"), rs.getString("name"), rs.getBigDecimal("rate").stripTrailingZeros(),
                    rs.getBigDecimal("settled"), rs.getBigDecimal("base"), rs.getBigDecimal("amount"), rs.getString("reason"), rs.getString("state"), certificate, rs.getString("certificate"),
                    rs.getObject("issued_on", LocalDate.class), by, late);
        }, org);
    }

    /** A payment to the State that was cancelled pays nothing any more. */
    private Map<YearMonth, List<Settlement>> settlements(UUID org) {
        Map<YearMonth, List<Settlement>> out = new HashMap<>();
        jdbc.query("""
                select s.month, s.id, m.id as movement_id, m.number, m.movement_date, m.label, s.amount, m.status <> 'POSTED' as waiting
                  from withholding_settlement s join cash_movement m on m.id = s.movement_id
                 where s.org_id = ? and s.cancelled_at is null and""" + LIVING + " order by m.movement_date", rs -> {
            out.computeIfAbsent(YearMonth.from(rs.getObject("month", LocalDate.class)), k -> new ArrayList<>()).add(new Settlement(rs.getObject("id", UUID.class),
                    rs.getObject("movement_id", UUID.class), rs.getString("number"), rs.getObject("movement_date", LocalDate.class), rs.getString("label"), rs.getBigDecimal("amount"), rs.getBoolean("waiting")));
        }, org);
        return out;
    }

    /** Payments that may be the one to the State: no invoice, no tax withheld, no supplier nor subcontractor. The nearest amount first. */
    @Transactional(readOnly = true)
    public List<Candidate> candidates(UUID org, YearMonth month) {
        BigDecimal left = left(org, month);
        return jdbc.query(CANDIDATES + " and m.movement_date >= ? order by abs(m.amount - x.taken - ?), m.movement_date desc limit 30", (rs, n) -> candidate(rs), org, Date.valueOf(month.atDay(1)), left);
    }

    Candidate candidate(UUID org, UUID movement) {
        return jdbc.query(CANDIDATES + " and m.id = ?", (rs, n) -> candidate(rs), org, movement).stream().findFirst().orElse(null);
    }

    private static Candidate candidate(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Candidate(rs.getObject("id", UUID.class), rs.getString("number"), rs.getObject("movement_date", LocalDate.class), rs.getString("party"), rs.getString("label"),
                rs.getBigDecimal("amount"), rs.getBigDecimal("free"), rs.getBoolean("waiting"));
    }

    private static final String CANDIDATES = """
            select m.id, m.number, m.movement_date, y.name as party, m.label, m.amount, m.amount - x.taken as free, m.status <> 'POSTED' as waiting
              from cash_movement m left join party y on y.id = m.party_id
              cross join lateral (select coalesce(sum(s.amount), 0) as taken from withholding_settlement s where s.movement_id = m.id and s.cancelled_at is null) x
             where m.org_id = ? and m.movement_type = 'OUT' and m.money_kind = 'REAL' and m.amount > x.taken and not coalesce(y.is_supplier or y.is_sub, false)
               and not exists (select 1 from payment_allocation a where a.movement_id = m.id) and not exists (select 1 from payment_withholding w where w.movement_id = m.id) and""" + LIVING;

    /** The company already says the day of its monthly return in the tax calendar (T31): not asked twice. */
    int dueDay(UUID org) {
        return jdbc.queryForList("select day from tax_calendar_item where org_id = ? and active and label ilike '%retenue%' order by position limit 1", Integer.class, org)
                .stream().findFirst().orElse(USUAL_DAY);
    }
}
