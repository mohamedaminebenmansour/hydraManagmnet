package tn.hydra.field.crew;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.field.OtherTeams;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T219 (docs/modules/field/pointage.md PT-17): the last working day, on each chantier that writes sheets. A chantier without a sheet comes first. */
@Service
public class CrewYesterday {

    /** written: a sheet of that day. people, hours: ours; teams: the subcontractors, one by one (T353). article, quantity, uom: the first quantity said that day; others: how many more. */
    public record Site(UUID projectId, String name, boolean written, BigDecimal people, BigDecimal hours, String article, BigDecimal quantity, String uom, long others, List<OtherTeams.Team> teams) {}

    /** total: the chantiers; missing: those without a sheet. sites: eight at most. */
    public record Yesterday(LocalDate day, long total, long missing, List<Site> sites) {}

    private static final int MAX = 8;

    private final JdbcTemplate jdbc;
    private final OtherTeams teams;

    public CrewYesterday(JdbcTemplate jdbc, OtherTeams teams) {
        this.jdbc = jdbc;
        this.teams = teams;
    }

    @Transactional(readOnly = true)
    public Yesterday read(AppUser me) { return read(me, LocalDate.now(ZoneId.of("Africa/Tunis"))); }

    Yesterday read(AppUser me, LocalDate today) {
        LocalDate day = lastWorked(today);
        Map<UUID, List<OtherTeams.Team>> his = teams.on(me.getOrgId(), day);
        List<Site> all = jdbc.query("""
                select p.id, p.name, exists (select 1 from site_day d where d.org_id = p.org_id and d.project_id = p.id and d.day = ?) as written, w.people, w.hours, q.article, q.quantity, q.uom, coalesce(q.n, 1) - 1
                  from project p
                  left join lateral (select coalesce(sum(l.quantity) filter (where l.hours > 0), 0) as people, coalesce(sum(l.quantity * l.hours), 0) as hours from site_day d join site_day_line l on l.day_id = d.id
                    join site_resource r on r.id = l.resource_id and r.kind = 'PEOPLE' and l.contract_id is null where d.org_id = p.org_id and d.project_id = p.id and d.day = ?) w on true
                  left join lateral (select l.label as article, sum(coalesce(e.done_quantity, e.quantity)) as quantity, coalesce(e.done_uom, e.uom) as uom, count(*) over () as n from site_entry e
                    cross join lateral (select coalesce(e.article_label, (select b.article_label from bordereau_article b where b.org_id = e.org_id and b.project_id = e.project_id and b.article_key = e.asked_article_id::text limit 1)) as label) l
                    where e.org_id = p.org_id and e.project_id = p.id and e.kind = 'WORK' and e.status <> 'REFUSED' and coalesce(e.done_quantity, e.quantity) is not null and l.label is not null
                      and e.captured_at >= ?::date::timestamp at time zone 'Africa/Tunis' and e.captured_at < (?::date + 1)::timestamp at time zone 'Africa/Tunis'
                      and not exists (select 1 from site_entry c where c.corrects_id = e.id and c.status <> 'REFUSED') and not e.cancels
                    group by l.label, coalesce(e.done_uom, e.uom) order by count(*) desc, l.label limit 1) q on true
                 where p.org_id = ? and p.status = 'ACTIF' and hydra_sees_project(p.id, ?, 'SITE_DAY_READ')
                   and exists (select 1 from site_day d where d.org_id = p.org_id and d.project_id = p.id and d.day <= ? and d.day >= ?)
                 order by written, p.name
                """, (rs, i) -> new Site(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getString(6), rs.getBigDecimal(7), rs.getString(8), rs.getLong(9), his.getOrDefault(rs.getObject(1, UUID.class), List.of())),
                Date.valueOf(day), Date.valueOf(day), Date.valueOf(day), Date.valueOf(day), me.getOrgId(), me.getId(), Date.valueOf(day), Date.valueOf(day.minusDays(30)));
        return new Yesterday(day, all.size(), all.stream().filter(s -> !s.written()).count(), all.stream().limit(MAX).toList());
    }

    /** On Monday, « hier » is Saturday. */
    static LocalDate lastWorked(LocalDate today) {
        LocalDate day = today.minusDays(1);
        return day.getDayOfWeek() == DayOfWeek.SUNDAY ? day.minusDays(1) : day;
    }
}
