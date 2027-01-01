package tn.hydra.auth.phone;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** T128 (TP4, TP5): the phones of the company: who has one, since when, stop a lost one, how long a phone stays signed in. */
@Service
public class PhoneService {

    private static final int MAX_DAYS = 90, MIN_VOICE = 15, MAX_VOICE = 180, FIRST_HOUR = 6, LAST_HOUR = 22;
    private static final Setting DEFAULT = new Setting(30, 60, false, 18);

    /** state: ON, STOPPED (by a person) or SILENT (no contact for longer than the company allows). quiet: still connected, but no news (TP11). told: what this phone said of itself, null = nothing yet (TP12). */
    public record Phone(UUID id, String personName, String name, OffsetDateTime since, OffsetDateTime lastSeen, String state, boolean quiet, PhoneStates.State told) {}

    /** reminderHour: « some entries have not left your phone »; null = never. */
    public record Setting(Integer signedInDays, Integer voiceSeconds, Boolean photosOnWifi, Integer reminderHour) {}

    /** Somebody whose phone the office can connect (T142). */
    public record Person(UUID id, String name) {}

    /** silentDays: working days without news before the office is told; null = never. Not in the setting: the phone has no use for it. */
    public record Phones(Setting setting, Integer silentDays, List<Phone> items, List<Person> people) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final PhoneSilence silence;
    private final PhoneStates states;

    public PhoneService(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit, PhoneSilence silence, PhoneStates states) {
        this.states = states;
        this.silence = silence;
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Phones list(Authentication auth) {
        AppUser me = me(auth);
        UUID org = me.getOrgId();
        Setting setting = setting(org);
        Set<UUID> quiet = silence.quiet(org).stream().map(PhoneSilence.Quiet::phone).collect(Collectors.toSet());
        Map<UUID, PhoneStates.State> told = states.of(org);
        // The phones in use, and those stopped or silent since three months: older ones only fill the page.
        List<Phone> items = jdbc.query("""
                select m.id, u.full_name, m.name, m.created_at, m.last_seen_at,
                       case when m.revoked_at is not null then 'STOPPED'
                            when m.last_seen_at <= now() - make_interval(days => ?) or not u.is_active then 'SILENT' else 'ON' end as state
                  from mobile_phone m join app_user u on u.id = m.user_id
                 where m.org_id = ? and coalesce(m.revoked_at, m.last_seen_at) > now() - interval '3 months'
                 order by state, m.last_seen_at desc limit 500
                """, (rs, i) -> new Phone(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, OffsetDateTime.class),
                rs.getObject(5, OffsetDateTime.class), rs.getString(6), quiet.contains(rs.getObject(1, UUID.class)), told.get(rs.getObject(1, UUID.class))), setting.signedInDays(), org);
        // Who to call comes first; the rest keeps its order.
        List<Phone> sorted = items.stream().sorted(Comparator.comparing((Phone p) -> p.quiet() || "ON".equals(p.state()) && p.told() != null && p.told().stuck()).reversed()).toList();
        return new Phones(setting, silence.days(org), sorted, jdbc.query("""
                select id, full_name from app_user where org_id = ? and is_active and not is_owner and id <> ? order by full_name
                """, (rs, i) -> new Person(rs.getObject(1, UUID.class), rs.getString(2)), org, me.getId()));
    }

    /** What the company chose for the site app, or the defaults. */
    @Transactional(readOnly = true)
    public Setting setting(UUID org) {
        return jdbc.query("select signed_in_days, voice_seconds, photos_on_wifi, reminder_hour from mobile_setting where org_id = ?",
                (rs, i) -> new Setting(rs.getInt(1), rs.getInt(2), rs.getBoolean(3), rs.getObject(4, Integer.class)), org).stream().findFirst().orElse(DEFAULT);
    }

    /** What the phone has not sent stays on it, and leaves after a new sign-in of the same person. */
    @Transactional
    public void stop(Authentication auth, UUID phone) {
        AppUser me = me(auth);
        if (jdbc.queryForList("select 1 from mobile_phone where id = ? and org_id = ?", phone, me.getOrgId()).isEmpty()) {
            throw new ResourceNotFoundException("PHONE_NOT_FOUND", "Téléphone introuvable.");
        }
        if (jdbc.update("update mobile_phone set revoked_at = now(), revoked_by = ? where id = ? and revoked_at is null", me.getId(), phone) == 1) {
            audit.log("PHONE_STOPPED", "mobile_phone", phone, null);
        }
    }

    @Transactional
    public Phones change(Authentication auth, Setting s) {
        AppUser me = me(auth);
        if (s == null || s.signedInDays() == null || s.signedInDays() < 1 || s.signedInDays() > MAX_DAYS) {
            throw new BadRequestException("PHONE_DAYS", "Choisissez une durée de 1 à " + MAX_DAYS + " jours.");
        }
        if (s.voiceSeconds() == null || s.voiceSeconds() < MIN_VOICE || s.voiceSeconds() > MAX_VOICE) {
            throw new BadRequestException("PHONE_VOICE", "Choisissez un message vocal de " + MIN_VOICE + " à " + MAX_VOICE + " secondes.");
        }
        if (s.reminderHour() != null && (s.reminderHour() < FIRST_HOUR || s.reminderHour() > LAST_HOUR)) {
            throw new BadRequestException("PHONE_REMINDER", "Choisissez un rappel entre " + FIRST_HOUR + " h et " + LAST_HOUR + " h.");
        }
        jdbc.update("""
                insert into mobile_setting (org_id, signed_in_days, voice_seconds, photos_on_wifi, reminder_hour, updated_by) values (?, ?, ?, ?, ?, ?)
                on conflict (org_id) do update set signed_in_days = excluded.signed_in_days, voice_seconds = excluded.voice_seconds,
                       photos_on_wifi = excluded.photos_on_wifi, reminder_hour = excluded.reminder_hour, updated_by = excluded.updated_by, updated_at = now()
                """, me.getOrgId(), s.signedInDays(), s.voiceSeconds(), Boolean.TRUE.equals(s.photosOnWifi()), s.reminderHour(), me.getId());
        audit.log("PHONE_SETTING", "mobile_setting", me.getOrgId(), "{\"days\":" + s.signedInDays() + "}");
        return list(auth);
    }

    private AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }
}
