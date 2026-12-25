package tn.hydra.process.run;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.process.ProcessService.PendingApproval;
import tn.hydra.process.ProcessService.ProcessInstanceSummary;
import tn.hydra.process.ProcessService.ProcessTimeline;
import tn.hydra.process.ProcessService.StepView;
import tn.hydra.process.template.ProcessAccess;
import tn.hydra.user.AppUser;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static tn.hydra.process.template.ProcessText.toInstant;

/**
 * Reads the requests for approval: one with its history, those of a chantier, those that wait (T14). Writes nothing.
 */
@Service
public class RequestReads {

    private final JdbcTemplate jdbc;
    private final ProcessAccess processAccess;

    public RequestReads(JdbcTemplate jdbc, ProcessAccess processAccess) {
        this.jdbc = jdbc;
        this.processAccess = processAccess;
    }

    public ProcessTimeline getTimeline(Authentication auth, UUID instanceId) {
        AppUser me = processAccess.currentUser(auth);

        List<Map<String, Object>> instRows = jdbc.queryForList(
                """
                select pi.id, pi.project_id, p.name as project_name,
                       pi.status, pt.key as template_key, pt.name as template_name,
                       pi.subject_type, pi.subject_id, pi.created_at,
                       pi.created_by, pi.current_step_order,
                       u.full_name as created_by_name
                from process_instance pi
                join process_template pt on pt.id = pi.template_id
                join project p on p.id = pi.project_id
                left join app_user u on u.id = pi.created_by
                where pi.id = ? and pi.org_id = ? and hydra_sees_process(pi.id, ?)
                """,
                instanceId, me.getOrgId(), me.getId());
        if (instRows.isEmpty()) {
            throw new ResourceNotFoundException("INSTANCE_NOT_FOUND",
                    "Instance de processus introuvable");
        }
        Map<String, Object> inst = instRows.get(0);

        List<StepView> steps = jdbc.query(
                """
                select psi.id as step_instance_id, psi.step_order, psi.step_key, psi.name,
                       psi.status, psi.assignee_role,
                       psi.assignee_user_id, u.full_name as assignee_name,
                       psi.requires_attachment, psi.started_at,
                       psi.completed_at, psi.comment, psi.note
                from process_step_instance psi
                left join app_user u on u.id = psi.assignee_user_id
                where psi.instance_id = ?
                order by psi.step_order asc, psi.created_at asc
                """,
                (rs, rowNum) -> {
                    UUID stepId = (UUID) rs.getObject("step_instance_id");
                    List<UUID> docIds = jdbc.queryForList(
                            "select document_id from process_step_document where step_instance_id = ?",
                            UUID.class, stepId);
                    return new StepView(
                            stepId,
                            rs.getInt("step_order"),
                            rs.getString("step_key"),
                            rs.getString("name"),
                            rs.getString("status"),
                            rs.getString("assignee_role"),
                            (UUID) rs.getObject("assignee_user_id"),
                            rs.getString("assignee_name"),
                            rs.getBoolean("requires_attachment"),
                            toInstant(rs.getTimestamp("started_at")),
                            toInstant(rs.getTimestamp("completed_at")),
                            rs.getString("comment"),
                            docIds, rs.getString("note"));
                },
                instanceId);

        return new ProcessTimeline(
                (UUID) inst.get("id"),
                (UUID) inst.get("project_id"),
                (String) inst.get("project_name"),
                (String) inst.get("status"),
                (String) inst.get("template_key"),
                (String) inst.get("template_name"),
                (String) inst.get("subject_type"),
                (UUID) inst.get("subject_id"),
                toInstant((Timestamp) inst.get("created_at")),
                (UUID) inst.get("created_by"),
                (String) inst.get("created_by_name"),
                inst.get("current_step_order") == null
                        ? 0 : ((Number) inst.get("current_step_order")).intValue(),
                steps);
    }

