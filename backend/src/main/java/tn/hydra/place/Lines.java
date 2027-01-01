package tn.hydra.place;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.guard.CompanyLists;
import tn.hydra.guard.CompanyLists.Nature;
import tn.hydra.guard.StepPictures;
import tn.hydra.place.LineMath.Point;
import tn.hydra.place.LineMath.Span;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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

    /** state: SEEN, PENDING (measured, waits for its check) or ACCEPTED. id: of the entry when it is measured. implied: deduced from the step after it (SQ3). pictured: a photo shows it. */
    public record Part(UUID id, String state, BigDecimal from, BigDecimal to, LocalDate day, String who, String photo, boolean mine, boolean implied, boolean pictured, String why) {}

    /** SQ6: a piece left behind. since: the day when both sides of it were said. why: what the person who jumped wrote. */
    public record Hole(BigDecimal from, BigDecimal to, BigDecimal metres, LocalDate since, String why) {}

    /** seen, today, pending, accepted: metres along the line, the same metres counted once. next: where the work starts again, the end of the piece where the last thing was said.
     * picture: on the phone (T394). asksGround: here the site says earth or rock, and sand (T369). ground: what it said, in metres; null = nothing yet. */
    public record Step(String label, Nature nature, BigDecimal seen, BigDecimal today, BigDecimal pending, BigDecimal accepted, BigDecimal next, List<Part> parts, List<Hole> holes,
                       boolean asksGround, String picture, @JsonInclude(JsonInclude.Include.NON_NULL) Grounds.Said ground) {}

    public record Line(UUID id, String name, BigDecimal from, BigDecimal to, List<Point> points, List<Step> steps, boolean started, int version) {}

    private record Row(UUID line, String step, Part part) {}

    private final JdbcTemplate jdbc;
    private final CompanyLists lists;
    private final Grounds grounds;

    public Lines(JdbcTemplate jdbc, CompanyLists lists, Grounds grounds) {
        this.grounds = grounds;
        this.jdbc = jdbc;
        this.lists = lists;
    }

    List<String> steps(UUID org) { return lists.active(org, CompanyLists.Kind.LINE_STEP).stream().map(CompanyLists.Item::label).toList(); }

    /** SQ1, SQ2: the steps of the company in their order, each with its nature. */
    Map<String, Nature> natures(UUID org) {
        Map<String, Nature> out = new LinkedHashMap<>();
        lists.active(org, CompanyLists.Kind.LINE_STEP).forEach(i -> out.put(i.label(), i.nature()));
        return out;
    }

    /** The picture of each step on the phone (T394). */
    private Map<String, String> pictures(UUID org) { return lists.read(org, CompanyLists.Kind.LINE_STEP).stream().collect(Collectors.toMap(CompanyLists.Item::label, CompanyLists.Item::shown, (a, b) -> a)); }

    /** The chantier is already checked. */
    List<Line> of(AppUser me, UUID site) { return of(me, site, null); }

    List<Line> of(AppUser me, UUID site, UUID only) {
        UUID org = me.getOrgId();
        Map<UUID, List<Point>> points = points(org, site);
        List<Row> rows = new ArrayList<>(jdbc.query("""
                select s.line_id, s.step, s.id, s.from_pk, s.to_pk, s.seen_on, coalesce(u.full_name, u.email), s.document_id, s.created_by = ?, s.implied_by is not null, s.document_id is not null or s.entry_id is not null, s.why,
                       (select m.id from site_media m join document_revision r on r.document_id = m.document_id and r.mime_type like 'image/%' where s.document_id is null and m.org_id = s.org_id and m.entry_id = s.entry_id order by m.created_at limit 1) from lin_seen s join app_user u on u.id = s.created_by
                 where s.org_id = ? and s.project_id = ? and s.cancelled_at is null and s.id not in (select hydra_seen_away(?)) order by s.seen_on, s.created_at
                """, (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), new Part(rs.getObject(3, UUID.class), "SEEN", rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getDate(6).toLocalDate(),
                rs.getString(7), PlacePhotos.url(rs.getObject(8, UUID.class), rs.getObject(13, UUID.class)), rs.getBoolean(9), rs.getBoolean(10), rs.getBoolean(11), rs.getString(12))), me.getId(), org, site, org));
        rows.addAll(jdbc.query("select m.line_id, m.step, m.entry_id, m.from_pk, m.to_pk, e.captured_at, coalesce(u.full_name, u.email), k.id" + MEASURED + " and e.project_id = ? order by e.captured_at",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), new Part(rs.getObject(3, UUID.class), rs.getObject(8) != null ? "ACCEPTED" : "PENDING", rs.getBigDecimal(4), rs.getBigDecimal(5),
                        day(rs.getTimestamp(6)), rs.getString(7), null, false, false, false, null)), org, site));
        Map<UUID, List<Row>> said = rows.stream().collect(Collectors.groupingBy(Row::line));
        Map<String, Nature> usual = natures(org);
        Map<String, String> pictures = pictures(org);
        Map<UUID, Map<String, Grounds.Said>> ground = grounds.of(org, site);
        LocalDate today = PlaceAccess.today();
        return jdbc.query("select id, name, version from lin_line where org_id = ? and project_id = ? and archived_at is null and (?::uuid is null or id = ?) order by name", (rs, i) -> {
            UUID id = rs.getObject(1, UUID.class);
            List<Point> its = points.getOrDefault(id, List.of());
            List<Row> mine = said.getOrDefault(id, List.of());
            Set<String> labels = new LinkedHashSet<>(usual.keySet());
            mine.forEach(r -> labels.add(r.step()));                                        // a step taken off the list keeps its past
            BigDecimal from = its.isEmpty() ? BigDecimal.ZERO : LineMath.round(its.getFirst().pk()), to = its.isEmpty() ? BigDecimal.ZERO : LineMath.round(its.getLast().pk());
            return new Line(id, rs.getString(2), from, to, its, labels.stream().map(l -> step(l, usual.getOrDefault(l, Nature.WORK), from, mine.stream().filter(r -> r.step().equals(l)).map(Row::part).toList(), today, ground.getOrDefault(id, Map.of()).get(l), pictures.getOrDefault(l, StepPictures.of(l)))).toList(), !mine.isEmpty(), rs.getInt(3));
        }, org, site, only, only);
    }

    /** A measure holds its metres until its entry is refused or its quantity cancelled, and again when the refused entry was corrected. k: the entry that counts today, null = it waits; a correction that says another place takes over. */
    static final String MEASURED = """
             from lin_measure m join site_entry e on e.id = m.entry_id join app_user u on u.id = e.author_id left join lateral (select hydra_entry_counts(m.entry_id) as id) k on true
             where m.org_id = ? and (k.id is null or hydra_entry_stretch(k.id) = m.entry_id) and (e.status <> 'REFUSED' or exists (select 1 from site_entry c where c.corrects_id = e.id and c.status <> 'REFUSED')) and not hydra_entry_cancelled(e.id)
            """;

    private static Step step(String label, Nature nature, BigDecimal start, List<Part> parts, LocalDate today, Grounds.Said ground, String picture) {
        List<Span> before = spans(parts, p -> p.state().equals("SEEN") && p.day().isBefore(today)), now = spans(parts, p -> p.state().equals("SEEN") && !p.day().isBefore(today));
        List<Span> all = new ArrayList<>(before);
        all.addAll(now);
        BigDecimal next = parts.stream().filter(p -> p.state().equals("SEEN")).reduce((a, b) -> b).map(p -> LineMath.round(LineMath.union(all).stream().filter(s -> s.to() >= p.to().doubleValue()).findFirst().orElseThrow().to())).orElse(start);
        return new Step(label, nature, LineMath.round(LineMath.length(all)), LineMath.round(LineMath.added(before, now)), LineMath.round(LineMath.length(spans(parts, p -> p.state().equals("PENDING")))),
                LineMath.round(LineMath.length(spans(parts, p -> p.state().equals("ACCEPTED")))), next, parts, holes(parts),
                Grounds.asked(label, nature), picture, ground);
    }

    /** Measured metres fill a hole too. */
    static List<Hole> holes(List<Part> parts) {
        return LineMath.holes(spans(parts, p -> true)).stream().map(h -> {
            LocalDate left = parts.stream().filter(p -> p.to().doubleValue() <= h.from() + 0.01).map(Part::day).min(LocalDate::compareTo).orElseThrow();
            List<Part> right = parts.stream().filter(p -> p.from().doubleValue() >= h.to() - 0.01).toList();
            LocalDate since = right.stream().map(Part::day).min(LocalDate::compareTo).orElseThrow();
            String why = right.stream().filter(p -> p.why() != null && p.from().doubleValue() - h.to() < 1).map(Part::why).findFirst().orElse(null);
            return new Hole(LineMath.round(h.from()), LineMath.round(h.to()), LineMath.round(h.to() - h.from()), left.isAfter(since) ? left : since, why);
        }).toList();
    }

    static List<Span> spans(List<Part> parts, java.util.function.Predicate<Part> which) {
        return parts.stream().filter(which).map(p -> new Span(p.from().doubleValue(), p.to().doubleValue())).toList();
    }

    Map<UUID, List<Point>> points(UUID org, UUID site) {
        Map<UUID, List<Point>> out = new TreeMap<>();
        jdbc.query("select p.line_id, p.label, p.pk, p.lat, p.lng, p.ground_level, p.pipe_level, p.depth, p.diameter_mm from lin_point p join lin_line l on l.id = p.line_id where p.org_id = ? and l.project_id = ? order by p.line_id, p.position", rs -> {
            out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new Point(rs.getString(2), rs.getDouble(3), degrees(rs.getBigDecimal(4)), degrees(rs.getBigDecimal(5)),
                    degrees(rs.getBigDecimal(6)), degrees(rs.getBigDecimal(7)), degrees(rs.getBigDecimal(8)), degrees(rs.getBigDecimal(9))));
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

    /** « P9 », « P9 + 30 m »: exact enough to go there. */
    static String place(List<Point> points, double pk) {
        Point before = points.stream().filter(p -> p.pk() <= pk + 0.5).reduce((a, b) -> b).orElse(null);
        long more = before == null ? 0 : Math.round(pk - before.pk());
        return before == null ? LineMath.pk(pk) : more == 0 ? before.label() : before.label() + " + " + more + " m";
    }

    static String stretch(List<Point> points, double from, double to) { return to - from < 0.5 ? "à " + place(points, from) : "de " + place(points, from) + " à " + place(points, to); }

    static Double degrees(BigDecimal d) { return d == null ? null : (Double) d.doubleValue(); }

    static LocalDate day(Timestamp t) { return t == null ? null : LocalDate.ofInstant(Instant.ofEpochMilli(t.getTime()), PlaceAccess.TUNIS); }
}
