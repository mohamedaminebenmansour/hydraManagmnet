package tn.hydra.market.extra;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.util.UUID;

/** T122: what the company asks for a work in addition. Without a row, the values of the first day. */
@Service
public class ExtraSettings {

    /** askDays: the client is asked within these days. needPhoto: no photo, no record. */
    public record Settings(int askDays, boolean needPhoto) {}

    private static final Settings FIRST = new Settings(7, true);

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public ExtraSettings(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public Settings of(UUID org) {
        return jdbc.query("select ask_days, need_photo from extra_work_setting where org_id = ?", (rs, n) -> new Settings(rs.getInt(1), rs.getBoolean(2)), org).stream().findFirst().orElse(FIRST);
    }

    @Transactional
    public void change(AppUser me, Settings s) {
        if (s.askDays() < 0 || s.askDays() > 365) throw new BadRequestException("EXTRA_DAYS", "Un délai est un nombre de jours entre 0 et 365.");
        jdbc.update("""
                insert into extra_work_setting (org_id, ask_days, need_photo, updated_by) values (?, ?, ?, ?)
                on conflict (org_id) do update set ask_days = excluded.ask_days, need_photo = excluded.need_photo, updated_by = excluded.updated_by, updated_at = now()
                """, me.getOrgId(), s.askDays(), s.needPhoto(), me.getId());
        audit.log("EXTRA_SETTINGS_CHANGED", "extra_work_setting", me.getOrgId(), "{}");
    }
}
