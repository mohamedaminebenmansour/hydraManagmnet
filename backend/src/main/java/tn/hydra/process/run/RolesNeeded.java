package tn.hydra.process.run;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.process.ApprovalRuleService;
import tn.hydra.process.ProcessService.RoleAssigneeResponse;
import tn.hydra.process.ProcessService.RoleCandidate;
import tn.hydra.process.ProcessService.RoleNeeded;
import tn.hydra.process.template.ProcessAccess;
import tn.hydra.user.AppUser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Which roles the models of a chantier need, and who could hold them (T14). Writes nothing.
 */
@Service
public class RolesNeeded {

    /** V196, for the gérant only: a name that no longer counts until he confirms it. */
    public record ToConfirm(UUID userId, String userName, UUID substituteUserId, String substituteUserName) {}

    private final JdbcTemplate jdbc;
    private final ProcessAccess processAccess;
    private final RoleAssignees roleAssignees;
    private final ApprovalRuleService engine;

    public RolesNeeded(JdbcTemplate jdbc, ProcessAccess processAccess, RoleAssignees roleAssignees, ApprovalRuleService engine) {
        this.engine = engine;
        this.jdbc = jdbc;
        this.processAccess = processAccess;
        this.roleAssignees = roleAssignees;
    }

    /**
     * GET — composite view: distinct assignee_role from steps of the templates
     * in use on this project (the answer of the engine), each carrying the current assignee
     * (if any) + the candidate users the owner can pick from.
     *
     * Designed for the UI: a single round-trip returns the whole "Qui valide
     * quoi" table. No N+1 — candidates are resolved once per call (not per role).
     */
    public List<RoleNeeded> listRolesNeeded(Authentication auth, UUID projectId) {
        AppUser me = processAccess.currentUser(auth);
        UUID orgId = me.getOrgId();
        processAccess.requireProjectAccess(me, projectId);

        // ── (1) distinct assignee_role from the steps of the circuits the engine uses here (T301) ──
        List<String> roleCodes = jdbc.queryForList(
                "select distinct assignee_role from process_template_step where template_id = any(?::uuid[]) "
                        + "union select role_code from project_role_assignee where project_id = ? and stopped_at is not null order by 1",
                String.class, engine.usedOn(orgId, projectId), projectId);
        Map<String, ToConfirm> stopped = new HashMap<>();
        if (Naming.gerant(me)) jdbc.query("""
                select upper(a.role_code), a.user_id, u.full_name, a.substitute_user_id, s.full_name
                  from project_role_assignee a join app_user u on u.id = a.user_id left join app_user s on s.id = a.substitute_user_id
                 where a.project_id = ? and a.stopped_at is not null
                """, rs -> {
            stopped.put(rs.getString(1), new ToConfirm(rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5)));
        }, projectId);

        if (roleCodes.isEmpty()) {
            return List.of();
        }

        // ── (2) current mappings for this project (single query) ──
        Map<String, RoleAssigneeResponse> current = new HashMap<>();
        for (Map<String, Object> r : jdbc.queryForList(
                """
                select pra.role_code, pra.user_id, u.full_name as user_name, u.email as user_email,
                       pra.substitute_user_id, su.full_name as substitute_name,
                       u.absent_until as user_absent_until,
                       su.absent_until as substitute_absent_until
                from project_role_named pra
                join app_user u on u.id = pra.user_id
                left join app_user su on su.id = pra.substitute_user_id
                where pra.project_id = ?
                """, projectId)) {
            current.put(
                    String.valueOf(r.get("role_code")).toUpperCase(),
                    new RoleAssigneeResponse(
                            (String) r.get("role_code"),
                            (UUID) r.get("user_id"),
                            (String) r.get("user_name"),
                            (String) r.get("user_email"),
                            (UUID) r.get("substitute_user_id"),
                            (String) r.get("substitute_name"),
                            roleAssignees.effectiveAbsence(r.get("user_absent_until")),
                            roleAssignees.effectiveAbsence(r.get("substitute_absent_until"))));
        }

        // ── (3) candidate users — project members + org owner (single query) ──
        // The owner picks any project_member for any role; for OWNER role the
        // org owner is also a candidate. We deduplicate on user_id.
        // Only for who may choose them (DP-23): this list names everybody of the chantier.
        List<RoleCandidate> allCandidates = !processAccess.mayConfigure(me, projectId) ? List.of() : jdbc.queryForList(
                """
                select u.id, u.full_name, u.email, u.is_owner,
                       (pm.user_id is not null) as is_project_member,
                       u.absent_until
                from app_user u
                left join project_member pm on pm.project_id = ? and pm.user_id = u.id
                where u.org_id = ?
                  and (u.is_owner = true or pm.user_id is not null)
                  and coalesce(u.is_active, true) = true
                order by u.full_name asc
                """,
                projectId, orgId)
                .stream()
                .map(r -> new RoleCandidate(
                        (UUID) r.get("id"),
                        (String) r.get("full_name"),
                        (String) r.get("email"),
                        Boolean.TRUE.equals(r.get("is_owner")),
                        Boolean.TRUE.equals(r.get("is_project_member")),
                        roleAssignees.effectiveAbsence(r.get("absent_until"))))
                .toList();

        // ── (4) assemble per role ──
        // For OWNER role, candidates include the org owner + project_members.
        // For other roles, candidates = project_members only (the OWNER role
        // explicitly allows non-member org owners; other roles require project
        // membership — enforced at upsert time).
        List<RoleNeeded> out = new ArrayList<>();
        for (String roleCode : roleCodes) {
            RoleAssigneeResponse currentAssignee = current.get(roleCode.toUpperCase());
            List<RoleCandidate> candidates = "OWNER".equalsIgnoreCase(roleCode)
                    ? allCandidates
                    : allCandidates.stream().filter(RoleCandidate::isProjectMember).toList();
            out.add(new RoleNeeded(roleCode, currentAssignee, stopped.get(roleCode.toUpperCase()), candidates));
        }
        return out;
    }
}
