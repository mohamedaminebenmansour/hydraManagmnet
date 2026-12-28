package tn.hydra.process;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.process.run.ApprovalDesk;
import tn.hydra.process.run.MyTasks;
import tn.hydra.process.run.RequestReads;
import tn.hydra.process.run.RequestStart;
import tn.hydra.process.run.RoleAssignees;
import tn.hydra.process.run.RolesNeeded;
import tn.hydra.process.run.StepApproval;
import tn.hydra.process.run.StepReassign;
import tn.hydra.process.run.StepRefusal;
import tn.hydra.process.template.ProjectTemplates;
import tn.hydra.process.template.TemplateReads;
import tn.hydra.process.template.TemplateSentence;
import tn.hydra.process.template.TemplateSteps;
import tn.hydra.process.template.TemplateWriter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Process engine service — single-file, pure JdbcTemplate, no JPA flush risk.
 *
 * Permission model (clear contract used everywhere):
 *  - Org OWNER:          may do everything in their org.
 *  - Project member:     may start a process on that project.
 *  - Step assignee:      may complete / reject their own PENDING step
 *                        (assignee_user_id = me, OR my project_role = assignee_role).
 *  - Complete / reject fallback: if assignee_user_id is null, any project member whose
 *    project_role matches the step's assignee_role may act.
 */
@Service
public class ProcessService {

    // ═══════════════════════════════════════════════════════════════
    // REQUEST / RESPONSE RECORDS
    // ═══════════════════════════════════════════════════════════════

    public record StartProcessCommand(UUID projectId, String templateKey, String subjectType, UUID subjectId) {}

    public record CompleteStepRequest(String comment, List<UUID> documentIds) {}

    public record RejectStepRequest(String comment) {}

    public record CancelRequest(String reason) {}

    /** TASK 3 — body for POST /steps/{stepInstanceId}/reassign. */
    public record ReassignStepRequest(UUID userId, String comment) {}

    /** Returned after start — 201 */
    public record StartProcessResponse(UUID id, String status, UUID projectId,
                                       String templateKey, String subjectType, UUID subjectId,
                                       // TASK 3 — guardrails: warnings when a step's role has no
                                       // user mapped (process still starts; the role-based
                                       // fallback keeps it alive).
                                       List<String> warnings) {

        /** Backwards-compatible 6-field constructor (no warnings → empty list). */
        public StartProcessResponse(UUID id, String status, UUID projectId,
                                     String templateKey, String subjectType, UUID subjectId) {
            this(id, status, projectId, templateKey, subjectType, subjectId, List.of());
        }
    }

    /** One line on the timeline steps list. */
    public record StepView(
            UUID stepInstanceId,
            int stepOrder,
            String stepKey,
            String name,
            String status,
            String assigneeRole,
            UUID assigneeUserId,
            String assigneeName,
            boolean requiresAttachment,
            Instant startedAt,
            Instant completedAt,
            String comment,
            List<UUID> documentIds,
            String note) {}

    /** Full traceability view. */
    public record ProcessTimeline(
            UUID instanceId,
            UUID projectId,
            String projectName,
            String status,
            String templateKey,
            String templateName,
            String subjectType,
            UUID subjectId,
            Instant createdAt,
            UUID createdBy,
            String createdByName,
            int currentStepOrder,
            List<StepView> steps) {}

    // ═══════════════════════════════════════════════════════════════
    // APPROVAL DESK (TASK 1) — single payload for an approver to decide
    // on a CASH_MOVEMENT-linked process step. One JOINed query + one
    // step-list query — no per-field N+1.
    // ═══════════════════════════════════════════════════════════════

    /** One previous/completed step shown in the desk's mini-timeline. */
    public record DeskStepView(
            int stepOrder,
            String stepKey,
            String name,
            String status,
            String assigneeRole,
            String assigneeName,
            Instant completedAt,
            String comment,
            String note) {}

