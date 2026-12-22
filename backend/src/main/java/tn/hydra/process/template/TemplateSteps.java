package tn.hydra.process.template;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.process.ProcessService.CreateStepRequest;
import tn.hydra.process.ProcessService.ReorderStepItem;
import tn.hydra.process.ProcessService.TemplateDetail;
import tn.hydra.process.ProcessService.UpdateStepRequest;
import tn.hydra.user.AppUser;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static tn.hydra.process.template.ProcessText.jsonEscape;

/**
 * The steps of an approval model: add, correct, order, delete (T14).
 */
@Service
public class TemplateSteps {

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final ProcessAccess processAccess;
    private final TemplateReads templateReads;

    public TemplateSteps(JdbcTemplate jdbc, EventLogService audit, ProcessAccess processAccess, TemplateReads templateReads) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.processAccess = processAccess;
        this.templateReads = templateReads;
    }

    /**
     * Reorder steps within a template. Body: list of { stepId, stepOrder }.
     * Updates step_order for each step in a single batch.
     */
    @Transactional
    public TemplateDetail reorderSteps(Authentication auth, UUID templateId,
                                        List<ReorderStepItem> items) {
        AppUser me = processAccess.currentUser(auth);
        processAccess.requireOwner(me);
        UUID orgId = me.getOrgId();

        List<UUID> owned = jdbc.queryForList(
                "select id from process_template where id = ? and org_id = ?",
                UUID.class, templateId, orgId);
        if (owned.isEmpty()) {
            throw new ResourceNotFoundException("TEMPLATE_NOT_FOUND",
                    "Template introuvable ou non modifiable (template système)");
        }

        // Validate: the request must contain every step of the template exactly once.
        List<UUID> templateStepIds = jdbc.queryForList(
                "select id from process_template_step where template_id = ?",
                UUID.class, templateId);
        if (items == null || items.size() != templateStepIds.size()) {
            throw new BadRequestException("REORDER_INCOMPLETE",
                    "La liste doit contenir toutes les étapes");
        }
        Set<UUID> itemIds = new HashSet<>();
        for (ReorderStepItem item : items) {
            if (!templateStepIds.contains(item.stepId()) || !itemIds.add(item.stepId())) {
                throw new BadRequestException("REORDER_INCOMPLETE",
                        "La liste doit contenir toutes les étapes");
            }
        }

        // Two-phase in one transaction: first shift ALL steps of the template to a
        // temp range so the (template_id, step_order) unique constraint cannot
        // clash during the swap, then set the final orders from the items.
        jdbc.update("update process_template_step set step_order = step_order + 100000 where template_id = ?",
                templateId);
        if (items != null) {
            for (ReorderStepItem item : items) {
                jdbc.update(
                        "update process_template_step set step_order = ? where id = ? and template_id = ?",
                        item.stepOrder(), item.stepId(), templateId);
            }
        }

        audit.log("PROCESS_STEPS_REORDERED", "process_template", templateId,
                "{\"count\":" + (items != null ? items.size() : 0) + "}");

        return templateReads.getTemplate(auth, templateId);
    }

    @Transactional
    public TemplateDetail addStep(Authentication auth, UUID templateId, CreateStepRequest req) {
        AppUser me = processAccess.currentUser(auth);
        processAccess.requireOwner(me);
        UUID orgId = me.getOrgId();

        templateReads.requireOwnedTemplate(templateId, orgId);

        if (req.stepKey() == null || req.stepKey().isBlank())
            throw new BadRequestException("REQUIRED_FIELDS", "La clé de l'étape est obligatoire");

        UUID stepId = UUID.randomUUID();
        try {
            jdbc.update(
                    """
                    insert into process_template_step
                      (id, template_id, step_order, step_key, name, assignee_role,
                       requires_attachment, approval_mode, due_days)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    stepId, templateId, req.stepOrder(),
                    req.stepKey().toUpperCase().trim(),
                    req.name(), req.assigneeRole(), req.requiresAttachment(),
                    normalizeApprovalMode(req.approvalMode()),
                    normalizeDueDays(req.dueDays()));
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new BusinessRuleException("STEP_EXISTS",
                    "Un step_order ou step_key en conflit existe déjà sur ce template");
        }

        audit.log("PROCESS_STEP_ADDED", "process_template_step", templateId,
                "{\"stepKey\":\"" + jsonEscape(req.stepKey()) +
                "\",\"stepOrder\":" + req.stepOrder() + "}");

        return templateReads.getTemplate(auth, templateId);
    }

    @Transactional
    public TemplateDetail updateStep(Authentication auth, UUID templateId,
                                     UUID stepId, UpdateStepRequest req) {
        AppUser me = processAccess.currentUser(auth);
        processAccess.requireOwner(me);
        UUID orgId = me.getOrgId();

        templateReads.requireOwnedTemplate(templateId, orgId);

        List<UUID> found = jdbc.queryForList(
                "select id from process_template_step where id = ? and template_id = ?",
                UUID.class, stepId, templateId);
        if (found.isEmpty()) {
            throw new ResourceNotFoundException("STEP_NOT_FOUND", "Étape introuvable");
        }

        if (req.name() != null)
            jdbc.update("update process_template_step set name = ? where id = ?",
                    req.name(), stepId);
        if (req.assigneeRole() != null)
            jdbc.update("update process_template_step set assignee_role = ? where id = ?",
                    req.assigneeRole(), stepId);
        jdbc.update("update process_template_step set requires_attachment = ? where id = ?",
                req.requiresAttachment(), stepId);
        if (req.stepOrder() != null) {
            try {
                jdbc.update("update process_template_step set step_order = ? where id = ?",
                        req.stepOrder(), stepId);
            } catch (org.springframework.dao.DataIntegrityViolationException e) {
                throw new BusinessRuleException("STEP_ORDER_CONFLICT",
                        "Un autre step utilise déjà cet ordre");
            }
        }
        // Rule-builder fields.
        if (req.approvalMode() != null && !req.approvalMode().isBlank()) {
            jdbc.update("update process_template_step set approval_mode = ? where id = ?",
                    normalizeApprovalMode(req.approvalMode()), stepId);
        }
        if (req.dueDays() != null) {
            // dueDays = 0 clears the delay (stores null); negative is rejected.
            Integer normalized = normalizeDueDays(req.dueDays());
            jdbc.update("update process_template_step set due_days = ? where id = ?",
                    normalized, stepId);
        }

        audit.log("PROCESS_STEP_UPDATED", "process_template_step", stepId,
                "{\"templateId\":\"" + templateId + "\"}");

        return templateReads.getTemplate(auth, templateId);
    }

    @Transactional
    public void deleteStep(Authentication auth, UUID templateId, UUID stepId) {
        AppUser me = processAccess.currentUser(auth);
        processAccess.requireOwner(me);
        UUID orgId = me.getOrgId();

        templateReads.requireOwnedTemplate(templateId, orgId);

        // Cannot delete if RUNNING instances use this template
        Integer runningCnt = jdbc.queryForObject(
                "select count(*) from process_instance where template_id = ? and status = 'RUNNING'",
                Integer.class, templateId);
        if (runningCnt != null && runningCnt > 0) {
            throw new BusinessRuleException("RUNNING_INSTANCES_EXIST",
                    "Impossible de supprimer l'étape : des instances utilisent ce template en cours");
        }

        jdbc.update("delete from process_template_step where id = ? and template_id = ?",
                stepId, templateId);

        audit.log("PROCESS_STEP_DELETED", "process_template_step", stepId,
                "{\"templateId\":\"" + templateId + "\"}");
    }

    private String normalizeApprovalMode(String mode) {
        if (mode == null || mode.isBlank()) return "ANY";
        String m = mode.trim().toUpperCase();
        if (!"ANY".equals(m) && !"ALL".equals(m))
            throw new BadRequestException("INVALID_APPROVAL_MODE",
                    "Le mode d'approbation doit être ANY ou ALL");
        return m;
    }

    /**
     *  Normalize a step due_days: null stays null (no delay); 0 clears the
     *  delay (returns null so null is stored); negative is rejected with a
     *  French error. Positive values pass through.
     */
    private static Integer normalizeDueDays(Integer dueDays) {
        if (dueDays == null) return null;
        int d = dueDays;
        if (d < 0)
            throw new BadRequestException("INVALID_DUE_DAYS",
                    "Le délai de l'étape (en jours) ne peut pas être négatif");
        return d == 0 ? null : d;
    }
}
