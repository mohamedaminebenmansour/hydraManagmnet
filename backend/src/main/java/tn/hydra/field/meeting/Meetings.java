package tn.hydra.field.meeting;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.plan.WeekPlan;
import tn.hydra.ticket.TicketService;
import tn.hydra.user.AppUser;

import java.sql.Date;
import java.time.LocalDate;
import java.util.UUID;

/** T229 (docs/modules/field/reunion.md RC-1 to RC-6): who checks the chantier writes its meeting. The first word written makes the meeting of the day. */
@Service
public class Meetings {

    /** version null: no meeting was written on this day when the page was read. */
    public record Write(UUID projectId, LocalDate heldOn, String present, String notes, Integer version) {}

    /** id is made by the sender: pressed twice = one decision, one task. userId: somebody of the chantier; outside: somebody without an account. */
    public record NewDecision(UUID id, UUID projectId, LocalDate heldOn, String what, UUID userId, String outside, LocalDate dueOn) {}

    public record Done(boolean done) {}

    private final JdbcTemplate jdbc;
    private final WeekPlan plan;
    private final TicketService tickets;
    private final EventLogService audit;

    public Meetings(JdbcTemplate jdbc, WeekPlan plan, TicketService tickets, EventLogService audit) {
        this.jdbc = jdbc;
        this.plan = plan;
        this.tickets = tickets;
        this.audit = audit;
    }

    @Transactional
    public void save(AppUser me, Write w) {
        if (w == null) throw new BadRequestException("PROJECT_REQUIRED", "Choisissez le chantier.");
        String present = words(w.present(), 1000), notes = w.notes() == null || w.notes().isBlank() ? null : w.notes().trim();
        if (notes != null && notes.length() > 4000) throw new BadRequestException("TEXT_TOO_LONG", "Texte trop long : 4000 lettres au plus.");
        UUID id = day(me, w.projectId(), w.heldOn());
        // A meeting made in the meantime by its first decision still holds no words: the first writer goes on.
        int n = jdbc.update("update site_meeting set present = ?, notes = ?, updated_by = ?, updated_at = now(), version = version + 1 where id = ? and org_id = ? and version = ?",
                present, notes, me.getId(), id, me.getOrgId(), w.version() == null ? 0 : w.version());
        if (n == 0) throw new BusinessRuleException("MEETING_CHANGED", "Quelqu'un vient d'écrire dans cette réunion : rechargez la page.");
        audit.log("SITE_MEETING_WRITTEN", "site_meeting", id, "{\"day\":\"" + w.heldOn() + "\"}");
    }

    @Transactional
    public void decide(Authentication auth, AppUser me, NewDecision d) {
        if (d == null || d.id() == null) throw new BadRequestException("PROJECT_REQUIRED", "Choisissez le chantier.");
        String what = words(d.what(), 200), outside = words(d.outside(), 120);
        if (what == null || what.length() < 3) throw new BadRequestException("MEETING_WHAT", "Dites ce qui est décidé.");
        if ((d.userId() == null) == (outside == null)) throw new BadRequestException("MEETING_WHO", "Dites qui s'en occupe : une seule personne.");
        if (outside != null && outside.length() < 2) throw new BadRequestException("MEETING_WHO", "Dites qui s'en occupe : une seule personne.");
        if (d.dueOn() != null && d.heldOn() != null && d.dueOn().isBefore(d.heldOn())) throw new BadRequestException("MEETING_DUE", "La date demandée est avant la réunion.");
        UUID meeting = day(me, d.projectId(), d.heldOn());
        if (Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from site_meeting_decision where id = ?)", Boolean.class, d.id()))) return;
        UUID task = null;
        if (d.userId() != null) {
            if (!plan.may(me, d.projectId(), "TICKET_WRITE")) throw new AccessDeniedException("This person gives no task");
            if (jdbc.queryForList("select 1 from project_member m join app_user u on u.id = m.user_id where m.user_id = ? and u.org_id = ? and u.is_active and m.project_id = ?", d.userId(), me.getOrgId(), d.projectId()).isEmpty())
                throw new BadRequestException("MEETING_WHO", "Cette personne n'est pas sur ce chantier.");
            task = tickets.create(auth, null, what, "Décidé à la réunion de chantier du " + d.heldOn().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")) + ".", d.projectId(), d.userId(), "MEDIUM",
                    null, d.dueOn(), null, "TACHE", "AUTRE", null, null, null, null, false).id();
        }
        // Without a date, the task has its usual delay: the paper says the same day.
        jdbc.update("insert into site_meeting_decision (id, org_id, project_id, meeting_id, what, user_id, outside, due_on, ticket_id, created_by) values (?, ?, ?, ?, ?, ?, ?, coalesce(?::date, (select due_at from ticket where id = ?)), ?, ?)",
                d.id(), me.getOrgId(), d.projectId(), meeting, what, d.userId(), outside, d.dueOn() == null ? null : Date.valueOf(d.dueOn()), task, task, me.getId());
        audit.log("SITE_MEETING_DECIDED", "site_meeting", meeting, "{\"day\":\"" + d.heldOn() + "\"}");
    }

