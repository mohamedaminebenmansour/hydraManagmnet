package tn.hydra.stock;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

/** T143 (suivi-materiel.md MV3): one place for one subcontractor on one chantier. Nobody creates it: it is made the first time he receives something. */
@Component
public class HolderPlaces {

    public record Holder(UUID id, String name) {}

    private final JdbcTemplate jdbc;

    public HolderPlaces(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Who can hold material of this chantier: a subcontractor with a contract on it. */
    public List<Holder> of(AppUser me, UUID project) {
        return jdbc.query("""
                select distinct t.id, t.name from sub_contract c join party t on t.id = c.party_id
                 where c.org_id = ? and c.project_id = ? and c.archived_at is null order by t.name
                """, (rs, i) -> new Holder(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), project);
    }

    public Holder require(AppUser me, UUID project, UUID party) {
        return of(me, project).stream().filter(h -> h.id().equals(party)).findFirst()
                .orElseThrow(() -> new BadRequestException("HOLDER_UNKNOWN", "Ce sous-traitant n'a pas de contrat sur ce chantier."));
    }

    /** The caller has checked that this person sees the chantier. */
    @Transactional
    public UUID place(AppUser me, UUID project, UUID party) {
        Holder h = require(me, project, party);
        jdbc.update("""
                insert into stock_location (org_id, type, project_id, party_id, name, created_by) values (?, 'HOLDER', ?, ?, ?, ?)
                on conflict (org_id, project_id, party_id) where type = 'HOLDER' and active do nothing
                """, me.getOrgId(), project, party, "Chez " + h.name(), me.getId());
        return jdbc.queryForObject("select id from stock_location where org_id = ? and project_id = ? and party_id = ? and type = 'HOLDER' and active", UUID.class, me.getOrgId(), project, party);
    }
}
