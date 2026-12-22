package tn.hydra.process.run;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.process.ProcessService.RejectStepRequest;
import tn.hydra.process.ProcessService.StepResult;
import tn.hydra.process.ProcessSubjectHandler;
import tn.hydra.process.template.ProcessAccess;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static tn.hydra.process.template.ProcessText.jsonEscape;

/**
 * Refuses a step (T14): the request ends, the document is told.
 */
@Service
public class StepRefusal {

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final tn.hydra.cash.CashService cashService;
    private final ProcessAccess processAccess;
    private final StepRights stepRights;
    private final DocumentOwner documentOwner;

    public StepRefusal(JdbcTemplate jdbc, EventLogService audit, tn.hydra.cash.CashService cashService, ProcessAccess processAccess,
                       StepRights stepRights, DocumentOwner documentOwner) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.cashService = cashService;
        this.processAccess = processAccess;
        this.stepRights = stepRights;
        this.documentOwner = documentOwner;
    }

    @Transactional
    public StepResult rejectStep(Authentication auth, UUID instanceId,
                                 UUID stepInstanceId, RejectStepRequest req) {
        if (req.comment() == null || req.comment().isBlank()) {
            throw new BadRequestException("COMMENT_REQUIRED",
                    "Un commentaire est requis pour rejeter une étape");
        }

        AppUser me = processAccess.currentUser(auth);

        List<Map<String, Object>> rows = jdbc.queryForList(
                """
                select psi.id, psi.status, psi.step_key,
                       psi.assignee_user_id, psi.assignee_role,
                       pi.project_id, pi.status as instance_status,
                       pi.subject_type, pi.subject_id, pi.org_id
                from process_step_instance psi
                join process_instance pi on pi.id = psi.instance_id
                where psi.id = ? and psi.instance_id = ? and pi.org_id = ?
                for update of pi, psi   -- two people in the same second: the second one reads the decision of the first
                """,
                stepInstanceId, instanceId, me.getOrgId());

        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("STEP_NOT_FOUND",
                    "Étape introuvable sur cette instance");
        }
        Map<String, Object> step = rows.get(0);

        if (!"RUNNING".equals(step.get("instance_status"))) {
            throw new BusinessRuleException("INSTANCE_NOT_RUNNING",
                    "Cette demande est déjà terminée ou retirée : rechargez la page.");
        }
        if (!"PENDING".equals(step.get("status"))) {
            throw new BusinessRuleException("STEP_NOT_PENDING",
                    "Cette étape a déjà été traitée par une autre personne.");
        }

        UUID projectId = (UUID) step.get("project_id");
        UUID assigneeUserId = (UUID) step.get("assignee_user_id");
        String assigneeRole = (String) step.get("assignee_role");
        String stepKey = (String) step.get("step_key");
        String subjectType = (String) step.get("subject_type");
        UUID subjectId = (UUID) step.get("subject_id");
        UUID orgId = (UUID) step.get("org_id");

        stepRights.requireStepAccess(me, stepInstanceId, assigneeUserId, assigneeRole, projectId);

        // ── TASK 3: hasAttachment + assessedAmount for the audit (cash subjects) ──
        // queryForList (not queryForMap) so a missing movement doesn't throw
        // EmptyResultDataAccessException → 500. Same null-safe pattern as completeStep.
        boolean hasAttachment = false;
        BigDecimal assessedAmount = null;
        if ("CASH_MOVEMENT".equals(subjectType) && subjectId != null) {
            List<Map<String, Object>> mvRows = jdbc.queryForList(
                    "select document_id, amount from cash_movement where id = ? and org_id = ?",
                    subjectId, orgId);
            if (!mvRows.isEmpty()) {
                Map<String, Object> mv = mvRows.get(0);
                hasAttachment = mv.get("document_id") != null
                        || stepRights.countStepDocuments(stepInstanceId) > 0;
                assessedAmount = (BigDecimal) mv.get("amount");
            }
        }

        jdbc.update(
                """
                update process_step_instance
                set status = 'REJECTED', completed_at = now(), completed_by = ?, comment = ?
                where id = ?
                """,
                me.getId(), req.comment(), stepInstanceId);

        jdbc.update(
                "update process_instance set status = 'REJECTED', updated_at = now() where id = ?",
                instanceId);

        // ── TASK 3: Enriched audit — same shape as STEP_COMPLETED ──
        audit.log("STEP_REJECTED", "process_step_instance", stepInstanceId,
                "{\"instanceId\":\"" + instanceId +
                "\",\"stepKey\":\"" + jsonEscape(stepKey) +
                "\",\"comment\":\"" + jsonEscape(req.comment()) + "\"" +
                (subjectType != null ? ",\"subjectType\":\"" + jsonEscape(subjectType) + "\"" : "") +
                (subjectId != null ? ",\"subjectId\":\"" + subjectId + "\"" : "") +
                ",\"hasAttachment\":" + hasAttachment +
                (assessedAmount != null ? ",\"assessedAmount\":" + assessedAmount : "") +
                "}");

        audit.log("PROCESS_REJECTED", "process_instance", instanceId,
                "{\"rejectedBy\":\"" + me.getId() +
                "\",\"comment\":\"" + jsonEscape(req.comment()) + "\"}");

        if ("CASH_MOVEMENT".equals(subjectType) && subjectId != null && orgId != null) {
            cashService.handleProcessRejected(subjectId, orgId, me.getId());
        }
        // F7: other documents (BC…) — their module decides what « refused » means.
        ProcessSubjectHandler handler = documentOwner.subjectHandler(subjectType);
        if (handler != null && subjectId != null && orgId != null) {
            handler.onRejected(subjectId, orgId, me.getId(), req.comment());
        }

        return new StepResult(stepInstanceId, "REJECTED");
    }
}
