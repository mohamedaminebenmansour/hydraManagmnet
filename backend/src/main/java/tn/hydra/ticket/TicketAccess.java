package tn.hydra.ticket;

import org.springframework.jdbc.core.JdbcTemplate;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Who may read a ticket: one answer for its pages, its photos and the papers linked to it. The lists use the same rule in SQL ({@code readVisibilityFragment}). */
public final class TicketAccess {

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

    boolean seesChantier(AppUser me, UUID projectId) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return true;
        Integer cnt = jdbc.queryForObject(
                "select case when hydra_sees_project(?, ?, 'TICKET_READ') then 1 else 0 end", Integer.class, projectId, me.getId());
        return cnt != null && cnt > 0;
    }
}