    /** Only for somebody outside: a task is closed by its own page. */
    @Transactional
    public void done(AppUser me, UUID id, Done body) {
        record Held(UUID project, UUID meeting, UUID ticket) {}
        Held h = jdbc.query("select project_id, meeting_id, ticket_id from site_meeting_decision where id = ? and org_id = ? and hydra_sees_project(project_id, ?, 'SITE_DAY_READ') for update",
                (rs, i) -> new Held(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class)), id, me.getOrgId(), me.getId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("MEETING_DECISION_NOT_FOUND", "Cette décision n'existe plus : rechargez la page."));
        writer(me, h.project());
        if (h.ticket() != null) throw new BusinessRuleException("MEETING_TASK", "Cette décision est une tâche : la personne qui la fait la termine dans « Signalements ».");
        boolean yes = body != null && body.done();
        jdbc.update("update site_meeting_decision set done_at = case when ? then now() end, done_by = case when ? then ?::uuid end where id = ? and org_id = ?", yes, yes, me.getId(), id, me.getOrgId());
        audit.log("SITE_MEETING_DECISION_DONE", "site_meeting", h.meeting(), "{\"done\":" + yes + "}");
    }

    /** The meeting of this day, made if it does not exist. */
    private UUID day(AppUser me, UUID site, LocalDate day) {
        if (site == null) throw new BadRequestException("PROJECT_REQUIRED", "Choisissez le chantier.");
        if (day == null || day.isAfter(LocalDate.now(MeetingBoard.TUNIS))) throw new BadRequestException("MEETING_DAY", "Une réunion s'écrit le jour même, ou après.");
        writer(me, site);
        jdbc.update("insert into site_meeting (id, org_id, project_id, held_on, created_by) values (gen_random_uuid(), ?, ?, ?, ?) on conflict (org_id, project_id, held_on) do nothing", me.getOrgId(), site, Date.valueOf(day), me.getId());
        return jdbc.queryForObject("select id from site_meeting where org_id = ? and project_id = ? and held_on = ?", UUID.class, me.getOrgId(), site, Date.valueOf(day));
    }

    private void writer(AppUser me, UUID site) {
        plan.site(me, site);
        if (!plan.may(me, site, "FIELD_CHECK")) throw new AccessDeniedException("The meeting of this chantier is not written by this person");
    }

    private static String words(String text, int max) {
        if (text == null || text.isBlank()) return null;
        String t = text.trim().replaceAll("\\s+", " ");
        if (t.length() > max) throw new BadRequestException("TEXT_TOO_LONG", "Texte trop long : " + max + " lettres au plus.");
        return t;
    }
}
