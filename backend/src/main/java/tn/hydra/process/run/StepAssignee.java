package tn.hydra.process.run;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Which person receives a step (T14): the one chosen for the chantier, their substitute when absent, else who holds the role.
 */
@Service
public class StepAssignee {

    private final JdbcTemplate jdbc;

    public StepAssignee(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Tries to resolve a specific user for the given business role on the project.
     * Returns null if nobody found (any user with that role may still act via role-check).
     * Picks the first alphabetically by email for determinism.
     *
     * NOTE: assignee_role is a BUSINESS role (FINANCE, ACHAT, CHEF_CHANTIER, etc.),
     * NOT a project_role (ADMIN/MANAGER/ENGINEER/VIEWER). The join must go through
     * user_role + role, not project_member.project_role.
     *
     * SPECIAL CASE: if the role is OWNER, return the org's owner directly (the owner
     * doesn't need to be a project_member to act on the project).
     *
     * V27 (TASK 1) — resolution order:
     *   1) project_role_assignee table (per-project explicit mapping);
     *      the mapping user is re-checked: still active; for non-OWNER roles
     *      still project_member (or, for OWNER role, may be org owner).
     *      If the mapping is stale, we fall through to the legacy path so the
     *      process still starts (don't hard-fail a payment because the finance
     *      user was removed from the project last week).
     *   2) OWNER → org owner directly (legacy).
     *   3) First active project_member holding that business role via user_role+role.code, somebody who is not absent if there is one (T334).
     */
    public UUID resolveAssigneeByRole(UUID projectId, String assigneeRole) {
        if (assigneeRole == null || assigneeRole.isBlank()) return null;

        // ── (1) V27 — explicit per-project mapping ────────────────────
        List<Map<String, Object>> mappingRows = jdbc.queryForList(
                """
                select pra.user_id, u.is_owner as user_is_owner, u.is_active as user_active,
                       u.absent_until as user_absent_until,
                       pm.user_id as pm_user_id,
                       pra.substitute_user_id, su.is_active as substitute_active,
                       su.absent_until as substitute_absent_until
                from project_role_assignee pra
                join app_user u on u.id = pra.user_id
                left join app_user su on su.id = pra.substitute_user_id
                left join project_member pm on pm.project_id = pra.project_id
                                          and pm.user_id = pra.user_id
                where pra.project_id = ? and upper(pra.role_code) = upper(?)
                limit 1
                """,
                projectId, assigneeRole);
        if (!mappingRows.isEmpty()) {
            Map<String, Object> row = mappingRows.get(0);
            UUID mappedUser = (UUID) row.get("user_id");
            boolean userActive = row.get("user_active") == null
                    || Boolean.TRUE.equals(row.get("user_active"));
            boolean userAbsent = isAbsent(row.get("user_absent_until"));
            boolean isOwnerRole = "OWNER".equalsIgnoreCase(assigneeRole);
            // For OWNER role: mapped user may be org owner OR a project_member.
            // For other roles: mapped user must be a project_member.
            boolean pmFound = row.get("pm_user_id") != null;
            if (userActive && !userAbsent && (isOwnerRole || pmFound)) {
                return mappedUser;
            }
            // Main person absent (inactive OR absent_until >= today) — fall back
            // to the substitute if set + active + not absent.
            UUID substitute = (UUID) row.get("substitute_user_id");
            if (substitute != null) {
                boolean subActive = row.get("substitute_active") == null
                        || Boolean.TRUE.equals(row.get("substitute_active"));
                boolean subAbsent = isAbsent(row.get("substitute_absent_until"));
                if (subActive && !subAbsent) {
                    return substitute;
                }
            }
            // Mapping is stale (user inactive, no usable substitute) → fall through
            // to the legacy path so the process still starts. The owner will be
            // able to reassign via the UI; for now the role-based fallback keeps
            // the workflow alive.
        }

        // ── (2) OWNER → look up the org's owner directly ──────────────
        if ("OWNER".equalsIgnoreCase(assigneeRole)) {
            List<UUID> ownerRows = jdbc.queryForList(
                    """
                    select u.id from app_user u
                    where u.org_id = (select org_id from project where id = ?)
                      and u.is_owner = true
                      and coalesce(u.is_active, true)
                    order by u.email asc
                    limit 1
                    """,
                    UUID.class, projectId);
            return ownerRows.isEmpty() ? null : ownerRows.get(0);
        }

        // ── (3) Other roles → must be a project_member AND hold the business role.
        //    Never a closed account (T334); a person who is there before one who is absent.
        List<UUID> rows = jdbc.queryForList(
                """
                select pm.user_id from project_member pm
                join app_user u on u.id = pm.user_id
                join user_role ur on ur.user_id = u.id
                join role r on r.id = ur.role_id
                where pm.project_id = ? and r.code = ? and coalesce(u.is_active, true)
                order by (u.absent_until is not null and u.absent_until >= current_date), u.email asc
                limit 1
                """,
                UUID.class, projectId, assigneeRole);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** A user is absent when absent_until >= today (null = not absent). */
    private static boolean isAbsent(Object absentUntil) {
        if (absentUntil == null) return false;
        if (absentUntil instanceof java.sql.Date d) {
            return !d.toLocalDate().isBefore(java.time.LocalDate.now());
        }
        if (absentUntil instanceof java.time.LocalDate ld) {
            return !ld.isBefore(java.time.LocalDate.now());
        }
        return false;
    }
}
