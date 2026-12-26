package tn.hydra.field.crew;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.SiteResourceService;
import tn.hydra.user.AppUser;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * T215 « Nos gens » (docs/modules/field/pointage.md PT-5 to PT-9, D313): the names of our own employees. Off until the gérant switches it on. A name and a trade only.
 * A person is seen by who sees a chantier where they were on a sheet, by who wrote them, and by who sets the company.
 */
@Service
public class CrewNames {

    public record Person(UUID id, String name, String trade, boolean archived, LocalDate lastDay, String lastSite, int version) {}

    /** on: the names are used. canSwitch: the gérant. canErase: the gérant too. */
    public record People(boolean on, boolean canSwitch, boolean canWrite, List<Person> items, long total, int page, int size) {}

    public record Switch(Boolean on, Boolean told) {}

    public record NewPerson(String name, String trade, Boolean archived, Integer version) {}

    static final String GONE = "Nom effacé";
    /** ? the person who asks, three times. */
    private static final String SEEN = """
            (w.created_by = ? or hydra_has_permission(?, 'ORG_SETTINGS') or exists (select 1 from site_day_worker x join site_day d on d.id = x.day_id
              where x.org_id = w.org_id and x.worker_id = w.id and hydra_sees_project(d.project_id, ?, 'SITE_DAY_READ')))""";

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final SiteResourceService resources;

