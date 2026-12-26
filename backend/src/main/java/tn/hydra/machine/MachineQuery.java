package tn.hydra.machine;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.WorkPictures;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** T171 (docs/modules/field/engins.md): the machines, the stopped ones first, and the year of one machine. Read from the sheets and the papers, never stored. */
@Service
public class MachineQuery {

    public record Site(UUID id, String name) {}

    /** days: from the first day to the repair, or to today. seen false: on a chantier this person does not see, nothing more is said. */
    public record Breakdown(UUID id, UUID projectId, String site, LocalDate from, String what, boolean photo, String by, String missing, LocalDate repairedOn, String repair, String repairedBy, int days,
                            boolean seen, boolean mayRepair) {}

    /** noted: the last sheet says « panne » and nobody declared it (EN3). hours: this year, on the chantiers this person sees. */
    public record Row(UUID id, String name, String origin, String supplier, String site, LocalDate lastDay, BigDecimal hours, Breakdown down, LocalDate noted, UUID notedSite, BigDecimal litresPerHour) {}

    public record Page(List<Row> machines, List<Site> sites, boolean mayRepair) {}

    /** drivers: the trades that drive, on the same sheet; null = not written. */
    public record Day(LocalDate day, UUID projectId, String site, BigDecimal hours, String idle, BigDecimal litres, String drivers, String lentTo) {}

    public record Paper(String kind, UUID id, String reference, LocalDate day, String supplier, String what, BigDecimal hours, BigDecimal amount) {}

    /** cost: what the papers say. calculated: hours × the cost of an hour, beside it, never added (EN7); null when an hour has no cost. hidden: papers of chantiers this person does not see. */
    public record Money(BigDecimal cost, BigDecimal rent, BigDecimal repair, BigDecimal fuel, BigDecimal other, BigDecimal calculated, BigDecimal unpriced, List<Paper> papers, int hidden) {}

    public record One(Row machine, int year, BigDecimal litres, BigDecimal lent, int daysWorked, int daysDown, List<Breakdown> breakdowns, List<Day> days, Money money, List<Site> sites) {}

    private final JdbcTemplate jdbc;

    public MachineQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** VI-6: a sheet has many lines and a company many sheets, so the right is asked once per chantier. */
    private static final String ROWS = """
            with mine as materialized (select p.id from project p where p.org_id = ? and hydra_sees_project(p.id, ?, 'MACHINE_READ'))
            select r.id, r.name, r.origin, s.name, last.site, last.day, last.idle, last.project_id,
                   coalesce((select sum(l.quantity * l.hours) from site_day_line l join site_day d on d.id = l.day_id
                              where l.org_id = r.org_id and l.resource_id = r.id and d.day >= ? and d.day <= ? and d.project_id in (select id from mine)), 0) as hours,
                   (select max(b.repaired_on) from machine_breakdown b where b.resource_id = r.id) as repaired, r.litres_per_hour
              from site_resource r left join party s on s.id = r.supplier_id
              left join lateral (select p.name as site, d.day, l.idle_reason as idle, d.project_id from site_day_line l join site_day d on d.id = l.day_id join project p on p.id = d.project_id
                                  where l.org_id = r.org_id and l.resource_id = r.id and d.project_id in (select id from mine) order by d.day desc, d.id, l.position limit 1) last on true
             where r.org_id = ? and r.kind = 'MACHINE' and (? or r.archived_at is null) and (?::uuid is null or r.id = ?)
             order by lower(r.name)
            """;

    private static final String BREAKDOWNS = """
            with may as materialized (select p.id, hydra_sees_project(p.id, ?, 'MACHINE_READ') as read, hydra_sees_project(p.id, ?, 'MACHINE_REPAIR') and hydra_has_permission(?, 'MACHINE_REPAIR') as repair from project p where p.org_id = ?)
            select b.id, b.project_id, p.name, b.started_on, b.what, b.document_id is not null, coalesce(u.full_name, u.email), b.missing, b.repaired_on, b.repair, coalesce(v.full_name, v.email),
                   coalesce(b.repaired_on, ?) - b.started_on, may.read, b.repaired_on is null and may.repair, b.resource_id
              from machine_breakdown b join project p on p.id = b.project_id join may on may.id = p.id join app_user u on u.id = b.reported_by left join app_user v on v.id = b.repaired_by
             where b.org_id = ? and (?::uuid is null and b.repaired_on is null or b.resource_id = ?) order by b.started_on desc, b.reported_at desc limit 500
            """;

    private record Held(UUID machine, Breakdown b) {}

    @Transactional(readOnly = true)
    public Page page(AppUser me) {
        LocalDate today = LocalDate.now(Breakdowns.TUNIS);
        List<Held> open = breakdowns(me, null, today);
        List<Row> rows = rows(me, null, today.withDayOfYear(1), today, open);
        // The oldest stop first, then what the sheets say, then the others by name.
        List<Row> sorted = rows.stream().sorted((a, b) -> rank(a) != rank(b) ? rank(a) - rank(b) : rank(a) == 0 ? a.down().from().compareTo(b.down().from()) : 0).toList();
        return new Page(sorted, sites(me), mayRepair(me));
    }