    /**
     * Approval desk response — everything an approver needs to decide on a
     * CASH_MOVEMENT-linked payment step, in a single round-trip.
     *
     * <p>Flags:
     * <ul>
     *   <li>{@code canComplete} / {@code canReject} — true only if the caller
     *       is the step's assignee (or owner, or holds the business role on
     *       the project). Mirrors {@link #requireStepAccess}.</li>
     *   <li>{@code requiresAttachment} — copied from the step template flag.</li>
     *   <li>{@code hasAttachment} — true if the linked movement has a
     *       document_id set (the payment-proof uploaded via the movement
     *       attachment endpoint) OR a process_step_document row exists.</li>
     * </ul>
     *
     * <p>Cash fields are populated only when {@code subjectType == CASH_MOVEMENT};
     * for other subjects the endpoint returns 400 SUBJECT_NOT_SUPPORTED_FOR_DESK.
     */
    public record ApprovalDeskResponse(
            // ── process step + instance context ──
            UUID stepInstanceId,
            UUID instanceId,
            String templateKey,
            String templateName,
            String instanceStatus,
            int currentStepOrder,
            String currentStepKey,
            String currentStepName,
            String currentStepRole,
            UUID assigneeUserId,
            String assigneeName,
            boolean requiresAttachment,
            // ── subject identification ──
            String subjectType,
            UUID subjectId,
            // ── cash movement payload (CASH_MOVEMENT only) ──
            UUID movementId,
            String movementLabel,
            String movementDate,
            String movementType,
            String movementStatus,
            BigDecimal assessedAmount,
            BigDecimal claimedAmount,
            BigDecimal varianceAmount,
            String varianceReason,
            String paymentMode,
            String paymentRef,
            String voucherNo,
            String nature,
            String invoiceRef,
            // ── linked entities (names — JOINed, no N+1) ──
            UUID projectId,
            String projectName,
            UUID partyId,
            String partyName,
            String partyType,
            UUID fromPotId,
            String fromPotName,
            // ── proof document ──
            UUID documentId,
            String documentName,
            // ── flags ──
            boolean canComplete,
            boolean canReject,
            boolean hasAttachment,
            // ── mini-timeline (previous steps), and the checks of the company the author went past (D249) ──
            List<DeskStepView> steps, List<String> said) {}

    /** Minimal result returned after complete / reject. */
    public record StepResult(UUID stepInstanceId, String newStatus) {}

    /** Cross-project task for the "My Tasks" screen. */
    public record MyTaskSummary(
            UUID stepInstanceId,
            UUID instanceId,
            UUID projectId,
            String projectName,
            String templateKey,
            String templateName,
            String subjectType,
            UUID subjectId,
            String stepKey,
            String stepName,
            String status,
            String assigneeRole,
            UUID assigneeUserId,
            String assigneeName,
            boolean requiresAttachment,
            Instant startedAt,
            // Subject display info (cash payments): label + amount when the
            // subject is a CASH_MOVEMENT — filled via LEFT JOIN, null otherwise.
            // Lets "Mes tâches" show "Paiement — 2 500,000 TND" without N+1.
            String subjectLabel,
            java.math.BigDecimal subjectAmount,
            // due_days SLA: true when a PENDING step started more than due_days
            // days ago (null due_days => never late).
            boolean late,
            // When the substitute sees a step (the main assignee is absent/inactive),
            // this is the main person's full name; null otherwise.
            String onBehalfOf) {

        public MyTaskSummary withOnBehalfOf(String onBehalf) {
            return new MyTaskSummary(stepInstanceId, instanceId, projectId, projectName,
                    templateKey, templateName, subjectType, subjectId, stepKey, stepName,
                    status, assigneeRole, assigneeUserId, assigneeName, requiresAttachment,
                    startedAt, subjectLabel, subjectAmount, late, onBehalf);
        }
    }

    /** One pending approval on a chantier (the "En attente" block). */
    public record PendingApproval(
            UUID stepInstanceId,
            UUID instanceId,
            String templateName,
            String stepName,
            String assigneeRole,
            String assigneeName,
            String subjectLabel,
            java.math.BigDecimal subjectAmount,
            Instant startedAt,
            Integer dueDays,
            boolean late,
            Integer daysWaiting) {}

    /** Summary row for the project chantier screen. */
    public record ProcessInstanceSummary(
            UUID id,
            String templateKey,
            String templateName,
            String status,
            String subjectType,
            UUID subjectId,
            Instant createdAt,
            int currentStepOrder,
            String currentStepName,
            // Extra fields for owner visibility (who is responsible right now)
            String currentAssigneeName,
            String currentAssigneeRole,
            int totalSteps) {}

    /** Template option for dropdowns / project config. */
    public record TemplateOption(UUID id, String key, String name, boolean active,
                                  String description) {
        /** Backwards-compatible 4-field constructor (description = null). */
        public TemplateOption(UUID id, String key, String name, boolean active) {
            this(id, key, name, active, null);
        }
    }

    /** Template option + its steps (ordered by step_order), for the owner's Processus page. */
    public record AdminTemplateOption(UUID id, String key, String name, boolean active,
                                      String description, List<TemplateStepView> steps) {}

