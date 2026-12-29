package tn.hydra.field;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * T353 (docs/modules/subcontract/sur-le-chantier.md SC5): the subcontractors of one day, apart from our people, one line each. Read by « Ce soir » and « Hier ».
 * unseen: the plan of the week named him that day, a sheet of that chantier exists, and nothing says that he came. Without a sheet nothing is said: nobody looked.
 */
@Component
public class OtherTeams {

    public record Team(String name, BigDecimal people, BigDecimal hours, int machines, boolean unseen) {}

    private record Seen(UUID project, Team team) {}

    private final JdbcTemplate jdbc;

    public OtherTeams(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** By chantier. The caller has already chosen the chantiers that this person sees. */
    public Map<UUID, List<Team>> on(UUID org, LocalDate day) {
        return jdbc.query("""
                with seen as (
                  select d.project_id, c.party_id, sum(l.quantity) filter (where r.kind = 'PEOPLE' and l.hours > 0) as people, sum(l.quantity * l.hours) filter (where r.kind = 'PEOPLE') as hours,
                         sum(l.quantity) filter (where r.kind = 'MACHINE' and l.hours > 0) as machines
                    from site_day d join site_day_line l on l.day_id = d.id join sub_contract c on c.id = l.contract_id join site_resource r on r.id = l.resource_id
                   where d.org_id = ? and d.day = ? group by d.project_id, c.party_id),
                planned as (
                  select distinct t.project_id, c.party_id from site_week_task t join sub_contract c on c.id = t.contract_id
                   where t.org_id = ? and t.week = ? and (t.days & ?) > 0 and exists (select 1 from site_day d where d.org_id = t.org_id and d.project_id = t.project_id and d.day = ?)
                     and not exists (select 1 from site_entry e join sub_contract k on k.id = e.contract_id where e.org_id = t.org_id and e.project_id = t.project_id and k.party_id = c.party_id
                                        and e.kind = 'WORK' and e.status <> 'REFUSED' and not e.cancels and (e.captured_at at time zone 'Africa/Tunis')::date = ?))
                select coalesce(s.project_id, p.project_id), y.name, coalesce(s.people, 0), coalesce(s.hours, 0), coalesce(s.machines, 0), s.party_id is null
                  from seen s full join planned p on p.project_id = s.project_id and p.party_id = s.party_id join party y on y.id = coalesce(s.party_id, p.party_id)
                 order by s.party_id is null, y.name
                """, (rs, n) -> new Seen(rs.getObject(1, UUID.class), new Team(rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getInt(5), rs.getBoolean(6))),
                org, Date.valueOf(day), org, Date.valueOf(day.minusDays(day.getDayOfWeek().getValue() - 1L)), 1 << day.getDayOfWeek().getValue() - 1, Date.valueOf(day), Date.valueOf(day))
                .stream().collect(Collectors.groupingBy(Seen::project, Collectors.mapping(Seen::team, Collectors.toList())));
    }
}
