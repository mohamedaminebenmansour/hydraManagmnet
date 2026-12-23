package tn.hydra.project.start;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.project.start.SiteStartQuery.State;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T62 (docs/modules/project/dossier-de-depart.md DD2, DD3): the start file of a chantier for this person, and what somebody said is not needed. */
@Service
public class SiteStartService {

    public record Missing(StartItem code, List<String> names, UUID target) {}

    public record Skipped(StartItem code, String reason, String by, LocalDate on) {}

    /** Only what this person may complete. All empty: nothing to show. */
    public record StartFile(List<Missing> missing, List<Skipped> skipped, List<StartItem> done) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final SiteStartQuery query;
    private final EventLogService audit;

    public SiteStartService(JdbcTemplate jdbc, AppUserRepository users, SiteStartQuery query, EventLogService audit) {
        this.jdbc = jdbc;
        this.users = users;
        this.query = query;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public StartFile read(Authentication auth, UUID project) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        StartFile file = new StartFile(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        if (!open(me, project)) return file;
        Map<StartItem, Skipped> skips = skips(me.getOrgId(), project);
        for (StartItem item : StartItem.values()) {
            if (!may(auth, me, project, item)) continue;
            State s = query.read(item, me.getOrgId(), project);
            if (s == null) continue;
            if (!s.missing()) file.done().add(item);
            else if (skips.containsKey(item)) file.skipped().add(skips.get(item));
            else file.missing().add(new Missing(item, s.names(), s.target()));
        }
        return file;
    }

    @Transactional
    public StartFile skip(Authentication auth, UUID project, StartItem item, String reason) {
        AppUser me = writer(auth, project, item);
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 3 || why.length() > 300) throw new BadRequestException("START_REASON", "Dites en quelques mots pourquoi ce n'est pas nécessaire (3 à 300 caractères).");
        State s = open(me, project) ? query.read(item, me.getOrgId(), project) : null;
        if (s == null || !s.missing()) throw new BusinessRuleException("START_NOT_MISSING", "Cette ligne ne manque plus : rechargez la page.");
        jdbc.update("""
                insert into project_start_skip (org_id, project_id, item, reason, created_by) values (?, ?, ?, ?, ?)
                on conflict (project_id, item) do update set reason = excluded.reason, created_by = excluded.created_by, created_at = now()
                """, me.getOrgId(), project, item.name(), why, me.getId());
        audit.log("SITE_START_SKIPPED", "project", project, "{\"item\":\"" + item + "\"}");
        return read(auth, project);
    }

    @Transactional
    public StartFile restore(Authentication auth, UUID project, StartItem item) {
        AppUser me = writer(auth, project, item);
        if (jdbc.update("delete from project_start_skip where org_id = ? and project_id = ? and item = ?", me.getOrgId(), project, item.name()) > 0) {
            audit.log("SITE_START_RESTORED", "project", project, "{\"item\":\"" + item + "\"}");
        }
        return read(auth, project);
    }

    private AppUser writer(Authentication auth, UUID project, StartItem item) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        open(me, project);
        if (!may(auth, me, project, item)) throw new AccessDeniedException("Vous ne pouvez pas décider cela sur ce chantier.");
        return me;
    }

    /** Is the chantier running? Not found when this person does not see it. */
    private boolean open(AppUser me, UUID project) {
        List<Boolean> found = jdbc.queryForList("select status = 'ACTIF' from project where id = ? and org_id = ? and kind = 'CHANTIER' and (? or hydra_sees_project(id, ?, 'PROJECT_READ'))",
                Boolean.class, project, me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId());
        if (found.isEmpty()) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        return found.getFirst();
    }

    /** The permission AND the chantier: « hydra_sees_project » alone does not read the permission of a member. */
    private boolean may(Authentication auth, AppUser me, UUID project, StartItem item) {
        return item.permissions().stream().anyMatch(p -> auth.getAuthorities().stream().anyMatch(a -> ("PERM_" + p).equals(a.getAuthority()))
                && (Boolean.TRUE.equals(me.getIsOwner()) || Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_project(?, ?, ?)", Boolean.class, project, me.getId(), p))));
    }

    private Map<StartItem, Skipped> skips(UUID org, UUID project) {
        Map<StartItem, Skipped> out = new EnumMap<>(StartItem.class);
        jdbc.query("""
                select s.item, s.reason, coalesce(u.full_name, u.email), (s.created_at at time zone 'Africa/Tunis')::date
                  from project_start_skip s join app_user u on u.id = s.created_by where s.org_id = ? and s.project_id = ?
                """, rs -> {
            StartItem item = StartItem.valueOf(rs.getString(1));
            out.put(item, new Skipped(item, rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class)));
        }, org, project);
        return out;
    }
}
