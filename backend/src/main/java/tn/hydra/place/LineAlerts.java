package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.guard.CompanyLists.Nature;
import tn.hydra.place.LineMath.Point;
import tn.hydra.place.LineMath.Span;
import tn.hydra.user.AppUser;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** T266, T271 (docs/modules/place/suite.md SQ8, SQ10): what « Ce soir » says of the lines of all the chantiers: a hole that lasts, a difficult place that comes and is not ready. Two queries for the company, whatever the number of sites. */
@Service
public class LineAlerts {

    private record Said(UUID site, UUID line, String name, String step, Lines.Part part) {}

    private record Place(UUID site, UUID line, String name, String kind, Span span, int missing) {}

    private final JdbcTemplate jdbc;
    private final Lines lines;

    public LineAlerts(JdbcTemplate jdbc, Lines lines) {
        this.jdbc = jdbc;
        this.lines = lines;
    }

    /** sites: those this person sees. */
    Map<UUID, List<Evening.Alert>> of(AppUser me, Set<UUID> sites, LocalDate today, SiteMap.Setting set) {
        List<Said> said = jdbc.query("""
                select s.project_id, s.line_id, l.name, s.step, s.from_pk, s.to_pk, s.seen_on, s.why from lin_seen s join lin_line l on l.id = s.line_id and l.archived_at is null
                 where s.org_id = ? and s.cancelled_at is null
                union all select e.project_id, m.line_id, l.name, m.step, m.from_pk, m.to_pk, (e.captured_at at time zone 'Africa/Tunis')::date, null from lin_measure m join site_entry e on e.id = m.entry_id join lin_line l on l.id = m.line_id and l.archived_at is null
                 where m.org_id = ? and e.status <> 'REFUSED'
                """, (rs, i) -> new Said(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                new Lines.Part(null, "SEEN", rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getDate(7).toLocalDate(), null, null, false, false, false, rs.getString(8))), me.getOrgId(), me.getOrgId())
                .stream().filter(s -> sites.contains(s.site())).toList();
        if (said.isEmpty()) return Map.of();                                                 // no work said: nothing left behind, nothing that comes
        Map<UUID, List<Evening.Alert>> out = new HashMap<>();
        Map<UUID, List<Point>> points = new HashMap<>();
        Map<String, Nature> order = lines.natures(me.getOrgId());
        said.stream().filter(s -> order.getOrDefault(s.step(), Nature.WORK) != Nature.PROOF).collect(Collectors.groupingBy(s -> s.line() + s.step())).values().forEach(all -> {
            Said one = all.getFirst();
            Lines.holes(all.stream().map(Said::part).toList()).stream().filter(h -> h.metres().doubleValue() >= 5 && SpecialPlaces.days(h.since(), today) >= set.holeDays()).forEach(h ->
                    out.computeIfAbsent(one.site(), k -> new ArrayList<>()).add(new Evening.Alert("HOLE", one.line(), one.name() + ", " + one.step().toLowerCase() + " : " + Math.round(h.metres().doubleValue()) + " m laissés "
                            + Lines.stretch(points(points, me, one.line()), h.from().doubleValue(), h.to().doubleValue()) + (h.why() == null ? "" : " (" + h.why() + ")"), SpecialPlaces.days(h.since(), today), false)));
        });
        String first = order.isEmpty() ? null : order.keySet().iterator().next();
        for (Place p : places(me)) {
            if (!sites.contains(p.site())) continue;
            SpecialPlaces.Arrival a = SpecialPlaces.arrival(said.stream().filter(s -> s.line().equals(p.line()) && s.step().equals(first)).map(Said::part).toList(), p.span(), new SpecialPlaces.Limits(set.warnDays(), set.warnMetres()), today);
            if (a.state().equals("FAR")) continue;
            boolean there = a.state().equals("THERE");
            out.computeIfAbsent(p.site(), k -> new ArrayList<>()).add(new Evening.Alert("SPECIAL", p.line(), p.kind() + ", " + p.name() + " " + Lines.stretch(points(points, me, p.line()), p.span().from(), p.span().to()) + " : "
                    + p.missing() + (p.missing() > 1 ? " choses à préparer" : " chose à préparer") + (there || a.days() != null ? "" : ", à " + a.metres() + " m"), there ? Integer.valueOf(0) : a.days(), there));
        }
        return out;
    }

    /** Only those where something is not ready. */
    private List<Place> places(AppUser me) {
        return jdbc.query("""
                select s.project_id, s.line_id, l.name, s.kind, s.from_pk, s.to_pk, count(*) from lin_special s join lin_line l on l.id = s.line_id and l.archived_at is null join lin_special_need n on n.special_id = s.id and n.ready_at is null
                 where s.org_id = ? and s.archived_at is null group by s.id, l.name order by s.from_pk
                """, (rs, i) -> new Place(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), new Span(rs.getDouble(5), rs.getDouble(6)), rs.getInt(7)), me.getOrgId());
    }

    private List<Point> points(Map<UUID, List<Point>> read, AppUser me, UUID line) {
        return read.computeIfAbsent(line, k -> jdbc.query("select label, pk, lat, lng from lin_point where org_id = ? and line_id = ? order by position",
                (rs, i) -> new Point(rs.getString(1), rs.getDouble(2), Lines.degrees(rs.getBigDecimal(3)), Lines.degrees(rs.getBigDecimal(4))), me.getOrgId(), line));
    }
}