    /** Full template detail (for admin screens). */
    public record TemplateDetail(
            UUID id, String key, String name, UUID orgId, boolean active,
            String description,
            Instant createdAt, List<TemplateStepView> steps,
            // Rule-builder fields (V38 columns).
            String subjectType, Map<String, Object> conditions, Integer priority,
            /** Requests of the company still running: each keeps the circuit it started with (V128). */
            int running) {
        /** Backwards-compatible 7-field constructor (description + rule fields = null). */
        public TemplateDetail(UUID id, String key, String name, UUID orgId, boolean active,
                               Instant createdAt, List<TemplateStepView> steps) {
            this(id, key, name, orgId, active, null, createdAt, steps, null, null, null, 0);
        }
    }

    public record TemplateStepView(
            UUID id, int stepOrder, String stepKey, String name,
            String assigneeRole, boolean requiresAttachment,
            // Rule-builder fields (V38 columns).
            String approvalMode, Integer dueDays) {}

    // Template management request records
    public record CreateTemplateRequest(String key, String name, String description,
                                        String subjectType,
                                        Map<String, Object> conditions,
                                        Integer priority) {
        /** Backwards-compatible 2-field constructor. */
        public CreateTemplateRequest(String key, String name) { this(key, name, null, null, null, null); }
        /** Backwards-compatible 3-field constructor. */
        public CreateTemplateRequest(String key, String name, String description) {
            this(key, name, description, null, null, null);
        }
    }

    public record UpdateTemplateRequest(String name, Boolean active, String description,
                                        String subjectType,
                                        Map<String, Object> conditions,
                                        Integer priority) {
        /** Backwards-compatible 2-field constructor. */
        public UpdateTemplateRequest(String name, Boolean active) { this(name, active, null, null, null, null); }
        /** Backwards-compatible 3-field constructor. */
        public UpdateTemplateRequest(String name, Boolean active, String description) {
            this(name, active, description, null, null, null);
        }
    }

    public record CreateStepRequest(int stepOrder, String stepKey, String name,
                                    String assigneeRole, boolean requiresAttachment,
                                    String approvalMode, Integer dueDays) {
        /** Backwards-compatible 5-field constructor. */
        public CreateStepRequest(int stepOrder, String stepKey, String name,
                                 String assigneeRole, boolean requiresAttachment) {
            this(stepOrder, stepKey, name, assigneeRole, requiresAttachment, null, null);
        }
    }

    public record UpdateStepRequest(String name, String assigneeRole,
                                    boolean requiresAttachment, Integer stepOrder,
                                    String approvalMode, Integer dueDays) {
        /** Backwards-compatible 4-field constructor. */
        public UpdateStepRequest(String name, String assigneeRole,
                                 boolean requiresAttachment, Integer stepOrder) {
            this(name, assigneeRole, requiresAttachment, stepOrder, null, null);
        }
    }

    // Project template assignment
    public record AssignTemplateRequest(String templateKey, boolean enabled,
                                        String defaultForSubjectType,
                                        BigDecimal amountThresholdOverride) {}

    public record ProjectTemplateConfig(
            UUID templateId, String templateKey, String templateName,
            boolean enabled, String defaultForSubjectType,
            BigDecimal amountThresholdOverride, boolean chosenHere, String replacedBy) {}

    // ═══════════════════════════════════════════════════════════════
    // V27 (TASK 1) — Project role assignee records
    // ═══════════════════════════════════════════════════════════════

    /** A role → user mapping as stored in project_role_assignee. */
    public record RoleAssigneeResponse(
            String roleCode,
            UUID userId,
            String userName,
            String userEmail,
            UUID substituteUserId,
            String substituteUserName,
            // V44 — absence dates read from app_user.absent_until. Null when the
            // person is not absent or the stored date is before today (absence
            // already ended). Powers the chantier "Règles" tab badge + the
            // candidate dropdown hint.
            LocalDate absentUntil,
            LocalDate substituteAbsentUntil) {}

    /** Body for PUT /api/projects/{id}/process-role-assignees — upsert batch. */
    public record UpsertRoleAssigneesRequest(List<RoleAssigneeItem> items) {}

    public record RoleAssigneeItem(String roleCode, UUID userId, UUID substituteUserId) {}

    /**
     * Composite view returned by GET /process-roles-needed: for each distinct
     * assignee_role used by templates enabled on this project (or all active
     * org/system templates when no project_process_template rows exist),
     * the current assignee (if any) + the candidate users the owner can pick.
     */
    public record RoleNeeded(
            String roleCode, RoleAssigneeResponse currentAssignee,
            tn.hydra.process.run.RolesNeeded.ToConfirm toConfirm,
            List<RoleCandidate> candidates) {}

