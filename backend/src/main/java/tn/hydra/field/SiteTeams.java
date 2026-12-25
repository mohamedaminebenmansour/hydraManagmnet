package tn.hydra.field;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T162 (docs/modules/field/equipe.md): the teams of a chantier. A team is a name, who leads it, who replaces them, and trades with numbers; never the
 * name of a worker (OM1). Who leads a team writes its sheet of the day; who checks the entries of the chantier sets the teams.
 */
@Service
public class SiteTeams {

    /** OM2: trades offered before the company wrote its own list. They enter the list when they are used. */
    public static final List<String> READY_TRADES = List.of("Chef d'équipe", "Poseur", "Soudeur PEHD", "Maçon", "Ferrailleur", "Coffreur", "Manœuvre", "Conducteur d'engin", "Chauffeur",
            "Mécanicien", "Topographe", "Gardien");

    private static final int MAX_LINES = 20;

    public record Trade(String name, BigDecimal quantity) {}

    /** lastDay: the last sheet of the day of this team. */
    public record Team(UUID id, String name, UUID chiefId, String chiefName, UUID deputyId, String deputyName, int version, List<Trade> trades, LocalDate lastDay) {}

    public record Person(UUID id, String name) {}

    /** people: who may lead a team here. Empty lists for who only reads. */
    public record Page(List<Team> teams, List<Person> people, List<String> trades, boolean canWrite) {}

    public record NewTeam(String name, UUID chiefId, UUID deputyId, List<Trade> trades, Integer version) {}

    /** What the sheet of the day needs of a team. */
    public record Crew(UUID id, String name, List<Trade> trades) {}

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final SiteResourceService resources;

