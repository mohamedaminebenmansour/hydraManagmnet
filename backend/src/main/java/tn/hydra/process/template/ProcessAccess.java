package tn.hydra.process.template;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.List;
import java.util.UUID;

/**
 * Who may use the workflow of a chantier (T14): gérant, admin of the chantier, person who sees it.
 * Who may act on a step is asked to the database ({@code hydra_holds_role}), not here.
 */
@Service
public class ProcessAccess {

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public ProcessAccess(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    /** Returns the authenticated user from app_user via plain JDBC. */
    public AppUser currentUser(Authentication auth) {
        String email = auth.getName();
        return users.findByEmail(email)
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + email));
    }

    /**
     * Enforces: caller is org owner OR a member of the given project.
     * Throws ResourceNotFoundException (→ 404) so we never reveal project existence
     * to non-members.
     */
    public void requireProjectAccess(AppUser me, UUID projectId) {
        requireProjectAccess(me, projectId, "PROJECT_READ");
    }

    /** F7: same rule, for the tool that starts the visa (e.g. STOCK_VIEW for a BC). */
    public void requireProjectAccess(AppUser me, UUID projectId, String permission) {
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        if (owner && projectId == null) return;
        Integer cnt = owner ? jdbc.queryForObject("select count(*) from project where id = ? and org_id = ?", Integer.class, projectId, me.getOrgId())
                : jdbc.queryForObject("select case when hydra_sees_project(?, ?, ?) then 1 else 0 end", Integer.class, projectId, me.getId(), permission);
        if (cnt == null || cnt == 0) {
            throw new ResourceNotFoundException("PROJECT_NOT_FOUND",
                    "Projet introuvable ou accès refusé");
        }
    }

    /**
     * Enforces: caller is org owner OR is_owner flag.
     * Used for template admin operations.
     */
    /** F5 (BE-12): permission PROCESS_ADMIN, not the role name; the company owner holds every permission. */
    public void requireOwner(AppUser me) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return;
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        boolean allowed = auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "PERM_PROCESS_ADMIN".equals(a.getAuthority()));
        if (!allowed) {
            throw new BusinessRuleException("OWNER_ONLY",
                    "Permission manquante : configuration des circuits (PROCESS_ADMIN).");
        }
    }

    /** Who chooses the persons of the circuits: the gérant, PROCESS_ADMIN, or the administrator of the chantier. */
    public boolean mayConfigure(AppUser me, UUID projectId) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return true;
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select hydra_has_permission(?, 'PROCESS_ADMIN')
                    or exists (select 1 from project_member where project_id = ? and user_id = ? and upper(project_role) = 'ADMIN')
                """, Boolean.class, me.getId(), projectId, me.getId()));
    }

    /**
     * Write-guard: caller must be org owner OR project_member with
     * project_role='ADMIN'. Mirrors STANDING RULE 5: "Only project admin /
     * org owner may set mappings." Project MANAGER is not enough — config
     * changes should require ADMIN (mirrors the existing assignTemplateToProject
     * which uses requireOwner).
     */
    public void requireProjectAdminOrOwner(AppUser me, UUID projectId) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return;
        List<String> roles = jdbc.queryForList(
                "select project_role from project_member where project_id = ? and user_id = ?",
                String.class, projectId, me.getId());
        if (roles.stream().noneMatch("ADMIN"::equalsIgnoreCase)) {
            throw new BusinessRuleException("FORBIDDEN",
                    "Seul le gérant ou un administrateur du chantier peut faire cette action.");
        }
    }
}
