package tn.hydra.process.run;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.user.AppUser;

import java.util.Objects;
import java.util.UUID;

/**
 * Who may act on a step (T14): the person named, or who holds the role on the chantier ({@code hydra_holds_role}).
 */
@Service
public class StepRights {

    /** F7: steps that prepare or execute a request (not a visa): its author may complete them. SERVICE (T156): « le travail est fait », said by the chantier. The same keys are in MyActionsSql, DecisionQuery and ChainQuery. */
    private static final java.util.Set<String> NON_APPROVAL_STEP_KEYS = tn.hydra.process.chain.ApprovalChain.NOT_A_VISA;

    private final JdbcTemplate jdbc;

    public StepRights(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Can the caller complete or reject the given step?
     *  1. Org owner → always yes.
     *  2. assignee_user_id = me → yes.
     *  3. role-based fallback: I hold the business role, as a project member or with a company-wide role (V74)
     *    (via user_role join — project_role is ADMIN/MANAGER/ENGINEER/VIEWER which
     *    is the project-level permission, not the business role).
     */
    public void requireStepAccess(AppUser me, UUID stepInstanceId,
                                   UUID assigneeUserId, String assigneeRole, UUID projectId) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return;
        if (Objects.equals(me.getId(), assigneeUserId)) return;
        // role-based fallback: I hold the business role on this chantier (member, or company-wide role)
        if (holdsRole(projectId, me.getId(), assigneeRole)) return;
        // Substitute path: if the step's assignee is absent or inactive, the
        // substitute for that role on the chantier may act.
        if (assigneeUserId != null) {
            Integer absentOrInactive = jdbc.queryForObject(
                    "select count(*) from app_user where id = ? and (is_active = false or (absent_until is not null and absent_until >= current_date))",
                    Integer.class, assigneeUserId);
            if (absentOrInactive != null && absentOrInactive > 0) {
                Integer subMatch = jdbc.queryForObject(
                        "select count(*) from project_role_named where project_id = ? and upper(role_code) = upper(?) and substitute_user_id = ?",
                        Integer.class, projectId, assigneeRole, me.getId());
                if (subMatch != null && subMatch > 0) return;
            }
        }
        throw new BusinessRuleException("NOT_ALLOWED",
                "Vous n'êtes pas autorisé à agir sur cette étape");
    }

    /**
     * Non-throwing variant of {@link #requireStepAccess} — returns true if the
     * caller can act on the step (assignee / owner / holds business role on
     * the project), false otherwise. Used by the desk to compute canComplete /
     * canReject WITHOUT throwing for read-only viewers.
     */
    public boolean canActOnStep(AppUser me, UUID assigneeUserId, String assigneeRole, UUID projectId) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return true;
        if (Objects.equals(me.getId(), assigneeUserId)) return true;
        if (projectId == null || assigneeRole == null) return false;
        // role-based fallback: I hold the business role on this chantier (member, or company-wide role)
        return holdsRole(projectId, me.getId(), assigneeRole);
    }

    /** F7 (D135): this visa is on the person's own request. Only the gérant may give it, and it is recorded. */
    public boolean ownRequest(AppUser me, UUID requestedBy, String stepKey) {
        return Objects.equals(requestedBy, me.getId()) && !NON_APPROVAL_STEP_KEYS.contains(stepKey);
    }

    /**
     * T156 (DP-B): one person may hold two acts of a payment, never all of them. True when this step is the last one, the request is mine and every step before
     * it was mine. Only where the circuit asks the chantier (SERVICE): « la finance seule » is a choice the company made for small amounts.
     */
    public boolean aloneOnPayment(AppUser me, UUID requestedBy, UUID instanceId, int stepOrder) {
        if (Boolean.TRUE.equals(me.getIsOwner()) || !Objects.equals(requestedBy, me.getId())) return false;
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from process_step_instance s where s.instance_id = i.id and s.step_key = 'SERVICE')
                       and not exists (select 1 from process_step_instance s where s.instance_id = i.id and s.status = 'DONE' and s.completed_by is distinct from ?)
                       and not exists (select 1 from process_version_step n where n.version_id = i.version_id and n.step_order > ?)
                  from process_instance i where i.id = ?
                """, Boolean.class, me.getId(), stepOrder, instanceId));
    }

    /** V74: the role on this chantier, as a member or with a role that covers the whole company (F5). */
    public boolean holdsRole(UUID projectId, UUID userId, String role) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select hydra_holds_role(?, ?, ?)", Boolean.class, projectId, userId, role));
    }

    /** The person or the replacement named for this role on this chantier, when the name counts (V196). */
    boolean named(UUID projectId, UUID userId, String role) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from project_role_named where project_id = ? and upper(role_code) = upper(?) and ? in (user_id, substitute_user_id))",
                Boolean.class, projectId, role, userId));
    }

    /** Somebody of the company can act on a step of this role, even when no member of the chantier holds it. */
    public boolean anyoneHoldsRole(UUID projectId, String role) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from app_user u join project p on p.org_id = u.org_id "
                        + "where p.id = ? and hydra_holds_role(p.id, u.id, ?))", Boolean.class, projectId, role));
    }

    /** Count documents linked directly to a step instance (process_step_document). */
    public int countStepDocuments(UUID stepInstanceId) {
        Integer cnt = jdbc.queryForObject(
                "select count(*) from process_step_document where step_instance_id = ?",
                Integer.class, stepInstanceId);
        return cnt == null ? 0 : cnt;
    }
}
