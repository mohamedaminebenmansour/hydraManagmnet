package tn.hydra.mobile;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.field.SiteEntryIntake.FromPhone;
import tn.hydra.field.SiteEntryQuery;
import tn.hydra.mobile.MobileEntry.Entry;
import tn.hydra.place.Evening;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * T374 (docs/modules/field/fin-de-journee.md FD1 to FD6): « Fin de journée ». HYDRA says what it received and what is missing; the person
 * says « c'est ça ». Everything is read from the day itself; closing keeps who and when, and locks nothing.
 */
@Service
public class MobileEvening {

    /** people, machines: null = nobody said it. works as on « Ce soir »; exact false = « environ ». missing: PEOPLE, MACHINES, WORK, FILES. closed: null = not closed. */
    public record Day(UUID projectId, LocalDate day, BigDecimal people, BigDecimal machines, List<Evening.Work> works, int photos, int deliveries, int problems, int needs,
                      List<String> missing, Closed closed) {}

    public record Closed(String by, Instant at) {}

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    /** A phone may come back after some days without network. */
    private static final int BACK = 7;

    private final JdbcTemplate jdbc;
    private final SiteEntryQuery entries;
    private final Evening evening;

    public MobileEvening(JdbcTemplate jdbc, SiteEntryQuery entries, Evening evening) {
        this.jdbc = jdbc;
        this.entries = entries;
        this.evening = evening;
    }

    @Transactional(readOnly = true)
    public Day read(Authentication auth, UUID project, LocalDate asked) {
        AppUser me = entries.me(auth);
        entries.requireCarrier(me, project);
        LocalDate today = LocalDate.now(TUNIS), day = asked == null ? today : asked;
        if (day.isAfter(today) || day.isBefore(today.minusDays(BACK))) throw new BadRequestException("DAY_FAR", "Cette journée ne se lit plus sur le téléphone.");
        Date on = Date.valueOf(day);
        UUID org = me.getOrgId();
        BigDecimal people = sum(org, project, on, "PEOPLE"), machines = sum(org, project, on, "MACHINE");
        List<Evening.Work> works = evening.worksOf(org, project, day);
        int photos = count("""
                select count(*) from site_media m join site_entry e on e.id = m.entry_id where e.org_id = ? and e.project_id = ? and (e.captured_at at time zone 'Africa/Tunis')::date = ?
                   and e.kind = 'WORK' and e.status <> 'REFUSED' and m.kind = 'PHOTO'
                """, org, project, on);
        int deliveries = count("select count(*) from site_entry where org_id = ? and project_id = ? and (captured_at at time zone 'Africa/Tunis')::date = ? and kind = 'RECEPTION' and status <> 'REFUSED'", org, project, on)
                + count("""
                select count(*) from bon_livraison b where b.org_id = ? and b.project_id = ? and coalesce(b.delivered_on, (b.received_at at time zone 'Africa/Tunis')::date) = ?
                   and b.status = 'POSTED' and not exists (select 1 from site_entry e where e.bl_id = b.id)
                """, org, project, on);
        int problems = count("select count(*) from site_problem s join ticket t on t.id = s.ticket_id where s.org_id = ? and t.project_id = ? and (s.captured_at at time zone 'Africa/Tunis')::date = ? and t.status <> 'CANCELLED'", org, project, on);
        int needs = count("select count(*) from site_request where org_id = ? and project_id = ? and (captured_at at time zone 'Africa/Tunis')::date = ? and status not in ('REFUSED', 'CANCELLED')", org, project, on);
        List<String> missing = new ArrayList<>();
        if (people == null) missing.add("PEOPLE");
        if (machines == null && usesMachines(org, project, on)) missing.add("MACHINES");
        if (works.isEmpty() && photos == 0) missing.add("WORK");
        if (count("""
                select count(*) from site_entry e where e.org_id = ? and e.project_id = ? and (e.captured_at at time zone 'Africa/Tunis')::date = ?
                   and (select count(*) from site_media m where m.entry_id = e.id) < e.files_expected
                """, org, project, on) > 0) missing.add("FILES");
        return new Day(project, day, people, machines, works, photos, deliveries, problems, needs, missing, closed(org, project, on));
    }

