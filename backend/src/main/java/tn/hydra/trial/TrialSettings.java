package tn.hydra.trial;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.stream.Stream;

/** T189 (TR4, TR12): the limits of a company, in parts of a hundred, and who said that the Arabic of the sheets was read. */
@Component
class TrialSettings {

    record Limits(Integer daysMin, Integer heardMin, Integer answeredMin, Integer decidedMin, Integer refusedMax) {}

    record Arabic(boolean read, String by, OffsetDateTime at) {}

    private static final Limits USUAL = new Limits(80, 90, 90, 90, 10);

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    TrialSettings(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    Limits limits(UUID org) {
        return jdbc.query("select days_min, heard_min, answered_min, decided_min, refused_max from trial_setting where org_id = ?",
                (rs, i) -> new Limits(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5)), org).stream().findFirst().orElse(USUAL);
    }

    void change(AppUser me, Limits l) {
        if (l == null || Stream.of(l.daysMin(), l.heardMin(), l.answeredMin(), l.decidedMin()).anyMatch(n -> n == null || n < 1 || n > 100) || l.refusedMax() == null || l.refusedMax() < 0 || l.refusedMax() > 99) {
            throw new BadRequestException("TRIAL_LIMITS", "Une limite va de 1 à 100 %.");
        }
        jdbc.update("""
                insert into trial_setting (org_id, days_min, heard_min, answered_min, decided_min, refused_max) values (?, ?, ?, ?, ?, ?)
                on conflict (org_id) do update set days_min = excluded.days_min, heard_min = excluded.heard_min, answered_min = excluded.answered_min, decided_min = excluded.decided_min, refused_max = excluded.refused_max
                """, me.getOrgId(), l.daysMin(), l.heardMin(), l.answeredMin(), l.decidedMin(), l.refusedMax());
        audit.log("TRIAL_LIMITS", "organization", me.getOrgId(), "{}");
    }

    Arabic arabic(UUID org) {
        return jdbc.query("select coalesce(u.full_name, u.email), s.arabic_at from trial_setting s join app_user u on u.id = s.arabic_by where s.org_id = ?",
                (rs, i) -> new Arabic(true, rs.getString(1), rs.getObject(2, OffsetDateTime.class)), org).stream().findFirst().orElse(new Arabic(false, null, null));
    }

    void arabic(AppUser me, boolean read) {
        jdbc.update("""
                insert into trial_setting (org_id, arabic_by, arabic_at) values (?, ?, case when ? then now() end)
                on conflict (org_id) do update set arabic_by = excluded.arabic_by, arabic_at = excluded.arabic_at
                """, me.getOrgId(), read ? me.getId() : null, read);
        audit.log("TRIAL_ARABIC", "organization", me.getOrgId(), "{\"read\":" + read + "}");
    }
}
