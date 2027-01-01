package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.place.RockCostMath.Bit;
import tn.hydra.place.RockCostMath.Claim;
import tn.hydra.place.RockCostMath.Day;
import tn.hydra.place.RockCostMath.Machine;
import tn.hydra.place.RockCostMath.Side;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

/** T402 (docs/modules/line/cout-du-rocher.md CR1 to CR9): what the rock took, in days, metres, machine hours and fuel, beside the earth. It only reads what the site said; no amount, nothing shared out. */
@Service
public class RockCost {

    /** What was dug on no known day: deduced from the pipe, measured at the office, or a rock whose two ends were said on two days. */
    public record NoDay(BigDecimal rock, BigDecimal earth, BigDecimal unsaid) {}

    /** months: those with a day, the last one first. month null = all the chantier. noDay: of all the chantier, it has no month. */
    public record Page(List<String> months, String month, List<Side> sides, List<Day> days, NoDay noDay) {}

    private record Stretch(UUID line, String name, Bit bit, String where) {}

    private final JdbcTemplate jdbc;
    private final PlaceAccess access;
    private final Lines lines;

    public RockCost(JdbcTemplate jdbc, PlaceAccess access, Lines lines) {
        this.jdbc = jdbc;
        this.access = access;
        this.lines = lines;
    }

    @Transactional(readOnly = true)
    public Page of(AppUser me, UUID projectId, YearMonth month) {
        UUID site = access.site(me, projectId);
        Set<UUID> noDay = new HashSet<>(jdbc.queryForList("""
                select s.id from lin_seen s where s.org_id = ? and s.project_id = ? and s.cancelled_at is null
                   and (exists (select 1 from lin_ground g where g.seen_id = s.id and g.measured)
                        or exists (select 1 from lin_rock_mark k join lin_rock_mark b on b.id = k.begin_id where k.seen_id = s.id and (b.marked_at at time zone 'Africa/Tunis')::date <> (k.marked_at at time zone 'Africa/Tunis')::date))
                """, UUID.class, me.getOrgId(), site));
        List<Stretch> all = new ArrayList<>();
        for (Lines.Line l : lines.of(me, site)) {
            List<Claim> claims = new ArrayList<>();
            List<Grounds.Ground> grounds = new ArrayList<>();
            for (Lines.Step s : l.steps()) {
                if (!s.asksGround()) continue;
                for (Lines.Part p : s.parts()) claims.add(new Claim(p.from().doubleValue(), p.to().doubleValue(), p.implied() || !"SEEN".equals(p.state()) || noDay.contains(p.id()) ? null : p.day()));
                if (s.ground() != null) grounds.addAll(s.ground().pieces());
            }
            for (Bit b : RockCostMath.bits(claims, grounds)) all.add(new Stretch(l.id(), l.name(), b, Lines.stretch(l.points(), b.from(), b.to())));
        }
        Map<LocalDate, List<Stretch>> dug = all.stream().filter(s -> s.bit().day() != null).collect(Collectors.groupingBy(s -> s.bit().day(), TreeMap::new, Collectors.toList()));
        Map<LocalDate, List<Machine>> machines = machines(me.getOrgId(), site);
        Set<LocalDate> dates = new TreeSet<>(Comparator.reverseOrder());
        dates.addAll(dug.keySet());
        machines.forEach((d, its) -> { if (its.stream().anyMatch(m -> m.trench() && m.hours().signum() > 0)) dates.add(d); });      // digging all the day without a metre
        List<Day> days = dates.stream().map(d -> RockCostMath.day(d, dug.getOrDefault(d, List.of()).stream().map(s -> new RockCostMath.Dug(s.name(), s.where(), s.bit().kind(), LineMath.round(s.bit().to() - s.bit().from()))).toList(), machines.get(d))).toList();
        List<Day> shown = days.stream().filter(d -> month == null || YearMonth.from(d.day()).equals(month)).toList();
        List<Bit> lost = all.stream().map(Stretch::bit).filter(b -> b.day() == null).toList();
        return new Page(days.stream().map(d -> YearMonth.from(d.day()).toString()).distinct().toList(), month == null ? null : month.toString(), RockCostMath.sides(shown), shown,
                lost.isEmpty() ? null : new NoDay(metres(lost, Grounds.ROCK), metres(lost, Grounds.EARTH), metres(lost, null)));
    }