    public CrewNames(JdbcTemplate jdbc, EventLogService audit, SiteResourceService resources) {
        this.resources = resources;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public boolean on(UUID org) { return !jdbc.queryForList("select 1 from crew_setting where org_id = ? and names", org).isEmpty(); }

    @Transactional(readOnly = true)
    public People people(AppUser me, String q, boolean archived, int page) {
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        int size = 50, p = Math.max(page, 0);
        if (!on(me.getOrgId())) return new People(false, owner, false, List.of(), 0, 0, size);
        String like = "%" + (q == null ? "" : q.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")) + "%";
        String from = " from site_worker w join site_worker_name n on n.worker_id = w.id join site_resource r on r.id = w.resource_id where w.org_id = ? and (w.archived_at is not null) = ? and lower(n.name || ' ' || r.name) like ? and " + SEEN;
        List<Object> args = new ArrayList<>(List.of(me.getOrgId(), archived, like, me.getId(), me.getId(), me.getId()));
        long total = jdbc.queryForObject("select count(*)" + from, Long.class, args.toArray());
        args.addFirst(me.getId());
        List<Person> items = jdbc.query("""
                select w.id, n.name, r.name, w.archived_at is not null, l.day, l.site, w.version""" + from.replace(" where w.org_id", " " + """
 left join lateral (select d.day, p.name as site from site_day_worker x join site_day d on d.id = x.day_id join project p on p.id = d.project_id
                   where x.worker_id = w.id and x.mark <> 'ABSENT' and hydra_sees_project(d.project_id, ?, 'SITE_DAY_READ') order by d.day desc limit 1) l on true where w.org_id""")
                + " order by lower(n.name) limit " + size + " offset " + (long) p * size, (rs, i) -> new Person(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBoolean(4),
                rs.getObject(5, LocalDate.class), rs.getString(6), rs.getInt(7)), args.toArray());
        return new People(true, owner, writes(me), items, total, p, size);
    }

    /** PT-5: the gérant, who says that the people were told. Switched off, the names already written are hidden, not lost. */
    @Transactional
    public void change(AppUser me, Switch s) {
        if (!Boolean.TRUE.equals(me.getIsOwner())) throw new BusinessRuleException("OWNER_ONLY", "Seul le gérant décide si HYDRA garde les noms.");
        boolean on = s != null && Boolean.TRUE.equals(s.on());
        if (on && !Boolean.TRUE.equals(s.told())) throw new BadRequestException("NOT_TOLD", "Confirmez d'abord que vos employés sont prévenus et que la déclaration de données personnelles est faite.");
        jdbc.update("""
                insert into crew_setting (org_id, names, changed_by) values (?, ?, ?)
                on conflict (org_id) do update set names = excluded.names, changed_by = excluded.changed_by, changed_at = now()
                """, me.getOrgId(), on, me.getId());
        audit.log(on ? "CREW_NAMES_ON" : "CREW_NAMES_OFF", "crew_setting", me.getOrgId(), "{}");
    }

    /** A new name is written where it is used; the same name is the same person. */
    @Transactional
    public UUID named(AppUser me, String name, UUID trade) {
        String clean = clean(name);
        List<UUID> known = jdbc.queryForList("select worker_id from site_worker_name where org_id = ? and lower(name) = lower(?)", UUID.class, me.getOrgId(), clean);
        if (!known.isEmpty()) {
            jdbc.update("update site_worker set archived_at = null, version = version + 1, updated_by = ?, updated_at = now() where id = ? and archived_at is not null", me.getId(), known.getFirst());
            return known.getFirst();
        }
        UUID id = jdbc.queryForObject("insert into site_worker (org_id, resource_id, created_by) values (?, ?, ?) returning id", UUID.class, me.getOrgId(), trade, me.getId());
        try {
            jdbc.update("insert into site_worker_name (worker_id, org_id, name) values (?, ?, ?)", id, me.getOrgId(), clean);
        } catch (DuplicateKeyException e) {
            throw taken(clean);
        }
        return id;
    }

    @Transactional
    public void add(AppUser me, NewPerson p) {
        requireWrite(me);
        String name = clean(p.name());
        if (!jdbc.queryForList("select 1 from site_worker_name where org_id = ? and lower(name) = lower(?)", me.getOrgId(), name).isEmpty()) throw taken(name);
        audit.log("CREW_PERSON_ADDED", "site_worker", named(me, name, trade(me, name, p.trade())), "{}");
    }

    /** T226: a list from the company's Excel, two columns. save false: only say what would happen. The page sends no other column. */
    public record Many(List<NewPerson> lines, boolean save) {}

    public record Wrong(int line, String name, String why) {}

    public record Result(int added, int known, List<Wrong> wrong) {}

    /** PT-18: a line that is wrong stops only itself; a name already there is left as it is, its trade too. */
    @Transactional
    public Result many(AppUser me, Many body) {
        requireWrite(me);
        List<NewPerson> lines = body == null || body.lines() == null ? List.of() : body.lines();
        if (lines.isEmpty() || lines.size() > 500) throw new BadRequestException("PEOPLE_LIST", "Collez entre 1 et 500 lignes à la fois.");
        java.util.Set<String> here = new java.util.HashSet<>(jdbc.queryForList("select lower(name) from site_worker_name where org_id = ?", String.class, me.getOrgId()));
        List<Wrong> wrong = new ArrayList<>();
        int added = 0, known = 0;
        for (int i = 0; i < lines.size(); i++) {
            NewPerson p = lines.get(i);
            try {
                String name = clean(p.name()), t = p.trade() == null ? "" : p.trade().trim().replaceAll("\\s+", " ");
                if (t.length() < 2 || t.length() > 60) throw new BadRequestException("LINE_NAME", "Il manque son métier.");
                if (t.chars().filter(Character::isDigit).count() >= 5) throw new BadRequestException("LINE_NAME", "Le métier est un mot, pas un numéro.");
                if (!here.add(name.toLowerCase(Locale.ROOT))) { known++; continue; }
                if (body.save()) named(me, name, trade(me, name, t));
                added++;
            } catch (BadRequestException e) {
                wrong.add(new Wrong(i + 1, p.name() == null ? "" : p.name().length() > 60 ? p.name().substring(0, 60) : p.name(), e.getMessage()));
            }
        }
        if (body.save() && added > 0) audit.log("CREW_PEOPLE_IMPORTED", "crew_setting", me.getOrgId(), "{\"people\":" + added + "}");
        return new Result(added, known, wrong);
    }

    @Transactional
    public void update(AppUser me, UUID id, NewPerson p) {
        requireWrite(me);
        seen(me, id);
        UUID trade = trade(me, p.name(), p.trade());
        String name = clean(p.name());
        int done = jdbc.update("""
                update site_worker set resource_id = ?, archived_at = case when ? then coalesce(archived_at, now()) end, version = version + 1, updated_by = ?, updated_at = now()
                 where id = ? and org_id = ? and version = ? and erased_at is null
                """, trade, Boolean.TRUE.equals(p.archived()), me.getId(), id, me.getOrgId(), p.version() == null ? -1 : p.version());
        if (done == 0) throw new BusinessRuleException("PERSON_CHANGED", "Une autre personne vient de changer cette ligne. Rouvrez-la, puis recommencez.");
        try {
            jdbc.update("update site_worker_name set name = ? where worker_id = ? and org_id = ?", name, id, me.getOrgId());
        } catch (DuplicateKeyException e) {
            throw taken(name);
        }
        audit.log("CREW_PERSON_CHANGED", "site_worker", id, "{}");
    }

    /** PT-9: the name goes out for good; the days worked stay, without a name. */
    @Transactional
    public void erase(AppUser me, UUID id) {
        if (!Boolean.TRUE.equals(me.getIsOwner())) throw new BusinessRuleException("OWNER_ONLY", "Seul le gérant efface un nom.");
        int done = jdbc.update("update site_worker set erased_at = now(), archived_at = coalesce(archived_at, now()), version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and erased_at is null",
                me.getId(), id, me.getOrgId());
        if (done == 0) throw new ResourceNotFoundException("PERSON_NOT_FOUND", "Personne introuvable.");
        jdbc.update("delete from site_worker_name where worker_id = ? and org_id = ?", id, me.getOrgId());
        audit.log("CREW_NAME_ERASED", "site_worker", id, "{}");
    }

    void requireOn(AppUser me) { if (!on(me.getOrgId())) throw new BusinessRuleException("NAMES_OFF", "HYDRA ne garde pas les noms dans votre entreprise : le gérant peut l'activer dans « Nos gens »."); }

    private void requireWrite(AppUser me) {
        requireOn(me);
        if (!writes(me)) throw new AccessDeniedException("People not changeable by this person");
    }

    private boolean writes(AppUser me) { return Boolean.TRUE.equals(jdbc.queryForObject("select hydra_has_permission(?, 'FIELD_CHECK')", Boolean.class, me.getId())); }

    private void seen(AppUser me, UUID id) {
        if (jdbc.queryForList("select 1 from site_worker w where w.id = ? and w.org_id = ? and " + SEEN, id, me.getOrgId(), me.getId(), me.getId(), me.getId()).isEmpty()) {
            throw new ResourceNotFoundException("PERSON_NOT_FOUND", "Personne introuvable.");
        }
    }

    UUID trade(AppUser me, String name, String trade) {
        String t = trade == null ? "" : trade.trim();
        if (t.length() < 2 || t.length() > 60) throw new BadRequestException("LINE_NAME", "« " + name + " » : dites son métier.");
        return resources.named(me, "PEOPLE", t);
    }

    static String clean(String name) {
        String n = name == null ? "" : name.trim().replaceAll("\\s+", " ");
        if (n.length() < 2 || n.length() > 60) throw new BadRequestException("PERSON_NAME", "Écrivez le nom utilisé sur le chantier (2 à 60 lettres).");
        if (n.chars().filter(Character::isDigit).count() >= 5) throw new BadRequestException("PERSON_NAME", "Un nom seulement : jamais un numéro de téléphone ou de carte d'identité.");
        return n;
    }

    private static BusinessRuleException taken(String name) { return new BusinessRuleException("PERSON_EXISTS", "« " + name + " » existe déjà. Ajoutez un surnom pour ne pas confondre deux personnes."); }
}
