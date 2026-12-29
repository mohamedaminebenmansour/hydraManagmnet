package tn.hydra.process.run;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.process.ProcessService.RoleAssigneeItem;
import tn.hydra.process.ProcessService.RoleAssigneeResponse;
import tn.hydra.process.ProcessService.UpsertRoleAssigneesRequest;
import tn.hydra.process.template.ProcessAccess;
import tn.hydra.user.AppUser;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Who approves on a chantier, role by role, and their substitute (T14).
 */
@Service
public class RoleAssignees {

    /** The one person who checks the work of a chantier: not a role, a place on the chantier. */
    private static final String WORK_CHECK = "WORK_CHECK";

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final ProcessAccess processAccess;

    public RoleAssignees(JdbcTemplate jdbc, EventLogService audit, ProcessAccess processAccess) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.processAccess = processAccess;
    }

    /** GET — list all role→user mappings for this project. */
    public List<RoleAssigneeResponse> listRoleAssignees(Authentication auth, UUID projectId) {
        AppUser me = processAccess.currentUser(auth);
        processAccess.requireProjectAccess(me, projectId);
        return jdbc.queryForList(
                """
                select pra.role_code, pra.user_id, u.full_name as user_name, u.email as user_email,
                       pra.substitute_user_id, su.full_name as substitute_name,
                       u.absent_until as user_absent_until,
                       su.absent_until as substitute_absent_until
                from project_role_named pra
                join app_user u on u.id = pra.user_id
                left join app_user su on su.id = pra.substitute_user_id
                where pra.project_id = ?
                order by pra.role_code asc
                """,
                projectId)
                .stream()
                .map(r -> new RoleAssigneeResponse(
                        (String) r.get("role_code"),
                        (UUID) r.get("user_id"),
                        (String) r.get("user_name"),
                        (String) r.get("user_email"),
                        (UUID) r.get("substitute_user_id"),
                        (String) r.get("substitute_name"),
                        effectiveAbsence(r.get("user_absent_until")),
                        effectiveAbsence(r.get("substitute_absent_until"))))
                .toList();
    }

    /**
     * PUT — upsert batch. Body: { items: [ { roleCode, userId } ] }.
     *
     * Validation:
     *   - userId must exist + belong to caller's org
     *   - For non-OWNER roles, userId must be a project_member of the project
     *   - For OWNER role, userId may be the org owner OR a project_member
     *
     * Auth: org owner OR project ADMIN. We delegate to {@link #requireProjectAccess}
     * for read access, then check project ADMIN/owner for the write itself.
     */
    @Transactional
    public List<RoleAssigneeResponse> upsertRoleAssignees(Authentication auth, UUID projectId,
                                                            UpsertRoleAssigneesRequest req) {
        AppUser me = processAccess.currentUser(auth);
        UUID orgId = me.getOrgId();
        processAccess.requireProjectAccess(me, projectId);
        processAccess.requireProjectAdminOrOwner(me, projectId);

        if (req == null || req.items() == null) {
            throw new BadRequestException("EMPTY_BODY", "Aucun mappage fourni (items manquant)");
        }

        // Cache: all project members for this project (single query, not per item)
        Set<UUID> projectMembers = new HashSet<>(jdbc.queryForList(
                "select user_id from project_member where project_id = ?",
                UUID.class, projectId));

        // Cache: org owner id (for OWNER-role validation)
        UUID orgOwnerId = jdbc.queryForObject(
                "select id from app_user where org_id = ? and is_owner = true limit 1",
                UUID.class, orgId);

        for (RoleAssigneeItem item : req.items()) {
            if (item.roleCode() == null || item.roleCode().isBlank()) {
                throw new BadRequestException("ROLE_CODE_REQUIRED",
                        "Le code rôle est obligatoire pour chaque mappage");
            }
            if (item.userId() == null) {
                throw new BadRequestException("USER_ID_REQUIRED",
                        "L'utilisateur est obligatoire pour le rôle " + item.roleCode());
            }
            Naming.place(me, item.roleCode());
            Naming.other(me, item.userId());
            Naming.other(me, item.substituteUserId());
            // (a) user exists + in org
            Integer userCnt = jdbc.queryForObject(
                    "select count(*) from app_user where id = ? and org_id = ?",
                    Integer.class, item.userId(), orgId);
            if (userCnt == null || userCnt == 0) {
                throw new BadRequestException("UNKNOWN_USER",
                        "Utilisateur introuvable ou hors de votre organisation");
            }
            // (b) For non-OWNER roles, user must be a project_member
            boolean isOwnerRole = "OWNER".equalsIgnoreCase(item.roleCode());
            if (!isOwnerRole && !projectMembers.contains(item.userId())) {
                throw new BadRequestException("USER_NOT_PROJECT_MEMBER",
                        "L'utilisateur n'est pas membre de ce projet (rôle " + item.roleCode() + ")");
            }
            // T315: who checks the work of the site must be allowed to
            if (WORK_CHECK.equalsIgnoreCase(item.roleCode().trim())) {
                for (UUID person : java.util.Arrays.asList(item.userId(), item.substituteUserId())) {
                    if (person != null && !Boolean.TRUE.equals(jdbc.queryForObject("select hydra_can_check_entry(?, 'WORK', ?)", Boolean.class, projectId, person)))
                        throw new BadRequestException("MAY_NOT_CHECK", "Cette personne n'a pas le droit « Vérifier les saisies de terrain ». Choisissez une autre personne, ou donnez-lui ce droit dans « Rôles ».");
                }
            }
            // (c) For OWNER role, user may be org owner OR project_member
            if (isOwnerRole
                    && !Boolean.TRUE.equals(item.userId().equals(orgOwnerId))
                    && !projectMembers.contains(item.userId())) {
                throw new BadRequestException("USER_NOT_PROJECT_MEMBER",
                        "Pour le rôle OWNER : l'utilisateur doit être gérant de l'organisation ou membre du projet");
            }

            // Validate the substitute (if any): must be in the org; for non-OWNER
            // roles, must be a project member (same rules as the main user).
            UUID substituteId = item.substituteUserId();
            if (substituteId != null) {
                Integer subCnt = jdbc.queryForObject(
                        "select count(*) from app_user where id = ? and org_id = ?",
                        Integer.class, substituteId, orgId);
                if (subCnt == null || subCnt == 0) {
                    throw new BadRequestException("UNKNOWN_USER",
                            "Remplaçant introuvable ou hors de votre organisation");
                }
                if (!isOwnerRole && !projectMembers.contains(substituteId)) {
                    throw new BadRequestException("USER_NOT_PROJECT_MEMBER",
                            "Le remplaçant n'est pas membre de ce projet (rôle " + item.roleCode() + ")");
                }
            }

            // Upsert: ON CONFLICT (project_id, role_code) DO UPDATE
            jdbc.update(
                    """
                    insert into project_role_assignee (project_id, role_code, user_id, substitute_user_id, named_by, updated_at)
                    values (?, upper(?), ?, ?, ?, now())
                    on conflict (project_id, role_code)
                    do update set user_id = excluded.user_id,
                                  substitute_user_id = excluded.substitute_user_id,
                                  named_by = excluded.named_by, stopped_at = null,
                                  updated_at = now()
                    """,
                    projectId, item.roleCode().trim(), item.userId(), substituteId, me.getId());

            audit.log("PROJECT_ROLE_ASSIGNED", "project_role_assignee", projectId,
                    "{\"roleCode\":\"" + item.roleCode().trim().toUpperCase() +
                    "\",\"userId\":\"" + item.userId() + "\"" + (substituteId == null ? "" : ",\"substituteUserId\":\"" + substituteId + "\"") + "}");
        }

        return listRoleAssignees(auth, projectId);
    }

    /** DELETE — drop a single mapping (e.g. "remove the FINANCE → userA override"). */
    @Transactional
    public void deleteRoleAssignee(Authentication auth, UUID projectId, String roleCode) {
        AppUser me = processAccess.currentUser(auth);
        processAccess.requireProjectAccess(me, projectId);
        processAccess.requireProjectAdminOrOwner(me, projectId);

        if (roleCode == null || roleCode.isBlank()) {
            throw new BadRequestException("ROLE_CODE_REQUIRED", "Le code rôle est obligatoire");
        }
        Naming.place(me, roleCode);
        int rows = jdbc.update(
                "delete from project_role_assignee where project_id = ? and upper(role_code) = upper(?)",
                projectId, roleCode.trim());
        if (rows > 0) {
            audit.log("PROJECT_ROLE_UNASSIGNED", "project_role_assignee", projectId,
                    "{\"roleCode\":\"" + roleCode.trim().toUpperCase() + "\"}");
        }
    }

    /**
     * V44 helper — normalises a raw app_user.absent_until value (read via
     * JdbcTemplate, so typically a java.sql.Date) into a LocalDate, and
     * returns null when the person is not absent (null column) or when the
     * stored date is before today (the absence has already ended). A date
     * equal to today is still considered absent (absent_until &gt;= today).
     */
    public LocalDate effectiveAbsence(Object raw) {
        if (raw == null) return null;
        LocalDate d;
        if (raw instanceof LocalDate ld) {
            d = ld;
        } else if (raw instanceof java.sql.Date sd) {
            d = sd.toLocalDate();
        } else if (raw instanceof java.util.Date ud) {
            d = ud.toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDate();
        } else {
            d = LocalDate.parse(raw.toString());
        }
        return d.isBefore(LocalDate.now()) ? null : d;
    }
}
