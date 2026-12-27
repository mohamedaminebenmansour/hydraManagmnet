package tn.hydra.process.template;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.process.ApprovalRuleService;
import tn.hydra.process.ProcessService.AssignTemplateRequest;
import tn.hydra.process.ProcessService.ProjectTemplateConfig;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static tn.hydra.process.template.ProcessText.jsonEscape;

/**
 * Which models a chantier uses (T14). A model is used unless the chantier switched it off.
 */
@Service
public class ProjectTemplates {

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final ProcessAccess processAccess;
    private final ApprovalRuleService engine;

    public ProjectTemplates(JdbcTemplate jdbc, EventLogService audit, ProcessAccess processAccess, ApprovalRuleService engine) {
        this.engine = engine;
        this.jdbc = jdbc;
        this.audit = audit;
        this.processAccess = processAccess;
    }

    public List<ProjectTemplateConfig> listProjectTemplates(Authentication auth, UUID projectId) {
        AppUser me = processAccess.currentUser(auth);
        UUID orgId = me.getOrgId();
        processAccess.requireProjectAccess(me, projectId);

        // T301: on or off is the answer of the engine, never read again here.
        Map<UUID, ApprovalRuleService.Switch> switches = engine.switches(orgId, projectId);
        return jdbc.query(
                """
                select pt.id as template_id, pt.key as template_key, pt.name as template_name,
                       ppt.default_for_subject_type, ppt.amount_threshold_override
                from process_template pt
                left join project_process_template ppt
                       on ppt.template_id = pt.id and ppt.project_id = ?
                where pt.active = true and (pt.org_id = ? or pt.org_id is null)
                order by pt.key
                """,
                (rs, rowNum) -> {
                    UUID id = (UUID) rs.getObject("template_id");
                    ApprovalRuleService.Switch s = switches.getOrDefault(id, new ApprovalRuleService.Switch(false, false, null));
                    return new ProjectTemplateConfig(id, rs.getString("template_key"), rs.getString("template_name"), s.on(),
                            rs.getString("default_for_subject_type"), rs.getBigDecimal("amount_threshold_override"), s.chosenHere(), s.replacedBy());
                },
                projectId, orgId);
    }

    @Transactional
    public void assignTemplateToProject(Authentication auth, UUID projectId,
                                        AssignTemplateRequest req) {
        AppUser me = processAccess.currentUser(auth);
        UUID orgId = me.getOrgId();
        processAccess.requireOwner(me);

        UUID templateId = jdbc.queryForList("select id from process_template where key = ? and active = true"
                + " and (org_id = ? or org_id is null) order by org_id nulls last limit 1", // T52: its own model first
                UUID.class, req.templateKey(), orgId).stream().findFirst().orElse(null);
        if (templateId == null) {
            throw new BadRequestException("TEMPLATE_NOT_FOUND",
                    "Template introuvable ou inactif: " + req.templateKey());
        }

        Integer projCnt = jdbc.queryForObject(
                "select count(*) from project where id = ? and org_id = ?",
                Integer.class, projectId, orgId);
        if (projCnt == null || projCnt == 0) {
            throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Projet introuvable");
        }

        // Refuse disabling the last unconditional (empty conditions) CASH_PAYMENT
        // rule on this chantier. Also refuse setting a non-null threshold override
        // on the last unconditional CASH_PAYMENT rule (a threshold would make it
        // miss small payments with no other unconditional rule to cover them).
        {
            List<Map<String, Object>> tmpl = jdbc.queryForList(
                    "select subject_type, conditions::text as conditions from process_template where id = ?",
                    templateId);
            if (!tmpl.isEmpty()) {
                String st = (String) tmpl.get(0).get("subject_type");
                String cond = (String) tmpl.get(0).get("conditions");
                boolean emptyCond = cond == null || cond.isBlank() || "{}".equals(cond.trim());
                if ("CASH_PAYMENT".equals(st) && emptyCond) {
                    // Count OTHER enabled unconditional CASH_PAYMENT rules on this chantier.
                    Integer others = jdbc.queryForObject(
                            """
                            select count(*) from process_template pt
                            where pt.subject_type = 'CASH_PAYMENT' and pt.active = true
                              and (pt.org_id = ? or pt.org_id is null)
                              and pt.id <> ?
                              and pt.conditions::text = '{}'
                              and not exists (
                                  select 1 from project_process_template p2
                                  where p2.project_id = ? and p2.template_id = pt.id and p2.enabled = false
                              )
                            """, Integer.class, orgId, templateId, projectId);
                    boolean isLast = others == null || others == 0;
                    // Refuse disabling the last one.
                    if (isLast && Boolean.FALSE.equals(req.enabled())) {
                        throw new BusinessRuleException("LAST_UNCONDITIONAL_RULE",
                                "Au moins une règle de paiement sans condition doit rester active sur ce chantier");
                    }
                    // Refuse setting a non-null threshold on the last one.
                    if (isLast && req.amountThresholdOverride() != null) {
                        throw new BusinessRuleException("LAST_UNCONDITIONAL_RULE",
                                "La règle de paiement sans condition ne peut pas avoir de seuil sur ce chantier : aucune autre règle ne couvrirait les petits montants");
                    }
                }
            }
        }

        jdbc.update(
                """
                insert into project_process_template
                  (project_id, template_id, enabled, default_for_subject_type, amount_threshold_override)
                values (?, ?, ?, ?, ?)
                on conflict (project_id, template_id)
                do update set enabled = excluded.enabled,
                              default_for_subject_type = excluded.default_for_subject_type,
                              amount_threshold_override = excluded.amount_threshold_override
                """,
                projectId, templateId, req.enabled(), req.defaultForSubjectType(), req.amountThresholdOverride());

        audit.log("PROCESS_TEMPLATE_ASSIGNED", "project_process_template", projectId,
                "{\"templateKey\":\"" + jsonEscape(req.templateKey()) +
                "\",\"enabled\":\"" + req.enabled() +
                "\",\"defaultFor\":\"" + jsonEscape(req.defaultForSubjectType()) + "\"}");
    }

    // Kept for backwards-compatibility with the old single-template assign API
    @Transactional
    public void assignTemplateToProject(Authentication auth, UUID projectId,
                                        String templateKey, boolean enabled) {
        assignTemplateToProject(auth, projectId,
                new AssignTemplateRequest(templateKey, enabled, null, null));
    }
}