    /** False: this person said it before, for this day too: one is enough. */
    @Transactional
    public boolean close(Authentication auth, Entry e, FromPhone from) {
        AppUser me = entries.me(auth);
        if (e.projectId() == null) throw new BadRequestException("PROJECT_REQUIRED", "Choisissez un chantier.");
        entries.requireCarrier(me, e.projectId());
        Instant said = e.capturedAt() == null || e.capturedAt().isAfter(Instant.now()) ? Instant.now() : e.capturedAt();
        LocalDate written = said.atZone(TUNIS).toLocalDate();
        LocalDate day = e.day() == null || e.day().isAfter(written) || e.day().isBefore(written.minusDays(BACK)) ? written : e.day();
        if (jdbc.update("insert into site_day_close (id, org_id, project_id, day, closed_by, closed_at, phone_id) values (?, ?, ?, ?, ?, ?, ?) on conflict do nothing",
                e.id(), me.getOrgId(), e.projectId(), Date.valueOf(day), me.getId(), Timestamp.from(said), from.phoneId()) == 1) return true;
        if (count("select count(*) from site_day_close where org_id = ? and closed_by = ? and (id = ? or project_id = ? and day = ?)", me.getOrgId(), me.getId(), e.id(), e.projectId(), Date.valueOf(day)) == 0) {
            throw new BusinessRuleException("ENTRY_ID_USED", "Cet identifiant de saisie est déjà utilisé.");
        }
        return false;
    }

    /** « Mes envois »: the days that this person closed. */
    @Transactional(readOnly = true)
    public List<MobileMine.Item> mine(AppUser me, int days) {
        return jdbc.query("select id, project_id, closed_at, day from site_day_close where org_id = ? and closed_by = ? and closed_at > now() - make_interval(days => ?) order by day desc",
                (rs, i) -> new MobileMine.Item(rs.getObject(1, UUID.class), "DAY", rs.getObject(2, UUID.class), "ACCEPTED", "Journée fermée", rs.getTimestamp(3).toInstant(), null, null, null, null, null, null, null,
                        null, null, null, null, null, null, List.of(), null, null, null, false, false, null, null), me.getOrgId(), me.getId(), days);
    }

    private Closed closed(UUID org, UUID project, Date on) {
        return jdbc.query("select coalesce(u.full_name, u.email), c.closed_at from site_day_close c join app_user u on u.id = c.closed_by where c.org_id = ? and c.project_id = ? and c.day = ? order by c.closed_at desc limit 1",
                (rs, i) -> new Closed(rs.getString(1), rs.getTimestamp(2).toInstant()), org, project, on).stream().findFirst().orElse(null);
    }

    /** All the teams of the day, ours and the subcontractors. People who waited are there too. */
    private BigDecimal sum(UUID org, UUID project, Date on, String kind) {
        BigDecimal n = jdbc.queryForObject("""
                select sum(l.quantity) from site_day d join site_day_line l on l.day_id = d.id join site_resource r on r.id = l.resource_id where d.org_id = ? and d.project_id = ? and d.day = ? and r.kind = ?
                """, BigDecimal.class, org, project, on, kind);
        return n == null ? null : new BigDecimal(n.stripTrailingZeros().toPlainString());
    }

    /** A chantier that had a machine in the last ten days: its silence is worth saying. */
    private boolean usesMachines(UUID org, UUID project, Date on) {
        return count("""
                select count(*) from site_day d join site_day_line l on l.day_id = d.id join site_resource r on r.id = l.resource_id and r.kind = 'MACHINE'
                 where d.org_id = ? and d.project_id = ? and d.day between ?::date - 10 and ?::date - 1
                """, org, project, on, on) > 0;
    }

    private int count(String sql, Object... args) { return jdbc.queryForObject(sql, Integer.class, args); }

    /** GET /api/mobile/evening?projectId&day: what HYDRA received of this day, for who may write on this chantier. */
    @RestController
    static class Door {

        private final MobileEvening days;

        Door(MobileEvening days) { this.days = days; }

        @GetMapping("/api/mobile/evening")
        @PreAuthorize("hasAuthority('PERM_FIELD_CREATE')")
        Day day(@RequestParam UUID projectId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day, Authentication auth) { return days.read(auth, projectId, day); }
    }
}