    public record RoleCandidate(
            UUID userId,
            String userName,
            String userEmail,
            boolean isOwner,
            boolean isProjectMember,
            // V44 — null when not absent or the date is before today.
            LocalDate absentUntil) {}

    // ═══════════════════════════════════════════════════════════════
    // DEPENDENCIES
    // ═══════════════════════════════════════════════════════════════

    private final ProjectTemplates projectTemplates;
    private final TemplateReads templateReads;
    private final TemplateSentence templateSentence;
    private final TemplateSteps templateSteps;
    private final TemplateWriter templateWriter;
    private final RoleAssignees roleAssignees;
    private final RolesNeeded rolesNeeded;
    private final StepReassign stepReassign;
    private final ApprovalDesk approvalDesk;
    private final MyTasks myTasks;
    private final RequestReads requestReads;
    private final RequestStart requestStart;
    private final StepApproval stepApproval;
    private final StepRefusal stepRefusal;
    /** F7 (D135): what happens to the document when its visa ends (BC, later BL / facture). Looked up lazily:
     *  a handler (e.g. the BC module) itself starts processes through this service. */

    public ProcessService(ProjectTemplates projectTemplates, TemplateReads templateReads, TemplateSentence templateSentence,
                          TemplateSteps templateSteps, TemplateWriter templateWriter, RoleAssignees roleAssignees, RolesNeeded rolesNeeded,
                          StepReassign stepReassign, ApprovalDesk approvalDesk, MyTasks myTasks, RequestReads requestReads,
                          RequestStart requestStart, StepApproval stepApproval, StepRefusal stepRefusal) {
        this.projectTemplates = projectTemplates;
        this.templateReads = templateReads;
        this.templateSentence = templateSentence;
        this.templateSteps = templateSteps;
        this.templateWriter = templateWriter;
        this.roleAssignees = roleAssignees;
        this.rolesNeeded = rolesNeeded;
        this.stepReassign = stepReassign;
        this.approvalDesk = approvalDesk;
        this.myTasks = myTasks;
        this.requestReads = requestReads;
        this.requestStart = requestStart;
        this.stepApproval = stepApproval;
        this.stepRefusal = stepRefusal;
    }

    // RequestStart: start and stop a request
    public StartProcessResponse start(Authentication auth, StartProcessCommand cmd) { return requestStart.start(auth, cmd); }
    public StartProcessResponse startByTemplateId(Authentication auth, UUID projectId, UUID templateId, String subjectType, UUID subjectId) {
        return requestStart.startByTemplateId(auth, projectId, templateId, subjectType, subjectId);
    }
    public StartProcessResponse startByTemplateId(Authentication auth, UUID projectId, UUID templateId, String subjectType,
            UUID subjectId, String visibilityPermission, java.math.BigDecimal askedAmount) {
        return requestStart.startByTemplateId(auth, projectId, templateId, subjectType, subjectId, visibilityPermission, askedAmount);
    }

    // StepApproval: approve a step
    public StepResult completeStep(Authentication auth, UUID instanceId, UUID stepInstanceId, CompleteStepRequest req) {
        return stepApproval.completeStep(auth, instanceId, stepInstanceId, req);
    }

    // StepRefusal: refuse a step
    public StepResult rejectStep(Authentication auth, UUID instanceId, UUID stepInstanceId, RejectStepRequest req) {
        return stepRefusal.rejectStep(auth, instanceId, stepInstanceId, req);
    }

    // RequestStart: start and stop a request
    public void cancelInstance(Authentication auth, UUID instanceId, CancelRequest req) { requestStart.cancelInstance(auth, instanceId, req); }

    // RequestReads: requests, read only
    public ProcessTimeline getTimeline(Authentication auth, UUID instanceId) { return requestReads.getTimeline(auth, instanceId); }

    // ApprovalDesk: the page where one approves
    public ApprovalDeskResponse getApprovalDesk(Authentication auth, UUID stepInstanceId) {
        return approvalDesk.getApprovalDesk(auth, stepInstanceId);
    }

    // MyTasks: what waits for me
    public List<MyTaskSummary> listMyTasks(Authentication auth) { return myTasks.listMyTasks(auth); }

    // RequestReads: requests, read only
    public List<ProcessInstanceSummary> listProcessesByProject(Authentication auth, UUID projectId, String statusFilter) {
        return requestReads.listProcessesByProject(auth, projectId, statusFilter);
    }

    // TemplateReads: approval models, read only
    public List<TemplateOption> listTemplatesForOrg(Authentication auth) { return templateReads.listTemplatesForOrg(auth); }
    public List<AdminTemplateOption> listAllTemplates(Authentication auth) { return templateReads.listAllTemplates(auth); }
    public TemplateDetail getTemplate(Authentication auth, UUID templateId) { return templateReads.getTemplate(auth, templateId); }

