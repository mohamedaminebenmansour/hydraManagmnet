package tn.hydra.ticket;

import org.springframework.jdbc.core.JdbcTemplate;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Who may read a ticket: one answer for its pages, its photos and the papers linked to it. The lists use the same rule in SQL ({@code readVisibilityFragment}). */
public final class TicketAccess {

    static final Set<String> OVER = Set.of("CLOSED", "CANCELLED", "AS_BUILT");

    private final JdbcTemplate jdbc;

    public TicketAccess(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** False when the ticket does not exist in the company of this person. */
    public boolean canOpen(AppUser me, UUID ticketId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select type, project_id, assigned_to, created_by, is_private from ticket where id = ? and org_id = ?", ticketId, me.getOrgId());
        return !rows.isEmpty() && canRead(me, rows.get(0));
    }

    boolean canRead(AppUser me, Map<String, Object> t) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return true;
        if (me.getId().equals(t.get("created_by"))) return true;
        if (me.getId().equals(t.get("assigned_to"))) return true;
        UUID projectId = (UUID) t.get("project_id");
        // a private task, or a task of the office: only its creator, its responsible person and the gérant
        if ("TACHE".equals(t.get("type")) && (Boolean.TRUE.equals(t.get("is_private")) || projectId == null)) return false;
        return projectId == null || seesChantier(me, projectId);
    }

    public record Taker(UUID id, String name, String role) {}

    /** T336: who may have this ticket: works in the company, and may act on the tickets of its chantier; the people of the chantier first. */
    List<Taker> takers(AppUser me, UUID projectId) {
        return jdbc.query("""
                select u.id, coalesce(u.full_name, u.email), case when u.is_owner then 'Gérant' else (select min(r.label) from user_role k join role r on r.id = k.role_id where k.user_id = u.id) end
                  from app_user u where u.org_id = ? and u.is_active and hydra_has_permission(u.id, 'TICKET_WRITE') and (?::uuid is null or hydra_sees_project(?, u.id, 'TICKET_READ'))
                 order by exists (select 1 from project_member m where m.project_id = ? and m.user_id = u.id) desc, 2
                """, (rs, i) -> new Taker(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), me.getOrgId(), projectId, projectId, projectId);
    }

    /** « Confier à… »: the name of the person, when this ticket still waits and this person may have it. */
    String requireTaker(AppUser me, UUID projectId, String status, UUID person) {
        if (OVER.contains(status)) throw new BusinessRuleException("TICKET_OVER", "Ce signalement est terminé : il ne se confie plus.");
        return takers(me, projectId).stream().filter(p -> p.id().equals(person)).findFirst().map(Taker::name)
                .orElseThrow(() -> new BusinessRuleException("NOT_FOR_THIS_PERSON", "Cette personne ne voit pas les signalements de ce chantier, ou elle n'est plus dans l'entreprise."));
    }

    /** T363 (PB10): who checks the work of a chantier may close its problems, and give them. */
    boolean checks(AppUser me, UUID projectId) {
        return projectId != null && Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_project(?, ?, 'FIELD_CHECK') and hydra_has_permission(?, 'FIELD_CHECK')", Boolean.class, projectId, me.getId(), me.getId()));
    }

    /** T391: told of it beside its responsible person, so this person may answer too. */
    boolean told(AppUser me, UUID ticket) { return !jdbc.queryForList("select 1 from ticket_told where ticket_id = ? and user_id = ? and org_id = ?", ticket, me.getId(), me.getOrgId()).isEmpty(); }

    boolean seesChantier(AppUser me, UUID projectId) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return true;
        Integer cnt = jdbc.queryForObject(
                "select case when hydra_sees_project(?, ?, 'TICKET_READ') then 1 else 0 end", Integer.class, projectId, me.getId());
        return cnt != null && cnt > 0;
    }
}
