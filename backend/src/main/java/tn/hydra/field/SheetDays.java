package tn.hydra.field;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/** T377 (docs/modules/field/rapport-du-mois.md RM14): what the sheets of the day say, day by day: the hours, the rain and the other conditions, what was broken or waited. No right here: the caller asks first. */
@Component
public class SheetDays {

    public record Day(LocalDate day, BigDecimal peopleHours, BigDecimal machineHours) {}

    /** family: WEATHER, WATER, GROUND… ; days: the days of this period where a sheet says it. */
    public record Condition(String family, String label, List<LocalDate> days) {}

    /** Somebody or something that was there and did not work. reason: « En panne », « En attente », « Pluie ». */
    public record Idle(String kind, String name, String reason, List<LocalDate> days) {}

    public record Said(List<Day> days, List<Condition> conditions, List<Idle> idle) {}

    private static final String WHICH = " where d.org_id = ? and d.project_id = ? and d.day between ? and ? ";

    private final JdbcTemplate jdbc;

    public SheetDays(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public Said of(AppUser me, UUID projectId, ReportPeriod period) {
        Object[] args = {me.getOrgId(), projectId, Date.valueOf(period.from()), Date.valueOf(period.to())};
        List<Day> days = jdbc.query("select d.day, coalesce(sum(l.quantity * l.hours) filter (where r.kind = 'PEOPLE'), 0), coalesce(sum(l.quantity * l.hours) filter (where r.kind = 'MACHINE'), 0)"
                + " from site_day d left join site_day_line l on l.day_id = d.id left join site_resource r on r.id = l.resource_id" + WHICH + "group by d.day order by d.day",
                (rs, i) -> new Day(rs.getDate(1).toLocalDate(), rs.getBigDecimal(2), rs.getBigDecimal(3)), args);
        List<Condition> conditions = jdbc.query("select c.family, c.label, array_agg(distinct d.day order by d.day) from site_day d join site_day_condition x on x.day_id = d.id join site_condition c on c.id = x.condition_id" + WHICH
                + "group by c.family, c.label order by c.family = 'WEATHER' desc, c.family = 'WATER' desc, c.family, count(distinct d.day) desc, c.label", (rs, i) -> new Condition(rs.getString(1), rs.getString(2), days(rs.getArray(3).getArray())), args);
        List<Idle> idle = jdbc.query("""
                select r.kind, r.name || case when l.contract_id is not null then ' (sous-traitant)' else '' end, l.idle_reason, array_agg(distinct d.day order by d.day)
                  from site_day d join site_day_line l on l.day_id = d.id join site_resource r on r.id = l.resource_id
                """ + WHICH + "and l.idle_reason is not null group by 1, 2, 3 order by 1, count(distinct d.day) desc, 2, 3",
                (rs, i) -> new Idle(rs.getString(1), rs.getString(2), SiteDayQuery.IDLE.getOrDefault(rs.getString(3), rs.getString(3)), days(rs.getArray(4).getArray())), args);
        return new Said(days, conditions, idle);
    }

    private static List<LocalDate> days(Object array) { return Stream.of((Object[]) array).map(d -> ((Date) d).toLocalDate()).toList(); }
}