    public List<ProcessInstanceSummary> listProcessesByProject(
            Authentication auth, UUID projectId, String statusFilter) {

        AppUser me = processAccess.currentUser(auth);
        UUID orgId = me.getOrgId();
        processAccess.requireProjectAccess(me, projectId);

        // current_step_name = the PENDING step's name (or last DONE if none pending).
        // current_assignee_name = the resolved person for the current step.
        // total_steps = total steps in the template (for progress bar).
        String sql = """
                select pi.id, pt.key as template_key, pt.name as template_name,
                       pi.status, pi.subject_type, pi.subject_id,
                       pi.created_at, pi.current_step_order,
                       coalesce(
                         (select psi2.name from process_step_instance psi2
                          where psi2.instance_id = pi.id and psi2.status = 'PENDING'
                          order by psi2.step_order asc limit 1),
                         (select psi3.name from process_step_instance psi3
                          where psi3.instance_id = pi.id
                          order by psi3.step_order desc limit 1)
                       ) as current_step_name,
                       coalesce(
                         (select u.full_name from process_step_instance psi4
                          left join app_user u on u.id = psi4.assignee_user_id
                          where psi4.instance_id = pi.id and psi4.status = 'PENDING'
                          order by psi4.step_order asc limit 1),
                         ''
                       ) as current_assignee_name,
                       coalesce(
                         (select r.code from process_step_instance psi5
                          left join user_role ur on ur.user_id = psi5.assignee_user_id
                          left join role r on r.id = ur.role_id
                          where psi5.instance_id = pi.id and psi5.status = 'PENDING'
                          order by psi5.step_order asc limit 1),
                         ''
                       ) as current_assignee_role,
                       (select count(*) from process_version_step ts
                        where ts.version_id = pi.version_id) as total_steps
                from process_instance pi
                join process_template pt on pt.id = pi.template_id
                where pi.project_id = ? and pi.org_id = ? and hydra_sees_process(pi.id, ?)
                """ + (statusFilter != null ? " and pi.status = ?" : "") + """
                order by pi.created_at desc
                """;

        Object[] args = statusFilter != null
                ? new Object[]{projectId, orgId, me.getId(), statusFilter}
                : new Object[]{projectId, orgId, me.getId()};

        return jdbc.query(sql,
                (rs, rowNum) -> new ProcessInstanceSummary(
                        (UUID) rs.getObject("id"),
                        rs.getString("template_key"),
                        rs.getString("template_name"),
                        rs.getString("status"),
                        rs.getString("subject_type"),
                        (UUID) rs.getObject("subject_id"),
                        toInstant(rs.getTimestamp("created_at")),
                        rs.getInt("current_step_order"),
                        rs.getString("current_step_name"),
                        rs.getString("current_assignee_name"),
                        rs.getString("current_assignee_role"),
                        rs.getInt("total_steps")
                ),
                args);
    }

    /**
     *  GET /api/projects/{projectId}/pending-approvals — pending approval steps
     *  for this chantier (the "En attente" block): who, days waiting, due_days,
     *  and a late flag (started more than due_days days ago).
     */
    public List<PendingApproval> listPendingApprovals(Authentication auth, UUID projectId) {
        AppUser me = processAccess.currentUser(auth);
        processAccess.requireProjectAccess(me, projectId);
        return jdbc.query(
                """
                select psi.id as step_instance_id, pi.id as instance_id,
                       pt.name as template_name, psi.name as step_name,
                       psi.assignee_role, u.full_name as assignee_name,
                       cm.label as subject_label, cm.amount as subject_amount,
                       psi.started_at, pts.due_days,
                       (psi.started_at is not null and pts.due_days is not null
                            and psi.started_at < now() - (pts.due_days * interval '1 day')) as late,
                       (case when psi.started_at is not null
                             then (extract(epoch from now() - psi.started_at) / 86400)::int
                             else null end) as days_waiting
                from process_step_instance psi
                join process_instance pi on pi.id = psi.instance_id
                join process_template pt on pt.id = pi.template_id
                left join process_version_step pts
                       on pts.version_id = pi.version_id and pts.step_order = psi.step_order
                left join app_user u on u.id = psi.assignee_user_id
                left join cash_movement cm
                       on pi.subject_type = 'CASH_MOVEMENT' and cm.id = pi.subject_id
                where psi.status = 'PENDING' and pi.status = 'RUNNING' and pi.project_id = ? and hydra_sees_process(pi.id, ?)
                order by psi.started_at asc nulls last
                """,
                (rs, rowNum) -> new PendingApproval(
                        (UUID) rs.getObject("step_instance_id"),
                        (UUID) rs.getObject("instance_id"),
                        rs.getString("template_name"),
                        rs.getString("step_name"),
                        rs.getString("assignee_role"),
                        rs.getString("assignee_name"),
                        rs.getString("subject_label"),
                        rs.getBigDecimal("subject_amount"),
                        toInstant(rs.getTimestamp("started_at")),
                        (Integer) rs.getObject("due_days"),
                        rs.getBoolean("late"),
                        (Integer) rs.getObject("days_waiting")),
                projectId, me.getId());
    }
}
