package tn.hydra.stock;

import java.util.List;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.project.NewSite;
import tn.hydra.user.AppUser;

/**
 * T200 (INVENTED-MONTH.md F6): the store of a chantier. The first delivery of a new chantier was refused because nobody had made its store, and who receives cannot make one.
 * Nobody creates it: it is made with the chantier (T341), or with the first material that arrives on an older one. Its name can be changed in « Emplacements ».
 */
@Component
public class SitePlaces {

    public static final String NEW = "Dépôt du chantier (créé avec cette livraison)";

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public SitePlaces(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public boolean none(AppUser me, UUID project) { return stores(me, project).isEmpty(); }

    /** T341: a transfer or a delivery has a place from the first day. */
    @EventListener
    void on(NewSite site) { only(site.by(), site.id()); }

    /** Nobody said where: the only store of the chantier, made now if there is none. With several, a person chooses. The caller has checked that this person sees the chantier. */
    @Transactional
    public UUID only(AppUser me, UUID project) {
        jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 200))", String.valueOf(project));      // two deliveries at the same second: one store
        List<UUID> stores = stores(me, project);
        if (stores.size() > 1) throw new BadRequestException("LOCATION_REQUIRED", "Dites où le matériel est allé.");
        if (!stores.isEmpty()) return stores.getFirst();
        UUID id = jdbc.queryForObject("""
                insert into stock_location (org_id, type, project_id, name, created_by)
                select p.org_id, 'SITE', p.id, left('Dépôt ' || p.name, 120), ? from project p where p.id = ? and p.org_id = ? returning id
                """, UUID.class, me.getId(), project, me.getOrgId());
        audit.log("STOCK_LOCATION_CREATED", "stock_location", id, "{\"type\":\"SITE\",\"first\":true,\"projectId\":\"" + project + "\"}");
        return id;
    }

    private List<UUID> stores(AppUser me, UUID project) {
        return jdbc.queryForList("select id from stock_location where org_id = ? and project_id = ? and type = 'SITE' and active order by created_at", UUID.class, me.getOrgId(), project);
    }
}
