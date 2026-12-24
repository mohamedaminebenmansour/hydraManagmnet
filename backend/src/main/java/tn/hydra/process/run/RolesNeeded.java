package tn.hydra.process.run;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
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

    private final JdbcTemplate jdbc;
    private final ProcessAccess processAccess;
    private final RoleAssignees roleAssignees;

    public RolesNeeded(JdbcTemplate jdbc, ProcessAccess processAccess, RoleAssignees roleAssignees) {
        this.jdbc = jdbc;
        this.processAccess = processAccess;
        this.roleAssignees = roleAssignees;
    }

    /**
     * GET — composite view: distinct assignee_role from steps of templates
     * enabled on this project (or all active org/system templates when no
     * project_process_template rows exist), each carrying the current assignee
     * (if any) + the candidate users the owner can pick from.
     *
     * Designed for the UI: a single round-trip returns the whole "Qui valide
     * quoi" table. No N+1 — candidates are resolved once per call (not per role).
     */
    public List<RoleNeeded> listRolesNeeded(Authentication auth, UUID projectId) {
        AppUser me = processAccess.currentUser(auth);
        UUID orgId = me.getOrgId();
        processAccess.requireProjectAccess(me, projectId);

        // ── (1) distinct assignee_role from steps of enabled templates ──
        // If project_process_template has rows for this project, restrict to
        // those that are enabled=true; otherwise all active org/system templates.
        Integer pptCount = jdbc.queryForObject(
                "select count(*) from project_process_template where project_id = ?",
                Integer.class, projectId);
        boolean hasProjectConfig = pptCount != null && pptCount > 0;

        String roleSql = hasProjectConfig
                ? """
                  select distinct pts.assignee_role
                  from process_template_step pts
                  join process_template pt on pt.id = pts.template_id
                  join project_process_template ppt
                       on ppt.template_id = pt.id and ppt.project_id = ?
                  where pt.active = true and ppt.enabled = true
                     and (pt.org_id = ? or pt.org_id is null)
                  order by pts.assignee_role asc
                  """
                : """
                  select distinct pts.assignee_role
                  from process_template_step pts
                  join process_template pt on pt.id = pts.template_id
                  where pt.active = true
                     and (pt.org_id = ? or pt.org_id is null)
                  order by pts.assignee_role asc
                  """;
        List<String> roleCodes = hasProjectConfig
                ? jdbc.queryForList(roleSql, String.class, projectId, orgId)
                : jdbc.queryForList(roleSql, String.class, orgId);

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
                from project_role_assignee pra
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
            out.add(new RoleNeeded(roleCode, currentAssignee, candidates));
        }
        return out;
    }
}
