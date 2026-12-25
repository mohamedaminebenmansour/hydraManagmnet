package tn.hydra.process.run;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.event.DomainEventService;
import tn.hydra.event.EventType;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.process.ProcessService.CompleteStepRequest;
import tn.hydra.process.ProcessService.StepResult;
import tn.hydra.process.ProcessSubjectHandler;
import tn.hydra.process.template.ProcessAccess;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static tn.hydra.process.template.ProcessText.jsonEscape;

/**
 * Approves a step (T14): checks who and the proof, then opens the next step or ends the request.
 */
@Service
public class StepApproval {

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final tn.hydra.cash.CashService cashService;
    private final DomainEventService domainEvents;
    private final ProcessAccess processAccess;
    private final StepAssignee stepAssignee;
    private final StepRights stepRights;
    private final DocumentOwner documentOwner;

    public StepApproval(JdbcTemplate jdbc, EventLogService audit, tn.hydra.cash.CashService cashService,
                        DomainEventService domainEvents, ProcessAccess processAccess, StepAssignee stepAssignee, StepRights stepRights,
                        DocumentOwner documentOwner) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.cashService = cashService;
        this.domainEvents = domainEvents;
        this.processAccess = processAccess;
        this.stepAssignee = stepAssignee;
        this.stepRights = stepRights;
        this.documentOwner = documentOwner;
    }

    @Transactional
    public StepResult completeStep(Authentication auth, UUID instanceId,
                                   UUID stepInstanceId, CompleteStepRequest req) {
        AppUser me = processAccess.currentUser(auth);

        // Load step + instance in one join (subject_type + subject_id needed for cash hook).
        // T69: « for update »: of two clicks at the same moment, the second waits, then reads that the step is done.
        List<Map<String, Object>> rows = jdbc.queryForList(
                """
                select psi.id, psi.instance_id, psi.status, psi.step_order,
                       psi.step_key, psi.assignee_user_id, psi.assignee_role,
                       psi.requires_attachment,
                       pi.version_id, pi.project_id, pi.status as instance_status,
                       pi.subject_type, pi.subject_id, pi.org_id, pi.created_by as requested_by,
                       coalesce(pts.approval_mode, 'ANY') as approval_mode
                from process_step_instance psi
                join process_instance pi on pi.id = psi.instance_id
                left join process_version_step pts
                       on pts.version_id = pi.version_id and pts.step_order = psi.step_order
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
        boolean requiresAttachment = Boolean.TRUE.equals(step.get("requires_attachment"));
        String subjectType = (String) step.get("subject_type");
        UUID subjectId = (UUID) step.get("subject_id");
        UUID orgId = (UUID) step.get("org_id");
        String stepKey = (String) step.get("step_key");
        String approvalMode = (String) step.get("approval_mode");

        // Permission
        stepRights.requireStepAccess(me, stepInstanceId, assigneeUserId, assigneeRole, projectId);

        // ── F7 (D135, segregation of duties): nobody approves their own request. The owner may, and it is
        //    recorded (STEP_OWNER_OVERRIDE, ownRequest = true). Preparation / execution steps are not visas.
        boolean ownRequest = stepRights.ownRequest(me, (UUID) step.get("requested_by"), stepKey);
        if (ownRequest) {
            if (!Boolean.TRUE.equals(me.getIsOwner())) {
                throw new BusinessRuleException("OWN_REQUEST",
                        "Vous ne pouvez pas viser votre propre demande : un autre valideur doit le faire.");
            }
            // ALL steps already write one STEP_OWNER_OVERRIDE below (with ownRequest): one record per decision.
            if (!"ALL".equals(approvalMode)) audit.log("STEP_OWNER_OVERRIDE", "process_step_instance", stepInstanceId,
                    "{\"instanceId\":\"" + instanceId + "\",\"stepKey\":\"" + jsonEscape(stepKey)
                            + "\",\"approver\":\"" + me.getId() + "\",\"ownRequest\":true}");
        }

        if (stepRights.aloneOnPayment(me, (UUID) step.get("requested_by"), instanceId, ((Number) step.get("step_order")).intValue())) {
            throw new BusinessRuleException("ALONE_ON_PAYMENT",
                    "Vous avez demandé ce paiement et dit que le travail est fait : une autre personne de la finance, ou le gérant, doit le payer.");
        }

        // ── TASK 1: Attachment guard ──────────────────────────────────
        // The step requires a proof document. The proof may be:
        //   (a) a document linked on this step via process_step_document
        //       (req.documentIds) — the approver attaches at decision time;
        //   (b) the payment-proof document already on the linked movement
        //       (movement.document_id, uploaded via the cash attachment endpoint).
        // Either counts. If neither is present → French 400 ATTACHMENT_REQUIRED.
        boolean hasStepDocs = req.documentIds() != null && !req.documentIds().isEmpty();
        boolean hasMovementDoc = false;
        BigDecimal assessedAmount = null;
        if ("CASH_MOVEMENT".equals(subjectType) && subjectId != null) {
            // queryForList (not queryForMap) so a missing movement doesn't
            // throw EmptyResultDataAccessException → 500. A missing movement
            // is unusual but possible (e.g. orphaned process instance from a
            // deleted test movement) — we degrade gracefully: no attachment
            // detected, no assessedAmount in the audit.
            List<Map<String, Object>> mvRows = jdbc.queryForList(
                    """
                    select document_id, amount from cash_movement
                    where id = ? and org_id = ?
                    """,
                    subjectId, orgId);
            if (!mvRows.isEmpty()) {
                Map<String, Object> mv = mvRows.get(0);
                hasMovementDoc = mv.get("document_id") != null;
                assessedAmount = (BigDecimal) mv.get("amount");
            }
        }
        boolean hasAttachment = hasStepDocs || hasMovementDoc;
        if (requiresAttachment && !hasAttachment) {
            throw new BadRequestException("ATTACHMENT_REQUIRED",
                    "Cette étape requiert une pièce justificative. " +
                    "Joignez la facture / le bon de livraison sur le mouvement " +
                    "ou téléversez-la ici avant d'approuver.");
        }

        // ── approval_mode = ALL: record this approver and only flip to DONE when
        //    every ACTIVE user holding the role on the chantier has approved. The
        //    step stays PENDING (and the instance stays RUNNING) until the last
        //    one. Required approvers = project_role_assignee (explicit per-chantier
        //    mapping) UNION project members holding the business role via
        //    user_role+role.code; both sides join app_user and filter is_active =
        //    true so a deactivated user neither blocks completion nor counts. The
        //    union is needed because project_role_assignee is unique per (project,
        //    role) (V27) — at most one user — so ALL steps that must require
        //    several approvers rely on the role-holder set. The org owner
        //    (is_owner) completes an ALL step at once regardless of pending
        //    approvers (STEP_OWNER_OVERRIDE audit). An empty required set
        //    (nobody active holds the role) degrades to single-approval
        //    completion (ALL == ANY).
        if ("ALL".equals(approvalMode)) {
            // Record this approver (idempotent per user).
            jdbc.update("""
                    insert into process_step_approval
                      (step_instance_id, user_id, org_id, comment)
                    values (?, ?, ?, ?)
                    on conflict (step_instance_id, user_id) do nothing
                    """, stepInstanceId, me.getId(), orgId, req.comment());

            // Owner override: the org owner completes an ALL step at once,
            // regardless of other pending approvers.
            if (Boolean.TRUE.equals(me.getIsOwner())) {
                audit.log("STEP_OWNER_OVERRIDE", "process_step_instance", stepInstanceId,
                        "{\"instanceId\":\"" + instanceId +
                        "\",\"stepKey\":\"" + jsonEscape(stepKey) +
                        "\",\"approver\":\"" + me.getId() + "\"" +
                        (subjectType != null ? ",\"subjectType\":\"" + jsonEscape(subjectType) + "\"" : "") +
                        (subjectId != null ? ",\"subjectId\":\"" + subjectId + "\"" : "") +
                        ",\"hasAttachment\":" + hasAttachment +
                        (assessedAmount != null ? ",\"assessedAmount\":" + assessedAmount : "") +
                        (ownRequest ? ",\"ownRequest\":true" : "") +
                        "}");
                // fall through to DONE + proceed.
            } else {
                // Required approvers = ACTIVE users holding the role on the chantier:
                // project_role_assignee UNION project members with the business role.
                // Inactive users are excluded from both sides (join app_user
                // is_active = true) so a deactivated approver neither blocks nor counts.
                List<UUID> required = jdbc.queryForList("""
                        select pra.user_id from project_role_assignee pra
                        join app_user u on u.id = pra.user_id and u.is_active = true
                        where pra.project_id = ? and upper(pra.role_code) = upper(?)
                        union
                        select pm.user_id from project_member pm
                        join app_user u on u.id = pm.user_id and u.is_active = true
                        join user_role ur on ur.user_id = pm.user_id
                        join role r on r.id = ur.role_id
                        where pm.project_id = ? and r.code = ?
                        """, UUID.class, projectId, assigneeRole, projectId, assigneeRole);

                if (!required.isEmpty()) {
                    Integer approvedByRequired = jdbc.queryForObject("""
                            select count(distinct psa.user_id) from process_step_approval psa
                            where psa.step_instance_id = ?
                              and psa.org_id = ?
                              and psa.user_id in (
                                  select pra.user_id from project_role_assignee pra
                                  join app_user u on u.id = pra.user_id and u.is_active = true
                                  where pra.project_id = ? and upper(pra.role_code) = upper(?)
                                  union
                                  select pm.user_id from project_member pm
                                  join app_user u on u.id = pm.user_id and u.is_active = true
                                  join user_role ur on ur.user_id = pm.user_id
                                  join role r on r.id = ur.role_id
                                  where pm.project_id = ? and r.code = ?
                              )
                            """, Integer.class, stepInstanceId, orgId,
                            projectId, assigneeRole, projectId, assigneeRole);
                    int approved = approvedByRequired == null ? 0 : approvedByRequired;
                    if (approved < required.size()) {
                        // Not everyone yet — step stays PENDING, instance stays RUNNING.
                        jdbc.update("update process_step_instance set comment = ? where id = ?",
                                req.comment(), stepInstanceId);
                        audit.log("STEP_PARTIAL_APPROVAL", "process_step_instance", stepInstanceId,
                                "{\"instanceId\":\"" + instanceId +
                                "\",\"stepKey\":\"" + jsonEscape(stepKey) +
                                "\",\"approver\":\"" + me.getId() + "\"" +
                                ",\"approvedCount\":" + approved +
                                ",\"requiredCount\":" + required.size() + "}");
                        return new StepResult(stepInstanceId, "PENDING");
                    }
                    // All required approvers have approved -> fall through to DONE.
                }
                // required empty -> degenerate (ALL == ANY): fall through to DONE.
            }
        }

        // Mark step DONE
        jdbc.update(
                """
                update process_step_instance
                set status = 'DONE', completed_at = now(), completed_by = ?, comment = ?
                where id = ?
                """,
                me.getId(), req.comment(), stepInstanceId);

        // Link documents
        if (req.documentIds() != null) {
            for (UUID docId : req.documentIds()) {
                jdbc.update(
                        """
                        insert into process_step_document (step_instance_id, document_id)
                        values (?, ?)
                        on conflict do nothing
                        """,
                        stepInstanceId, docId);
            }
        }

        UUID versionId = (UUID) step.get("version_id");
        int currentOrder = ((Number) step.get("step_order")).intValue();
        String currentKey = (String) step.get("step_key");

        // The next step of the circuit this request started with (CV1), whatever the settings say today.
        List<Map<String, Object>> nextSteps = jdbc.queryForList(
                """
                select step_order, step_key, name, assignee_role, requires_attachment
                from process_version_step
                where version_id = ? and step_order > ?
                order by step_order asc
                limit 1
                """,
                versionId, currentOrder);

        // ── TASK 3: Enriched audit — stepKey, comment, subjectType, subjectId,
        // hasAttachment, assessedAmount (cash subjects only). Lets the movement
        // timeline answer "who approved, with which document, on what amount".
        audit.log("STEP_COMPLETED", "process_step_instance", stepInstanceId,
                "{\"instanceId\":\"" + instanceId +
                "\",\"stepKey\":\"" + jsonEscape(stepKey) +
                "\",\"comment\":\"" + jsonEscape(req.comment()) + "\"" +
                (subjectType != null ? ",\"subjectType\":\"" + jsonEscape(subjectType) + "\"" : "") +
                (subjectId != null ? ",\"subjectId\":\"" + subjectId + "\"" : "") +
                ",\"hasAttachment\":" + hasAttachment +
                (assessedAmount != null ? ",\"assessedAmount\":" + assessedAmount : "") +
                "}");

        // If the actor is the substitute (acting on behalf of an absent/inactive
        // assignee), log STEP_COMPLETED_BY_SUBSTITUTE in addition to STEP_COMPLETED.
        if (!Objects.equals(me.getId(), assigneeUserId) && assigneeUserId != null) {
            Integer absentOrInactive = jdbc.queryForObject(
                    "select count(*) from app_user where id = ? and (is_active = false or (absent_until is not null and absent_until >= current_date))",
                    Integer.class, assigneeUserId);
            if (absentOrInactive != null && absentOrInactive > 0) {
                Integer subMatch = jdbc.queryForObject(
                        "select count(*) from project_role_assignee where project_id = ? and upper(role_code) = upper(?) and substitute_user_id = ?",
                        Integer.class, projectId, assigneeRole, me.getId());
                if (subMatch != null && subMatch > 0) {
                    String mainName = jdbc.queryForObject(
                            "select full_name from app_user where id = ?", String.class, assigneeUserId);
                    audit.log("STEP_COMPLETED_BY_SUBSTITUTE", "process_step_instance", stepInstanceId,
                            "{\"instanceId\":\"" + instanceId +
                            "\",\"stepKey\":\"" + jsonEscape(stepKey) +
                            "\",\"substitute\":\"" + me.getId() + "\"" +
                            ",\"onBehalfOf\":\"" + jsonEscape(mainName) + "\"" +
                            "}");
                }
            }
        }

        if (!nextSteps.isEmpty()) {
            Map<String, Object> next = nextSteps.get(0);
            int nextOrder = ((Number) next.get("step_order")).intValue();
            String nextKey = (String) next.get("step_key");
            String nextName = (String) next.get("name");
            String nextRole = (String) next.get("assignee_role");
            boolean nextRequiresAttachment = Boolean.TRUE.equals(next.get("requires_attachment"));

            UUID nextAssignee = stepAssignee.resolveAssigneeByRole(projectId, nextRole);

            UUID newStepId = UUID.randomUUID();
            jdbc.update(
                    """
                    insert into process_step_instance
                      (id, instance_id, step_order, step_key, name,
                       status, assignee_role, assignee_user_id, requires_attachment,
                       started_at, created_at)
                    values (?, ?, ?, ?, ?, 'PENDING', ?, ?, ?, now(), now())
                    """,
                    newStepId, instanceId, nextOrder, nextKey, nextName,
                    nextRole, nextAssignee, nextRequiresAttachment);

            jdbc.update(
                    "update process_instance set current_step_order = ?, updated_at = now() where id = ?",
                    nextOrder, instanceId);

            audit.log("STEP_STARTED", "process_step_instance", newStepId,
                    "{\"instanceId\":\"" + instanceId +
                    "\",\"stepKey\":\"" + jsonEscape(nextKey) +
                    "\",\"stepOrder\":" + nextOrder + "}");
        } else {
            // Last step completed → process COMPLETED
            jdbc.update(
                    "update process_instance set status = 'COMPLETED', updated_at = now() where id = ?",
                    instanceId);

            audit.log("PROCESS_COMPLETED", "process_instance", instanceId,
                    "{\"completedBy\":\"" + me.getId() + "\"}");

            // subjectType / subjectId / orgId already declared above (TASK 1/3 hoist)
            if ("CASH_MOVEMENT".equals(subjectType) && subjectId != null) {
                cashService.onProcessCompletedPostMovement(subjectId, me.getId());
            }
            if ("TICKET".equals(subjectType) && subjectId != null && orgId != null) {
                jdbc.update(
                        "update ticket set status = 'APPROVED', updated_at = now() where id = ? and org_id = ?",
                        subjectId, orgId);
                audit.log("TICKET_APPROVED_BY_PROCESS", "ticket", subjectId,
                        "{\"instanceId\":\"" + instanceId + "\",\"approvedBy\":\"" + me.getId() + "\"}");
            }
            // F7: other documents (BC…) — their module decides what « approved » means.
            ProcessSubjectHandler handler = documentOwner.subjectHandler(subjectType);
            if (handler != null && subjectId != null && orgId != null) {
                handler.onApproved(subjectId, orgId, me.getId());
            }
        }

        // Domain event: the step is DONE (an ALL-mode approval still waiting for others returned above).
        domainEvents.publish(orgId != null ? orgId : me.getOrgId(), EventType.PROCESS_STEP_COMPLETED,
                "process_step", stepInstanceId, projectId,
                DomainEventService.payload("instanceId", instanceId, "stepInstanceId", stepInstanceId,
                        "stepKey", stepKey, "subjectType", subjectType, "subjectId", subjectId));

        return new StepResult(stepInstanceId, "DONE");
    }
}
