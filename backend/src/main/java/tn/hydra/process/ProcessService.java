package tn.hydra.process;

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
import tn.hydra.process.run.ApprovalDesk;
import tn.hydra.process.run.MyTasks;
import tn.hydra.process.run.RequestReads;
import tn.hydra.process.run.RequestStart;
import tn.hydra.process.run.RoleAssignees;
import tn.hydra.process.run.RolesNeeded;
import tn.hydra.process.run.StepAssignee;
import tn.hydra.process.run.StepReassign;
import tn.hydra.process.run.StepRights;
import tn.hydra.process.template.ProcessAccess;
import tn.hydra.process.template.ProjectTemplates;
import tn.hydra.process.template.TemplateReads;
import tn.hydra.process.template.TemplateSentence;
import tn.hydra.process.template.TemplateSteps;
import tn.hydra.process.template.TemplateWriter;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static tn.hydra.process.template.ProcessText.jsonEscape;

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
            List<UUID> documentIds) {}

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
            String comment) {}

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
            // ── mini-timeline (previous steps) ──
            List<DeskStepView> steps) {}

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
            String subjectType, Map<String, Object> conditions, Integer priority) {
        /** Backwards-compatible 7-field constructor (description + rule fields = null). */
        public TemplateDetail(UUID id, String key, String name, UUID orgId, boolean active,
                               Instant createdAt, List<TemplateStepView> steps) {
            this(id, key, name, orgId, active, null, createdAt, steps, null, null, null);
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
            BigDecimal amountThresholdOverride) {}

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
            String roleCode,
            RoleAssigneeResponse currentAssignee,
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

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final tn.hydra.cash.CashService cashService;  // for auto-post on COMPLETED + handle on REJECTED

    private final DomainEventService domainEvents;
    private final ProcessAccess processAccess;
    private final ProjectTemplates projectTemplates;
    private final TemplateReads templateReads;
    private final TemplateSentence templateSentence;
    private final TemplateSteps templateSteps;
    private final TemplateWriter templateWriter;
    private final RoleAssignees roleAssignees;
    private final RolesNeeded rolesNeeded;
    private final StepAssignee stepAssignee;
    private final StepReassign stepReassign;
    private final StepRights stepRights;
    private final ApprovalDesk approvalDesk;
    private final MyTasks myTasks;
    private final RequestReads requestReads;
    private final RequestStart requestStart;
    /** F7 (D135): what happens to the document when its visa ends (BC, later BL / facture). Looked up lazily:
     *  a handler (e.g. the BC module) itself starts processes through this service. */
    private final org.springframework.beans.factory.ObjectProvider<ProcessSubjectHandler> subjectHandlers;

    /** F7: steps that prepare or execute a request (not a visa): its author may complete them. */
    static final java.util.Set<String> NON_APPROVAL_STEP_KEYS = java.util.Set.of("DRAFT", "POST");

    public ProcessService(JdbcTemplate jdbc, EventLogService audit, tn.hydra.cash.CashService cashService, DomainEventService domainEvents,
                          ProcessAccess processAccess, ProjectTemplates projectTemplates, TemplateReads templateReads,
                          TemplateSentence templateSentence, TemplateSteps templateSteps, TemplateWriter templateWriter,
                          RoleAssignees roleAssignees, RolesNeeded rolesNeeded, StepAssignee stepAssignee, StepReassign stepReassign,
                          StepRights stepRights, ApprovalDesk approvalDesk, MyTasks myTasks, RequestReads requestReads,
                          RequestStart requestStart, org.springframework.beans.factory.ObjectProvider<ProcessSubjectHandler> subjectHandlers) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.cashService = cashService;
        this.domainEvents = domainEvents;
        this.processAccess = processAccess;
        this.projectTemplates = projectTemplates;
        this.templateReads = templateReads;
        this.templateSentence = templateSentence;
        this.templateSteps = templateSteps;
        this.templateWriter = templateWriter;
        this.roleAssignees = roleAssignees;
        this.rolesNeeded = rolesNeeded;
        this.stepAssignee = stepAssignee;
        this.stepReassign = stepReassign;
        this.stepRights = stepRights;
        this.approvalDesk = approvalDesk;
        this.myTasks = myTasks;
        this.requestReads = requestReads;
        this.requestStart = requestStart;
        this.subjectHandlers = subjectHandlers;
    }

    // ═══════════════════════════════════════════════════════════════
    // AUTH HELPERS  — all use plain JDBC to avoid Hibernate autoflush
    // ═══════════════════════════════════════════════════════════════

    /** F7: the handler of a document type, or null (cash and tickets keep their own hooks above). */
    private ProcessSubjectHandler subjectHandler(String subjectType) {
        if (subjectType == null) return null;
        return subjectHandlers.orderedStream().filter(h -> subjectType.equals(h.subjectType())).findFirst().orElse(null);
    }

    // RequestStart: start and stop a request
    public StartProcessResponse start(Authentication auth, StartProcessCommand cmd) { return requestStart.start(auth, cmd); }
    public StartProcessResponse startByTemplateId(Authentication auth, UUID projectId, UUID templateId, String subjectType, UUID subjectId) {
        return requestStart.startByTemplateId(auth, projectId, templateId, subjectType, subjectId);
    }
    public StartProcessResponse startByTemplateId(Authentication auth, UUID projectId, UUID templateId, String subjectType,
            UUID subjectId, String visibilityPermission) {
        return requestStart.startByTemplateId(auth, projectId, templateId, subjectType, subjectId, visibilityPermission);
    }

    // ═══════════════════════════════════════════════════════════════
    // 3.5  COMPLETE STEP
    // ═══════════════════════════════════════════════════════════════

    @Transactional
    public StepResult completeStep(Authentication auth, UUID instanceId,
                                   UUID stepInstanceId, CompleteStepRequest req) {
        AppUser me = processAccess.currentUser(auth);

        // Load step + instance in one join (subject_type + subject_id needed for cash hook)
        List<Map<String, Object>> rows = jdbc.queryForList(
                """
                select psi.id, psi.instance_id, psi.status, psi.step_order,
                       psi.step_key, psi.assignee_user_id, psi.assignee_role,
                       psi.requires_attachment,
                       pi.template_id, pi.project_id, pi.status as instance_status,
                       pi.subject_type, pi.subject_id, pi.org_id, pi.created_by as requested_by,
                       coalesce(pts.approval_mode, 'ANY') as approval_mode
                from process_step_instance psi
                join process_instance pi on pi.id = psi.instance_id
                left join process_template_step pts
                       on pts.template_id = pi.template_id and pts.step_order = psi.step_order
                where psi.id = ? and psi.instance_id = ? and pi.org_id = ?
                """,
                stepInstanceId, instanceId, me.getOrgId());

        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("STEP_NOT_FOUND",
                    "Étape introuvable sur cette instance");
        }
        Map<String, Object> step = rows.get(0);

        if (!"RUNNING".equals(step.get("instance_status"))) {
            throw new BusinessRuleException("INSTANCE_NOT_RUNNING",
                    "L'instance de processus n'est pas en cours");
        }
        if (!"PENDING".equals(step.get("status"))) {
            throw new BusinessRuleException("STEP_NOT_PENDING",
                    "L'étape n'est pas en attente");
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
        boolean ownRequest = Objects.equals(step.get("requested_by"), me.getId())
                && !NON_APPROVAL_STEP_KEYS.contains(stepKey);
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

        UUID templateId = (UUID) step.get("template_id");
        int currentOrder = ((Number) step.get("step_order")).intValue();
        String currentKey = (String) step.get("step_key");

        // Load next template step
        List<Map<String, Object>> nextSteps = jdbc.queryForList(
                """
                select step_order, step_key, name, assignee_role, requires_attachment
                from process_template_step
                where template_id = ? and step_order > ?
                order by step_order asc
                limit 1
                """,
                templateId, currentOrder);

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

            // ──────────────────────────────────────────────────────────────
            // Cash hook — if subject_type=CASH_MOVEMENT, auto-post the linked
            // movement. Uses me.getId() as the postedBy (the user who clicked
            // the last "Valider"). The cashService throws BusinessRuleException
            // on negative-balance guard failure; this bubbles up and rolls back
            // the entire @Transactional (step DONE + instance COMPLETED).
            // ──────────────────────────────────────────────────────────────
            // subjectType / subjectId / orgId already declared above (TASK 1/3 hoist)
            if ("CASH_MOVEMENT".equals(subjectType) && subjectId != null) {
                cashService.onProcessCompletedPostMovement(subjectId, me.getId());
            }
            // ──────────────────────────────────────────────────────────────
            // Ticket hook — if subject_type=TICKET, set ticket status to APPROVED.
            // The ticket table already exists (V1+V6+V13). We do a simple JDBC
            // update rather than injecting TicketService (avoids a circular dep).
            // On REJECTED, the rejectStep method below already sets the instance
            // to REJECTED — the ticket stays in its current status (the caller
            // can see the process was rejected in the timeline).
            // ──────────────────────────────────────────────────────────────
            if ("TICKET".equals(subjectType) && subjectId != null && orgId != null) {
                jdbc.update(
                        "update ticket set status = 'APPROVED', updated_at = now() where id = ? and org_id = ?",
                        subjectId, orgId);
                audit.log("TICKET_APPROVED_BY_PROCESS", "ticket", subjectId,
                        "{\"instanceId\":\"" + instanceId + "\",\"approvedBy\":\"" + me.getId() + "\"}");
            }
            // F7: other documents (BC…) — their module decides what « approved » means.
            ProcessSubjectHandler handler = subjectHandler(subjectType);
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

    // ═══════════════════════════════════════════════════════════════
    // 3.6  REJECT STEP
    // ═══════════════════════════════════════════════════════════════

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
                """,
                stepInstanceId, instanceId, me.getOrgId());

        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("STEP_NOT_FOUND",
                    "Étape introuvable sur cette instance");
        }
        Map<String, Object> step = rows.get(0);

        if (!"RUNNING".equals(step.get("instance_status"))) {
            throw new BusinessRuleException("INSTANCE_NOT_RUNNING",
                    "L'instance de processus n'est pas en cours");
        }
        if (!"PENDING".equals(step.get("status"))) {
            throw new BusinessRuleException("STEP_NOT_PENDING",
                    "L'étape n'est pas en attente");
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

        // ──────────────────────────────────────────────────────────────
        // Cash hook — if subject_type=CASH_MOVEMENT, clear the link on the
        // movement so the user can edit + resubmit. Movement stays DRAFT.
        // Audit CASH_MOVEMENT_REJECTED is emitted by CashService.
        // ──────────────────────────────────────────────────────────────
        if ("CASH_MOVEMENT".equals(subjectType) && subjectId != null && orgId != null) {
            cashService.handleProcessRejected(subjectId, orgId, me.getId());
        }
        // F7: other documents (BC…) — their module decides what « refused » means.
        ProcessSubjectHandler handler = subjectHandler(subjectType);
        if (handler != null && subjectId != null && orgId != null) {
            handler.onRejected(subjectId, orgId, me.getId(), req.comment());
        }

        return new StepResult(stepInstanceId, "REJECTED");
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
