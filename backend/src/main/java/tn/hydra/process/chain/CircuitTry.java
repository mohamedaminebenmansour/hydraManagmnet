package tn.hydra.process.chain;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.process.chain.ApprovalChain.Facts;
import tn.hydra.process.chain.ApprovalChain.Given;
import tn.hydra.process.chain.ApprovalChain.Next;
import tn.hydra.process.chain.ApprovalChain.Passed;
import tn.hydra.process.chain.ApprovalChain.Step;
import tn.hydra.process.chain.CompanySize.Level;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** « Essayer » (T163): an invented request goes through the circuit on the screen, with the real people of a chantier. Writes nothing. */
@Service
public class CircuitTry {

    /** askerId null: somebody who holds no level. */
    public record Ask(SizeCircuits.Choice circuit, UUID projectId, UUID askerId, BigDecimal amount, Boolean doubt) {}

    /** state: WAITS (asked, says yes and it goes on), DECIDES (asked, and it ends here), PASSED (nobody, or the asker), NOT_ASKED. */
    public record Stop(String role, String label, BigDecimal upTo, List<String> people, String state, String why) {}

    public record Answer(boolean direct, List<Stop> stops) {}

    public record Person(UUID id, String name) {}

    private final JdbcTemplate jdbc;
    private final SizeCircuits circuits;
    private final StepOpener opener;

    public CircuitTry(JdbcTemplate jdbc, SizeCircuits circuits, StepOpener opener) {
        this.jdbc = jdbc;
        this.circuits = circuits;
        this.opener = opener;
    }

    /** Who could ask on this chantier. */
    @Transactional(readOnly = true)
    public List<Person> people(Authentication auth, UUID project) {
        UUID org = circuits.me(auth).getOrgId();
        site(org, project);
        return jdbc.query("""
                select u.id, u.full_name from app_user u where u.org_id = ? and u.is_active
                   and (u.is_owner or hydra_sees_project(?, u.id, 'PURCHASE_WRITE') and hydra_has_permission(u.id, 'PURCHASE_WRITE')) order by u.full_name
                """, (rs, i) -> new Person(rs.getObject(1, UUID.class), rs.getString(2)), org, project);
    }

    @Transactional(readOnly = true)
    public Answer play(Authentication auth, Ask ask) {
        UUID org = circuits.me(auth).getOrgId();
        if (ask.circuit() == null) throw new BadRequestException("SIZE_UNKNOWN", "Choisissez Petite, Moyenne ou Structurée.");
        SizeCircuits.Checked k = circuits.check(org, ask.circuit());
        if (ask.amount() == null || ask.amount().signum() < 0) throw new BadRequestException("AMOUNT_REQUIRED", "Écrivez le montant de la demande.");
        site(org, ask.projectId());
        if (ask.askerId() != null && jdbc.queryForObject("select count(*) from app_user where id = ? and org_id = ? and is_active", Integer.class, ask.askerId(), org) == 0) {
            throw new ResourceNotFoundException("USER_NOT_FOUND", "Personne introuvable.");
        }
        List<Step> steps = new ArrayList<>();
        for (Level l : k.levels()) steps.add(new Step(steps.size() + 1, "VISA_" + l.role(), l.role(), l.role(), circuits.label(org, l.role()), l.upTo()));
        if (ask.amount().compareTo(k.freeUpTo()) <= 0) return new Answer(true, steps.stream().map(s -> stop(ask, s, "NOT_ASKED", null)).toList());

        Facts facts = new Facts(ask.amount(), Boolean.TRUE.equals(ask.doubt()) ? List.of("un contrôle a signalé quelque chose.") : List.of());
        List<Stop> stops = new ArrayList<>();
        Given given = null;
        int after = 0;
        while (true) {
            int from = after;
            Next next = ApprovalChain.next(k.way(), steps.subList(from, steps.size()), given, from == 0, facts, s -> opener.holders(ask.projectId(), s.role(), ask.askerId()));
            for (Passed p : next.passed()) stops.add(stop(ask, p.step(), "PASSED", p.why()));
            if (next.opens() == null) {
                Stop last = stops.removeLast();
                stops.add(new Stop(last.role(), last.label(), last.upTo(), last.people(), "DECIDES", next.note() == null ? last.why() : next.note()));
                break;
            }
            Step s = next.opens();
            boolean last = s.order() == steps.size();
            Stop here = stop(ask, s, last ? "DECIDES" : "WAITS", next.note());
            stops.add(next.toOwner() ? new Stop(here.role(), here.label(), here.upTo(), names(ask, "OWNER"), here.state(), here.why()) : here);
            if (last) break;
            given = new Given(s, false);
            after = s.order();
        }
        for (Step s : steps) if (stops.stream().noneMatch(x -> x.role().equals(s.role()))) stops.add(stop(ask, s, "NOT_ASKED", null));
        return new Answer(false, stops);
    }

    private Stop stop(Ask ask, Step s, String state, String why) {
        return new Stop(s.role(), s.roleLabel(), s.upTo(), names(ask, s.role()), state, why);
    }

    /** The real people. The one who asks is not named among those who answer, except the gérant, who may. */
    private List<String> names(Ask ask, String role) {
        return jdbc.queryForList("""
                select u.full_name from app_user u join project p on p.id = ? and p.org_id = u.org_id
                 where u.is_active and case when ? = 'OWNER' then u.is_owner else hydra_holds_role(p.id, u.id, ?) and u.id is distinct from ? end order by u.full_name limit 5
                """, String.class, ask.projectId(), role, role, ask.askerId());
    }

    private void site(UUID org, UUID project) {
        if (project == null) throw new BadRequestException("PROJECT_REQUIRED", "Choisissez un chantier.");
        if (jdbc.queryForObject("select count(*) from project where id = ? and org_id = ?", Integer.class, project, org) == 0) {
            throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        }
    }
}
