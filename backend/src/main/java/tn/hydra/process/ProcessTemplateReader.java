package tn.hydra.process;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;
import tn.hydra.process.ProcessService.AdminTemplateOption;
import tn.hydra.process.ProcessService.TemplateStepView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T34: the models a person may launch, with their steps (who approves), for anyone signed in.
 * Read only, active models only. Managing models (all models, inactive ones, editing) stays with PROCESS_ADMIN.
 */
@Service
public class ProcessTemplateReader {

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public ProcessTemplateReader(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<AdminTemplateOption> active(Authentication auth) {
        AppUser me = users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
        UUID orgId = me.getOrgId();
        Map<UUID, List<TemplateStepView>> steps = new HashMap<>();
        jdbc.query("""
                select s.template_id, s.id, s.step_order, s.step_key, s.name, s.assignee_role,
                       s.requires_attachment, s.approval_mode, s.due_days
                from process_template_step s
                join process_template t on t.id = s.template_id
                where (t.org_id = ? or t.org_id is null) and t.active
                order by s.template_id, s.step_order
                """,
                rs -> {
                    steps.computeIfAbsent((UUID) rs.getObject("template_id"), k -> new ArrayList<>())
                            .add(new TemplateStepView((UUID) rs.getObject("id"), rs.getInt("step_order"),
                                    rs.getString("step_key"), rs.getString("name"), rs.getString("assignee_role"),
                                    rs.getBoolean("requires_attachment"), rs.getString("approval_mode"),
                                    (Integer) rs.getObject("due_days")));
                },
                orgId);
        return jdbc.query("""
                select id, key, name, active, description from process_template
                where (org_id = ? or org_id is null) and active
                order by key
                """,
                (rs, n) -> {
                    UUID id = (UUID) rs.getObject("id");
                    return new AdminTemplateOption(id, rs.getString("key"), rs.getString("name"), true,
                            rs.getString("description"), steps.getOrDefault(id, List.of()));
                },
                orgId);
    }
}
