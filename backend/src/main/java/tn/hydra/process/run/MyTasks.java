package tn.hydra.process.run;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.process.ProcessService.MyTaskSummary;
import tn.hydra.process.template.ProcessAccess;
import tn.hydra.user.AppUser;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static tn.hydra.process.template.ProcessText.toInstant;

/**
 * The steps that wait for the person signed in (T14). Writes nothing.
 */
@Service
public class MyTasks {

    private final JdbcTemplate jdbc;
    private final ProcessAccess processAccess;

    public MyTasks(JdbcTemplate jdbc, ProcessAccess processAccess) {
        this.jdbc = jdbc;
        this.processAccess = processAccess;
    }

    public List<MyTaskSummary> listMyTasks(Authentication auth) {
        AppUser me = processAccess.currentUser(auth);
        UUID orgId = me.getOrgId();
        boolean isOwner = Boolean.TRUE.equals(me.getIsOwner());

        /*
         * Inclusion rules:
         *  A. assignee_user_id = me  (directly assigned)
         *  B. assignee_user_id IS NULL AND I hold the business role (via user_role
         *     join) AND I am a project member of this project
         *  C. org owner sees everything in org
         *
         * NOTE: pm.project_role is the project permission level
         * (ADMIN/MANAGER/ENGINEER/VIEWER), NOT the business role
         * (FINANCE/ACHAT/CHEF_CHANTIER). The fallback join must go through
         * user_role + role.code.
         */
        List<MyTaskSummary> tasks = jdbc.query(
                """
                select psi.id as step_instance_id, pi.id as instance_id, pi.project_id,
                       p.name as project_name,
                       pt.key as template_key, pt.name as template_name,
                       pi.subject_type, pi.subject_id,
                       psi.step_key, psi.name as step_name, psi.status,
                       psi.assignee_role, psi.assignee_user_id,
                       u.full_name as assignee_name,
                       psi.requires_attachment, psi.started_at,
                       cm.label as subject_label, cm.amount as subject_amount,
                       (psi.started_at is not null and pts.due_days is not null
                            and psi.started_at < now() - (pts.due_days * interval '1 day')) as late
                from process_step_instance psi
                join process_instance pi on pi.id = psi.instance_id
                join project p on p.id = pi.project_id
                join process_template pt on pt.id = pi.template_id
                left join process_template_step pts
                       on pts.template_id = pi.template_id and pts.step_order = psi.step_order
                left join app_user u on u.id = psi.assignee_user_id
                left join cash_movement cm
                       on pi.subject_type = 'CASH_MOVEMENT' and cm.id = pi.subject_id
                where psi.status = 'PENDING'
                  and pi.status = 'RUNNING'
                  and pi.org_id = ?
                  and (
                    ? = true                                                 -- owner sees all
                    or psi.assignee_user_id = ?                             -- directly assigned
                    or (psi.assignee_user_id is null                        -- role fallback
                        and hydra_holds_role(pi.project_id, ?, psi.assignee_role))
                    or (psi.assignee_user_id is not null                    -- substitute path
                        and exists (
                            select 1 from project_role_assignee pra
                            where pra.project_id = pi.project_id
                              and upper(pra.role_code) = upper(psi.assignee_role)
                              and pra.substitute_user_id = ?
                              and pra.user_id = psi.assignee_user_id
                              and exists (
                                  select 1 from app_user au
                                  where au.id = psi.assignee_user_id
                                    and (au.is_active = false
                                         or (au.absent_until is not null and au.absent_until >= current_date))
                              )
                        ))
                  )
                order by psi.started_at asc nulls last
                """,
                (rs, rowNum) -> new MyTaskSummary(
                        (UUID) rs.getObject("step_instance_id"),
                        (UUID) rs.getObject("instance_id"),
                        (UUID) rs.getObject("project_id"),
                        rs.getString("project_name"),
                        rs.getString("template_key"),
                        rs.getString("template_name"),
                        rs.getString("subject_type"),
                        (UUID) rs.getObject("subject_id"),
                        rs.getString("step_key"),
                        rs.getString("step_name"),
                        rs.getString("status"),
                        rs.getString("assignee_role"),
                        (UUID) rs.getObject("assignee_user_id"),
                        rs.getString("assignee_name"),
                        rs.getBoolean("requires_attachment"),
                        toInstant(rs.getTimestamp("started_at")),
                        rs.getString("subject_label"),
                        rs.getBigDecimal("subject_amount"),
                        rs.getBoolean("late"),
                        null  // onBehalfOf — set in post-processing
                ),
                orgId, isOwner, me.getId(), me.getId(), me.getId());

        // Post-process: set onBehalfOf for tasks seen via the substitute path
        // (the main assignee is absent/inactive and I am the substitute).
        if (!isOwner) {
            List<MyTaskSummary> result = new ArrayList<>();
            for (MyTaskSummary t : tasks) {
                if (t.assigneeUserId() != null && !t.assigneeUserId().equals(me.getId())
                        && t.assigneeName() != null) {
                    Integer subMatch = jdbc.queryForObject(
                            """
                            select count(*) from project_role_assignee pra
                            join app_user au on au.id = pra.user_id
                            where pra.project_id = ? and upper(pra.role_code) = upper(?)
                              and pra.substitute_user_id = ? and pra.user_id = ?
                              and (au.is_active = false
                                   or (au.absent_until is not null and au.absent_until >= current_date))
                            """,
                            Integer.class, t.projectId(), t.assigneeRole(), me.getId(), t.assigneeUserId());
                    if (subMatch != null && subMatch > 0) {
                        result.add(t.withOnBehalfOf(t.assigneeName()));
                        continue;
                    }
                }
                result.add(t);
            }
            return result;
        }
        return tasks;
    }
}
