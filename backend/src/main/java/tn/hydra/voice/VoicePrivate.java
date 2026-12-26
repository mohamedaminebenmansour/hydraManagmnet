package tn.hydra.voice;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** T186 (docs/modules/field/sons-gardes.md): « Message privé », who heard, and after how long a sound is deleted. */
@Service
public class VoicePrivate {

    /** One line per person and day (SK4). */
    public record Heard(String name, LocalDate day, Instant firstAt) {}

    /** months empty: never. from: the first day of the deletion. old: the sounds that « asked » months would delete today; both with the voices of the refusals, of the requests and of « Un souci ? » (T197). */
    public record Keep(Integer months, LocalDate from, long sounds, Integer asked, long old, Stuck stuck) {}

    /** T197: sounds that three tries could not put in a file. They are kept and played. seen: the gérant pressed « J'ai compris » for this breakdown. */
    public record Stuck(long count, LocalDate since, boolean seen) {}

    public record Months(Integer months) {}

    private record Sound(UUID project, boolean hidden, boolean erased) {}

    private static final int WAIT_DAYS = 7;

    private final JdbcTemplate jdbc;
    private final VoiceAccess access;
    private final EventLogService audit;

    public VoicePrivate(JdbcTemplate jdbc, VoiceAccess access, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.audit = audit;
    }

    /** SK1. Pressed twice, or by two persons: the first reason stays. */
    @Transactional
    public void hide(Authentication auth, UUID id, UUID part, String text) {
        AppUser me = access.me(auth);
        Sound s = sound(me, id, part);
        if (!access.listens(me, s.project())) throw new BusinessRuleException("NOT_YOURS", "Seule une personne qui écoute les messages de ce chantier peut masquer un son.");
        String why = VoiceParts.words(text, 300);
        if (why == null || why.length() < 3) throw new BadRequestException("REASON_REQUIRED", "Dites pourquoi ce son est masqué.");
        if (s.erased()) throw gone();
        if (s.hidden()) return;
        jdbc.update("update site_message_part set hidden_at = now(), hidden_by = ?, hidden_why = ? where id = ?", me.getId(), why, part);
        audit.log("VOICE_HIDDEN", "site_message", id, "{}");
    }

    @Transactional
    public void show(Authentication auth, UUID id, UUID part) {
        Sound s = ofGerant(auth, id, part);
        if (s.erased()) throw gone();
        if (!s.hidden()) return;
        jdbc.update("update site_message_part set hidden_at = null, hidden_by = null, hidden_why = null where id = ?", part);
        audit.log("VOICE_SHOWN", "site_message", id, "{}");
    }

    /** Hidden first, deleted after: two acts, never one press. {@link SoundJob} takes the file away two hours later. */
    @Transactional
    public void erase(Authentication auth, UUID id, UUID part) {
        Sound s = ofGerant(auth, id, part);
        if (s.erased()) return;
        if (!s.hidden()) throw new BusinessRuleException("HIDE_FIRST", "Masquez d'abord ce son avec « Message privé », puis supprimez-le.");
        jdbc.update("update site_message_part set erased_at = now(), erased_by = ?, content = null where id = ?", access.me(auth).getId(), part);
        audit.log("VOICE_ERASED", "site_message", id, "{}");
    }

    /** SK4. */
    @Transactional
    public void heard(Authentication auth, UUID id) {
        AppUser me = access.me(auth);
        jdbc.update("insert into sound_heard (org_id, message_id, user_id, day) values (?, ?, ?, (now() at time zone 'Africa/Tunis')::date) on conflict do nothing", me.getOrgId(), id, me.getId());
    }

    @Transactional(readOnly = true)
    public List<Heard> heardBy(Authentication auth, UUID id) {
        AppUser me = gerant(auth);
        access.requireSeen(me, id);
        return jdbc.query("select coalesce(u.full_name, u.email), h.day, h.first_at from sound_heard h join app_user u on u.id = h.user_id where h.org_id = ? and h.message_id = ? order by h.first_at desc limit 200",
                (rs, i) -> new Heard(rs.getString(1), rs.getObject(2, LocalDate.class), rs.getTimestamp(3).toInstant()), me.getOrgId(), id);
    }

    // ── The delay (SK2, SK3) ──

