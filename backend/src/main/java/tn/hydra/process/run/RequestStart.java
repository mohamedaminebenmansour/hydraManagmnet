package tn.hydra.process.run;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.cash.CashService;
import tn.hydra.process.ProcessSubjectHandler;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.process.ApprovalRuleService;
import tn.hydra.process.ProcessService.CancelRequest;
import tn.hydra.process.ProcessService.StartProcessCommand;
import tn.hydra.process.ProcessService.StartProcessResponse;
import tn.hydra.process.chain.StepOpener;
import tn.hydra.process.template.ProcessAccess;
import tn.hydra.user.AppUser;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static tn.hydra.process.template.ProcessText.jsonEscape;

/**
 * Starts a request for approval, or stops it (T14). One running request per document.
 * Only the author, the gérant or an admin of the chantier stops it (T52).
 */
@Service
public class RequestStart {

    private static final java.util.Set<String> CHOSEN_BY_HYDRA = java.util.Set.of("CASH_PAYMENT", "PURCHASE_ORDER", "SITE_REQUEST");

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final ApprovalRuleService approvalRuleService;
    private final ProcessAccess processAccess;
    private final StepAssignee stepAssignee;
    private final StepRights stepRights;
    private final CashService cash;
    private final DocumentOwner documentOwner;
    private final StepOpener opener;
    private final RequestEnd end;
    private final List<StepProof> proofs;

    public RequestStart(JdbcTemplate jdbc, EventLogService audit, ApprovalRuleService approvalRuleService, ProcessAccess processAccess,
                        StepAssignee stepAssignee, StepRights stepRights, CashService cash, DocumentOwner documentOwner, StepOpener opener, RequestEnd end, List<StepProof> proofs) {
        this.proofs = proofs;
        this.opener = opener;
        this.end = end;
        this.cash = cash;
        this.documentOwner = documentOwner;
        this.jdbc = jdbc;
        this.audit = audit;
        this.approvalRuleService = approvalRuleService;
        this.processAccess = processAccess;
        this.stepAssignee = stepAssignee;
        this.stepRights = stepRights;
    }

