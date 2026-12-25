package tn.hydra.subcontract;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.subcontract.ContractFacts.Fact;
import tn.hydra.subcontract.ContractFacts.Kind;
import tn.hydra.subcontract.MaterialClock.State;
import tn.hydra.subcontract.MaterialClock.Wait;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

/** T178 (docs/modules/subcontract/horloge-du-materiel.md MC7 to MC9): « Qui attend qui » of one contract, and the decision of a person on the days we were late. */
@Service
public class WaitService {

    /** One day of the wait. present, stopped: his people on the sheet; null when no sheet speaks of him that day. why: rain, breakdown or waiting, as the sheet says. */
    public record Sheet(LocalDate day, BigDecimal present, BigDecimal stopped, String why, boolean counted) {}

    /** The days to decide. counted: how many of them another reason already added (MC8). */
    public record Proposal(LocalDate first, LocalDate last, long days, long counted, List<Sheet> sheets, BigDecimal idle) {}

    /** answer: what a person decided (ACCEPTED, REFUSED), null before. changed: the days brought are no longer those of the decision. */
    public record Line(Wait asked, Proposal proposal, String answer, String answerText, boolean changed) {}

    /** added: the contract itself says that these days are added. workers: it says that his idle workers are paid. */
    public record Page(List<Line> lines, boolean added, boolean workers, boolean canDecide) {}

    public record DecideRequest(boolean accept, LocalDate first, LocalDate last, String reason) {}

    private record Said(UUID requestId, String status, LocalDate first, LocalDate last, String decision, BigDecimal idle, String by) {}

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final ContractFacts facts;
    private final ContractDays days;
    private final MaterialClock clock;
    private final EventLogService audit;

    public WaitService(JdbcTemplate jdbc, SubcontractAccess access, ContractFacts facts, ContractDays days, MaterialClock clock, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.facts = facts;
        this.days = days;
        this.clock = clock;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, UUID contractId) {
        Header h = access.header(me, contractId, SubcontractAccess.READ);
        List<Wait> waits = clock.ofContract(me.getOrgId(), contractId);
        Map<Kind, Fact> counting = counting(me, contractId);
        Fact ours = counting.get(Kind.OUR_LATE);
        boolean workers = ours != null && ours.chose("WORKERS");
        Map<UUID, Said> said = jdbc.query("""
                select d.request_id, d.status, d.first_day, d.last_day, d.decision, d.idle_people, coalesce(u.full_name, u.email) from sub_day_added d left join app_user u on u.id = d.decided_by
                 where d.contract_id = ? and d.request_id is not null
                """, (rs, n) -> new Said(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getDate(4).toLocalDate(), rs.getString(5), rs.getBigDecimal(6), rs.getString(7)), contractId)
                .stream().collect(Collectors.toMap(Said::requestId, s -> s));
        List<Line> lines = waits.stream().map(w -> {
            Said s = said.get(w.requestId());
            if (s == null) return new Line(w, w.state() == State.LATE ? proposal(me, h, counting, w) : null, null, null, false);
            boolean yes = "ACCEPTED".equals(s.status());
            boolean moved = yes && (w.state() != State.LATE || s.first().isBefore(w.first()) || s.last().isAfter(w.brought()));
            String span = s.first().equals(s.last()) ? "le " + SubcontractWords.day(s.first()) : "du " + SubcontractWords.day(s.first()) + " au " + SubcontractWords.day(s.last());
            String text = (yes ? "Jours ajoutés, " + span : "Jours refusés") + ", par " + s.by() + (s.decision() == null ? "." : " : " + s.decision() + ".")
                    + (yes && workers && s.idle() != null && s.idle().signum() > 0 ? " " + idle(s.idle()) : "");
            return new Line(w, null, s.status(), text, moved);
        }).toList();
        return new Page(lines, ours != null && ours.chose("DAYS"), workers, access.may(me, h.projectId(), SubcontractAccess.VALIDATE));
    }

    /** MC9: never an amount. */
    private static String idle(BigDecimal people) {
        return MaterialClock.number(people) + (people.compareTo(BigDecimal.ONE) <= 0 ? " journée" : " journées") + " d'ouvrier à l'arrêt, à payer d'après son contrat : le prix n'est pas écrit, à décider avec lui.";
    }

    private Map<Kind, Fact> counting(AppUser me, UUID contractId) { return ContractFacts.counting(facts.all(me.getOrgId(), contractId), LocalDate.now(ZoneId.of("Africa/Tunis"))); }

