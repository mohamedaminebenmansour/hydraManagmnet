package tn.hydra.process.run;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.process.ProcessService.ReassignStepRequest;
import tn.hydra.process.template.ProcessAccess;
import tn.hydra.ticket.TicketService;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.UUID;

/**
 * T336: what waits for a person who leaves: open tickets and approvals. The gérant gives it to somebody. Each thing goes only to a person who may do it
 * (sees the chantier, has the role of the step, did not ask for it): the rest stays, and the count says so.
 */
@Service
public class WorkLeft {

    /** takes: how many of these things this person may do. */
    public record Person(UUID id, String name, String role, int takes) {}

    /** gives: the reader may give it. people: only for who gives, the one who can take most comes first. */
    public record Left(int tickets, int steps, boolean gives, List<Person> people) {}

    private record Step(UUID instance, UUID id) {}

    /** u: who takes. */
    private static final String TICKETS = "ticket t where t.org_id = ? and t.assigned_to = ? and t.status not in ('RESOLVED', 'CLOSED', 'CANCELLED', 'AS_BUILT')";
    private static final String TAKES_TICKET = " and hydra_has_permission(u.id, 'TICKET_WRITE') and (t.project_id is null or hydra_sees_project(t.project_id, u.id, 'TICKET_READ'))";
    private static final String STEPS = "process_step_instance s join process_instance i on i.id = s.instance_id where i.org_id = ? and s.assignee_user_id = ? and s.status = 'PENDING' and i.status = 'RUNNING'";
    private static final String TAKES_STEP = " " + """
             and (u.is_owner or (hydra_holds_role(i.project_id, u.id, s.assignee_role)
                                 or exists (select 1 from project_role_named n where n.project_id = i.project_id and upper(n.role_code) = upper(s.assignee_role) and u.id in (n.user_id, n.substitute_user_id)))
                                and (i.created_by is distinct from u.id or s.step_key in ('DRAFT', 'POST', 'SERVICE')))""";

    private final JdbcTemplate jdbc;
    private final ProcessAccess access;
    private final StepReassign steps;
    private final TicketService tickets;

    public WorkLeft(JdbcTemplate jdbc, ProcessAccess access, StepReassign steps, TicketService tickets) {
        this.jdbc = jdbc;
        this.access = access;
        this.steps = steps;
        this.tickets = tickets;
    }

    @Transactional(readOnly = true)
    public Left of(Authentication auth, UUID person) {
        AppUser me = access.currentUser(auth);
        requireColleague(me, person);
        return read(me, person);
    }

    @Transactional
    public Left give(Authentication auth, UUID person, UUID to) {
        AppUser me = access.currentUser(auth);
        requireColleague(me, person);
        if (!Naming.gerant(me)) throw new AccessDeniedException("Seul le gérant confie le travail d'une personne qui part.");
        if (to == null || to.equals(person) || jdbc.queryForList("select 1 from app_user where id = ? and org_id = ? and is_active", to, me.getOrgId()).isEmpty()) {
            throw new BusinessRuleException("NOT_FOR_THIS_PERSON", "Choisissez une personne qui travaille encore dans l'entreprise.");
        }
        jdbc.queryForList("select t.id from app_user u, " + TICKETS + " and u.id = ?" + TAKES_TICKET, UUID.class, me.getOrgId(), person, to)
                .forEach(id -> tickets.update(auth, id, null, null, null, to, null, null, null, null));
        jdbc.query("select i.id, s.id from app_user u, " + STEPS + " and u.id = ?" + TAKES_STEP, (rs, n) -> new Step(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)), me.getOrgId(), person, to)
                .forEach(s -> steps.reassignStep(auth, s.instance(), s.id(), new ReassignStepRequest(to, null)));
        return read(me, person);
    }

    private Left read(AppUser me, UUID person) {
        int open = count("select count(*) from " + TICKETS, me.getOrgId(), person), waiting = count("select count(*) from " + STEPS, me.getOrgId(), person);
        boolean gives = Naming.gerant(me);
        if (!gives || open + waiting == 0) return new Left(open, waiting, gives, List.of());
        return new Left(open, waiting, true, jdbc.query("""
                select x.* from (
                  select u.id, coalesce(u.full_name, u.email) as name, case when u.is_owner then 'Gérant' else (select min(r.label) from user_role k join role r on r.id = k.role_id where k.user_id = u.id) end as role,
                         (select count(*) from %s%s) + (select count(*) from %s%s) as takes
                    from app_user u where u.org_id = ? and u.is_active and u.id <> ?) x
                 where x.takes > 0 order by x.takes desc, x.name
                """.formatted(TICKETS, TAKES_TICKET, STEPS, TAKES_STEP), (rs, i) -> new Person(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getInt(4)),
                me.getOrgId(), person, me.getOrgId(), person, me.getOrgId(), person));
    }

    private int count(String sql, Object... args) { return jdbc.queryForObject(sql, Integer.class, args); }

    private void requireColleague(AppUser me, UUID person) {
        if (jdbc.queryForList("select 1 from app_user where id = ? and org_id = ?", person, me.getOrgId()).isEmpty()) throw new ResourceNotFoundException("USER_NOT_FOUND", "Personne introuvable.");
    }
}