    /** On one chantier at least, and with this right: a member sees the chantier whatever the right. */
    private boolean mayRepair(AppUser me) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from project p where p.org_id = ? and hydra_sees_project(p.id, ?, 'MACHINE_REPAIR')) and hydra_has_permission(?, 'MACHINE_REPAIR')", Boolean.class, me.getOrgId(), me.getId(), me.getId()));
    }

    private static int rank(Row r) { return r.down() != null ? 0 : r.noted() != null ? 1 : 2; }

    @Transactional(readOnly = true)
    public One one(AppUser me, UUID id, Integer asked, boolean costReader) {
        LocalDate today = LocalDate.now(Breakdowns.TUNIS);
        int year = asked == null ? today.getYear() : Math.clamp(asked, 2000, today.getYear());
        LocalDate first = LocalDate.of(year, 1, 1), last = LocalDate.of(year, 12, 31);
        List<Held> all = breakdowns(me, id, today);
        Row row = rows(me, id, first, last, all.stream().filter(h -> h.b().repairedOn() == null).toList()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("MACHINE_NOT_FOUND", "Engin introuvable."));
        List<Breakdown> seen = all.stream().map(Held::b).filter(Breakdown::seen).filter(b -> !b.from().isAfter(last) && (b.repairedOn() == null || !b.repairedOn().isBefore(first))).toList();
        int down = seen.stream().mapToInt(b -> {
            LocalDate from = b.from().isBefore(first) ? first : b.from(), to = b.repairedOn() == null ? today : b.repairedOn(), end = to.isAfter(last) ? last.plusDays(1) : to;
            return (int) Math.max(0, end.toEpochDay() - from.toEpochDay());
        }).sum();
        List<Day> days = days(me, id, first, last);
        record Sums(BigDecimal litres, BigDecimal lent, int worked, BigDecimal calculated, BigDecimal unpriced) {}
        Sums s = jdbc.queryForObject("""
                select coalesce(sum(x.fuel_litres), 0), coalesce(sum(x.hours) filter (where x.lent), 0), count(distinct x.day) filter (where x.hours > 0),
                       case when count(*) filter (where x.rate is null and x.hours > 0) = 0 then coalesce(sum(x.hours * x.rate), 0) end, coalesce(sum(x.hours) filter (where x.rate is null), 0)
                  from (select l.fuel_litres, l.quantity * l.hours as hours, d.day, l.lent_contract_id is not null as lent, hydra_hour_cost(l.org_id, l.resource_id, d.day) as rate
                          from site_day_line l join site_day d on d.id = l.day_id
                         where l.org_id = ? and l.resource_id = ? and l.contract_id is null and d.day between ? and ? and hydra_sees_project(d.project_id, ?, 'MACHINE_READ')) x
                """, (rs, i) -> new Sums(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getInt(3), rs.getBigDecimal(4), rs.getBigDecimal(5)), me.getOrgId(), id, Date.valueOf(first), Date.valueOf(last), me.getId());
        return new One(row, year, s.litres(), s.lent(), s.worked(), down, seen, days, costReader ? money(me, id, first, last, s.calculated(), s.unpriced()) : null, sites(me));
    }

    private Money money(AppUser me, UUID id, LocalDate first, LocalDate last, BigDecimal calculated, BigDecimal unpriced) {
        record Found(Paper p, boolean seen) {}
        // cost_document counts each expense once; a part never goes over its paper.
        List<Found> all = jdbc.query("""
                select d.kind, d.id, d.reference, d.doc_date, s.name, m.what, m.hours, round(least(coalesce(m.amount, d.cost), d.cost), 3), hydra_sees_project(d.project_id, ?, 'COST_READ')
                  from machine_paper m join cost_document d on d.org_id = m.org_id and d.id = coalesce(m.facture_id, m.movement_id) and d.kind = case when m.facture_id is null then 'MOVEMENT' else 'FACTURE' end
                  left join party s on s.id = d.party_id
                 where m.org_id = ? and m.resource_id = ? and d.doc_date between ? and ? order by d.doc_date desc, d.reference
                """, (rs, i) -> new Found(new Paper(rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, LocalDate.class), rs.getString(5), rs.getString(6), rs.getBigDecimal(7),
                rs.getBigDecimal(8)), rs.getBoolean(9)), me.getId(), me.getOrgId(), id, Date.valueOf(first), Date.valueOf(last));
        List<Paper> papers = all.stream().filter(Found::seen).map(Found::p).toList();
        return new Money(sum(papers, null), sum(papers, "RENT"), sum(papers, "REPAIR"), sum(papers, "FUEL"), sum(papers, "OTHER"), calculated == null ? null : calculated.setScale(3, RoundingMode.HALF_UP),
                unpriced, papers, all.size() - papers.size());
    }

    private static BigDecimal sum(List<Paper> papers, String what) {
        return papers.stream().filter(p -> what == null || what.equals(p.what())).map(Paper::amount).reduce(BigDecimal.ZERO.setScale(3), BigDecimal::add);
    }

    private List<Row> rows(AppUser me, UUID id, LocalDate first, LocalDate last, List<Held> open) {
        return jdbc.query(ROWS, (rs, i) -> {
            UUID machine = rs.getObject(1, UUID.class);
            Breakdown down = open.stream().filter(h -> h.machine().equals(machine)).map(Held::b).findFirst().orElse(null);
            LocalDate day = rs.getObject(6, LocalDate.class), repaired = rs.getObject(10, LocalDate.class);
            boolean noted = down == null && "BREAKDOWN".equals(rs.getString(7)) && (repaired == null || day.isAfter(repaired));
            return new Row(machine, rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), day, rs.getBigDecimal(9), down, noted ? day : null, noted ? rs.getObject(8, UUID.class) : null, rs.getBigDecimal(11));
        }, me.getOrgId(), me.getId(), Date.valueOf(first), Date.valueOf(last), me.getOrgId(), id != null, id, id);
    }

    private List<Held> breakdowns(AppUser me, UUID machine, LocalDate today) {
        return jdbc.query(BREAKDOWNS, (rs, i) -> {
            boolean seen = rs.getBoolean(13);
            return new Held(rs.getObject(15, UUID.class), new Breakdown(rs.getObject(1, UUID.class), seen ? rs.getObject(2, UUID.class) : null, seen ? rs.getString(3) : null, rs.getObject(4, LocalDate.class),
                    seen ? rs.getString(5) : null, seen && rs.getBoolean(6), seen ? rs.getString(7) : null, seen ? rs.getString(8) : null, rs.getObject(9, LocalDate.class), seen ? rs.getString(10) : null,
                    seen ? rs.getString(11) : null, Math.max(0, rs.getInt(12)), seen, rs.getBoolean(14)));
        }, me.getId(), me.getId(), me.getId(), me.getOrgId(), Date.valueOf(today), me.getOrgId(), machine, machine);
    }

    /** The last 60 sheets of the year. */
    private List<Day> days(AppUser me, UUID id, LocalDate first, LocalDate last) {
        return jdbc.query("""
                select d.day, d.project_id, p.name, l.quantity * l.hours, l.idle_reason, l.fuel_litres,
                       (select string_agg(r.name || '|' || coalesce(r.picture, ''), '#' order by r.name) from (select distinct q.name, q.picture from site_day_line x join site_resource q on q.id = x.resource_id
                         where x.day_id = d.id and q.kind = 'PEOPLE' and x.contract_id is not distinct from l.contract_id) r), c.reference
                  from site_day_line l join site_day d on d.id = l.day_id join project p on p.id = d.project_id left join sub_contract c on c.id = l.lent_contract_id
                 where l.org_id = ? and l.resource_id = ? and d.day between ? and ? and hydra_sees_project(d.project_id, ?, 'MACHINE_READ') order by d.day desc, l.position limit 60
                """, MachineQuery::day, me.getOrgId(), id, Date.valueOf(first), Date.valueOf(last), me.getId());
    }

    private static Day day(ResultSet rs, int i) throws SQLException {
        String people = rs.getString(7);
        List<String> drivers = people == null ? List.of() : java.util.Arrays.stream(people.split("#")).filter(p -> {
            String name = p.substring(0, p.lastIndexOf('|')), picture = p.substring(p.lastIndexOf('|') + 1);
            WorkPictures.Trade rule = WorkPictures.trade(name);
            return List.of("driver", "digger").contains(!picture.isEmpty() ? picture : rule == null ? "" : rule.picture());
        }).map(p -> p.substring(0, p.lastIndexOf('|'))).toList();
        return new Day(rs.getObject(1, LocalDate.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBigDecimal(4), rs.getString(5), rs.getBigDecimal(6), drivers.isEmpty() ? null : String.join(", ", drivers),
                rs.getString(8));
    }

    private List<Site> sites(AppUser me) {
        return jdbc.query("select p.id, p.name from project p where p.org_id = ? and p.status = 'ACTIF' and hydra_sees_project(p.id, ?, 'MACHINE_READ') order by p.kind = 'SIEGE', p.name",
                (rs, i) -> new Site(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), me.getId());
    }

    /** The home page of who repairs. */
    public record Todo(long count, LocalDate oldest, UUID target) {}

    @Transactional(readOnly = true)
    public Todo todo(AppUser me) {
        return jdbc.queryForObject("""
                select count(*), min(started_on), case when count(*) = 1 then min(resource_id::text) end from machine_breakdown
                 where org_id = ? and repaired_on is null and hydra_sees_project(project_id, ?, 'MACHINE_REPAIR')
                """, (rs, i) -> new Todo(rs.getLong(1), rs.getObject(2, LocalDate.class), rs.getString(3) == null ? null : UUID.fromString(rs.getString(3))), me.getOrgId(), me.getId());
    }
}