    private static BigDecimal metres(List<Bit> all, String kind) { return LineMath.round(all.stream().filter(b -> java.util.Objects.equals(b.kind(), kind)).mapToDouble(b -> b.to() - b.from()).sum()); }

    /**
     * The machines of every sheet, by day; a day with a sheet and no machine has an empty list, a day without a sheet has none. CR5: an article that the trenches of this chantier never had is another work:
     * shown, not counted. When no trench names an article, or the machine has none, HYDRA cannot know and counts it.
     */
    private Map<LocalDate, List<Machine>> machines(UUID org, UUID site) {
        Set<String> steps = lines.natures(org).entrySet().stream().filter(e -> Grounds.asked(e.getKey(), e.getValue())).map(Map.Entry::getKey).collect(Collectors.toSet());
        Set<UUID> articles = new HashSet<>();
        jdbc.query("""
                select distinct s.step, coalesce(e.article_id, e.asked_article_id) from lin_seen s join site_entry e on e.id = coalesce(s.entry_id, s.id)
                 where s.org_id = ? and s.project_id = ? and s.cancelled_at is null and s.implied_by is null and coalesce(e.article_id, e.asked_article_id) is not null and s.id not in (select hydra_seen_away(?))
                """, rs -> { if (steps.contains(rs.getString(1))) articles.add(rs.getObject(2, UUID.class)); }, org, site, org);
        Map<LocalDate, List<Machine>> out = new TreeMap<>();
        jdbc.query("""
                select d.day, r.name, l.quantity, l.quantity * l.hours, l.fuel_litres, l.idle_reason, l.article_id,
                       (select b.article_label from bordereau_article b where b.org_id = d.org_id and b.project_id = d.project_id and b.article_key = l.article_id::text limit 1)
                  from site_day d left join (site_day_line l join site_resource r on r.id = l.resource_id and r.kind = 'MACHINE') on l.day_id = d.id
                 where d.org_id = ? and d.project_id = ? order by d.day, r.name, l.position
                """, rs -> {
            List<Machine> its = out.computeIfAbsent(rs.getDate(1).toLocalDate(), k -> new ArrayList<>());
            if (rs.getString(2) == null) return;
            UUID article = rs.getObject(7, UUID.class);
            its.add(new Machine(rs.getString(2), whole(rs.getBigDecimal(3)), whole(rs.getBigDecimal(4)), whole(rs.getBigDecimal(5)), rs.getString(6), rs.getString(8), article == null || articles.isEmpty() || articles.contains(article),
                    article != null && articles.contains(article)));
        }, org, site);
        return out;
    }

    private static BigDecimal whole(BigDecimal v) { return v == null ? null : v.setScale(2, RoundingMode.HALF_UP); }

    /** One line for each day; what was not said is written, never 0. */
    public byte[] export(AppUser me, UUID projectId, YearMonth month) {
        List<Object[]> rows = of(me, projectId, month).days().stream().map(d -> new Object[] {d.day(), RockCostMath.WORDS.get(d.kind()), d.rock(), d.earth(), d.unsaid(), said(d.hours()), said(d.fuel()),
                d.noFuel() == 0 ? null : d.noFuel() + " engin(s) sans gasoil dit", d.dug().stream().map(s -> s.line() + " : " + s.where()).collect(Collectors.joining(" ; ")),
                d.machines().stream().map(m -> m.name() + (m.counted() ? "" : " (autre travail)")).collect(Collectors.joining(", "))}).toList();
        return ExcelTable.write("Coût du rocher", new String[] {"Jour", "Terrain", "Rocher (m)", "Terre (m)", "Terrain pas dit (m)", "Heures d'engins", "Gasoil (litres)", "À compléter", "Où", "Engins"}, rows);
    }

    private static Object said(BigDecimal v) { return v == null ? "pas dit" : v; }
}