    @Transactional
    public StartProcessResponse start(Authentication auth, StartProcessCommand cmd) {
        AppUser me = processAccess.currentUser(auth);
        UUID orgId = me.getOrgId();
        if (orgId == null) throw new IllegalStateException("User has no org");

        // D351: a payment, an order and a request of the chantier find their circuit alone, from their amount and the rules of the company.
        // Only a signalement of this chantier has a circuit that a person chooses.
        if (!"TICKET".equals(cmd.subjectType()) || CHOSEN_BY_HYDRA.contains(subjectOf(cmd.templateKey(), orgId))) {
            throw new BusinessRuleException("CIRCUIT_CHOSEN_BY_HYDRA",
                    "HYDRA choisit elle-même qui valide un paiement, une commande ou une demande du chantier : envoyez-les depuis leur page.");
        }
        processAccess.requireProjectAccess(me, cmd.projectId());
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from ticket where id = ? and org_id = ? and project_id = ?)", Boolean.class,
                cmd.subjectId(), orgId, cmd.projectId()))) {
            throw new ResourceNotFoundException("TICKET_NOT_FOUND", "Signalement introuvable sur ce chantier");
        }

        // Resolve active template by key — prefer org-scoped, fall back to system.
        // Then delegate to startByTemplateId so the enablement / RUNNING / insert
        // logic lives in exactly one place (no duplication).
        List<Map<String, Object>> tmplRows = jdbc.queryForList(
                """
                select id from process_template
                where key = ? and active = true
                  and (org_id = ? or org_id is null)
                order by (org_id = ?) desc nulls last
                limit 1
                """,
                cmd.templateKey(), orgId, orgId);
        if (tmplRows.isEmpty()) {
            throw new BadRequestException("TEMPLATE_NOT_FOUND",
                    "Template introuvable ou inactif: " + cmd.templateKey());
        }
        UUID templateId = (UUID) tmplRows.get(0).get("id");
        return startByTemplateId(auth, cmd.projectId(), templateId, cmd.subjectType(), cmd.subjectId());
    }

    private String subjectOf(String templateKey, UUID orgId) {
        return jdbc.queryForList("select coalesce(subject_type, '') from process_template where key = ? and (org_id = ? or org_id is null) order by org_id nulls last limit 1",
                String.class, templateKey, orgId).stream().findFirst().orElse("");
    }

    /**
     * Start a process from an already-resolved template id. Performs the SAME
     * checks as {@link #start}: project membership, template active + visible to
     * the org, per-chantier enablement whitelist (no rows => all active; any row
     * => only templates with an enabled = true row), one-RUNNING-per-subject
     * guard, then inserts the instance + first PENDING step.
     *
     * Used by PaymentFacade.submitPayment, which resolves the template via
     * ApprovalRuleService.findRule and starts by id (no key lookup needed).
     */
    @Transactional
    public StartProcessResponse startByTemplateId(Authentication auth, UUID projectId,
                                                   UUID templateId, String subjectType, UUID subjectId) {
        return startByTemplateId(auth, projectId, templateId, subjectType, subjectId, "PROJECT_READ");
    }

    /**
     * F7: a module starts the visa of its document; {@code visibilityPermission} is the permission of that
     * module's tool used for the chantier check (F5 rule), e.g. STOCK_VIEW for a BC.
     */
    public StartProcessResponse startByTemplateId(Authentication auth, UUID projectId, UUID templateId,
                                                   String subjectType, UUID subjectId, String visibilityPermission) {
        return startByTemplateId(auth, projectId, templateId, subjectType, subjectId, visibilityPermission, null);
    }

    /** askedAmount: what this approval is for, kept with it (D354); null when the document does not say it. */
    public StartProcessResponse startByTemplateId(Authentication auth, UUID projectId, UUID templateId,
                                                   String subjectType, UUID subjectId, String visibilityPermission, java.math.BigDecimal askedAmount) {
        AppUser me = processAccess.currentUser(auth);
        UUID orgId = me.getOrgId();
        if (orgId == null) throw new IllegalStateException("User has no org");

        // (1) Project membership
        processAccess.requireProjectAccess(me, projectId, visibilityPermission);

        // (2) Load template by id (confirm active + visible to the org) + fetch
        //     key for the response/audit.
        List<Map<String, Object>> tmplRows = jdbc.queryForList(
                """
                select id, key from process_template
                where id = ? and active = true
                  and (org_id = ? or org_id is null)
                """,
                templateId, orgId);
        if (tmplRows.isEmpty()) {
            throw new BadRequestException("TEMPLATE_NOT_FOUND",
                    "Template introuvable ou inactif: " + templateId);
        }
        String templateKey = (String) tmplRows.get(0).get("key");

        // (3) Project enablement check — opt-out: a template is enabled on the
        //     chantier unless a project_process_template row says enabled = false.
        //     Same rule as ApprovalRuleService.findRule, via the shared
        //     isTemplateEnabledForProject helper (one meaning for the chantier switch).
        if (!approvalRuleService.isTemplateEnabledForProject(projectId, templateId)) {
            throw new BusinessRuleException("TEMPLATE_NOT_ENABLED_ON_PROJECT",
                    "Ce template n'est pas activé sur ce projet");
        }

        // (4) Guard: only one RUNNING instance per (org, subjectType, subjectId)
        Integer running = jdbc.queryForObject(
                """
                select count(*) from process_instance
                where org_id = ? and subject_type = ? and subject_id = ? and status = 'RUNNING'
                """,
                Integer.class, orgId, subjectType, subjectId);
        if (running != null && running > 0) {
            throw new BusinessRuleException("PROCESS_ALREADY_RUNNING",
                    "Une instance RUNNING existe déjà pour ce sujet");
        }

        // (5) Insert process_instance
        UUID instanceId = UUID.randomUUID();
        jdbc.update(
                """
                insert into process_instance (id, org_id, project_id, template_id,
                                             subject_type, subject_id, status,
                                             current_step_order, created_by, created_at, updated_at, asked_amount)
                values (?, ?, ?, ?, ?, ?, 'RUNNING', 1, ?, now(), now(), ?)
                """,
                instanceId, orgId, projectId, templateId,
                subjectType, subjectId, me.getId(), askedAmount);

        // (6) Load ALL steps of the version this request keeps (V128, CV1) up front — collect warnings for any role
        //     that doesn't resolve to a concrete user (the process still starts;
        //     the role-based fallback keeps it alive).
        List<Map<String, Object>> allSteps = jdbc.queryForList(
                """
                select step_order, step_key, name, assignee_role, requires_attachment
                from process_version_step
                where version_id = (select version_id from process_instance where id = ?)
                order by step_order asc
                """,
                instanceId);

        List<String> warnings = new ArrayList<>();
        for (Map<String, Object> s : allSteps) {
            String role = (String) s.get("assignee_role");
            if (role == null || role.isBlank()) continue;
            UUID resolved = stepAssignee.resolveAssigneeByRole(projectId, role);
            if (resolved == null && !stepRights.anyoneHoldsRole(projectId, role)) {
                warnings.add("Aucun utilisateur pour le rôle " + role.toUpperCase()
                        + " sur ce projet — étape '" + s.get("name") + "' (rôle seul).");
            }
        }

        // (7) Open the first step (the next ones are created by completeStep).
        //     T156: a chef de projet who asks has already said that the work is there; T174: so has a validated attachement or a delivery. The step is written as done, and the next one opens.
        boolean waits = true;
        if (!allSteps.isEmpty()) {
            Map<String, Object> first = allSteps.get(0);
            String key = (String) first.get("step_key");
            StepProof.Said said = allSteps.size() < 2 ? null
                    : saidByAsking(me, projectId, key, (String) first.get("assignee_role")) ? new StepProof.Said(me.getId(), "Dit en demandant le paiement")
                    : proofs.stream().flatMap(p -> p.said(orgId, subjectType, subjectId, key).stream()).findFirst().orElse(null);
            if (said != null) said(instanceId, first, said);
            waits = opener.open(instanceId, said != null ? ((Number) first.get("step_order")).intValue() : 0, me.getId());
        }

        // (9) Audit
        audit.log("PROCESS_STARTED", "process_instance", instanceId,
                "{\"templateKey\":\"" + jsonEscape(templateKey) +
                "\",\"subjectType\":\"" + jsonEscape(subjectType) +
                "\",\"subjectId\":\"" + subjectId +
                "\",\"projectId\":\"" + projectId + "\"}");

        // T163: an « automatique » circuit found nothing to look at. Never for money (V152).
        if (!waits) end.accepted(instanceId, subjectType, subjectId, orgId, me.getId());

        // Return warnings so the caller can surface them (soft guardrail).
        return new StartProcessResponse(instanceId, waits ? "RUNNING" : "COMPLETED", projectId,
                templateKey, subjectType, subjectId, warnings);
    }

    /** « Le travail est fait » is said by asking, when who asks holds that role on the chantier. */
    public boolean saidByAsking(AppUser me, UUID projectId, String stepKey, String role) {
        return "SERVICE".equals(stepKey) && stepRights.holdsRole(projectId, me.getId(), role);
    }

    private void said(UUID instanceId, Map<String, Object> step, StepProof.Said said) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into process_step_instance (id, instance_id, step_order, step_key, name, status, assignee_role, assignee_user_id, requires_attachment,
                                                   started_at, created_at, completed_at, completed_by, comment)
                values (?, ?, ?, ?, ?, 'DONE', ?, ?, ?, now(), now(), now(), ?, ?)
                """, id, instanceId, step.get("step_order"), step.get("step_key"), step.get("name"), step.get("assignee_role"), said.by(),
                Boolean.TRUE.equals(step.get("requires_attachment")), said.by(), said.words());
        audit.log("STEP_COMPLETED", "process_step_instance", id,
                "{\"instanceId\":\"" + instanceId + "\",\"stepKey\":\"" + jsonEscape((String) step.get("step_key")) + "\",\"stepOrder\":" + step.get("step_order") + "}");
    }

    @Transactional
    public void cancelInstance(Authentication auth, UUID instanceId, CancelRequest req) {
        AppUser me = processAccess.currentUser(auth);

        List<Map<String, Object>> rows = jdbc.queryForList(
                """
                select pi.status, pi.project_id, pi.created_by, pi.subject_type, pi.subject_id,
                       exists (select 1 from process_step_instance s where s.instance_id = pi.id and s.step_key = 'APPROVE' and s.status = 'DONE') as approved
                from process_instance pi
                where pi.id = ? and pi.org_id = ?
                for update of pi
                """,
                instanceId, me.getOrgId());
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("INSTANCE_NOT_FOUND",
                    "Instance de processus introuvable");
        }
        Map<String, Object> inst = rows.get(0);

        UUID projectId = (UUID) inst.get("project_id");
        processAccess.requireProjectAccess(me, projectId);
        if (!me.getId().equals(inst.get("created_by"))) processAccess.requireProjectAdminOrOwner(me, projectId); // T52

        // Only RUNNING can be cancelled
        if (!"RUNNING".equals(inst.get("status"))) {
            throw new BusinessRuleException("INSTANCE_NOT_RUNNING",
                    "Cette demande est déjà terminée ou retirée : rechargez la page.");
        }

        // The money may already be on its way: once approved, only the person who pays (or the gérant) may stop it.
        boolean money = "CASH_MOVEMENT".equals(inst.get("subject_type"));
        if (money && Boolean.TRUE.equals(inst.get("approved")) && !Boolean.TRUE.equals(me.getIsOwner())) {
            throw new BusinessRuleException("ALREADY_APPROVED",
                    "Le gérant a déjà validé ce paiement : demandez à la personne qui paie de le refuser.");
        }

        // Set open PENDING steps → SKIPPED
        jdbc.update(
                """
                update process_step_instance
                set status = 'SKIPPED', completed_at = now(), completed_by = ?,
                    comment = 'Instance annulée'
                where instance_id = ? and status = 'PENDING'
                """,
                me.getId(), instanceId);

        // Set instance → CANCELLED
        jdbc.update(
                "update process_instance set status = 'CANCELLED', updated_at = now() where id = ?",
                instanceId);

        audit.log("PROCESS_CANCELLED", "process_instance", instanceId,
                "{\"cancelledBy\":\"" + me.getId() +
                "\",\"reason\":\"" + jsonEscape(req != null ? req.reason() : null) + "\"}");

        // The document is free again: its author corrects it, sends it again or gives it up.
        UUID subject = (UUID) inst.get("subject_id");
        if (money) cash.handleProcessWithdrawn(subject, me.getOrgId(), me.getId());
        ProcessSubjectHandler handler = documentOwner.subjectHandler((String) inst.get("subject_type"));
        if (handler != null) handler.onRejected(subject, me.getOrgId(), me.getId(), "Demande retirée");
    }
}
