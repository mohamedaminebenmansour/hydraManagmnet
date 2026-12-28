package tn.hydra.voice;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * T185 (docs/modules/field/ecouter-vite.md): what HYDRA knows of the person who speaks, so that the listener types less. Only facts of the database: requests that
 * are written, names that were chosen, a number that was typed. A proposal is never chosen alone.
 */
@Service
public class VoiceHelp {

    public record Person(UUID id, String name) {}

    /** A request of the last days that is not finished. Title without an amount. */
    public record Same(UUID id, String title, String state, Instant askedAt) {}

    /** Something this person asked before on this chantier. quantity: the last one, shown and never filled in. */
    public record Asked(String kind, String what, UUID itemId, UUID resourceId, BigDecimal quantity, String unit) {}

    /** people: who may have the message instead of me. phone: only here, for who listens. */
    public record Help(List<Person> people, String phone, int againDays, List<Same> maybe, List<Asked> asked) {}

    /** The requests of the person of message m: asked with his account, for his team, or made from a message of his. */
    private static final String HIS = """
            (r.asked_by = m.sender_id or r.party_id = m.party_id
              or exists (select 1 from site_message_link l join site_message x on x.id = l.message_id
                          where l.org_id = m.org_id and l.target_id = r.id and x.id <> m.id
                            and (x.sender_id = m.sender_id or x.party_id = m.party_id or m.party_id is null and x.party_id is null and lower(x.sender_name) = lower(m.sender_name))))
            """;

    private final JdbcTemplate jdbc;
    private final VoiceAccess access;

    public VoiceHelp(JdbcTemplate jdbc, VoiceAccess access) {
        this.jdbc = jdbc;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public Help read(Authentication auth, UUID id) {
        AppUser me = access.me(auth);
        UUID project = requireListener(me, id);
        int days = jdbc.queryForList("select again_days from voice_setting where org_id = ? and project_id is null", Integer.class, me.getOrgId()).stream().findFirst().orElse(7);
        List<Person> people = jdbc.query("select u.id, coalesce(u.full_name, u.email) from app_user u where u.org_id = ? and u.is_active and u.id <> ? and hydra_listens(?, u.id) order by 2",
                (rs, i) -> new Person(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), me.getId(), project);
        String phone = jdbc.queryForList("""
                select f.phone from site_message m join voice_phone f on f.org_id = m.org_id and f.user_id is not distinct from m.sender_id and f.party_id is not distinct from m.party_id
                       and f.name is not distinct from lower(m.sender_name) where m.id = ?
                """, String.class, id).stream().findFirst().orElse(null);
        List<Same> maybe = jdbc.query("""
                select r.id, concat_ws(' ', trim(to_char(r.quantity, 'FM999999990.999'), '.'), r.unit, r.what), coalesce(r.stage, r.state), r.created_at
                  from site_message m join site_request_now r on r.org_id = m.org_id and r.project_id = m.project_id and r.state in ('DECIDE', 'SERVE') and r.created_at > now() - make_interval(days => ?)
                 where m.id = ? and hydra_sees_request(r.id, ?) and not exists (select 1 from site_message_link k where k.message_id = m.id and k.target_id = r.id) and
                """ + HIS + " order by r.created_at desc limit 5", (rs, i) -> new Same(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant()), days, id, me.getId());
        List<Asked> asked = jdbc.query("""
                select * from (select distinct on (r.kind, coalesce(r.item_id::text, r.resource_id::text, lower(r.what))) r.kind, r.what, r.item_id, r.resource_id, r.quantity, r.unit, r.created_at
                  from site_message m join site_request r on r.org_id = m.org_id and r.project_id = m.project_id and r.status <> 'CANCELLED'
                 where m.id = ? and
                """ + HIS + " order by r.kind, coalesce(r.item_id::text, r.resource_id::text, lower(r.what)), r.created_at desc) x order by created_at desc limit 6",
                (rs, i) -> new Asked(rs.getString(1), rs.getString(2), rs.getObject(3, UUID.class), rs.getObject(4, UUID.class), rs.getBigDecimal(5), rs.getString(6)), id);
        return new Help(people, phone, days, maybe, asked);
    }

    /** Empty: erased, and nothing of it stays anywhere. */
    @Transactional
    public void phone(Authentication auth, UUID id, String typed) {
        AppUser me = access.me(auth);
        requireListener(me, id);
        String phone = digits(typed);
        if (phone == null) {
            jdbc.update("""
                    delete from voice_phone f using site_message m where m.id = ? and f.org_id = m.org_id and f.user_id is not distinct from m.sender_id and f.party_id is not distinct from m.party_id
                       and f.name is not distinct from lower(m.sender_name)
                    """, id);
            return;
        }
        jdbc.update("""
                insert into voice_phone (org_id, user_id, party_id, name, phone, written_by) select org_id, sender_id, party_id, lower(sender_name), ?, ? from site_message where id = ?
                on conflict on constraint uq_voice_phone do update set phone = excluded.phone, written_by = excluded.written_by, written_at = now()
                """, phone, me.getId(), id);
    }

    /** « 20 123 456 » is a number of Tunisia; another country is written with + or 00. */
    static String digits(String typed) {
        String t = typed == null ? "" : typed.replaceAll("[\\s.()/-]", "");
        if (t.isEmpty()) return null;
        boolean abroad = t.startsWith("+") || t.startsWith("00");
        String d = t.startsWith("+") ? t.substring(1) : t.startsWith("00") ? t.substring(2) : t;
        if (!d.matches("[0-9]{8,15}") || !abroad && d.length() != 8 && !(d.length() == 11 && d.startsWith("216"))) {
            throw new BadRequestException("PHONE", "Ce numéro n'est pas complet : 8 chiffres, ou l'indicatif du pays avec +.");
        }
        return !abroad && d.length() == 8 ? "216" + d : d;
    }

    private UUID requireListener(AppUser me, UUID id) {
        access.requireSeen(me, id);
        UUID project = jdbc.queryForObject("select project_id from site_message where id = ?", UUID.class, id);
        if (!access.listens(me, project)) throw new BusinessRuleException("NOT_LISTENER", "Vous n'écoutez pas les messages de ce chantier.");
        return project;
    }
}
