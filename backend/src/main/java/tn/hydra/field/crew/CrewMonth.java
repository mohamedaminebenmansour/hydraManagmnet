package tn.hydra.field.crew;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T214 (docs/modules/field/pointage.md PT-1 to PT-4): « Pointage », the sheets of the day of one chantier read by month. It only reads: nothing is typed here.
 * A trade and a number of people; the people of a subcontractor are on their own rows. Never an amount.
 */
@Service
public class CrewMonth {

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    public record Site(UUID id, String name) {}

    /** missing: a working day already past, after the first sheet of the chantier, without any sheet. people: everybody that day. */
    public record Day(LocalDate day, long sheets, BigDecimal people, boolean missing) {}

    /** people: who worked. hours: people × hours. idle: people who came and did not work (rain, breakdown, waiting). */
    public record Cell(LocalDate day, BigDecimal people, BigDecimal hours, BigDecimal idle) {}

    /** team: the subcontractor, null = ours. personDays: the cells added up, a named half day counts for a half. */
    public record Row(String name, String team, List<Cell> cells, BigDecimal personDays, BigDecimal hours) {}

    /** total of the rows found; missing: days without a sheet. */
    public record Page(List<Site> sites, UUID projectId, String month, List<Day> days, List<Row> rows, BigDecimal personDays, BigDecimal hours, long missing) {}

    private final JdbcTemplate jdbc;