    /** Null when no day of it is in the time of the contract. */
    private Proposal proposal(AppUser me, Header h, Map<Kind, Fact> counting, Wait w) {
        Fact start = counting.get(Kind.START);
        LocalDate from = start == null ? null : start.chose("ORDER") ? days.order(h.id()) : start.day();
        LocalDate first = from != null && from.isAfter(w.first()) ? from : w.first(), last = h.receivedOn() != null && h.receivedOn().isBefore(w.brought()) ? h.receivedOn() : w.brought();
        if (last.isBefore(first)) return null;
        Set<LocalDate> counted = new TreeSet<>();
        for (ContractDays.Added a : days.added(me.getOrgId(), h.id())) {
            if ("ACCEPTED".equals(a.status())) for (LocalDate d = a.first(); !d.isAfter(a.last()); d = d.plusDays(1)) if (!d.isBefore(first) && !d.isAfter(last)) counted.add(d);
        }
        List<Sheet> sheets = sheets(h.id(), first, last, counted);
        BigDecimal idle = sheets.stream().map(Sheet::stopped).filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Proposal(first, last, java.time.temporal.ChronoUnit.DAYS.between(first, last) + 1, counted.size(), sheets, idle);
    }

    /** What the sheets of the day say of his people. A person at work a part of the day is not stopped. */
    private List<Sheet> sheets(UUID contractId, LocalDate first, LocalDate last, Set<LocalDate> counted) {
        return jdbc.query("""
                select g::date, x.present, x.stopped, x.why from generate_series(?::date, ?::date, interval '1 day') g
                  left join lateral (select sum(l.quantity) as present, coalesce(sum(l.quantity) filter (where l.idle_reason is not null and l.hours = 0), 0) as stopped,
                                            string_agg(distinct case l.idle_reason when 'RAIN' then 'pluie' when 'BREAKDOWN' then 'panne' when 'WAITING' then 'attente' end, ', ') as why
                                       from site_day d join site_day_line l on l.day_id = d.id join site_resource s on s.id = l.resource_id and s.kind = 'PEOPLE'
                                      where l.contract_id = ? and d.day = g::date) x on true order by 1
                """, (rs, n) -> {
            LocalDate d = rs.getDate(1).toLocalDate();
            BigDecimal present = rs.getBigDecimal(2);
            return new Sheet(d, present, present == null ? null : rs.getBigDecimal(3), rs.getString(4), counted.contains(d));
        }, first.toString(), last.toString(), contractId);
    }

    /** MC7: yes for these days, or no with a reason. The words of the line are written once: they stay true when the delivery is corrected later. */
    @Transactional
    public void decide(AppUser me, UUID contractId, UUID requestId, DecideRequest r) {
        Header h = access.header(me, contractId, SubcontractAccess.VALIDATE);
        if (r == null) throw new BadRequestException("SUBCONTRACT_EMPTY", "Formulaire vide.");
        Wait w = clock.ofContract(me.getOrgId(), contractId).stream().filter(x -> x.requestId().equals(requestId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("SUB_WAIT_NOT_FOUND", "Demande introuvable pour ce contrat."));
        Proposal p = w.state() == State.LATE ? proposal(me, h, counting(me, contractId), w) : null;
        if (p == null) throw new BusinessRuleException("SUB_WAIT_NOT_LATE", "Il n'y a pas de jour de retard de notre côté pour cette demande.");
        LocalDate first = r.first() == null || !r.accept() ? p.first() : r.first(), last = r.last() == null || !r.accept() ? p.last() : r.last();
        if (last.isBefore(first) || first.isBefore(p.first()) || last.isAfter(p.last())) {
            throw new BadRequestException("SUBCONTRACT_DAYS_INVALID", "Choisissez des jours entre le " + SubcontractWords.day(p.first()) + " et le " + SubcontractWords.day(p.last()) + ".");
        }
        String reason = r.reason() == null || r.reason().isBlank() ? null : r.reason().trim();
        if (!r.accept() && (reason == null || reason.length() < 3)) throw new BadRequestException("REASON_REQUIRED", "Écrivez pourquoi, en quelques mots.");
        if (reason != null && reason.length() > 300) throw new BadRequestException("REASON_TOO_LONG", "300 caractères au plus.");
        String note = w.what() + " : demandé le " + SubcontractWords.day(w.asked()) + ", à apporter au plus tard le " + SubcontractWords.day(w.due()) + ", apporté le " + SubcontractWords.day(w.brought()) + ".";
        BigDecimal idle = p.sheets().stream().filter(s -> s.stopped() != null && !s.day().isBefore(first) && !s.day().isAfter(last)).map(Sheet::stopped).reduce(BigDecimal.ZERO, BigDecimal::add);
        try {
            jdbc.update("""
                    insert into sub_day_added (org_id, contract_id, first_day, last_day, cause, note, status, decision, decided_by, decided_at, created_by, request_id, idle_people)
                    values (?, ?, ?, ?, 'OUR_LATE', ?, ?, ?, ?, now(), ?, ?, ?)
                    """, me.getOrgId(), contractId, Date.valueOf(first), Date.valueOf(last), note.length() > 300 ? note.substring(0, 300) : note, r.accept() ? "ACCEPTED" : "REFUSED", reason, me.getId(), me.getId(),
                    requestId, idle);
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("SUBCONTRACT_DAYS_TWICE", "Une personne a déjà décidé pour cette demande : rechargez la page.");
        }
        audit.log("SUBCONTRACT_WAIT_DECIDED", "sub_contract", contractId, "{\"accepted\":" + r.accept() + ",\"request\":\"" + requestId + "\"}");
    }
}