    // TemplateWriter: approval models
    public TemplateDetail createTemplate(Authentication auth, CreateTemplateRequest req) { return templateWriter.createTemplate(auth, req); }
    public TemplateDetail updateTemplate(Authentication auth, UUID templateId, UpdateTemplateRequest req) {
        return templateWriter.updateTemplate(auth, templateId, req);
    }
    public void deleteTemplate(Authentication auth, UUID templateId) { templateWriter.deleteTemplate(auth, templateId); }

    // TemplateSteps: steps of a model
    public TemplateDetail reorderSteps(Authentication auth, UUID templateId, List<ReorderStepItem> items) {
        return templateSteps.reorderSteps(auth, templateId, items);
    }

    /** One item in the reorder batch. */
    public record ReorderStepItem(UUID stepId, int stepOrder) {}
    public TemplateDetail addStep(Authentication auth, UUID templateId, CreateStepRequest req) {
        return templateSteps.addStep(auth, templateId, req);
    }
    public TemplateDetail updateStep(Authentication auth, UUID templateId, UUID stepId, UpdateStepRequest req) {
        return templateSteps.updateStep(auth, templateId, stepId, req);
    }
    public void deleteStep(Authentication auth, UUID templateId, UUID stepId) { templateSteps.deleteStep(auth, templateId, stepId); }

    // ═══════════════════════════════════════════════════════════════
    // RULE-BUILDER — copy / sentence / test + condition validation
    // ═══════════════════════════════════════════════════════════════

    /** Body for POST /api/processes/templates/{id}/test. */
    public record TestRuleRequest(UUID projectId, BigDecimal amount,
                                  String nature, String paymentMode) {}

    /** Response for POST /api/processes/templates/{id}/test. */
    public record TestRuleResponse(UUID chosenTemplateId, String chosenTemplateKey,
                                   String chosenTemplateName, Integer chosenPriority,
                                   UUID testedTemplateId, boolean testedMatched,
                                   String reason,
                                   List<ApprovalRuleService.CandidateResult> candidates) {}

    // TemplateWriter: approval models
    public TemplateDetail copyTemplate(Authentication auth, UUID sourceId) { return templateWriter.copyTemplate(auth, sourceId); }

    // TemplateSentence: a model in words, and the test of a payment
    public String getTemplateSentence(Authentication auth, UUID templateId) { return templateSentence.getTemplateSentence(auth, templateId); }
    public TestRuleResponse testRule(Authentication auth, UUID templateId, TestRuleRequest req) {
        return templateSentence.testRule(auth, templateId, req);
    }

    // ProjectTemplates: models used by a chantier
    public List<ProjectTemplateConfig> listProjectTemplates(Authentication auth, UUID projectId) {
        return projectTemplates.listProjectTemplates(auth, projectId);
    }
    public void assignTemplateToProject(Authentication auth, UUID projectId, AssignTemplateRequest req) {
        projectTemplates.assignTemplateToProject(auth, projectId, req);
    }
    public void assignTemplateToProject(Authentication auth, UUID projectId, String templateKey, boolean enabled) {
        projectTemplates.assignTemplateToProject(auth, projectId, templateKey, enabled);
    }

    // RequestReads: requests, read only
    public List<PendingApproval> listPendingApprovals(Authentication auth, UUID projectId) {
        return requestReads.listPendingApprovals(auth, projectId);
    }

    // RoleAssignees: who approves on a chantier
    public List<RoleAssigneeResponse> listRoleAssignees(Authentication auth, UUID projectId) {
        return roleAssignees.listRoleAssignees(auth, projectId);
    }
    public List<RoleAssigneeResponse> upsertRoleAssignees(Authentication auth, UUID projectId, UpsertRoleAssigneesRequest req) {
        return roleAssignees.upsertRoleAssignees(auth, projectId, req);
    }
    public void deleteRoleAssignee(Authentication auth, UUID projectId, String roleCode) {
        roleAssignees.deleteRoleAssignee(auth, projectId, roleCode);
    }

    // RolesNeeded: roles without a person
    public List<RoleNeeded> listRolesNeeded(Authentication auth, UUID projectId) { return rolesNeeded.listRolesNeeded(auth, projectId); }

    // StepReassign: give a step to someone else
    public StepResult reassignStep(Authentication auth, UUID instanceId, UUID stepInstanceId, ReassignStepRequest req) {
        return stepReassign.reassignStep(auth, instanceId, stepInstanceId, req);
    }
}
