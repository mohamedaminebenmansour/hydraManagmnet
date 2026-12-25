package tn.hydra.process.run;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.process.ProcessService.ApprovalDeskResponse;
import tn.hydra.process.ProcessService.DeskStepView;
import tn.hydra.process.template.ProcessAccess;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static tn.hydra.process.template.ProcessText.toInstant;

/**
 * Everything the person who approves needs on one page (T14). Writes nothing.
 */
@Service
public class ApprovalDesk {

    private final JdbcTemplate jdbc;
    private final ProcessAccess processAccess;
    private final StepRights stepRights;

    public ApprovalDesk(JdbcTemplate jdbc, ProcessAccess processAccess, StepRights stepRights) {
        this.jdbc = jdbc;
        this.processAccess = processAccess;
        this.stepRights = stepRights;
    }

    /**
     * GET /api/process/steps/{stepInstanceId}/approval-desk
     *
     * <p>Returns everything an approver needs to decide on a CASH_MOVEMENT-
     * linked payment step in a single round-trip:
     * <ul>
     *   <li>process step + instance context (template, current step, assignee)</li>
     *   <li>cash movement payload (assessed vs claimed + variance, paymentMode,
     *       voucher, nature, label, date, status, from-pot name)</li>
     *   <li>linked entities (project name, party name, document name) — JOINed</li>
     *   <li>flags: canComplete / canReject / requiresAttachment / hasAttachment</li>
     *   <li>mini-timeline of previous steps (DONE/REJECTED with who/when/comment)</li>
     * </ul>
     *
     * <p>Two queries total (1 main JOIN + 1 step list) — no per-field N+1.
     *
     * <p>Access: caller must be the step assignee OR hold the business role
     * on the project OR be org owner. Non-assignees who pass the access check
     * still get the payload but with {@code canComplete=false, canReject=false}
     * (read-only — useful for oversight roles like BUREAU/QA). The brief says
     * "others can read if project member (or same rules as timeline)".
     *
     * <p>If the subject is not CASH_MOVEMENT, returns 400
     * SUBJECT_NOT_SUPPORTED_FOR_DESK — the desk is purpose-built for payment
     * approvals; other subjects would need a different payload shape.
     */
    public ApprovalDeskResponse getApprovalDesk(Authentication auth, UUID stepInstanceId) {
        AppUser me = processAccess.currentUser(auth);

        // ── (1) Main JOIN: step + instance + movement + party + project + pot + document ──
        // Single query pulls every field the desk needs. LEFT JOINs so a step
        // with no movement (shouldn't happen for CASH_MOVEMENT, but defensive)
        // still returns the process context.
        List<Map<String, Object>> rows = jdbc.queryForList(
                """
                select psi.id as step_id, psi.step_order, psi.step_key as current_step_key,
                       psi.name as current_step_name, psi.status as step_status,
                       psi.assignee_user_id, psi.assignee_role,
                       psi.requires_attachment,
                       pi.id as instance_id, pi.status as instance_status, pi.created_by as requested_by,
                       pi.current_step_order, pi.subject_type, pi.subject_id,
                       pt.key as template_key, pt.name as template_name,
                       au.full_name as assignee_name,
                       -- cash movement fields (CASH_MOVEMENT subject only)
                       m.id as movement_id, m.label as movement_label,
                       m.movement_date, m.movement_type, m.status as movement_status,
                       m.amount as assessed_amount, m.claimed_amount,
                       m.variance_reason,
                       m.payment_mode, m.payment_ref, m.voucher_no, m.nature, m.invoice_ref,
                       -- linked entities (names)
                       p.id as project_id, p.name as project_name,
                       py.id as party_id, py.name as party_name, py.type as party_type,
                       fp.id as from_pot_id, fp.name as from_pot_name,
                       d.id as document_id, d.title as document_name
                from process_step_instance psi
                join process_instance pi on pi.id = psi.instance_id
                left join process_template pt on pt.id = pi.template_id
                left join app_user au on au.id = psi.assignee_user_id
                left join cash_movement m on m.id = pi.subject_id and pi.subject_type = 'CASH_MOVEMENT'
                left join project p on p.id = pi.project_id
                left join party py on py.id = m.party_id
                left join cash_pot fp on fp.id = m.from_pot_id
                left join document d on d.id = m.document_id
                where psi.id = ? and pi.org_id = ? and hydra_sees_process(pi.id, ?)
                """,
                stepInstanceId, me.getOrgId(), me.getId());

        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("STEP_NOT_FOUND", "Étape introuvable");
        }
        Map<String, Object> row = rows.get(0);

        String subjectType = (String) row.get("subject_type");
        if (!"CASH_MOVEMENT".equalsIgnoreCase(subjectType)) {
            throw new BadRequestException("SUBJECT_NOT_SUPPORTED_FOR_DESK",
                    "Le bureau de validation ne supporte que les paiements (sujet CASH_MOVEMENT). " +
                    "Sujet actuel: " + subjectType);
        }

