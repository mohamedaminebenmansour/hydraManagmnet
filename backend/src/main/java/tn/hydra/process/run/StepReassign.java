package tn.hydra.process.run;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.process.ProcessService.ReassignStepRequest;
import tn.hydra.process.ProcessService.StepResult;
import tn.hydra.process.template.ProcessAccess;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Gives a waiting step to someone else (T14): the gérant or an admin of the chantier only (T52).
 */
@Service
public class StepReassign {

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final ProcessAccess processAccess;
    private final StepRights stepRights;

    public StepReassign(JdbcTemplate jdbc, EventLogService audit, ProcessAccess processAccess, StepRights stepRights) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.processAccess = processAccess;
        this.stepRights = stepRights;
    }

    @Transactional
    public StepResult reassignStep(Authentication auth, UUID instanceId,
                                    UUID stepInstanceId, ReassignStepRequest req) {
        AppUser me = processAccess.currentUser(auth);
        if (req == null || req.userId() == null) {
            throw new BadRequestException("USER_ID_REQUIRED",
                    "L'utilisateur cible est obligatoire (userId)");
        }
        UUID targetUserId = req.userId();

        // Load the instance + step in one JOIN (we need project_id for the
        // project_member check + the assignee_role for the OWNER special case).
        List<Map<String, Object>> rows = jdbc.queryForList(
                """
                select pi.id as instance_id, pi.org_id, pi.project_id, pi.status as instance_status,
                       psi.id as step_id, psi.status as step_status, psi.assignee_role
                from process_instance pi
                join process_step_instance psi on psi.instance_id = pi.id
                where pi.id = ? and psi.id = ? and pi.org_id = ?
                """,
                instanceId, stepInstanceId, me.getOrgId());
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("STEP_NOT_FOUND",
                    "Étape ou instance introuvable");
        }
        Map<String, Object> row = rows.get(0);
        UUID orgId = (UUID) row.get("org_id");
        UUID projectId = (UUID) row.get("project_id");
        String instanceStatus = (String) row.get("instance_status");
        String stepStatus = (String) row.get("step_status");
        String assigneeRole = (String) row.get("assignee_role");

        // (a) caller has org/project write access
        processAccess.requireProjectAccess(me, projectId);
        processAccess.requireProjectAdminOrOwner(me, projectId);

        // (b) instance RUNNING — otherwise there's no live step to reassign
        if (!"RUNNING".equalsIgnoreCase(instanceStatus)) {
            throw new BusinessRuleException("INSTANCE_NOT_RUNNING",
                    "Impossible de réaffecter une étape d'un processus " + instanceStatus);
        }

        // (c) step PENDING — DONE/REJECTED/SKIPPED steps are immutable
        if (!"PENDING".equalsIgnoreCase(stepStatus)) {
            throw new BusinessRuleException("STEP_NOT_PENDING",
                    "Seule une étape en attente peut être réaffectée (statut actuel: " + stepStatus + ")");
        }

        // (d) target user: in org + active
        Integer userCnt = jdbc.queryForObject(
                "select count(*) from app_user where id = ? and org_id = ? and coalesce(is_active, true) = true",
                Integer.class, targetUserId, orgId);
        if (userCnt == null || userCnt == 0) {
            throw new BadRequestException("UNKNOWN_USER",
                    "Utilisateur introuvable ou inactif");
        }

        // (e) For non-OWNER roles, target must be a project_member.
        // For OWNER role, target may be org owner OR project_member.
        boolean isOwnerRole = "OWNER".equalsIgnoreCase(assigneeRole);
        if (!isOwnerRole) {
            Integer pmCnt = jdbc.queryForObject(
                    "select count(*) from project_member where project_id = ? and user_id = ?",
                    Integer.class, projectId, targetUserId);
            if ((pmCnt == null || pmCnt == 0) && !stepRights.holdsRole(projectId, targetUserId, assigneeRole)) {
                throw new BadRequestException("USER_NOT_PROJECT_MEMBER",
                        "L'utilisateur n'est pas membre de ce projet (rôle " + assigneeRole + ")");
            }
        } else {
            // OWNER role: target may be the org owner OR a project_member
            Integer ownerOrPmCnt = jdbc.queryForObject(
                    """
                    select count(*) from (
                      select 1 from app_user u where u.id = ? and u.org_id = ? and u.is_owner = true
                      union all
                      select 1 from project_member pm where pm.project_id = ? and pm.user_id = ?
                    ) x
                    """,
                    Integer.class, targetUserId, orgId, projectId, targetUserId);
            if (ownerOrPmCnt == null || ownerOrPmCnt == 0) {
                throw new BadRequestException("USER_NOT_PROJECT_MEMBER",
                        "Pour le rôle OWNER : l'utilisateur doit être gérant de l'organisation ou membre du projet");
            }
        }

        // (f) Update the step's assignee_user_id
        jdbc.update(
                "update process_step_instance set assignee_user_id = ? where id = ?",
                targetUserId, stepInstanceId);

        // (g) Audit — PROCESS_STEP_REASSIGNED
        String comment = req.comment() == null ? "" :
                req.comment().replace("\\", "\\\\").replace("\"", "\\\"");
        audit.log("PROCESS_STEP_REASSIGNED", "process_step_instance", stepInstanceId,
                "{\"instanceId\":\"" + instanceId +
                "\",\"stepInstanceId\":\"" + stepInstanceId +
                "\",\"toUserId\":\"" + targetUserId + "\"" +
                (!comment.isBlank() ? ",\"comment\":\"" + comment + "\"" : "") + "}");

        return new StepResult(stepInstanceId, "PENDING");
    }
}