    public SiteTeams(JdbcTemplate jdbc, EventLogService audit, SiteResourceService resources) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.resources = resources;
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, UUID projectId) {
        if (!sees(me, projectId, "SITE_DAY_READ")) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        boolean write = sees(me, projectId, "FIELD_CHECK");
        List<Team> teams = jdbc.query("""
                select t.id, t.name, t.chief_id, c.full_name, t.deputy_id, d.full_name, t.version, (select max(s.day) from site_day s where s.org_id = t.org_id and s.team_id = t.id)
                  from site_team t left join app_user c on c.id = t.chief_id left join app_user d on d.id = t.deputy_id
                 where t.org_id = ? and t.project_id = ? and t.archived_at is null order by t.name, t.id
                """, (rs, i) -> new Team(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6), rs.getInt(7),
                trades(me, rs.getObject(1, UUID.class)), rs.getDate(8) == null ? null : rs.getDate(8).toLocalDate()), me.getOrgId(), projectId);
        return new Page(teams, write ? people(me, projectId) : List.of(), write ? offered(me) : List.of(), write);
    }

    @Transactional
    public UUID add(AppUser me, UUID projectId, NewTeam body) {
        requireWrite(me, projectId);
        String name = checked(me, projectId, body, null);
        try {
            UUID id = jdbc.queryForObject("insert into site_team (org_id, project_id, name, chief_id, deputy_id, created_by) values (?, ?, ?, ?, ?, ?) returning id", UUID.class,
                    me.getOrgId(), projectId, name, body.chiefId(), body.deputyId(), me.getId());
            write(me, id, body.trades());
            audit.log("SITE_TEAM_CREATED", "site_team", id, "{}");
            return id;
        } catch (DuplicateKeyException e) {
            throw sameName(name);
        }
    }

    @Transactional
    public void change(AppUser me, UUID id, NewTeam body) {
        UUID project = project(me, id);
        requireWrite(me, project);
        String name = checked(me, project, body, id);
        try {
            int done = jdbc.update("update site_team set name = ?, chief_id = ?, deputy_id = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ? and archived_at is null",
                    name, body.chiefId(), body.deputyId(), me.getId(), id, me.getOrgId(), body.version() == null ? -1 : body.version());
            if (done == 0) throw changed();
        } catch (DuplicateKeyException e) {
            throw sameName(name);
        }
        jdbc.update("delete from site_team_line where team_id = ? and org_id = ?", id, me.getOrgId());
        write(me, id, body.trades());
        audit.log("SITE_TEAM_CHANGED", "site_team", id, "{}");
    }

    /** The team is no longer offered; its sheets stay. */
    @Transactional
    public void archive(AppUser me, UUID id, int version) {
        requireWrite(me, project(me, id));
        if (jdbc.update("update site_team set archived_at = now(), version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ? and archived_at is null",
                me.getId(), id, me.getOrgId(), version) == 0) throw changed();
        audit.log("SITE_TEAM_ARCHIVED", "site_team", id, "{}");
    }

    // ---- for the sheet of the day ----

    /** The teams this person may write for: those they lead or replace, or all of them for who checks the chantier. The ones they lead come first. */
    List<Crew> writable(AppUser me, UUID projectId) {
        return jdbc.query("""
                select t.id, t.name from site_team t where t.org_id = ? and t.project_id = ? and t.archived_at is null
                   and (? in (t.chief_id, t.deputy_id) or (hydra_has_permission(?, 'FIELD_CHECK') and hydra_sees_project(t.project_id, ?, 'FIELD_CHECK')))
                 order by coalesce(t.chief_id = ?, false) desc, coalesce(t.deputy_id = ?, false) desc, t.name, t.id
                """, (rs, i) -> new Crew(rs.getObject(1, UUID.class), rs.getString(2), trades(me, rs.getObject(1, UUID.class))),
                me.getOrgId(), projectId, me.getId(), me.getId(), me.getId(), me.getId(), me.getId());
    }

    /** The team a sheet is for. asked null: the team this person leads, else the whole chantier. whole: the whole chantier, said by the person. */
    Crew of(AppUser me, UUID projectId, UUID asked, boolean whole) {
        if (whole) return null;
        List<Crew> all = writable(me, projectId);
        if (asked != null) {
            return all.stream().filter(c -> c.id().equals(asked)).findFirst()
                    .orElseThrow(() -> new BusinessRuleException("TEAM_NOT_YOURS", "Cette équipe n'est plus sur ce chantier, ou vous ne la dirigez pas."));
        }
        boolean leads = !jdbc.queryForList("select 1 from site_team where org_id = ? and project_id = ? and archived_at is null and ? in (chief_id, deputy_id) limit 1",
                me.getOrgId(), projectId, me.getId()).isEmpty();
        return leads ? all.getFirst() : null;
    }

    /** The other sheets already written that day: whoever writes the whole chantier must not count these people twice. */
    List<String> written(AppUser me, UUID projectId, LocalDate day, UUID team) {
        return jdbc.queryForList("""
                select coalesce(t.name, 'Tout le chantier') from site_day d left join site_team t on t.id = d.team_id
                 where d.org_id = ? and d.project_id = ? and d.day = ? and d.team_id is distinct from ? order by t.name nulls first
                """, String.class, me.getOrgId(), projectId, Date.valueOf(day), team);
    }

    /** The ready trades the company has not used yet. A trade it took off its list does not come back. */
    List<String> ready(AppUser me) {
        List<String> known = jdbc.queryForList("select lower(name) from site_resource where org_id = ? and kind = 'PEOPLE'", String.class, me.getOrgId());
        return READY_TRADES.stream().filter(t -> !known.contains(t.toLowerCase(java.util.Locale.ROOT))).toList();
    }

    // ---- inside ----

    private List<String> offered(AppUser me) {
        List<String> all = new java.util.ArrayList<>(jdbc.queryForList("select name from site_resource where org_id = ? and kind = 'PEOPLE' and archived_at is null order by name", String.class, me.getOrgId()));
        all.addAll(ready(me));
        return all;
    }

    /** Who is on the chantier and may write an entry there: the only people who can write the sheet of a team. */
    private List<Person> people(AppUser me, UUID projectId) {
        return jdbc.query("""
                select u.id, u.full_name from app_user u join project_member m on m.user_id = u.id and m.project_id = ? and (m.can_upload or m.project_role in ('ADMIN', 'MANAGER'))
                 where u.org_id = ? and coalesce(u.is_active, true) and hydra_has_permission(u.id, 'FIELD_CREATE') order by u.full_name, u.id
                """, (rs, i) -> new Person(rs.getObject(1, UUID.class), rs.getString(2)), projectId, me.getOrgId());
    }

    private List<Trade> trades(AppUser me, UUID team) {
        return jdbc.query("select r.name, l.quantity from site_team_line l join site_resource r on r.id = l.resource_id where l.org_id = ? and l.team_id = ? order by l.position",
                (rs, i) -> new Trade(rs.getString(1), rs.getBigDecimal(2)), me.getOrgId(), team);
    }

    private String checked(AppUser me, UUID projectId, NewTeam b, UUID id) {
        String name = SiteEntryService.blank(b == null ? null : b.name());
        if (name == null || name.length() < 2 || name.length() > 60) throw new BadRequestException("TEAM_NAME", "Donnez un nom à l'équipe (2 à 60 lettres).");
        if (b.deputyId() != null && b.deputyId().equals(b.chiefId())) throw new BadRequestException("TEAM_DEPUTY", "Le remplaçant est une autre personne que le chef d'équipe.");
        List<UUID> may = people(me, projectId).stream().map(Person::id).toList();
        List<UUID> now = id == null ? List.of() : jdbc.queryForList("select unnest(array[chief_id, deputy_id]) from site_team where id = ? and org_id = ?", UUID.class, id, me.getOrgId());
        for (UUID person : new UUID[] {b.chiefId(), b.deputyId()}) {
            if (person != null && !may.contains(person) && !now.contains(person)) {
                throw new BusinessRuleException("TEAM_PERSON", "Cette personne ne peut pas écrire sur ce chantier. Ajoutez-la d'abord à l'équipe du chantier.");
            }
        }
        List<Trade> trades = b.trades() == null ? List.of() : b.trades();
        if (trades.size() > MAX_LINES) throw new BadRequestException("TEAM_TOO_LONG", "Une équipe a 20 métiers au plus.");
        for (Trade t : trades) {
            String trade = SiteEntryService.blank(t.name());
            if (trade == null || trade.length() < 2 || trade.length() > 60) throw new BadRequestException("LINE_NAME", "Donnez le métier de chaque ligne (2 à 60 lettres).");
            if (t.quantity() == null || t.quantity().signum() <= 0 || t.quantity().compareTo(BigDecimal.valueOf(500)) > 0) {
                throw new BadRequestException("LINE_QUANTITY", "« " + trade + " » : indiquez combien ils sont (1 à 500).");
            }
        }
        return name;
    }

    private void write(AppUser me, UUID team, List<Trade> trades) {
        int position = 1;
        for (Trade t : trades == null ? List.<Trade>of() : trades) {
            jdbc.update("insert into site_team_line (org_id, team_id, position, resource_id, quantity) values (?, ?, ?, ?, ?)",
                    me.getOrgId(), team, position++, resources.named(me, "PEOPLE", t.name().trim()), t.quantity());
        }
    }

    private UUID project(AppUser me, UUID team) {
        return jdbc.queryForList("select project_id from site_team where id = ? and org_id = ? and hydra_sees_project(project_id, ?, 'SITE_DAY_READ')", UUID.class, team, me.getOrgId(), me.getId())
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("TEAM_NOT_FOUND", "Équipe introuvable."));
    }

    private void requireWrite(AppUser me, UUID project) {
        if (!sees(me, project, "SITE_DAY_READ")) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        if (!sees(me, project, "FIELD_CHECK")) throw new AccessDeniedException("Teams of this chantier not changeable by this person");
    }

    private boolean sees(AppUser me, UUID project, String permission) {
        return !jdbc.queryForList("select 1 from project where id = ? and org_id = ? and kind = 'CHANTIER' and hydra_has_permission(?, ?) and hydra_sees_project(id, ?, ?)",
                project, me.getOrgId(), me.getId(), permission, me.getId(), permission).isEmpty();
    }

    private static BusinessRuleException sameName(String name) { return new BusinessRuleException("TEAM_EXISTS", "L'équipe « " + name + " » existe déjà sur ce chantier."); }

    private static BusinessRuleException changed() { return new BusinessRuleException("TEAM_CHANGED", "Une autre personne vient de changer cette équipe. Rouvrez-la, puis recommencez."); }
}