    public CrewMonth(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** who: OURS, TEAM or null for both. q: a part of the trade or of the subcontractor. projectId null: the chantier written last. */
    @Transactional(readOnly = true)
    public Page page(AppUser me, UUID projectId, LocalDate month, String who, String q) {
        List<Site> sites = sites(me);
        UUID site = site(me, projectId, sites);
        String name = month.toString().substring(0, 7);
        if (site == null) return new Page(sites, null, name, List.of(), List.of(), BigDecimal.ZERO, BigDecimal.ZERO, 0);
        List<Day> days = days(me.getOrgId(), site, month, LocalDate.now(TUNIS));
        String asked = q == null ? "" : q.trim().toLowerCase(java.util.Locale.ROOT);
        List<Row> rows = rows(me.getOrgId(), site, month).stream()
                .filter(r -> who == null || who.isBlank() || "TEAM".equals(who) == (r.team() != null))
                .filter(r -> (r.name() + " " + (r.team() == null ? "" : r.team())).toLowerCase(java.util.Locale.ROOT).contains(asked)).toList();
        return new Page(sites, site, name, days, rows, sum(rows, true), sum(rows, false), days.stream().filter(Day::missing).count());
    }

    List<Site> sites(AppUser me) {
        return jdbc.query("""
                select p.id, p.name from project p join (select project_id, max(day) as last from site_day where org_id = ? group by project_id) d on d.project_id = p.id
                 where p.org_id = ? and hydra_sees_project(p.id, ?, 'SITE_DAY_READ') order by d.last desc, p.name
                """, (rs, i) -> new Site(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), me.getOrgId(), me.getId());
    }

    UUID site(AppUser me, UUID projectId, List<Site> sites) {
        if (projectId == null) return sites.isEmpty() ? null : sites.getFirst().id();
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from project p where p.id = ? and p.org_id = ? and hydra_sees_project(p.id, ?, 'SITE_DAY_READ'))",
                Boolean.class, projectId, me.getOrgId(), me.getId()))) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        return projectId;
    }

    /** PT-3: Sunday is not a working day; before the first sheet nobody was asked to write. */
    List<Day> days(UUID org, UUID project, LocalDate month, LocalDate today) {
        LocalDate from = jdbc.queryForObject("select min(day) from site_day where org_id = ? and project_id = ?", LocalDate.class, org, project);
        Map<LocalDate, Day> written = new LinkedHashMap<>();
        jdbc.query("""
                select d.day, count(distinct d.id), coalesce(sum(l.quantity) filter (where r.kind = 'PEOPLE' and l.hours > 0), 0)
                  from site_day d left join site_day_line l on l.day_id = d.id left join site_resource r on r.id = l.resource_id
                 where d.org_id = ? and d.project_id = ? and d.day >= ? and d.day < ? group by d.day
                """, rs -> { LocalDate day = rs.getObject(1, LocalDate.class); written.put(day, new Day(day, rs.getLong(2), rs.getBigDecimal(3), false)); },
                org, project, Date.valueOf(month), Date.valueOf(month.plusMonths(1)));
        return month.datesUntil(month.plusMonths(1)).map(d -> written.getOrDefault(d, new Day(d, 0, BigDecimal.ZERO,
                from != null && !d.isBefore(from) && d.isBefore(today) && d.getDayOfWeek() != DayOfWeek.SUNDAY))).toList();
    }

    private List<Row> rows(UUID org, UUID project, LocalDate month) {
        record Key(String name, String team) {}
        Map<Key, List<Cell>> all = new LinkedHashMap<>();
        jdbc.query("""
                select r.name, t.name, d.day, coalesce(sum(l.quantity) filter (where l.hours > 0), 0), sum(l.quantity * l.hours), coalesce(sum(l.quantity) filter (where l.hours = 0), 0)
                  from site_day_line l join site_day d on d.id = l.day_id join site_resource r on r.id = l.resource_id
                  left join sub_contract c on c.id = l.contract_id left join party t on t.id = c.party_id
                 where l.org_id = ? and d.project_id = ? and d.day >= ? and d.day < ? and r.kind = 'PEOPLE'
                 group by r.name, t.name, d.day order by t.name nulls first, r.name, d.day
                """, rs -> {
            all.computeIfAbsent(new Key(rs.getString(1), rs.getString(2)), k -> new ArrayList<>())
                    .add(new Cell(rs.getObject(3, LocalDate.class), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6)));
        }, org, project, Date.valueOf(month), Date.valueOf(month.plusMonths(1)));
        Map<String, BigDecimal> halves = new HashMap<>();   // PT-14: somebody named who came half a day is half a day here too
        jdbc.query("select r.name, count(*) * 0.5 from site_day_worker x join site_day d on d.id = x.day_id join site_resource r on r.id = x.resource_id where x.org_id = ? and d.project_id = ? and d.day >= ? and d.day < ? and x.mark = 'HALF' and x.hours > 0 group by r.name",
                rs -> { halves.put(rs.getString(1), rs.getBigDecimal(2)); }, org, project, Date.valueOf(month), Date.valueOf(month.plusMonths(1)));
        return all.entrySet().stream().map(e -> new Row(e.getKey().name(), e.getKey().team(), e.getValue(),
                e.getValue().stream().map(Cell::people).reduce(BigDecimal.ZERO, BigDecimal::add).subtract(e.getKey().team() == null ? halves.getOrDefault(e.getKey().name(), BigDecimal.ZERO) : BigDecimal.ZERO), e.getValue().stream().map(Cell::hours).reduce(BigDecimal.ZERO, BigDecimal::add))).toList();
    }

    private static BigDecimal sum(List<Row> rows, boolean people) {
        return rows.stream().map(r -> people ? r.personDays() : r.hours()).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** One column per day of the month, as in the notebook of the chantier. */
    public byte[] export(AppUser me, UUID projectId, LocalDate month, String who, String q) {
        Page p = page(me, projectId, month, who, q);
        int days = month.lengthOfMonth();
        String[] head = new String[days + 4];
        head[0] = "Métier";
        head[1] = "Sous-traitant";
        for (int i = 1; i <= days; i++) head[i + 1] = String.valueOf(i);
        head[days + 2] = "Journées";
        head[days + 3] = "Heures";
        List<Object[]> rows = new ArrayList<>();
        for (Row r : p.rows()) {
            Object[] line = new Object[days + 4];
            line[0] = r.name();
            line[1] = r.team();
            r.cells().forEach(c -> { if (c.people().signum() > 0) line[c.day().getDayOfMonth() + 1] = c.people(); });
            line[days + 2] = r.personDays();
            line[days + 3] = r.hours();
            rows.add(line);
        }
        Object[] total = new Object[days + 4];
        total[0] = "Total";
        total[days + 2] = p.personDays();
        total[days + 3] = p.hours();
        rows.add(total);
        String[] missing = p.days().stream().filter(Day::missing).map(d -> String.valueOf(d.day().getDayOfMonth())).toArray(String[]::new);
        if (missing.length > 0) { Object[] say = new Object[days + 4]; say[0] = "Jours sans fiche : " + String.join(", ", Arrays.asList(missing)); rows.add(say); }
        return ExcelTable.write("Pointage", head, rows);
    }
}