    /** asked: how many sounds would this delay delete today? Empty: the delay of the company. */
    @Transactional(readOnly = true)
    public Keep keep(Authentication auth, Integer asked) {
        AppUser me = gerant(auth);
        check(asked);
        return jdbc.queryForObject("""
                select s.erase_months, s.erase_from, (select count(*) from site_message_part c where c.org_id = o.id and c.sha256 is not null and c.erased_at is null)
                       + (select count(*) from answer_voice a where a.org_id = o.id and a.erased_at is null), m.n,
                       case when m.n is null then 0 else (select count(*) from hydra_old_sounds(o.id, m.n)) + (select count(*) from hydra_old_answers(o.id, m.n)) end
                  from organization o left join voice_setting s on s.org_id = o.id and s.project_id is null cross join lateral (select coalesce(?::int, s.erase_months) as n) m where o.id = ?
                """, (rs, i) -> new Keep(rs.getObject(1, Integer.class), rs.getObject(2, LocalDate.class), rs.getLong(3), rs.getObject(4, Integer.class), rs.getLong(5), stuck(me)), asked, me.getOrgId());
    }

    /** One breakdown is said once: seen covers every sound of a breakdown that had begun, also those that join it later. */
    @Transactional(readOnly = true)
    public Stuck stuck(AppUser me) {
        if (!Boolean.TRUE.equals(me.getIsOwner())) return new Stuck(0, null, false);
        return jdbc.queryForObject("""
                select count(*), min(c.stuck_at at time zone 'Africa/Tunis')::date, coalesce(min(c.stuck_at) <= (select max(s.stuck_seen_at) from voice_setting s where s.org_id = ? and s.project_id is null), false)
                  from site_message_part c where c.org_id = ? and c.content is not null and c.stuck_at is not null
                """, (rs, i) -> new Stuck(rs.getLong(1), rs.getObject(2, LocalDate.class), rs.getBoolean(3)), me.getOrgId(), me.getOrgId());
    }

    @Transactional
    public Keep stuckSeen(Authentication auth) {
        AppUser me = gerant(auth);
        jdbc.update("insert into voice_setting (org_id, stuck_seen_at) values (?, now()) on conflict on constraint uq_voice_setting do update set stuck_seen_at = excluded.stuck_seen_at", me.getOrgId());
        return keep(auth, null);
    }

    @Transactional
    public Keep setKeep(Authentication auth, Integer months) {
        AppUser me = gerant(auth);
        check(months);
        int changed = jdbc.update("""
                insert into voice_setting as v (org_id, erase_months, erase_from) values (?, ?::int, case when ?::int is not null then current_date + ? end)
                on conflict on constraint uq_voice_setting do update set erase_months = excluded.erase_months, erase_from = excluded.erase_from where v.erase_months is distinct from excluded.erase_months
                """, me.getOrgId(), months, months, WAIT_DAYS);
        if (changed > 0) audit.log("VOICE_KEEP_SETTING", "voice_setting", me.getOrgId(), "{}");
        return keep(auth, null);
    }

    private static void check(Integer months) { if (months != null && (months < 1 || months > 120)) throw new BadRequestException("MONTHS", "Un délai va de 1 à 120 mois. Laissez vide pour ne jamais supprimer."); }

    private AppUser gerant(Authentication auth) {
        AppUser me = access.me(auth);
        if (!Boolean.TRUE.equals(me.getIsOwner())) throw new BusinessRuleException("NOT_YOURS", "Seul le gérant peut faire cela.");
        return me;
    }

    private Sound ofGerant(Authentication auth, UUID id, UUID part) { return sound(gerant(auth), id, part); }

    private Sound sound(AppUser me, UUID id, UUID part) {
        access.requireSeen(me, id);
        return jdbc.query("select m.project_id, c.hidden_at is not null, c.erased_at is not null from site_message_part c join site_message m on m.id = c.message_id"
                + " where c.id = ? and c.message_id = ? and c.org_id = ? and c.sha256 is not null for update of c", (rs, i) -> new Sound(rs.getObject(1, UUID.class), rs.getBoolean(2), rs.getBoolean(3)),
                part, id, me.getOrgId()).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("VOICE_NOT_FOUND", "Message vocal introuvable."));
    }

    private static BusinessRuleException gone() { return new BusinessRuleException("SOUND_ERASED", "Ce son a été supprimé. Il ne revient pas."); }
}
