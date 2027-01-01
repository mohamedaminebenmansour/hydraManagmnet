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
    private final RockPieces rockPieces;

    public LineAlerts(JdbcTemplate jdbc, Lines lines, RockPieces rockPieces) {
        this.rockPieces = rockPieces;
        this.jdbc = jdbc;
        this.lines = lines;
    }

    /** sites: those this person sees. */
    Map<UUID, List<Evening.Alert>> of(AppUser me, Set<UUID> sites, LocalDate today, SiteMap.Setting set) {
        List<Said> said = jdbc.query("""
                select s.project_id, s.line_id, l.name, s.step, s.from_pk, s.to_pk, s.seen_on, s.why from lin_seen s join lin_line l on l.id = s.line_id and l.archived_at is null
                 where s.org_id = ? and s.cancelled_at is null and s.id not in (select hydra_seen_away(?))
                union all select e.project_id, m.line_id, l.name, m.step, m.from_pk, m.to_pk, (e.captured_at at time zone 'Africa/Tunis')::date, null from lin_measure m join site_entry e on e.id = m.entry_id join lin_line l on l.id = m.line_id and l.archived_at is null
                 where m.org_id = ? and e.status <> 'REFUSED' and not hydra_entry_cancelled(e.id)
                """, (rs, i) -> new Said(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                new Lines.Part(null, "SEEN", rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getDate(7).toLocalDate(), null, null, false, false, false, rs.getString(8))), me.getOrgId(), me.getOrgId(), me.getOrgId())
                .stream().filter(s -> sites.contains(s.site())).toList();
        Map<UUID, List<Evening.Alert>> out = new HashMap<>();
        pieces(me, sites, out);
        Map<UUID, List<Point>> points = new HashMap<>();
        rocks(me, sites, today, points, out);
        toSign(me, said, points, out, sites, today);
        if (said.isEmpty()) return out;                                                      // no work said: nothing left behind, nothing that comes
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

    /** SQ11: on a piece, the work is there or the level under has started. The same rule as {@link SpecialPlaces#arrival(List, Pieces.Piece)}, asked for all the chantiers at once. */
    private void pieces(AppUser me, Set<UUID> sites, Map<UUID, List<Evening.Alert>> out) {
        jdbc.query("""
                select * from (select s.project_id, s.piece_id, s.kind, o.name || ' — ' || i.label as name, (select count(*) from lin_special_need n where n.special_id = s.id and n.ready_at is null) as missing,
                              exists (select 1 from pce_step x where x.piece_id = i.id and x.cancelled_at is null and x.id not in (select hydra_step_away(?))) as there, u.level is null or exists (select 1 from pce_piece j join pce_step x on x.piece_id = j.id and x.cancelled_at is null and x.id not in (select hydra_step_away(?))
                                where j.plan_id = i.plan_id and j.level = u.level) as soon, s.created_at
                         from lin_special s join pce_piece i on i.id = s.piece_id join pce_plan p on p.id = i.plan_id join ouvrage o on o.id = p.ouvrage_id
                         left join lateral (select max(j.level) as level from pce_piece j where j.plan_id = i.plan_id and j.level < i.level) u on true
                        where s.org_id = ? and s.archived_at is null) q where missing > 0 and (there or soon) order by created_at
                """, rs -> {
            UUID site = rs.getObject(1, UUID.class);
            int missing = rs.getInt(5);
            boolean there = rs.getBoolean(6);
            if (sites.contains(site)) out.computeIfAbsent(site, k -> new ArrayList<>()).add(new Evening.Alert("SPECIAL", rs.getObject(2, UUID.class), rs.getString(3) + ", " + rs.getString(4) + " : " + missing + (missing > 1 ? " choses à préparer" : " chose à préparer"),
                    there ? Integer.valueOf(0) : null, there));
        }, me.getOrgId(), me.getOrgId(), me.getOrgId());
    }

    /** T398: a rock begun before today and not ended, or an end that finds no beginning: nothing is counted before somebody says it. */
    private void rocks(AppUser me, Set<UUID> sites, LocalDate today, Map<UUID, List<Point>> points, Map<UUID, List<Evening.Alert>> out) {
        record Mark(UUID site, UUID line, String name, boolean begins, double pk, LocalDate day) {}
        jdbc.query("""
                select k.project_id, k.line_id, l.name, k.side = 'BEGIN', k.pk, (k.marked_at at time zone 'Africa/Tunis')::date from lin_rock_mark k join lin_line l on l.id = k.line_id and l.archived_at is null join site_entry e on e.id = k.entry_id
                 where k.org_id = ? and k.cancelled_at is null and """ + Rocks.ALONE + """
                 order by k.marked_at
                """, (rs, i) -> new Mark(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBoolean(4), rs.getDouble(5), rs.getDate(6).toLocalDate()), me.getOrgId()).stream()
                .filter(k -> sites.contains(k.site()) && k.day().isBefore(today)).forEach(k -> out.computeIfAbsent(k.site(), s -> new ArrayList<>()).add(new Evening.Alert("ROCK", k.line(), (k.begins() ? "Rocher commencé, " : "Fin du rocher sans début, ") + k.name() + " "
                        + Rocks.spot(points(points, me, k.line()), k.pk()) + (k.begins() ? " : dites où il finit" : " : dites où il commence"), SpecialPlaces.days(k.day(), today), false)));
    }

    /** T400 (RC15): rock said and not measured, then rock measured and not signed, from the same day: the pipe may come tomorrow. One sentence for a chantier. late: something is already over it. */
    private void toSign(AppUser me, List<Said> work, Map<UUID, List<Point>> points, Map<UUID, List<Evening.Alert>> out, Set<UUID> sites, LocalDate today) {
        List<RockPieces.Row> rows = rockPieces.rows(me.getOrgId(), null).stream().filter(r -> sites.contains(r.site())).toList();
        if (rows.isEmpty()) return;
        List<String> steps = new ArrayList<>(lines.natures(me.getOrgId()).entrySet().stream().map(e -> Grounds.asked(e.getKey(), e.getValue()) ? "" : e.getValue() == Nature.PROOF ? "-" : e.getKey()).toList());
        Set<String> hides = steps.contains("") ? Set.copyOf(steps.subList(steps.indexOf(""), steps.size()).stream().filter(s -> s.length() > 1).distinct().toList()) : Set.of();
        rows.stream().collect(Collectors.groupingBy(RockPieces.Row::site)).forEach((site, its) -> {
            List<RockPieces.Cut> cuts = its.stream().collect(Collectors.groupingBy(RockPieces.Row::line, java.util.LinkedHashMap::new, Collectors.toList())).values().stream().flatMap(l -> RockPieces.cuts(l).stream()).toList();
            for (String state : List.of(RockPieces.SAID, RockPieces.MEASURED)) {
                List<RockPieces.Cut> wait = cuts.stream().filter(c -> c.row().state().equals(state)).toList();
                if (wait.isEmpty()) continue;
                double metres = LineMath.round(wait.stream().mapToDouble(c -> c.span().to() - c.span().from()).sum()).doubleValue(), covered = wait.stream().mapToDouble(c -> LineMath.length(work.stream().filter(s -> s.line().equals(c.row().line()) && hides.contains(s.step()))
                        .map(s -> new Span(Math.max(s.part().from().doubleValue(), c.span().from()), Math.min(s.part().to().doubleValue(), c.span().to()))).filter(s -> s.to() - s.from() >= 0.01).toList())).sum();
                RockPieces.Cut first = wait.getFirst();
                LocalDate since = wait.stream().map(c -> c.row().day()).min(LocalDate::compareTo).orElse(today);
                out.computeIfAbsent(site, k -> new ArrayList<>()).add(new Evening.Alert("ROCK", first.row().line(), (state.equals(RockPieces.SAID) ? "Rocher à mesurer : " : "Rocher à faire signer : ") + Math.max(1, Math.round(metres)) + " m, "
                        + work.stream().filter(s -> s.line().equals(first.row().line())).findFirst().map(s -> s.name() + " ").orElse("") + Lines.stretch(points(points, me, first.row().line()), first.span().from(), first.span().to()) + (wait.size() > 1 ? " et " + (wait.size() - 1) + (wait.size() > 2 ? " autres" : " autre") : "")
                        + (covered >= 0.01 ? ", déjà couvert sur " + Math.max(1, Math.round(covered)) + " m" : ""), SpecialPlaces.days(since, today), covered >= 0.01));
            }
        });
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
