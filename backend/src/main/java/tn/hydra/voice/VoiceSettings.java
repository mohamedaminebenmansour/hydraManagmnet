package tn.hydra.voice;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.UUID;

/** T176 « Qui écoute ? »: one person for the company, another one for a chantier, and after how long a message is late. */
@Service
public class VoiceSettings {

    public record Person(UUID id, String name) {}

    /** people: who may be named here. listenerId empty: the listener of the company. */
    public record Site(UUID projectId, String name, UUID listenerId, List<Person> people, boolean mine) {}

    public record Settings(UUID listenerId, int urgentHours, int usualHours, int againDays, List<Person> people, boolean mine, boolean gerant, List<Site> sites) {}

    public record Company(UUID listenerId, Integer urgentHours, Integer usualHours, Integer againDays) {}

    private final JdbcTemplate jdbc;
    private final VoiceAccess access;
    private final EventLogService audit;

    public VoiceSettings(JdbcTemplate jdbc, VoiceAccess access, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Settings read(Authentication auth) {
        AppUser me = access.me(auth);
        List<Site> sites = jdbc.query("""
                select p.id, p.name, s.listener_id from project p left join voice_setting s on s.org_id = p.org_id and s.project_id = p.id
                 where p.org_id = ? and p.kind = 'CHANTIER' and p.status = 'ACTIF' and hydra_listens(p.id, ?) order by p.name
                """, (rs, i) -> new Site(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), people("hydra_listens(?, u.id)", me.getOrgId(), rs.getObject(1, UUID.class)),
                manages(me, rs.getObject(1, UUID.class))), me.getOrgId(), me.getId());
        List<Person> people = jdbc.query("select u.id, coalesce(u.full_name, u.email) from app_user u where u.org_id = ? and u.is_active and (u.is_owner or hydra_has_permission(u.id, 'VOICE_LISTEN')) order by 2",
                (rs, i) -> new Person(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId());
        return jdbc.query("select listener_id, urgent_hours, usual_hours, again_days from voice_setting where org_id = ? and project_id is null",
                        (rs, i) -> new Settings(rs.getObject(1, UUID.class), rs.getInt(2), rs.getInt(3), rs.getInt(4), people, company(me), Boolean.TRUE.equals(me.getIsOwner()), sites), me.getOrgId())
                .stream().findFirst().orElseGet(() -> new Settings(null, 4, 24, 7, people, company(me), Boolean.TRUE.equals(me.getIsOwner()), sites));
    }

    @Transactional
    public void company(Authentication auth, Company c) {
        AppUser me = access.me(auth);
        if (!company(me)) throw new BusinessRuleException("NOT_YOURS", "Seul le gérant, ou qui règle l'entreprise, nomme la personne qui écoute.");
        int urgent = hours(c.urgentHours(), 4), usual = hours(c.usualHours(), 24);
        if (urgent > usual) throw new BadRequestException("HOURS", "Un message urgent ne peut pas attendre plus longtemps qu'un autre.");
        if (c.listenerId() != null && !access.yes("select exists (select 1 from app_user u where u.id = ? and u.org_id = ? and u.is_active and (u.is_owner or hydra_has_permission(u.id, 'VOICE_LISTEN')))", c.listenerId(), me.getOrgId())) {
            throw cannot();
        }
        Integer again = c.againDays();
        if (again != null && (again < 1 || again > 60)) throw new BadRequestException("DAYS", "« Peut-être déjà demandé » regarde de 1 à 60 jours en arrière.");
        jdbc.update("""
                insert into voice_setting (org_id, listener_id, urgent_hours, usual_hours, again_days) values (?, ?, ?, ?, coalesce(?, 7))
                on conflict on constraint uq_voice_setting do update set listener_id = excluded.listener_id, urgent_hours = excluded.urgent_hours, usual_hours = excluded.usual_hours,
                   again_days = coalesce(?, voice_setting.again_days)
                """, me.getOrgId(), c.listenerId(), urgent, usual, again, again);
        audit.log("VOICE_SETTING", "voice_setting", me.getOrgId(), "{}");
    }

    @Transactional
    public void site(Authentication auth, UUID project, UUID listener) {
        AppUser me = access.me(auth);
        access.requireSends(me, project);
        if (!manages(me, project)) throw new BusinessRuleException("NOT_YOURS", "Le chef de projet ou le gérant nomme la personne qui écoute ce chantier.");
        if (listener != null && !access.yes("select exists (select 1 from app_user u where u.id = ? and u.org_id = ? and u.is_active and hydra_listens(?, u.id))", listener, me.getOrgId(), project)) throw cannot();
        jdbc.update("insert into voice_setting (org_id, project_id, listener_id) values (?, ?, ?) on conflict on constraint uq_voice_setting do update set listener_id = excluded.listener_id",
                me.getOrgId(), project, listener);
        audit.log("VOICE_SETTING", "project", project, "{}");
    }

    private boolean company(AppUser me) { return Boolean.TRUE.equals(me.getIsOwner()) || access.yes("select hydra_has_permission(?, 'ORG_SETTINGS')", me.getId()); }

    private boolean manages(AppUser me, UUID project) { return company(me) || access.yes("select hydra_holds_role(?, ?, 'CHEF_PROJET')", project, me.getId()); }

    private List<Person> people(String rule, UUID org, UUID project) {
        return jdbc.query("select u.id, coalesce(u.full_name, u.email) from app_user u where u.org_id = ? and u.is_active and " + rule + " order by 2",
                (rs, i) -> new Person(rs.getObject(1, UUID.class), rs.getString(2)), org, project);
    }

    private static int hours(Integer h, int usual) {
        if (h == null) return usual;
        if (h < 1 || h > 240) throw new BadRequestException("HOURS", "Un délai va de 1 à 240 heures.");
        return h;
    }

    private static BadRequestException cannot() { return new BadRequestException("LISTENER_UNKNOWN", "Cette personne n'a pas le droit d'écouter ces messages. Donnez-lui ce droit dans « Rôles et accès »."); }
}
