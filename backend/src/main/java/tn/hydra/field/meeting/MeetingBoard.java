package tn.hydra.field.meeting;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.field.plan.WeekPlan;
import tn.hydra.user.AppUser;

import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/** T229 (docs/modules/field/reunion.md): the paper of the meeting: what was decided and is not done, the open reserves and problems, and what this meeting decides. The week is read by /api/site-week. */
@Service
public class MeetingBoard {

    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    public record Choice(UUID id, String name) {}

    public record Past(UUID id, LocalDate heldOn, long decisions) {}

    public record Meeting(UUID id, LocalDate heldOn, String present, String notes, int version) {}

    /** state: the word of the task, or « Fait ». done: nothing waits any more. ticketId only for who reads the tasks. mayClose: somebody outside, closed here. */
    public record Decision(UUID id, LocalDate heldOn, String what, String who, LocalDate dueOn, String state, boolean done, boolean late, UUID ticketId, boolean mayClose) {}

    public record Problem(UUID id, String type, String title, String who, LocalDate dueOn, boolean late) {}

    /** before: decided earlier and not done. problems: null = this person does not read the tasks. meeting null: nothing written on this day. */
    public record Page(List<WeekPlan.Choice> sites, UUID projectId, LocalDate day, LocalDate today, Meeting meeting, List<Decision> decisions, List<Decision> before, List<Problem> problems, long problemCount,
                       List<Past> past, List<Choice> people, boolean mayWrite) {}

    private final JdbcTemplate jdbc;
    private final WeekPlan plan;

    public MeetingBoard(JdbcTemplate jdbc, WeekPlan plan) {
        this.jdbc = jdbc;
        this.plan = plan;
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, UUID projectId, LocalDate asked) {
        LocalDate today = LocalDate.now(TUNIS), day = asked == null ? today : asked;
        List<WeekPlan.Choice> sites = plan.sites(me);
        UUID site = projectId == null ? (sites.isEmpty() ? null : sites.getFirst().id()) : plan.site(me, projectId), org = me.getOrgId();
        if (site == null) return new Page(sites, null, day, today, null, List.of(), List.of(), null, 0, List.of(), List.of(), false);
        boolean may = plan.may(me, site, "FIELD_CHECK"), tasks = plan.may(me, site, "TICKET_READ");
        Meeting m = jdbc.query("select id, held_on, present, notes, version from site_meeting where org_id = ? and project_id = ? and held_on = ?",
                (rs, i) -> new Meeting(rs.getObject(1, UUID.class), rs.getDate(2).toLocalDate(), rs.getString(3), rs.getString(4), rs.getInt(5)), org, site, Date.valueOf(day)).stream().findFirst().orElse(null);
        RowMapper<Decision> line = line(may, tasks);
        List<Decision> decided = jdbc.query(DECISIONS + " and m.held_on = ? order by d.created_at, d.id", line, Date.valueOf(today), org, site, Date.valueOf(day));
        List<Decision> before = jdbc.query(DECISIONS + " and m.held_on < ? and " + WAITS + " order by d.due_on nulls last, d.created_at limit 50", line, Date.valueOf(today), org, site, Date.valueOf(day));
        List<Problem> problems = !tasks ? null : jdbc.query("select t.id, t.type, t.title, coalesce(u.full_name, u.email, y.name), t.due_at, coalesce(t.due_at < ?, false) from ticket t left join app_user u on u.id = t.assigned_to "
                + "left join party y on y.id = t.responsible_party_id where " + OPEN + " order by t.due_at nulls last, t.created_at limit 10",
                (rs, i) -> new Problem(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getDate(5) == null ? null : rs.getDate(5).toLocalDate(), rs.getBoolean(6)), Date.valueOf(today), org, site);
        Long count = !tasks ? 0L : jdbc.queryForObject("select count(*) from ticket t where " + OPEN, Long.class, org, site);
        return new Page(sites, site, day, today, m, decided, before, problems, count == null ? 0 : count,
                jdbc.query("select m.id, m.held_on, (select count(*) from site_meeting_decision d where d.meeting_id = m.id) from site_meeting m where m.org_id = ? and m.project_id = ? order by m.held_on desc limit 60",
                        (rs, i) -> new Past(rs.getObject(1, UUID.class), rs.getDate(2).toLocalDate(), rs.getLong(3)), org, site),
                may && plan.may(me, site, "TICKET_WRITE") ? jdbc.query("select u.id, coalesce(u.full_name, u.email) from project_member m join app_user u on u.id = m.user_id where m.project_id = ? and u.org_id = ? and u.is_active order by 2",
                        (rs, i) -> new Choice(rs.getObject(1, UUID.class), rs.getString(2)), site, org) : List.of(), may);
    }

    private static final String OPEN = "t.org_id = ? and t.project_id = ? and t.type in ('RESERVE', 'PROBLEME') and t.status in ('OPEN', 'IN_PROGRESS', 'RESOLVED')";
    /** Outside: until « fait ». A task: until it is closed or cancelled; « à vérifier » still waits for somebody. */
    private static final String WAITS = "(t.id is null and d.done_at is null or t.status not in ('CLOSED', 'CANCELLED'))";
    private static final String DECISIONS = "select d.id, m.held_on, d.what, coalesce(u.full_name, u.email, d.outside) as who, d.due_on, t.status, d.ticket_id, not " + WAITS + " as done, " + WAITS + " and d.due_on < ? as late "
            + "from site_meeting_decision d join site_meeting m on m.id = d.meeting_id left join app_user u on u.id = d.user_id left join ticket t on t.id = d.ticket_id where d.org_id = ? and d.project_id = ?";

    private static RowMapper<Decision> line(boolean may, boolean tasks) {
        return (rs, i) -> {
            boolean done = rs.getBoolean("done"), outside = rs.getObject("ticket_id") == null;
            String state = outside ? done ? "Fait" : "En attente" : switch (rs.getString("status")) { case "CLOSED" -> "Fait"; case "CANCELLED" -> "Annulé"; case "RESOLVED" -> "À vérifier"; case "IN_PROGRESS" -> "En cours"; default -> "En attente"; };
            return new Decision(rs.getObject("id", UUID.class), rs.getDate("held_on").toLocalDate(), rs.getString("what"), rs.getString("who"), rs.getDate("due_on") == null ? null : rs.getDate("due_on").toLocalDate(),
                    state, done, rs.getBoolean("late"), tasks ? rs.getObject("ticket_id", UUID.class) : null, may && outside);
        };
    }

    /** Every decision of the chantier, the last meeting first. */
    @Transactional(readOnly = true)
    public byte[] export(AppUser me, UUID projectId) {
        UUID site = plan.site(me, projectId);
        List<Object[]> rows = jdbc.query(DECISIONS + " order by m.held_on desc, d.created_at", line(false, false), Date.valueOf(LocalDate.now(TUNIS)), me.getOrgId(), site).stream()
                .map(d -> new Object[] {d.heldOn(), d.what(), d.who(), d.dueOn(), d.state(), d.late() ? "En retard" : ""}).toList();
        return ExcelTable.write("Décisions", new String[] {"Réunion du", "Décision", "Qui", "Pour le", "État", "Retard"}, rows);
    }
}
