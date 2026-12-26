package tn.hydra.process.chain;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tn.hydra.audit.EventLogService;
import tn.hydra.tenant.TenantContext;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * DM6 (T163): nobody answered. After the delay of the step: reminded; after twice: the replacement; after three times: the level above. Silence is never a yes.
 * A payment is reminded and given to the replacement, and never leaves its level. Only for circuits that have a way (V152).
 */
@Service
public class LateSteps {

    private static final Logger log = LoggerFactory.getLogger(LateSteps.class);

    private final JdbcTemplate system;
    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final StepOpener opener;
    private final TransactionTemplate tx;

    public LateSteps(@Qualifier("system") JdbcTemplate system, JdbcTemplate jdbc, EventLogService audit, StepOpener opener, PlatformTransactionManager transactions) {
        this.system = system;
        this.jdbc = jdbc;
        this.audit = audit;
        this.opener = opener;
        this.tx = new TransactionTemplate(transactions);
    }

    /** One turn of the clock. A company or a step that fails never stops the others. */
    public void turn(Instant now) {
        List<Map<String, Object>> late = system.queryForList("""
                select i.org_id, s.id from process_step_instance s join process_instance i on i.id = s.instance_id and i.status = 'RUNNING'
                  join process_version v on v.id = i.version_id and v.way is not null
                  join process_version_step k on k.version_id = v.id and k.step_order = s.step_order
                 where s.status = 'PENDING' and k.due_days > 0 and s.late_stage < 3 and s.started_at + (s.late_stage + 1) * k.due_days * interval '1 day' <= ? and hydra_company_writes(i.org_id)
                 order by s.started_at limit 500
                """, Timestamp.from(now));
        for (Map<String, Object> s : late) {
            try {
                TenantContext.runAs((UUID) s.get("org_id"), null, () -> tx.executeWithoutResult(t -> one((UUID) s.get("id"), now)));
            } catch (RuntimeException e) {
                log.warn("[LATE] step {} not moved", s.get("id"), e);
            }
        }
    }

    private void one(UUID step, Instant now) {
        // Somebody answers at this very moment: their answer wins, the clock comes back later.
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select i.id as instance, i.org_id, i.project_id, i.created_by, i.subject_type, i.version_id, s.step_order, s.step_key, s.assignee_role, s.assignee_user_id, s.late_stage, k.due_days,
                       coalesce((select l.label from role l where l.code = s.assignee_role and (l.org_id is null or l.org_id = i.org_id) order by l.org_id nulls last limit 1), s.assignee_role) as label
                  from process_step_instance s join process_instance i on i.id = s.instance_id
                  join process_version_step k on k.version_id = i.version_id and k.step_order = s.step_order
                 where s.id = ? and s.status = 'PENDING' and i.status = 'RUNNING' and s.started_at + (s.late_stage + 1) * k.due_days * interval '1 day' <= ?
                   for update of i, s skip locked
                """, step, Timestamp.from(now));
        if (rows.isEmpty()) return;
        Map<String, Object> s = rows.getFirst();
        int stage = ((Number) s.get("late_stage")).intValue() + 1;
        int days = stage * ((Number) s.get("due_days")).intValue();
        jdbc.update("update process_step_instance set late_stage = ?, late_at = ? where id = ?", stage, Timestamp.from(now), step);
        switch (stage) {
            case 1 -> say(s, step, "STEP_REMINDED", "Relancé : sans réponse depuis " + days(days) + ".");
            case 2 -> replacement(s, step, days);
            default -> above(s, step, days);
        }
    }

    private void replacement(Map<String, Object> s, UUID step, int days) {
        UUID project = (UUID) s.get("project_id"), now = (UUID) s.get("assignee_user_id");
        String role = (String) s.get("assignee_role");
        List<UUID> named = jdbc.queryForList("""
                select a.substitute_user_id from project_role_assignee a join app_user u on u.id = a.substitute_user_id and u.is_active and (u.absent_until is null or u.absent_until < current_date)
                 where a.project_id = ? and upper(a.role_code) = upper(?) and a.substitute_user_id is distinct from ? and a.substitute_user_id is distinct from ?
                """, UUID.class, project, role, s.get("created_by"), now);
        if (!named.isEmpty()) {
            jdbc.update("update process_step_instance set assignee_user_id = ? where id = ?", named.getFirst(), step);
            say(s, step, "STEP_TO_REPLACEMENT", "Sans réponse depuis " + days(days) + " : confié au remplaçant.");
        } else if (now != null && jdbc.queryForObject("select count(*) from app_user u where u.org_id = ? and u.is_active and u.id <> ? and u.id is distinct from ? and hydra_holds_role(?, u.id, ?)",
                Integer.class, s.get("org_id"), now, s.get("created_by"), project, role) > 0) {
            jdbc.update("update process_step_instance set assignee_user_id = null where id = ?", step);
            say(s, step, "STEP_TO_REPLACEMENT", "Sans réponse depuis " + days(days) + " : ouvert à toutes les personnes de ce rôle.");
        } else {
            say(s, step, "STEP_REMINDED", "Relancé : sans réponse depuis " + days(days) + ", et personne ne remplace.");
        }
    }

    private void above(Map<String, Object> s, UUID step, int days) {
        boolean money = "CASH_MOVEMENT".equals(s.get("subject_type")) || ApprovalChain.NOT_A_VISA.contains((String) s.get("step_key"));
        String why = "Sans réponse de « " + s.get("label") + " » depuis " + days(days);
        if (money) {
            say(s, step, "STEP_REMINDED", "Relancé : sans réponse depuis " + days(days) + ".");
            return;
        }
        boolean higher = jdbc.queryForObject("select count(*) from process_version_step where version_id = ? and step_order > ? and not step_key = any (?)", Integer.class,
                s.get("version_id"), s.get("step_order"), ApprovalChain.NOT_A_VISA.toArray(new String[0])) > 0;
        if (higher) {
            jdbc.update("update process_step_instance set status = 'SKIPPED', completed_at = now(), comment = ? where id = ?", why + " : la demande est montée. Ce n'est pas un accord.", step);
            say(s, step, "STEP_CLIMBED", why + ".");
            opener.climb((UUID) s.get("instance"), ((Number) s.get("step_order")).intValue(), why + ".");
        } else {
            // The last visa is never passed over: the gérant receives it.
            jdbc.update("update process_step_instance set assignee_user_id = (select id from app_user where org_id = ? and is_owner and is_active order by email limit 1) where id = ?",
                    s.get("org_id"), step);
            say(s, step, "STEP_CLIMBED", why + " : le gérant décide.");
        }
    }

    private void say(Map<String, Object> s, UUID step, String action, String note) {
        jdbc.update("update process_step_instance set note = ? where id = ?", note, step);
        audit.logAs((UUID) s.get("org_id"), null, action, "process_step_instance", step, "{\"instanceId\":\"" + s.get("instance") + "\",\"stage\":" + (((Number) s.get("late_stage")).intValue() + 1) + "}");
    }

    private static String days(int n) { return n + (n == 1 ? " jour" : " jours"); }
}
