package tn.hydra.field.plan;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/** T228, T235 (docs/modules/field/semaine.md SW-1 to SW-8): who checks the chantier writes its week; who leads the team says what was done. */
@Service
public class WeekTasks {

    /** id is made by the sender: sent twice = one task. version null = new. days: one bit per day, Monday = 1. */
    public record Write(UUID id, UUID projectId, LocalDate week, String what, UUID articleId, UUID teamId, UUID contractId, int days, BigDecimal quantity, String uom, String missing, UUID missingBy, Integer version) {}

    /** result null: the answer is taken back. */
    public record Answer(String result, String cause, Integer version) {}

    public record Copy(UUID projectId, LocalDate week) {}

    private record Held(UUID project, LocalDate week, String result, int version, boolean leads) {}

    private final JdbcTemplate jdbc;
    private final WeekPlan plan;
    private final EventLogService audit;

    public WeekTasks(JdbcTemplate jdbc, WeekPlan plan, EventLogService audit) {
        this.jdbc = jdbc;
        this.plan = plan;
        this.audit = audit;
    }

    @Transactional
    public void save(AppUser me, Write w) {
        if (w == null || w.id() == null || w.projectId() == null) throw new BadRequestException("PROJECT_REQUIRED", "Choisissez le chantier.");
        if (w.week() == null || w.week().getDayOfWeek() != DayOfWeek.MONDAY) throw new BadRequestException("WEEK_INVALID", "Choisissez une semaine, du lundi au dimanche.");
        writer(me, w.projectId());
        UUID org = me.getOrgId();
        String label = w.articleId() == null ? null : jdbc.queryForList("select min(article_label) from bordereau_article where org_id = ? and project_id = ? and article_key = ? group by article_key", String.class,
                org, w.projectId(), w.articleId().toString()).stream().findFirst().orElseThrow(() -> new BadRequestException("ARTICLE_NOT_FOUND", "Cet article n'est pas dans le bordereau du chantier."));
        String what = words(w.what(), 200), said = what == null ? label == null ? null : label.length() > 200 ? label.substring(0, 200) : label : what;
        if (said == null || said.length() < 3) throw new BadRequestException("WEEK_WHAT", "Dites le travail : un article du bordereau, ou 3 lettres au moins.");
        if (w.days() < 1 || w.days() > 127) throw new BadRequestException("WEEK_DAYS", "Choisissez au moins un jour.");
        if (w.quantity() != null && (w.quantity().signum() <= 0 || w.quantity().compareTo(new BigDecimal("10000000")) > 0)) throw new BadRequestException("WEEK_QUANTITY", "La quantité est un nombre plus grand que zéro.");
        if (w.teamId() != null && w.contractId() != null) throw new BadRequestException("WEEK_WHO", "Une équipe ou un sous-traitant, pas les deux.");
        if (w.teamId() != null) mine("select 1 from site_team where id = ? and org_id = ? and project_id = ?", w.teamId(), org, w.projectId(), "WEEK_WHO", "Cette équipe n'est pas sur ce chantier.");
        if (w.contractId() != null) mine("select 1 from sub_contract where id = ? and org_id = ? and project_id = ?", w.contractId(), org, w.projectId(), "WEEK_WHO", "Ce contrat n'est pas sur ce chantier.");
        String missing = words(w.missing(), 200);
        if (missing != null && missing.length() < 3) throw new BadRequestException("WEEK_MISSING", "Dites ce qui manque en 3 lettres au moins.");
        UUID by = missing == null ? null : w.missingBy();
        if (by != null) mine("select 1 from project_member m join app_user u on u.id = m.user_id where m.user_id = ? and u.org_id = ? and m.project_id = ?", by, org, w.projectId(), "WEEK_MISSING_BY", "Cette personne n'est pas sur ce chantier.");
        String uom = w.quantity() == null && w.articleId() == null ? null : words(w.uom(), 20);
        if (w.version() == null) {
            int added = jdbc.update("""
                    insert into site_week_task (id, org_id, project_id, week, what, article_id, team_id, contract_id, days, quantity, uom, missing, missing_by, created_by)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict (id) do nothing
                    """, w.id(), org, w.projectId(), Date.valueOf(w.week()), said, w.articleId(), w.teamId(), w.contractId(), w.days(), w.quantity(), uom, missing, by, me.getId());
            if (added == 1) audit.log("SITE_WEEK_WRITTEN", "site_week_task", w.id(), "{\"week\":\"" + w.week() + "\"}");
            return;
        }
        Held h = held(me, w.id());
        if (!h.project().equals(w.projectId())) throw new ResourceNotFoundException("WEEK_TASK_NOT_FOUND", "Ce travail n'existe plus : rechargez la page.");
        fresh(jdbc.update("""
                update site_week_task set what = ?, article_id = ?, team_id = ?, contract_id = ?, days = ?, quantity = ?, uom = ?, missing = ?, missing_by = ?, updated_by = ?, updated_at = now(), version = version + 1
                 where id = ? and org_id = ? and version = ?
                """, said, w.articleId(), w.teamId(), w.contractId(), w.days(), w.quantity(), uom, missing, by, me.getId(), w.id(), org, w.version()));
        audit.log("SITE_WEEK_WRITTEN", "site_week_task", w.id(), "{\"week\":\"" + h.week() + "\"}");
    }

