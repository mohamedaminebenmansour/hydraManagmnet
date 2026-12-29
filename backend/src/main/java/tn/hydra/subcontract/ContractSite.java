package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * T352 (docs/modules/subcontract/sur-le-chantier.md SC1 to SC4): one month of a subcontractor on the chantier, read in the sheets of the day and in the accepted quantities.
 * Facts only: a trade and a number, never a name, a wage or a cost. A day without a sheet is « pas de fiche », never « absent ».
 */
@Service
class ContractSite {

    /** worked: days with hours. people: persons counted each day, added up (null for a machine). stops: « En panne : 2 jours ». */
    public record Row(String name, long worked, BigDecimal people, BigDecimal hours, List<String> stops) {}

    public record Work(String label, BigDecimal quantity, String unit, long days) {}

    /** idle: BREAKDOWN, WAITING or RAIN when the hours are zero. */
    public record Line(boolean machine, String name, BigDecimal quantity, BigDecimal hours, String idle) {}

    /** what: HIM, NOT_HIM (a sheet that does not name him) or NO_SHEET. Days in a row that say the same nothing are one line, from first to last. */
    public record Day(LocalDate first, LocalDate last, String what, List<Line> lines, List<Work> works) {}

    /** summary null: nothing in this month. firstMonth: where « Avant » stops. sheets: the reader may open the sheet of a day. */
    public record Page(String month, String firstMonth, String summary, List<Row> people, List<Row> machines, List<Work> works, List<Day> days, UUID projectId, boolean sheets) {}

    private record Written(LocalDate day, Line line) {}

    private record Accepted(LocalDate day, UUID article, String label, BigDecimal quantity, String unit) {}

    private static final String HIM = "HIM", NOT_HIM = "NOT_HIM", NO_SHEET = "NO_SHEET";

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;

    ContractSite(JdbcTemplate jdbc, SubcontractAccess access) {
        this.jdbc = jdbc;
        this.access = access;
    }

    /** asked null: the last month that says something about him, else this month. */
    @Transactional(readOnly = true)
    public Page page(AppUser me, UUID contractId, YearMonth asked) {
        Header h = access.header(me, contractId, SubcontractAccess.READ);
        LocalDate today = LocalDate.now(SubcontractAccess.TUNIS);
        LocalDate[] seen = seen(h, me.getOrgId());
        YearMonth month = asked != null ? asked : YearMonth.from(seen[1] == null ? today : seen[1]);
        LocalDate from = month.atDay(1), end = month.atEndOfMonth().isAfter(today) ? today : month.atEndOfMonth();
        List<Written> written = written(h, me.getOrgId(), from, end);
        List<Accepted> accepted = accepted(h, me.getOrgId(), from, end);
        TreeSet<LocalDate> sheets = new TreeSet<>(jdbc.query("select distinct day from site_day where org_id = ? and project_id = ? and day between ? and ?",
                (rs, n) -> rs.getDate(1).toLocalDate(), me.getOrgId(), h.projectId(), Date.valueOf(from), Date.valueOf(end)));
        List<Row> people = rows(written, false), machines = rows(written, true);
        List<Work> works = works(accepted);
        return new Page(month.toString(), YearMonth.from(seen[0] == null ? today : seen[0]).toString(), summary(written, people, works), people, machines, works,
                days(from, end, written, accepted, sheets), h.projectId(), access.may(me, h.projectId(), "SITE_DAY_READ"));
    }

    /** First and last day that says something about him. */
    private LocalDate[] seen(Header h, UUID org) {
        return jdbc.queryForObject("""
                select min(x.day), max(x.day) from (
                  select d.day from site_day_line l join site_day d on d.id = l.day_id where l.org_id = ? and l.contract_id = ?
                  union all select (w.captured_at at time zone 'Africa/Tunis')::date from site_work_done w where w.org_id = ? and w.contract_id = ? and w.done_quantity > 0) x
                """, (rs, n) -> new LocalDate[] {SubcontractAccess.day(rs.getDate(1)), SubcontractAccess.day(rs.getDate(2))}, org, h.id(), org, h.id());
    }

    private List<Written> written(Header h, UUID org, LocalDate from, LocalDate end) {
        return jdbc.query("""
                select d.day, r.kind = 'MACHINE', r.name, sum(l.quantity), sum(l.quantity * l.hours), case when l.hours = 0 then l.idle_reason end as idle
                  from site_day_line l join site_day d on d.id = l.day_id join site_resource r on r.id = l.resource_id
                 where l.org_id = ? and l.contract_id = ? and d.day between ? and ?
                 group by d.day, r.kind, r.id, r.name, 6 order by d.day, r.kind desc, r.name
                """, (rs, n) -> new Written(rs.getDate(1).toLocalDate(), new Line(rs.getBoolean(2), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getString(6))),
                org, h.id(), Date.valueOf(from), Date.valueOf(end));
    }

