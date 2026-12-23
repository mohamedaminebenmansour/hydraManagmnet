package tn.hydra.process.template;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.process.ProcessService.AdminTemplateOption;
import tn.hydra.process.ProcessService.TemplateDetail;
import tn.hydra.process.ProcessService.TemplateOption;
import tn.hydra.process.ProcessService.TemplateStepView;
import tn.hydra.user.AppUser;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static tn.hydra.process.template.ProcessText.toInstant;

/**
 * Reads the approval models (T14). Writes nothing.
 */
@Service
public class TemplateReads {

    private final JdbcTemplate jdbc;
    private final ProcessAccess processAccess;
    private final TemplateConditions templateConditions;

    public TemplateReads(JdbcTemplate jdbc, ProcessAccess processAccess, TemplateConditions templateConditions) {
        this.jdbc = jdbc;
        this.processAccess = processAccess;
        this.templateConditions = templateConditions;
    }

    public List<TemplateOption> listTemplatesForOrg(Authentication auth) {
        AppUser me = processAccess.currentUser(auth);
        UUID orgId = me.getOrgId();
        return jdbc.query(
                """
                select id, key, name, active, description from process_template
                where active = true and (org_id = ? or org_id is null)
                order by key
                """,
                (rs, rowNum) -> new TemplateOption(
                        (UUID) rs.getObject("id"),
                        rs.getString("key"),
                        rs.getString("name"),
                        rs.getBoolean("active"),
                        rs.getString("description")),
                orgId);
    }

    public List<AdminTemplateOption> listAllTemplates(Authentication auth) {
        AppUser me = processAccess.currentUser(auth);
        processAccess.requireOwner(me);
        UUID orgId = me.getOrgId();

        // One query for the steps of every visible template, grouped in memory.
        Map<UUID, List<TemplateStepView>> stepsByTemplate = new HashMap<>();
        jdbc.query(
                """
                select s.template_id, s.id, s.step_order, s.step_key, s.name, s.assignee_role,
                       s.requires_attachment, s.approval_mode, s.due_days
                from process_template_step s
                join process_template t on t.id = s.template_id
                where t.org_id = ? or t.org_id is null
                order by s.template_id, s.step_order asc
                """,
                rs -> {
                    stepsByTemplate.computeIfAbsent((UUID) rs.getObject("template_id"), k -> new ArrayList<>())
                            .add(new TemplateStepView(
                                    (UUID) rs.getObject("id"),
                                    rs.getInt("step_order"),
                                    rs.getString("step_key"),
                                    rs.getString("name"),
                                    rs.getString("assignee_role"),
                                    rs.getBoolean("requires_attachment"),
                                    rs.getString("approval_mode"),
                                    (Integer) rs.getObject("due_days")));
                },
                orgId);

        return jdbc.query(
                """
                select id, key, name, active, description from process_template
                where org_id = ? or org_id is null
                order by key
                """,
                (rs, rowNum) -> {
                    UUID id = (UUID) rs.getObject("id");
                    return new AdminTemplateOption(
                            id,
                            rs.getString("key"),
                            rs.getString("name"),
                            rs.getBoolean("active"),
                            rs.getString("description"),
                            stepsByTemplate.getOrDefault(id, List.of()));
                },
                orgId);
    }

    public TemplateDetail getTemplate(Authentication auth, UUID templateId) {
        AppUser me = processAccess.currentUser(auth);
        processAccess.requireOwner(me);
        UUID orgId = me.getOrgId();

        List<Map<String, Object>> rows = jdbc.queryForList(
                """
                select id, key, name, org_id, active, description, created_at,
                       subject_type, conditions::text as conditions, priority
                from process_template
                where id = ? and (org_id = ? or org_id is null)
                """,
                templateId, orgId);
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("TEMPLATE_NOT_FOUND",
                    "Template introuvable");
        }
        Map<String, Object> t = rows.get(0);

        List<TemplateStepView> steps = jdbc.query(
                """
                select id, step_order, step_key, name, assignee_role, requires_attachment,
                       approval_mode, due_days
                from process_template_step
                where template_id = ?
                order by step_order asc
                """,
                (rs, rowNum) -> new TemplateStepView(
                        (UUID) rs.getObject("id"),
                        rs.getInt("step_order"),
                        rs.getString("step_key"),
                        rs.getString("name"),
                        rs.getString("assignee_role"),
                        rs.getBoolean("requires_attachment"),
                        rs.getString("approval_mode"),
                        (Integer) rs.getObject("due_days")),
                templateId);

        return new TemplateDetail(
                (UUID) t.get("id"),
                (String) t.get("key"),
                (String) t.get("name"),
                (UUID) t.get("org_id"),
                Boolean.TRUE.equals(t.get("active")),
                (String) t.get("description"),
                toInstant((Timestamp) t.get("created_at")),
                steps,
                (String) t.get("subject_type"),
                templateConditions.parseConditionsJson((String) t.get("conditions")),
                t.get("priority") == null ? null : ((Number) t.get("priority")).intValue(),
                jdbc.queryForObject("select count(*) from process_instance where org_id = ? and template_id = ? and status = 'RUNNING'", Integer.class, orgId, templateId));
    }

    public void requireTemplateVisible(UUID templateId, UUID orgId) {
        Integer cnt = jdbc.queryForObject(
                "select count(*) from process_template where id = ? and (org_id = ? or org_id is null)",
                Integer.class, templateId, orgId);
        if (cnt == null || cnt == 0) {
            throw new ResourceNotFoundException("TEMPLATE_NOT_FOUND", "Template introuvable");
        }
    }

    public void requireOwnedTemplate(UUID templateId, UUID orgId) {
        List<UUID> owned = jdbc.queryForList(
                "select id from process_template where id = ? and org_id = ?",
                UUID.class, templateId, orgId);
        if (owned.isEmpty()) {
            throw new ResourceNotFoundException("TEMPLATE_NOT_FOUND",
                    "Template introuvable ou non modifiable (template système)");
        }
    }
}
