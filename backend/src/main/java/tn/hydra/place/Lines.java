package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.guard.CompanyLists;
import tn.hydra.place.LineMath.Point;
import tn.hydra.place.LineMath.Span;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * T252, T253 (docs/modules/place/lignes.md): the lines of a chantier, read. For each step: what was seen (« environ ») and, apart, what was measured, waiting or accepted. The two are never added
 * together and neither has an amount.
 */
@Service
public class Lines {

    /** state: SEEN, PENDING (measured, waits for its check) or ACCEPTED. id: of the entry when it is measured. */
    public record Part(UUID id, String state, BigDecimal from, BigDecimal to, LocalDate day, String who, String photo, boolean mine) {}

    /** seen, today, pending, accepted: metres along the line, the same metres counted once. next: where the work starts again, the end of the last thing said. */
    public record Step(String label, BigDecimal seen, BigDecimal today, BigDecimal pending, BigDecimal accepted, BigDecimal next, List<Part> parts) {}

    public record Line(UUID id, String name, BigDecimal from, BigDecimal to, List<Point> points, List<Step> steps, boolean started, int version) {}

    private record Row(UUID line, String step, Part part) {}

    private final JdbcTemplate jdbc;
    private final CompanyLists lists;

    public Lines(JdbcTemplate jdbc, CompanyLists lists) {
        this.jdbc = jdbc;
        this.lists = lists;
    }

    List<String> steps(UUID org) { return lists.active(org, CompanyLists.Kind.LINE_STEP).stream().map(CompanyLists.Item::label).toList(); }

    /** The chantier is already checked. */
    List<Line> of(AppUser me, UUID site) { return of(me, site, null); }

    List<Line> of(AppUser me, UUID site, UUID only) {
        UUID org = me.getOrgId();
        Map<UUID, List<Point>> points = points(org, site);
        List<Row> rows = new ArrayList<>(jdbc.query("""
                select s.line_id, s.step, s.id, s.from_pk, s.to_pk, s.seen_on, coalesce(u.full_name, u.email), s.document_id, s.created_by = ? from lin_seen s join app_user u on u.id = s.created_by
                 where s.org_id = ? and s.project_id = ? and s.cancelled_at is null order by s.seen_on, s.created_at
                """, (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), new Part(rs.getObject(3, UUID.class), "SEEN", rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getDate(6).toLocalDate(),
                rs.getString(7), PlacePhotos.url(rs.getObject(8, UUID.class)), rs.getBoolean(9))), me.getId(), org, site));
        rows.addAll(jdbc.query("select m.line_id, m.step, m.entry_id, m.from_pk, m.to_pk, e.captured_at, coalesce(u.full_name, u.email), e.status" + MEASURED + " and e.project_id = ? order by e.captured_at",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), new Part(rs.getObject(3, UUID.class), "ACCEPTED".equals(rs.getString(8)) ? "ACCEPTED" : "PENDING", rs.getBigDecimal(4), rs.getBigDecimal(5),
                        day(rs.getTimestamp(6)), rs.getString(7), null, false)), org, site));
        Map<UUID, List<Row>> said = rows.stream().collect(Collectors.groupingBy(Row::line));
        List<String> usual = steps(org);
        LocalDate today = PlaceAccess.today();
        return jdbc.query("select id, name, version from lin_line where org_id = ? and project_id = ? and archived_at is null and (?::uuid is null or id = ?) order by name", (rs, i) -> {
            UUID id = rs.getObject(1, UUID.class);
            List<Point> its = points.getOrDefault(id, List.of());
            List<Row> mine = said.getOrDefault(id, List.of());
            Set<String> labels = new LinkedHashSet<>(usual);
            mine.forEach(r -> labels.add(r.step()));                                        // a step taken off the list keeps its past
            BigDecimal from = its.isEmpty() ? BigDecimal.ZERO : LineMath.round(its.getFirst().pk()), to = its.isEmpty() ? BigDecimal.ZERO : LineMath.round(its.getLast().pk());
            return new Line(id, rs.getString(2), from, to, its, labels.stream().map(l -> step(l, from, mine.stream().filter(r -> r.step().equals(l)).map(Row::part).toList(), today)).toList(), !mine.isEmpty(), rs.getInt(3));
        }, org, site, only, only);
    }

    /** A measure holds its metres until its entry is refused, and again when the refused entry was corrected. */
    static final String MEASURED = """
             from lin_measure m join site_entry e on e.id = m.entry_id join app_user u on u.id = e.author_id
             where m.org_id = ? and (e.status <> 'REFUSED' or exists (select 1 from site_entry c where c.corrects_id = e.id and c.status <> 'REFUSED'))
            """;

    private static Step step(String label, BigDecimal start, List<Part> parts, LocalDate today) {
        List<Span> before = spans(parts, p -> p.state().equals("SEEN") && p.day().isBefore(today)), now = spans(parts, p -> p.state().equals("SEEN") && !p.day().isBefore(today));
        List<Span> all = new ArrayList<>(before);
        all.addAll(now);
        BigDecimal next = parts.stream().filter(p -> p.state().equals("SEEN")).reduce((a, b) -> b).map(Part::to).orElse(start);
        return new Step(label, LineMath.round(LineMath.length(all)), LineMath.round(LineMath.added(before, now)), LineMath.round(LineMath.length(spans(parts, p -> p.state().equals("PENDING")))),
                LineMath.round(LineMath.length(spans(parts, p -> p.state().equals("ACCEPTED")))), next, parts);
    }

    private static List<Span> spans(List<Part> parts, java.util.function.Predicate<Part> which) {
        return parts.stream().filter(which).map(p -> new Span(p.from().doubleValue(), p.to().doubleValue())).toList();
    }

    Map<UUID, List<Point>> points(UUID org, UUID site) {
        Map<UUID, List<Point>> out = new TreeMap<>();
        jdbc.query("select p.line_id, p.label, p.pk, p.lat, p.lng from lin_point p join lin_line l on l.id = p.line_id where p.org_id = ? and l.project_id = ? order by p.line_id, p.position", rs -> {
            out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new Point(rs.getString(2), rs.getDouble(3), degrees(rs.getBigDecimal(4)), degrees(rs.getBigDecimal(5))));
        }, org, site);
        return out;
    }

    /** « entre P12 et P13 », « à P12 »: people speak in points, never in metres from the start. */
    static String between(List<Point> points, double pk) {
        for (int i = 0; i < points.size(); i++) {
            if (Math.abs(points.get(i).pk() - pk) < 1) return "à " + points.get(i).label();
            if (points.get(i).pk() > pk) return i == 0 ? "avant " + points.getFirst().label() : "entre " + points.get(i - 1).label() + " et " + points.get(i).label();
        }
        return points.isEmpty() ? "" : "après " + points.getLast().label();
    }

    static Double degrees(BigDecimal d) { return d == null ? null : (Double) d.doubleValue(); }

    static LocalDate day(Timestamp t) { return t == null ? null : LocalDate.ofInstant(Instant.ofEpochMilli(t.getTime()), PlaceAccess.TUNIS); }
}