        UUID projectId = (UUID) row.get("project_id");
        UUID assigneeUserId = (UUID) row.get("assignee_user_id");
        String assigneeRole = (String) row.get("assignee_role");

        // ── (2) Access check — read for project members, write for assignees ──
        // requireProjectAccess for the read (404 if not a member and not owner).
        if (projectId != null) processAccess.requireProjectAccess(me, projectId);
        boolean canAct = stepRights.canActOnStep(me, assigneeUserId, assigneeRole, projectId);
        boolean stepPending = "PENDING".equalsIgnoreCase((String) row.get("step_status"));
        boolean instanceRunning = "RUNNING".equalsIgnoreCase((String) row.get("instance_status"));
        // T48: the page says no before the click, with the same rule as the approval itself. The author may still refuse.
        boolean ownRequest = !Boolean.TRUE.equals(me.getIsOwner())
                && stepRights.ownRequest(me, (UUID) row.get("requested_by"), (String) row.get("current_step_key"));
        boolean canComplete = canAct && stepPending && instanceRunning && !ownRequest;
        boolean canReject = canAct && stepPending && instanceRunning;

        // ── (3) hasAttachment: movement.document_id OR process_step_document row ──
        boolean hasAttachment = row.get("document_id") != null
                || stepRights.countStepDocuments(stepInstanceId) > 0;

        // ── (4) varianceAmount = claimed - assessed (null-safe) ──
        BigDecimal assessed = (BigDecimal) row.get("assessed_amount");
        BigDecimal claimed = (BigDecimal) row.get("claimed_amount");
        BigDecimal variance = null;
        if (claimed != null && assessed != null) {
            variance = claimed.subtract(assessed);
        }

        // ── (5) Mini-timeline: all steps of this instance (DONE + current + future PENDING) ──
        // Single query — names JOINed for the assignee.
        List<DeskStepView> steps = jdbc.queryForList(
                """
                select psi.step_order, psi.step_key, psi.name, psi.status,
                       psi.assignee_role, au.full_name as assignee_name,
                       psi.completed_at, psi.comment, psi.note
                from process_step_instance psi
                left join app_user au on au.id = psi.completed_by
                where psi.instance_id = ?
                order by psi.step_order asc
                """,
                row.get("instance_id"))
                .stream()
                .map(r -> new DeskStepView(
                        r.get("step_order") == null ? 0
                                : ((Number) r.get("step_order")).intValue(),
                        (String) r.get("step_key"),
                        (String) r.get("name"),
                        (String) r.get("status"),
                        (String) r.get("assignee_role"),
                        (String) r.get("assignee_name"),
                        toInstant(r.get("completed_at") instanceof Timestamp t ? t : null),
                        (String) r.get("comment"), (String) r.get("note")))
                .toList();

        // ── (6) movementDate as ISO string (yyyy-MM-dd) for the front-end ──
        Object dateObj = row.get("movement_date");
        String movementDate = null;
        if (dateObj instanceof java.sql.Date d) {
            movementDate = d.toLocalDate().toString();
        } else if (dateObj != null) {
            movementDate = dateObj.toString();
        }

        return new ApprovalDeskResponse(
                stepInstanceId,
                (UUID) row.get("instance_id"),
                (String) row.get("template_key"),
                (String) row.get("template_name"),
                (String) row.get("instance_status"),
                row.get("current_step_order") == null ? 0
                        : ((Number) row.get("current_step_order")).intValue(),
                (String) row.get("current_step_key"),
                (String) row.get("current_step_name"),
                assigneeRole,
                assigneeUserId,
                (String) row.get("assignee_name"),
                Boolean.TRUE.equals(row.get("requires_attachment")),
                subjectType,
                (UUID) row.get("subject_id"),
                (UUID) row.get("movement_id"),
                (String) row.get("movement_label"),
                movementDate,
                (String) row.get("movement_type"),
                (String) row.get("movement_status"),
                assessed,
                claimed,
                variance,
                (String) row.get("variance_reason"),
                (String) row.get("payment_mode"),
                (String) row.get("payment_ref"),
                (String) row.get("voucher_no"),
                (String) row.get("nature"),
                (String) row.get("invoice_ref"),
                projectId,
                (String) row.get("project_name"),
                (UUID) row.get("party_id"),
                (String) row.get("party_name"),
                (String) row.get("party_type"),
                (UUID) row.get("from_pot_id"),
                (String) row.get("from_pot_name"),
                (UUID) row.get("document_id"),
                (String) row.get("document_name"),
                canComplete,
                canReject,
                hasAttachment,
                steps,
                said((UUID) row.get("movement_id")));
    }

    /** What a check of the company said when the payment was sent, with the reason of who sent it: the person who approves reads the same thing. */
    private List<String> said(UUID movement) {
        return jdbc.queryForList("""
                select message || case when reason is null then '' else ' Motif : « ' || reason || ' »' end from control_pass
                 where subject_type = 'cash_movement' and subject_id = ? order by passed_at, id
                """, String.class, movement);
    }
}
