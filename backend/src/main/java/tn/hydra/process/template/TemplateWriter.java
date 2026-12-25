package tn.hydra.process.template;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.process.ProcessService.CreateTemplateRequest;
import tn.hydra.process.ProcessService.TemplateDetail;
import tn.hydra.process.ProcessService.UpdateTemplateRequest;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static tn.hydra.process.template.ProcessText.jsonEscape;

/**
 * Creates, corrects, copies and deletes an approval model (T14). A running request keeps the steps it was started with.
 */
@Service
public class TemplateWriter {

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final ProcessAccess processAccess;
    private final TemplateConditions templateConditions;
    private final TemplateReads templateReads;

    public TemplateWriter(JdbcTemplate jdbc, EventLogService audit, ProcessAccess processAccess, TemplateConditions templateConditions,
                          TemplateReads templateReads) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.processAccess = processAccess;
        this.templateConditions = templateConditions;
        this.templateReads = templateReads;
    }

    @Transactional
    public TemplateDetail createTemplate(Authentication auth, CreateTemplateRequest req) {
        AppUser me = processAccess.currentUser(auth);
        processAccess.requireOwner(me);
        UUID orgId = me.getOrgId();

        if (req.key() == null || req.key().isBlank())
            throw new BadRequestException("REQUIRED_FIELDS", "La clé est obligatoire");
        if (req.name() == null || req.name().isBlank())
            throw new BadRequestException("REQUIRED_FIELDS", "Le nom est obligatoire");

        // Rule-builder: only CASH_PAYMENT rules for now; validate conditions.
        templateConditions.validateSubjectType(req.subjectType());
        Map<String, Object> conditions = templateConditions.validateConditions(orgId, req.conditions());
        Integer priority = req.priority() == null ? 100 : req.priority();

        // Uniqueness check (org-scoped)
        Integer exists = jdbc.queryForObject(
                "select count(*) from process_template where key = ? and org_id = ?",
                Integer.class, req.key().toUpperCase().trim(), orgId);
        if (exists != null && exists > 0) {
            throw new BusinessRuleException("TEMPLATE_KEY_EXISTS",
                    "Un template avec cette clé existe déjà dans votre organisation");
        }

        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                insert into process_template
                  (id, key, name, org_id, active, description, created_at, updated_at,
                   subject_type, conditions, priority)
                values (?, ?, ?, ?, true, ?, now(), now(), ?, ?::jsonb, ?)
                """,
                id, req.key().toUpperCase().trim(), req.name().trim(), orgId,
                req.description() != null ? req.description().trim() : null,
                req.subjectType(),
                templateConditions.conditionsToJson(conditions),
                priority);

        audit.log("PROCESS_TEMPLATE_CREATED", "process_template", id,
                "{\"key\":\"" + jsonEscape(req.key()) + "\",\"orgId\":\"" + orgId + "\"}");

        return templateReads.getTemplate(auth, id);
    }

    @Transactional
    public TemplateDetail updateTemplate(Authentication auth, UUID templateId,
                                         UpdateTemplateRequest req) {
        AppUser me = processAccess.currentUser(auth);
        processAccess.requireOwner(me);
        UUID orgId = me.getOrgId();

        // Ensure template belongs to this org (not a system template)
        List<UUID> owned = jdbc.queryForList(
                "select id from process_template where id = ? and org_id = ?",
                UUID.class, templateId, orgId);
        if (owned.isEmpty()) {
            throw new ResourceNotFoundException("TEMPLATE_NOT_FOUND",
                    "Template introuvable ou non modifiable (template système)");
        }

        // Cannot deactivate if RUNNING instances
        if (Boolean.FALSE.equals(req.active())) {
            Integer runningCnt = jdbc.queryForObject(
                    "select count(*) from process_instance where template_id = ? and status = 'RUNNING'",
                    Integer.class, templateId);
            if (runningCnt != null && runningCnt > 0) {
                throw new BusinessRuleException("RUNNING_INSTANCES_EXIST",
                        "Impossible de désactiver : des instances sont en cours d'exécution");
            }
        }

        if (req.name() != null && !req.name().isBlank()) {
            jdbc.update(
                    "update process_template set name = ?, updated_at = now() where id = ?",
                    req.name().trim(), templateId);
        }
        if (req.active() != null) {
            jdbc.update(
                    "update process_template set active = ?, updated_at = now() where id = ?",
                    req.active(), templateId);
        }
        if (req.description() != null) {
            jdbc.update(
                    "update process_template set description = ?, updated_at = now() where id = ?",
                    req.description().isBlank() ? null : req.description().trim(),
                    templateId);
        }
        // Rule-builder fields (validated). System templates are already rejected
        // above (org_id filter), so edits only apply to org-scoped templates.
        if (req.subjectType() != null && !req.subjectType().isBlank()) {
            templateConditions.validateSubjectType(req.subjectType());
            jdbc.update(
                    "update process_template set subject_type = ?, updated_at = now() where id = ?",
                    req.subjectType(), templateId);
        }
        if (req.conditions() != null) {
            Map<String, Object> conditions = templateConditions.validateConditions(orgId, req.conditions());
            jdbc.update(
                    "update process_template set conditions = ?::jsonb, updated_at = now() where id = ?",
                    templateConditions.conditionsToJson(conditions), templateId);
        }
        if (req.priority() != null) {
            jdbc.update(
                    "update process_template set priority = ?, updated_at = now() where id = ?",
                    req.priority(), templateId);
        }

        audit.log("PROCESS_TEMPLATE_UPDATED", "process_template", templateId,
                "{\"active\":\"" + req.active() + "\"}");

        return templateReads.getTemplate(auth, templateId);
    }

    /**
     * Delete a template (org-scoped only — system templates with org_id IS NULL
     * cannot be deleted). Cannot delete if RUNNING instances exist.
     */
    @Transactional
    public void deleteTemplate(Authentication auth, UUID templateId) {
        AppUser me = processAccess.currentUser(auth);
        processAccess.requireOwner(me);
        UUID orgId = me.getOrgId();

        List<UUID> owned = jdbc.queryForList(
                "select id from process_template where id = ? and org_id = ?",
                UUID.class, templateId, orgId);
        if (owned.isEmpty()) {
            throw new ResourceNotFoundException("TEMPLATE_NOT_FOUND",
                    "Template introuvable ou non supprimable (template système)");
        }

        Integer runningCnt = jdbc.queryForObject(
                "select count(*) from process_instance where template_id = ? and status = 'RUNNING'",
                Integer.class, templateId);
        if (runningCnt != null && runningCnt > 0) {
            throw new BusinessRuleException("RUNNING_INSTANCES_EXIST",
                    "Impossible de supprimer : des instances sont en cours d'exécution");
        }

        // Cascade: delete steps first, then project_process_template, then template
        jdbc.update("delete from process_template_step where template_id = ?", templateId);
        jdbc.update("delete from project_process_template where template_id = ?", templateId);
        jdbc.update("delete from process_template where id = ?", templateId);

        audit.log("PROCESS_TEMPLATE_DELETED", "process_template", templateId,
                "{\"orgId\":\"" + orgId + "\"}");
    }

    /**
     *  Copy a system (or any visible) template into an org-scoped one with the
     *  same steps + conditions + subject_type + priority. The copy is created
     *  inactive (activate via PUT). POST /api/processes/templates/{id}/copy.
     */
    @Transactional
    public TemplateDetail copyTemplate(Authentication auth, UUID sourceId) {
        AppUser me = processAccess.currentUser(auth);
        processAccess.requireOwner(me);
        UUID orgId = me.getOrgId();

        List<Map<String, Object>> src = jdbc.queryForList(
                """
                select id, key, name, subject_type, conditions::text as conditions, priority, way
                from process_template
                where id = ? and (org_id = ? or org_id is null)
                """,
                sourceId, orgId);
        if (src.isEmpty()) {
            throw new ResourceNotFoundException("TEMPLATE_NOT_FOUND", "Template introuvable");
        }
        Map<String, Object> s = src.get(0);
        String baseKey = (String) s.get("key");
        String copyKey = baseKey + "_COPIE_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Integer priority = s.get("priority") == null ? 100 : ((Number) s.get("priority")).intValue();

        UUID newId = UUID.randomUUID();
        jdbc.update(
                """
                insert into process_template
                  (id, key, name, org_id, active, description, created_at, updated_at,
                   subject_type, conditions, priority, way)
                values (?, ?, ?, ?, false, null, now(), now(), ?, ?::jsonb, ?, ?)
                """,
                newId, copyKey, ((String) s.get("name")) + " (copie)", orgId,
                s.get("subject_type"),
                s.get("conditions") == null ? "{}" : s.get("conditions"),
                priority, s.get("way"));

        // Copy steps verbatim (same step_order/step_key/name/assignee_role/
        // requires_attachment/approval_mode/due_days/decide_upto).
        jdbc.update(
                """
                insert into process_template_step
                  (id, template_id, step_order, step_key, name, assignee_role,
                   requires_attachment, approval_mode, due_days, decide_upto)
                select gen_random_uuid(), ?, step_order, step_key, name, assignee_role,
                       requires_attachment, approval_mode, due_days, decide_upto
                from process_template_step
                where template_id = ?
                """,
                newId, sourceId);

        audit.log("PROCESS_TEMPLATE_COPIED", "process_template", newId,
                "{\"sourceId\":\"" + sourceId + "\",\"orgId\":\"" + orgId + "\"}");

        return templateReads.getTemplate(auth, newId);
    }
}
