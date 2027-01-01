package tn.hydra.mobile;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.SiteEntryIntake.FromPhone;
import tn.hydra.field.SiteEntryQuery;
import tn.hydra.modules.HydraModule;
import tn.hydra.modules.Modules;
import tn.hydra.subaccess.ProposalQuery;
import tn.hydra.subaccess.ProposalQuery.Proposal;
import tn.hydra.ticket.ProblemKinds;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T384 (docs/modules/subcontract/compte-du-sous-traitant.md CS16 to CS19): our foreman answers what a subcontractor proposes, with one touch, on his phone or on the page of the day.
 * Yes: his people and his machines join the sheet of their day, his problem becomes a ticket, both in the name of the foreman. Before that, they are nowhere.
 */
@Service
public class SubAnswers {

    /** The answer. reason: COUNT, ABSENT or KNOWN, with a no. */
    public record Answer(UUID id, Boolean accepted, String reason) {}

    public record People(String trade, BigDecimal count, BigDecimal hours) {}

    public record Machine(String name, BigDecimal count, BigDecimal hours, String idle) {}

    /** What waits, said as the foreman reads it. problem: the label of its kind. */
    public record Waiting(UUID id, UUID projectId, UUID contractId, String company, String kind, LocalDate day, List<People> team, List<Machine> machines, String problem, String note) {}

    private static final List<String> REASONS = List.of("COUNT", "ABSENT", "KNOWN");

    private final JdbcTemplate jdbc;
    private final ProposalQuery query;
    private final SiteEntryQuery entries;
    private final MobileTeam team;
    private final MobileProblems problems;
    private final ProblemKinds kinds;
    private final Modules modules;
    private final EventLogService audit;

    public SubAnswers(JdbcTemplate jdbc, ProposalQuery query, SiteEntryQuery entries, MobileTeam team, MobileProblems problems, ProblemKinds kinds, Modules modules, EventLogService audit) {
        this.jdbc = jdbc;
        this.query = query;
        this.entries = entries;
        this.team = team;
        this.problems = problems;
        this.kinds = kinds;
        this.modules = modules;
        this.audit = audit;
    }

    /** Only on chantiers of this person, and only what he could write himself. */
    @Transactional(readOnly = true)
    public List<Waiting> waiting(Authentication auth, UUID projectId) {
        AppUser me = entries.me(auth);
        List<UUID> sites = entries.carriers(me).stream().map(SiteEntryQuery.Choice::id).filter(id -> projectId == null || id.equals(projectId)).toList();
        if (sites.isEmpty() || modules.off(me.getOrgId()).modules().contains(HydraModule.SUBCONTRACT.name())) return List.of();
        return query.waiting(me.getOrgId(), sites).stream().filter(p -> may(auth, p)).map(p -> {
            ProblemKinds.Kind kind = p.category() == null ? null : kinds.of(me.getOrgId(), p.category());
            return new Waiting(p.id(), p.projectId(), p.contractId(), p.firm(), p.kind(), p.day(), p.people().stream().map(l -> new People(l.name(), l.count(), l.hours())).toList(),
                    p.machines().stream().map(l -> new Machine(l.name(), l.count(), l.hours(), l.idle())).toList(), kind == null ? p.category() : kind.label(), p.note());
        }).toList();
    }

    /** False: this answer was received before. answerId: made by the sender. */
    @Transactional
    public boolean answer(Authentication auth, UUID answerId, Answer said, FromPhone from) {
        if (said == null || said.id() == null || said.accepted() == null) throw new BadRequestException("PROPOSAL_REQUIRED", "Dites oui ou non.");
        AppUser me = entries.me(auth);
        Proposal p = query.toAnswer(me.getOrgId(), said.id());
        if (p == null || entries.carriers(me).stream().noneMatch(s -> s.id().equals(p.projectId()))) throw new ResourceNotFoundException("PROPOSAL_NOT_FOUND", "Cet envoi du sous-traitant n'existe pas sur vos chantiers.");
        if (!may(auth, p)) throw new AccessDeniedException(right(p));
        if (!"PENDING".equals(p.status())) {
            if (answerId.equals(p.answerId())) return false;
            throw new BusinessRuleException("PROPOSAL_ANSWERED", "REPLACED".equals(p.status()) ? p.firm() + " a envoyé autre chose depuis. Regardez son nouvel envoi." : p.firm() + " a déjà sa réponse.");
        }
        if (!said.accepted() && (said.reason() == null || !REASONS.contains(said.reason()))) throw new BadRequestException("PROPOSAL_REASON", "Dites pourquoi.");
        if (said.accepted()) count(auth, p, from);
        jdbc.update("update sub_proposal set status = ?, refuse_code = ?, answer_id = ?, decided_by = ?, decided_at = now() where id = ?", said.accepted() ? "ACCEPTED" : "REFUSED", said.accepted() ? null : said.reason(), answerId, me.getId(), p.id());
        audit.log(said.accepted() ? "SUB_PROPOSAL_ACCEPTED" : "SUB_PROPOSAL_REFUSED", "sub_proposal", p.id(), null);
        return true;
    }

    private void count(Authentication auth, Proposal p, FromPhone from) {
        if ("TEAM".equals(p.kind())) {
            team.confirm(auth, p);
            return;
        }
        String by = "(Dit par " + p.firm() + ")";
        problems.receive(auth, new MobileEntry.Entry(p.id(), p.projectId(), "PROBLEM", p.capturedAt(), p.note() == null ? by : p.note() + "\n" + by, null, null, null, null, null, null, null, null, p.category(), false, 0,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null), from);
    }

    private static boolean may(Authentication auth, Proposal p) { return auth.getAuthorities().stream().anyMatch(a -> right(p).equals(a.getAuthority())); }

    /** The right of « Équipe », or the one of « Problème ». */
    private static String right(Proposal p) { return "TEAM".equals(p.kind()) ? "PERM_FIELD_CREATE" : "PERM_TICKET_WRITE"; }

    /** From the page of the day: no phone, no position. */
    static FromPhone fromOffice() { return new FromPhone(null, null, null, null, null, (Instant) null, false, 0, null, null, null); }
}