    @Transactional
    public void answer(AppUser me, UUID id, Answer a) {
        Held h = held(me, id);
        if (!h.leads() && !plan.may(me, h.project(), "FIELD_CHECK")) throw new AccessDeniedException("This task is answered by who leads its team or checks the chantier");
        if (a == null || a.version() == null) throw new BadRequestException("VERSION_REQUIRED", "Rechargez la page.");
        if (a.result() != null && !Set.of("DONE", "PART", "NOT").contains(a.result())) throw new BadRequestException("WEEK_RESULT", "Répondez : fait, en partie ou pas fait.");
        if (a.result() != null && h.week().isAfter(java.time.LocalDate.now(WeekPlan.TUNIS))) throw new BusinessRuleException("WEEK_NOT_STARTED", "Cette semaine n'a pas commencé.");
        String cause = "PART".equals(a.result()) || "NOT".equals(a.result()) ? words(a.cause(), 80) : null;
        if (a.result() != null && !"DONE".equals(a.result()) && (cause == null || cause.length() < 2)) throw new BadRequestException("WEEK_CAUSE", "Dites pourquoi : une cause de la liste suffit.");
        fresh(jdbc.update("""
                update site_week_task set result = ?, cause = ?, result_by = case when ?::text is null then null else ?::uuid end, result_at = case when ?::text is null then null else now() end,
                       updated_by = ?, updated_at = now(), version = version + 1 where id = ? and org_id = ? and version = ?
                """, a.result(), cause, a.result(), me.getId(), a.result(), me.getId(), id, me.getOrgId(), a.version()));
        audit.log("SITE_WEEK_ANSWERED", "site_week_task", id, "{\"week\":\"" + h.week() + "\"}");
    }

    /** A promise that has its answer stays: else the count of what was kept would be made better by erasing. */
    @Transactional
    public void remove(AppUser me, UUID id) {
        Held h = held(me, id);
        writer(me, h.project());
        if (h.result() != null) throw new BusinessRuleException("WEEK_ANSWERED", "Ce travail a déjà sa réponse : il reste dans la semaine.");
        jdbc.update("delete from site_week_task where id = ? and org_id = ?", id, me.getOrgId());
        audit.log("SITE_WEEK_REMOVED", "site_week_task", id, "{\"week\":\"" + h.week() + "\"}");
    }

    /** What was not finished last week, taken again once. Returns how many. */
    @Transactional
    public int copy(AppUser me, Copy c) {
        if (c == null || c.projectId() == null || c.week() == null || c.week().getDayOfWeek() != DayOfWeek.MONDAY) throw new BadRequestException("WEEK_INVALID", "Choisissez une semaine, du lundi au dimanche.");
        writer(me, c.projectId());
        int n = jdbc.update("""
                insert into site_week_task (id, org_id, project_id, week, what, article_id, team_id, contract_id, days, quantity, uom, missing, missing_by, copied_from, created_by)
                select gen_random_uuid(), t.org_id, t.project_id, ?, t.what, t.article_id, t.team_id, t.contract_id, t.days, t.quantity, t.uom, t.missing, t.missing_by, t.id, ? from site_week_task t
                 where t.org_id = ? and t.project_id = ? and t.week = ? and t.result is distinct from 'DONE' on conflict (org_id, copied_from) do nothing
                """, Date.valueOf(c.week()), me.getId(), me.getOrgId(), c.projectId(), Date.valueOf(c.week().minusWeeks(1)));
        if (n > 0) audit.log("SITE_WEEK_COPIED", "project", c.projectId(), "{\"week\":\"" + c.week() + "\",\"tasks\":" + n + "}");
        return n;
    }

    private Held held(AppUser me, UUID id) {
        return jdbc.query("""
                select t.project_id, t.week, t.result, t.version, coalesce(g.chief_id = ? or g.deputy_id = ?, false) from site_week_task t left join site_team g on g.id = t.team_id
                 where t.id = ? and t.org_id = ? and hydra_sees_project(t.project_id, ?, 'SITE_DAY_READ') for update of t
                """, (rs, i) -> new Held(rs.getObject(1, UUID.class), rs.getDate(2).toLocalDate(), rs.getString(3), rs.getInt(4), rs.getBoolean(5)), me.getId(), me.getId(), id, me.getOrgId(), me.getId())
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("WEEK_TASK_NOT_FOUND", "Ce travail n'existe plus : rechargez la page."));
    }

    private void writer(AppUser me, UUID site) {
        plan.site(me, site);
        if (!plan.may(me, site, "FIELD_CHECK")) throw new AccessDeniedException("The week of this chantier is not written by this person");
    }

    private void mine(String sql, UUID id, UUID org, UUID site, String code, String message) {
        if (jdbc.queryForList(sql, id, org, site).isEmpty()) throw new BadRequestException(code, message);
    }

    private static void fresh(int updated) {
        if (updated == 0) throw new BusinessRuleException("WEEK_CHANGED", "Quelqu'un vient de changer ce travail : rechargez la page.");
    }

    private static String words(String text, int max) {
        if (text == null || text.isBlank()) return null;
        String t = text.trim().replaceAll("\\s+", " ");
        if (t.length() > max) throw new BadRequestException("TEXT_TOO_LONG", "Texte trop long : " + max + " lettres au plus.");
        return t;
    }
}
