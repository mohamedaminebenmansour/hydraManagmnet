package tn.hydra.field.crew;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.UUID;

/** T218 (docs/modules/field/pointage.md PT-16): somebody read the sheets of a week and agrees. It closes nothing; what was changed after is said. */
@Service
public class CrewWeeks {

    /** changed: days whose sheet was written or changed after the check. missing: days without a sheet. mayCheck: this person, now. */
    public record Week(LocalDate from, LocalDate to, long sheets, long missing, String checkedBy, OffsetDateTime checkedAt, List<LocalDate> changed, boolean mayCheck) {}

    public record Check(UUID projectId, LocalDate week) {}

    private final JdbcTemplate jdbc;
    private final CrewMonth months;
    private final EventLogService audit;

    public CrewWeeks(JdbcTemplate jdbc, CrewMonth months, EventLogService audit) {
        this.jdbc = jdbc;
        this.months = months;
        this.audit = audit;
    }

    /** The weeks that touch this month and have something to read, the newest first. */
    @Transactional(readOnly = true)
    public List<Week> weeks(AppUser me, UUID projectId, LocalDate month) {
        UUID site = months.site(me, projectId, months.sites(me));
        if (site == null) return List.of();
        LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis")), monday = month.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        boolean right = checks(me, site);
        List<CrewMonth.Day> days = new java.util.ArrayList<>(months.days(me.getOrgId(), site, month.minusMonths(1), today));
        days.addAll(months.days(me.getOrgId(), site, month, today));
        days.addAll(months.days(me.getOrgId(), site, month.plusMonths(1), today));
        return monday.datesUntil(month.plusMonths(1), java.time.Period.ofWeeks(1)).map(from -> week(me.getOrgId(), site, from, days, right && !today.isBefore(from.plusDays(5))))
                .filter(w -> w.sheets() + w.missing() > 0).sorted((a, b) -> b.from().compareTo(a.from())).toList();
    }

    private Week week(UUID org, UUID site, LocalDate from, List<CrewMonth.Day> days, boolean may) {
        LocalDate to = from.plusDays(6);
        List<CrewMonth.Day> mine = days.stream().filter(d -> !d.day().isBefore(from) && !d.day().isAfter(to)).toList();
        record Done(String by, OffsetDateTime at) {}
        Done done = jdbc.query("select coalesce(u.full_name, u.email), c.checked_at from crew_week_check c join app_user u on u.id = c.checked_by where c.org_id = ? and c.project_id = ? and c.week = ?",
                (rs, i) -> new Done(rs.getString(1), rs.getObject(2, OffsetDateTime.class)), org, site, Date.valueOf(from)).stream().findFirst().orElse(null);
        List<LocalDate> changed = done == null ? List.of() : jdbc.queryForList("select distinct day from site_day where org_id = ? and project_id = ? and day between ? and ? and coalesce(updated_at, created_at) > ? order by day",
                LocalDate.class, org, site, Date.valueOf(from), Date.valueOf(to), done.at());
        return new Week(from, to, mine.stream().filter(d -> d.sheets() > 0).count(), mine.stream().filter(CrewMonth.Day::missing).count(), done == null ? null : done.by(), done == null ? null : done.at(), changed, may);
    }

    @Transactional
    public void check(AppUser me, Check c) {
        if (c == null || c.projectId() == null || c.week() == null || c.week().getDayOfWeek() != DayOfWeek.MONDAY) throw new BadRequestException("WEEK_INVALID", "Choisissez une semaine, du lundi au dimanche.");
        UUID site = months.site(me, c.projectId(), List.of());
        if (!checks(me, site)) throw new org.springframework.security.access.AccessDeniedException("Weeks of this chantier are not checked by this person");
        if (LocalDate.now(ZoneId.of("Africa/Tunis")).isBefore(c.week().plusDays(5))) throw new BusinessRuleException("WEEK_NOT_OVER", "Cette semaine n'est pas finie : vérifiez-la à partir du samedi.");
        if (jdbc.queryForList("select 1 from site_day where org_id = ? and project_id = ? and day between ? and ? limit 1", me.getOrgId(), site, Date.valueOf(c.week()), Date.valueOf(c.week().plusDays(6))).isEmpty()) {
            throw new BusinessRuleException("WEEK_EMPTY", "Aucune fiche cette semaine : il n'y a rien à vérifier.");
        }
        UUID id = jdbc.queryForObject("""
                insert into crew_week_check (org_id, project_id, week, checked_by) values (?, ?, ?, ?)
                on conflict (org_id, project_id, week) do update set checked_by = excluded.checked_by, checked_at = now() returning id
                """, UUID.class, me.getOrgId(), site, Date.valueOf(c.week()), me.getId());
        audit.log("CREW_WEEK_CHECKED", "crew_week_check", id, "{\"week\":\"" + c.week() + "\"}");
    }

    private boolean checks(AppUser me, UUID site) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_project(?, ?, 'FIELD_CHECK') and hydra_has_permission(?, 'FIELD_CHECK')", Boolean.class, site, me.getId(), me.getId()));
    }
}