    /** A cancelled quantity is no longer accepted: the view leaves it out. */
    private List<Accepted> accepted(Header h, UUID org, LocalDate from, LocalDate end) {
        return jdbc.query("""
                select (w.captured_at at time zone 'Africa/Tunis')::date, w.article_id, coalesce(max(w.article_label), 'Travail sans article'), sum(w.done_quantity), max(w.done_uom)
                  from site_work_done w
                 where w.org_id = ? and w.contract_id = ? and w.done_quantity > 0 and (w.captured_at at time zone 'Africa/Tunis')::date between ? and ?
                 group by 1, w.article_id, case when w.article_id is null then w.article_label end, lower(trim(w.done_uom)) order by 1, 3
                """, (rs, n) -> new Accepted(rs.getDate(1).toLocalDate(), rs.getObject(2, UUID.class), rs.getString(3), rs.getBigDecimal(4), rs.getString(5)),
                org, h.id(), Date.valueOf(from), Date.valueOf(end));
    }

    private static List<Row> rows(List<Written> all, boolean machine) {
        Map<String, List<Written>> by = all.stream().filter(w -> w.line().machine() == machine).collect(Collectors.groupingBy(w -> w.line().name(), TreeMap::new, Collectors.toList()));
        List<Row> out = new ArrayList<>();
        by.forEach((name, list) -> {
            List<Written> at = list.stream().filter(w -> w.line().idle() == null).toList();
            Map<String, Long> stops = new TreeMap<>(list.stream().filter(w -> w.line().idle() != null)
                    .collect(Collectors.groupingBy(w -> w.line().idle(), Collectors.mapping(Written::day, Collectors.collectingAndThen(Collectors.toSet(), s -> (long) s.size())))));
            out.add(new Row(name, at.stream().map(Written::day).distinct().count(), machine ? null : sum(at, Line::quantity), sum(at, Line::hours),
                    stops.entrySet().stream().map(e -> stop(e.getKey()) + " : " + FactWords.days(e.getValue())).toList()));
        });
        return out;
    }

    private static List<Work> works(List<Accepted> all) {
        Map<String, Work> out = new LinkedHashMap<>();
        for (Accepted a : all) {
            out.merge((a.article() == null ? a.label() : a.article()) + "|" + SiteWorkQuery.unit(a.unit()), new Work(a.label(), a.quantity(), a.unit(), 1),
                    (x, y) -> new Work(x.label(), x.quantity().add(y.quantity()), x.unit(), x.days() + 1));
        }
        return List.copyOf(out.values());
    }

    /** « 14 jours, 62 présences, 496 h, 180 ml acceptés ». Two works are never added together: then their number is said. */
    private static String summary(List<Written> written, List<Row> people, List<Work> works) {
        if (written.isEmpty() && works.isEmpty()) return null;
        List<String> say = new ArrayList<>();
        long days = written.stream().filter(w -> w.line().idle() == null).map(Written::day).distinct().count();
        BigDecimal there = people.stream().map(Row::people).reduce(BigDecimal.ZERO, BigDecimal::add), hours = people.stream().map(Row::hours).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (!written.isEmpty()) say.add(FactWords.days(days));
        if (there.signum() > 0) say.add(number(there) + (there.compareTo(BigDecimal.ONE) > 0 ? " présences" : " présence"));
        if (hours.signum() > 0) say.add(number(hours) + " h");
        if (works.size() == 1) say.add(number(works.getFirst().quantity()) + " " + works.getFirst().unit().toLowerCase(java.util.Locale.ROOT) + " acceptés");
        else if (!works.isEmpty()) say.add(works.size() + " travaux acceptés");
        return String.join(", ", say);
    }

    private static List<Day> days(LocalDate from, LocalDate end, List<Written> written, List<Accepted> accepted, TreeSet<LocalDate> sheets) {
        List<Day> out = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(end); d = d.plusDays(1)) {
            LocalDate day = d;
            List<Line> lines = written.stream().filter(w -> w.day().equals(day)).map(Written::line).toList();
            List<Work> works = works(accepted.stream().filter(a -> a.day().equals(day)).toList());
            String what = !lines.isEmpty() || !works.isEmpty() ? HIM : sheets.contains(day) ? NOT_HIM : NO_SHEET;
            Day before = out.isEmpty() ? null : out.getLast();
            if (before != null && !HIM.equals(what) && what.equals(before.what())) out.set(out.size() - 1, new Day(before.first(), day, what, List.of(), List.of()));
            else out.add(new Day(day, day, what, lines, works));
        }
        return out.reversed();
    }

    static String stop(String reason) {
        return switch (reason) { case "BREAKDOWN" -> "En panne"; case "RAIN" -> "Pluie"; default -> "En attente"; };
    }

    private static BigDecimal sum(List<Written> all, Function<Line, BigDecimal> of) {
        return all.stream().map(w -> of.apply(w.line())).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static String number(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().replace('.', ',');
    }
}
