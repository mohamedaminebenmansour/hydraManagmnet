package tn.hydra.project;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.List;
import java.util.UUID;

/** T306 (docs/modules/project/fin-de-chantier.md): close a chantier, open it again, delete one that was created by mistake. */
@Service
public class SiteEndService {

    /** stops: why it cannot be deleted. open: what is not finished. Both in words. */
    public record End(boolean closed, List<String> open, List<String> stops) {}

    private record Site(UUID id, UUID org, String name, boolean closed) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final SiteEndQuery query;
    private final EventLogService audit;

    public SiteEndService(JdbcTemplate jdbc, AppUserRepository users, SiteEndQuery query, EventLogService audit) {
        this.jdbc = jdbc;
        this.users = users;
        this.query = query;
        this.audit = audit;
    }

    @Transactional
    public End read(Authentication auth, UUID id) {
        return end(site(auth, id));
    }

    @Transactional
    public End close(Authentication auth, UUID id) {
        Site s = site(auth, id);
        if (s.closed()) throw new BusinessRuleException("SITE_ALREADY_CLOSED", "Ce chantier est déjà clôturé.");
        jdbc.update("update project set status = 'CLOTURE' where id = ?", id);
        audit.log("PROJECT_CLOSED", "project", id, "{}");
        return read(auth, id);
    }

    @Transactional
    public End reopen(Authentication auth, UUID id) {
        Site s = site(auth, id);
        if (!s.closed()) throw new BusinessRuleException("SITE_ALREADY_OPEN", "Ce chantier est déjà ouvert.");
        jdbc.update("update project set status = 'ACTIF' where id = ?", id);
        audit.log("PROJECT_REOPENED", "project", id, "{}");
        return read(auth, id);
    }

    /** Only while nothing is written on it. Its name stays in the journal and in the history. */
    @Transactional
    public void delete(Authentication auth, UUID id) {
        Site s = site(auth, id);
        List<String> stops = query.stops(id);
        if (!stops.isEmpty()) throw full(s, String.join(", ", stops));
        try {
            query.dropUnusedBox(id);
            jdbc.update("delete from project where id = ?", id);
        } catch (DataIntegrityViolationException e) {   // a table written meanwhile, or one that nobody told SiteEndQuery about
            throw full(s, "des données enregistrées");
        }
        audit.log("PROJECT_DELETED", "project", id, "{\"name\":\"" + s.name().replace("\\", "\\\\").replace("\"", "\\\"") + "\"}");
    }

    private static BusinessRuleException full(Site s, String what) {
        return new BusinessRuleException("SITE_NOT_EMPTY", "Le chantier « " + s.name() + " » n'est pas vide, il ne se supprime pas : " + what + ". Vous pouvez le clôturer.");
    }

    private End end(Site s) {
        return new End(s.closed(), s.closed() ? List.of() : query.open(s.id()), query.stops(s.id()));
    }

    /** The chantier, held until the end, for who sees it. The head office is not a chantier. */
    private Site site(Authentication auth, UUID id) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        return jdbc.query("select id, org_id, name, status = 'CLOTURE' from project where id = ? and org_id = ? and kind = 'CHANTIER' and (? or hydra_sees_project(id, ?, 'PROJECT_READ')) for update",
                (rs, i) -> new Site(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBoolean(4)),
                id, me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable"));
    }
}
