package tn.hydra.auth.phone;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * T146 (TP11): the phones that give no more news. What was typed on site may still be on them, and only the office can call.
 * The list of the phones and the line of the home page both ask here, so they never say two numbers.
 */
@Component
public class PhoneSilence {

    private static final Integer DEFAULT_DAYS = 2;           // not an int: « never » is a null, and must stay one
    private static final int MAX_DAYS = 15;
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    public record Quiet(UUID phone, LocalDate lastDay) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;

    public PhoneSilence(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
    }

    /** Working days without contact before the office is told; null = never. */
    @Transactional(readOnly = true)
    public Integer days(UUID org) {
        List<Integer> chosen = jdbc.query("select silent_days from mobile_setting where org_id = ?", (rs, i) -> rs.getObject(1, Integer.class), org);
        return chosen.isEmpty() ? DEFAULT_DAYS : chosen.getFirst();
    }

    /**
     * The oldest first. Only the last phone of a person: after a new installation the old line stays silent for ever, and nobody waits for it.
     * Not a phone that has to sign in again: the list already says so.
     */
    @Transactional(readOnly = true)
    public List<Quiet> quiet(UUID org) {
        Integer days = days(org);
        if (days == null) return List.of();
        OffsetDateTime limit = workingDaysBefore(LocalDate.now(TUNIS), days).atStartOfDay(TUNIS).toOffsetDateTime();
        return jdbc.query("""
                select last.id, last.last_seen_at
                  from (select distinct on (m.user_id) m.id, m.last_seen_at
                          from mobile_phone m join app_user u on u.id = m.user_id and u.is_active
                         where m.org_id = ? and m.revoked_at is null
                         order by m.user_id, m.last_seen_at desc) last
                 where last.last_seen_at < ?
                   and last.last_seen_at > now() - make_interval(days => coalesce((select signed_in_days from mobile_setting where org_id = ?), 30))
                 order by last.last_seen_at
                """, (rs, i) -> new Quiet(rs.getObject(1, UUID.class), rs.getObject(2, OffsetDateTime.class).atZoneSameInstant(TUNIS).toLocalDate()), org, limit, org);
    }

    @Transactional
    public void change(Authentication auth, Integer days) {
        if (days != null && (days < 1 || days > MAX_DAYS)) {
            throw new BadRequestException("PHONE_SILENCE", "Choisissez de 1 à " + MAX_DAYS + " jours de travail, ou jamais.");
        }
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        jdbc.update("""
                insert into mobile_setting (org_id, silent_days, updated_by) values (?, ?, ?)
                on conflict (org_id) do update set silent_days = excluded.silent_days, updated_by = excluded.updated_by, updated_at = now()
                """, me.getOrgId(), days, me.getId());
        audit.log("PHONE_SETTING", "mobile_setting", me.getOrgId(), "{\"silentDays\":" + days + "}");
    }

    /** Sites work on Saturday, so only Sunday is off. Public holidays are not known here. */
    static LocalDate workingDaysBefore(LocalDate day, int days) {
        LocalDate d = day;
        for (int left = days; left > 0; ) {
            d = d.minusDays(1);
            if (d.getDayOfWeek() != DayOfWeek.SUNDAY) left--;
        }
        return d;
    }
}
