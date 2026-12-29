package tn.hydra.notice;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.audit.EventLogService;
import tn.hydra.user.AppUser;

import java.util.UUID;

/** T346: the morning e-mail seen from « Mise en route » (ME-10): is it on, and one press to turn it on. The other choices stay in {@link NoticeService}. */
@Component
public class MorningOffer {

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public MorningOffer(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    /** null: nobody has opened this setting yet. */
    public Boolean on(UUID org) {
        return jdbc.queryForList("select daily_on from notice_setting where org_id = ?", Boolean.class, org).stream().findFirst().orElse(null);
    }

    /** At the hour already written, or 07:00. */
    public void turnOn(AppUser me) {
        boolean before = Boolean.TRUE.equals(on(me.getOrgId()));
        jdbc.update("""
                insert into notice_setting (org_id, daily_on, updated_by) values (?, true, ?)
                on conflict (org_id) do update set daily_on = true, updated_by = excluded.updated_by, updated_at = now()
                """, me.getOrgId(), me.getId());
        audit.log("NOTICE_SETTINGS_CHANGED", "notice_setting", me.getOrgId(), "{\"dailyOn\":[" + before + ",true]}");
    }
}
