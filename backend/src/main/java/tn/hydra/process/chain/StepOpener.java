package tn.hydra.process.chain;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.audit.EventLogService;
import tn.hydra.process.chain.ApprovalChain.Facts;
import tn.hydra.process.chain.ApprovalChain.Given;
import tn.hydra.process.chain.ApprovalChain.Holders;
import tn.hydra.process.chain.ApprovalChain.Next;
import tn.hydra.process.chain.ApprovalChain.Step;
import tn.hydra.process.chain.ApprovalChain.Way;
import tn.hydra.process.run.DocumentOwner;
import tn.hydra.process.run.StepAssignee;
import tn.hydra.process.ProcessSubjectHandler;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import static tn.hydra.process.template.ProcessText.jsonEscape;

/** Opens the next step of a request, and writes each level passed over with its reason (T163). The only place that does it. */
@Service
public class StepOpener {

    private record Request(UUID id, UUID org, UUID project, UUID askedBy, UUID maker, UUID version, Way way, String subjectType, UUID subject, OffsetDateTime since) {}

    private record Line(Step step, boolean paper) {}

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final StepAssignee assignee;
    private final DocumentOwner documents;

    public StepOpener(JdbcTemplate jdbc, EventLogService audit, StepAssignee assignee, DocumentOwner documents) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.assignee = assignee;
        this.documents = documents;
    }

    /** The first step after {@code after} (0 at the start). False: nobody else is asked, the request is finished. */
    public boolean open(UUID instance, int after, UUID by) { return next(instance, after, null, by, null); }

    /** After a visa. {@code byOwner}: the gérant gave it. */
    public boolean afterVisa(UUID instance, UUID stepInstance, int order, boolean byOwner, UUID by) { return next(instance, order, byOwner, by, stepInstance); }

    /** The level above, because nobody answered (DM6). It is not a yes: the request always waits for somebody. */
    void climb(UUID instance, int order, String why) {
        next(instance, order, null, null, null);
        jdbc.update("update process_step_instance set note = concat_ws(' ', ?, note) where instance_id = ? and status = 'PENDING'", why, instance);
    }

    private boolean next(UUID instance, int after, Boolean byOwner, UUID by, UUID given) {
        Request r = jdbc.queryForObject("""
                select i.id, i.org_id, i.project_id, i.created_by, i.version_id, v.way, i.subject_type, i.subject_id, i.created_at,
                       (select o.created_by from purchase_order o where i.subject_type = 'PURCHASE_ORDER' and o.id = i.subject_id)
                  from process_instance i join process_version v on v.id = i.version_id where i.id = ?
                """, (rs, n) -> new Request(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getObject(4, UUID.class),
                rs.getObject(10, UUID.class), rs.getObject(5, UUID.class), rs.getString(6) == null ? null : Way.valueOf(rs.getString(6)), rs.getString(7), rs.getObject(8, UUID.class),
                rs.getObject(9, OffsetDateTime.class)), instance);
        List<Line> lines = jdbc.query("""
                select s.step_order, s.step_key, s.name, s.assignee_role, coalesce((select l.label from role l where l.code = s.assignee_role
                         and (l.org_id is null or l.org_id = s.org_id) order by l.org_id nulls last limit 1), s.assignee_role), s.decide_upto, s.requires_attachment
                  from process_version_step s where s.version_id = ? and s.step_order >= ? order by s.step_order
                """, (rs, n) -> new Line(new Step(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getBigDecimal(6)), rs.getBoolean(7)),
                r.version(), after);
        List<Step> rest = lines.stream().map(Line::step).filter(s -> s.order() > after).toList();
        Step done = byOwner == null ? null : lines.stream().map(Line::step).filter(s -> s.order() == after && !ApprovalChain.NOT_A_VISA.contains(s.key())).findFirst().orElse(null);
        Next next = ApprovalChain.next(r.way(), rest, done == null ? null : new Given(done, byOwner), after == 0, r.way() == null ? null : facts(r), s -> onTheSpot(r, s));
        next.passed().forEach(p -> passed(r, p, by));
        if (next.opens() == null) {
            if (given != null && next.note() != null) jdbc.update("update process_step_instance set note = ? where id = ?", next.note(), given);
            return false;
        }
        boolean paper = lines.stream().filter(l -> l.step().equals(next.opens())).findFirst().orElseThrow().paper();
        insert(r, next, paper, by);
        return true;
    }

    private Facts facts(Request r) {
        ProcessSubjectHandler h = documents.subjectHandler(r.subjectType());
        BigDecimal amount = h == null ? null : h.decidedAmount(r.subject(), r.org());
        return new Facts(amount, h == null ? List.of() : h.doubts(r.subject(), r.org(), r.since()));
    }

    /** The gérant holds only his own role: what he may do for others is said in words, not counted as a level. askers: who asks, and who made the order (T350); null counts for nobody. */
    public Holders holders(UUID project, String role, UUID... askers) {
        return jdbc.queryForObject("""
                select count(*) > 0, count(*) filter (where u.id <> all(?::uuid[])) > 0
                  from app_user u join project p on p.id = ? and p.org_id = u.org_id
                 where u.is_active and case when ? = 'OWNER' then u.is_owner else hydra_holds_role(p.id, u.id, ?) end
                """, (rs, i) -> new Holders(rs.getBoolean(1), rs.getBoolean(2)), Stream.of(askers).filter(Objects::nonNull).toArray(UUID[]::new), project, role, role);
    }

    /** To do the work of a step, the person named for the chantier counts too, as {@link StepAssignee} says; a visa asks who holds the role. */
    private Holders onTheSpot(Request r, Step s) {
        Holders h = holders(r.project(), s.role(), r.askedBy(), r.maker());
        return h.anyone() || r.way() != null && s.visa() ? h : new Holders(assignee.resolveAssigneeByRole(r.project(), s.role()) != null, h.others());
    }

    private void insert(Request r, Next next, boolean paper, UUID by) {
        Step s = next.opens();
        UUID person = assignee.resolveAssigneeByRole(r.project(), next.toOwner() ? "OWNER" : s.role());
        // Two people hold the role and the first one asks: the step belongs to the role, so the other one finds it.
        if (r.way() != null && s.visa() && !"OWNER".equals(s.role()) && (r.askedBy().equals(person) || person != null && person.equals(r.maker())) && !next.toOwner()) person = null;
        // A circuit without a way does not pass over anybody: what the maker of an order may not approve goes to a colleague of the same role, else to the gérant.
        if (r.way() == null && s.visa() && person != null && person.equals(r.maker()) && !"OWNER".equals(s.role())) {
            person = holders(r.project(), s.role(), r.askedBy(), r.maker()).others() ? null : assignee.resolveAssigneeByRole(r.project(), "OWNER");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into process_step_instance (id, instance_id, step_order, step_key, name, status, assignee_role, assignee_user_id, requires_attachment, started_at, created_at, note)
                values (?, ?, ?, ?, ?, 'PENDING', ?, ?, ?, now(), now(), ?)
                """, id, r.id(), s.order(), s.key(), s.name(), s.role(), person, paper, next.note());
        jdbc.update("update process_instance set current_step_order = ?, updated_at = now() where id = ?", s.order(), r.id());
        audit.logAs(r.org(), by, "STEP_STARTED", "process_step_instance", id,
                "{\"instanceId\":\"" + r.id() + "\",\"stepKey\":\"" + jsonEscape(s.key()) + "\",\"stepOrder\":" + s.order() + "}");
    }

    private void passed(Request r, ApprovalChain.Passed p, UUID by) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into process_step_instance (id, instance_id, step_order, step_key, name, status, assignee_role, requires_attachment, created_at, completed_at, comment, note)
                values (?, ?, ?, ?, ?, 'SKIPPED', ?, false, now(), now(), ?, ?)
                """, id, r.id(), p.step().order(), p.step().key(), p.step().name(), p.step().role(), p.why(), p.why());
        audit.logAs(r.org(), by, "STEP_PASSED_OVER", "process_step_instance", id,
                "{\"instanceId\":\"" + r.id() + "\",\"stepKey\":\"" + jsonEscape(p.step().key()) + "\",\"reason\":\"" + jsonEscape(p.why()) + "\"}");
    }
}
