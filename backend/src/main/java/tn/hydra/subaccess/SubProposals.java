package tn.hydra.subaccess;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.subaccess.ProposalQuery.Line;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * T384 (docs/modules/subcontract/compte-du-sous-traitant.md CS14 to CS20): what a subcontractor proposes. Same envelope as the phone of the company ({@code MobileEntry}): one answer for each, sent again it counts once.
 * It writes sub_proposal and nothing else: no sheet of the day, no ticket, no cost.
 */
@Service
public class SubProposals {

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    /** Later than this, nobody remembers who was there. */
    public static final int DAYS = 7;
    private static final int MAX = 50, MAX_LINES = 40, MAX_WAITING = 30, KEPT_DAYS = 90;
    private static final BigDecimal MOST = new BigDecimal(200), DAY_HOURS = new BigDecimal(24);

    public record Batch(Instant sentAt, List<Entry> entries) {}

    /** kind: TEAM (team, machines) or PROBLEM (category, note). contractId: one of his. */
    public record Entry(UUID id, UUID contractId, String kind, Instant capturedAt, String category, String note, List<Present> team, List<Machine> machines) {}

    public record Present(String trade, BigDecimal count, BigDecimal hours) {}

    public record Machine(String name, BigDecimal count, BigDecimal hours, String idle) {}

    /** As {@code MobileEntry.Result}: created, duplicate or rejected. */
    public record Result(UUID id, String state, String code, String message) {}

    public record Results(List<Result> results) {}

    /** As {@code MobileMine.Item}, with what concerns him only. No name of a person of the company: « votre chef » is never said by name. */
    public record Item(UUID id, String kind, UUID projectId, UUID contractId, String state, Instant capturedAt, Instant decidedAt, String reasonCode, String reason, String category, String note, List<UUID> files, List<Present> team, List<Machine> machines) {}

    public record Mine(List<Item> items) {}

    private final JdbcTemplate jdbc;
    private final HisWords words;
    private final ProposalQuery query;
    private final TransactionTemplate each;

    public SubProposals(JdbcTemplate jdbc, HisWords words, ProposalQuery query, TransactionTemplate each) {
        this.jdbc = jdbc;
        this.words = words;
        this.query = query;
        this.each = each;
    }

    Results receive(SubPerson me, Batch b) {
        if (b == null || b.entries() == null || b.entries().isEmpty()) throw new BadRequestException("ENTRIES_REQUIRED", "Rien à recevoir.");
        if (b.entries().size() > MAX) throw new BadRequestException("TOO_MANY_ENTRIES", MAX + " envois au maximum à la fois.");
        HisWords.Words allowed = words.of(me);
        return new Results(b.entries().stream().map(e -> one(me, e, allowed)).toList());
    }

    private Result one(SubPerson me, Entry e, HisWords.Words allowed) {
        UUID id = e == null ? null : e.id();
        try {
            if (id == null) throw new BadRequestException("ENTRY_ID_REQUIRED", "L'envoi n'a pas d'identifiant.");
            return new Result(id, Boolean.TRUE.equals(each.execute(t -> save(me, e, allowed))) ? "created" : "duplicate", null, null);
        } catch (BadRequestException x) {
            return new Result(id, "rejected", x.getCode(), x.getMessage());
        } catch (BusinessRuleException x) {
            return new Result(id, "rejected", x.getCode(), x.getMessage());
        } catch (DuplicateKeyException x) {          // the id of somebody else: nothing more is said
            return new Result(id, "rejected", "ENTRY_ID_USED", "Cet identifiant est déjà utilisé.");
        }
    }

    private boolean save(SubPerson me, Entry e, HisWords.Words allowed) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "sub_proposal:" + me.id());
        if (!jdbc.queryForList("select 1 from sub_proposal where id = ? and person_id = ?", e.id(), me.id()).isEmpty()) return false;
        List<UUID> site = e.contractId() == null ? List.of() : jdbc.queryForList("select project_id from sub_contract where id = ? and org_id = ? and party_id = ? and archived_at is null", UUID.class, e.contractId(), me.orgId(), me.partyId());
        if (site.isEmpty()) throw new BadRequestException("CONTRACT_REQUIRED", "Choisissez votre contrat.");
        Instant now = Instant.now(), captured = e.capturedAt() == null || e.capturedAt().isAfter(now) ? now : e.capturedAt();
        LocalDate day = captured.atZone(TUNIS).toLocalDate();
        if (day.isBefore(LocalDate.now(TUNIS).minusDays(DAYS))) throw new BadRequestException("PROPOSAL_OLD", "Ce jour est trop ancien. Voyez avec le chef de chantier.");
        boolean problem = "PROBLEM".equals(e.kind());
        if (!problem && !"TEAM".equals(e.kind())) throw new BadRequestException("ENTRY_KIND", "Cet envoi n'est pas connu.");
        if (!problem) jdbc.update("update sub_proposal set status = 'REPLACED' where person_id = ? and contract_id = ? and day = ? and kind = 'TEAM' and status = 'PENDING'", me.id(), e.contractId(), day);
        Integer waiting = jdbc.queryForObject("select count(*) from sub_proposal where person_id = ? and status = 'PENDING' and day >= ?", Integer.class, me.id(), LocalDate.now(TUNIS).minusDays(DAYS));
        if (waiting != null && waiting >= MAX_WAITING) throw new BusinessRuleException("PROPOSAL_FULL", "Trop d'envois attendent une réponse. Voyez avec le chef de chantier.");
        if (problem && allowed.problems().stream().noneMatch(k -> k.code().equals(e.category()))) throw new BadRequestException("PROBLEM_KIND", "Choisissez le type de problème.");
        String note = !problem || e.note() == null || e.note().isBlank() ? null : e.note().trim();
        if (note != null && note.length() > 500) throw new BadRequestException("NOTE_LONG", "500 lettres au maximum.");
        List<Line> lines = problem ? List.of() : lines(e, allowed);
        jdbc.update("insert into sub_proposal (id, org_id, project_id, contract_id, person_id, kind, day, captured_at, category, note) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                e.id(), me.orgId(), site.getFirst(), e.contractId(), me.id(), e.kind(), day, Timestamp.from(captured), problem ? e.category() : null, note);
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            jdbc.update("insert into sub_proposal_line (org_id, proposal_id, position, kind, name, quantity, hours, idle_reason) values (?, ?, ?, ?, ?, ?, ?, ?)", me.orgId(), e.id(), i, l.kind(), l.name(), l.count(), l.hours(), l.idle());
        }
        return true;
    }

    private static List<Line> lines(Entry e, HisWords.Words allowed) {
        List<Line> out = new ArrayList<>();
        List<String> trades = allowed.trades().stream().map(HisWords.Look::name).toList();
        if (e.team() != null) e.team().forEach(t -> out.add(line("PEOPLE", trades, t.trade(), t.count(), t.hours(), null)));
        if (e.machines() != null) e.machines().forEach(m -> out.add(line("MACHINE", allowed.machines(), m.name(), m.count() == null ? BigDecimal.ONE : m.count(), m.idle() == null ? m.hours() : BigDecimal.ZERO, m.idle())));
        if (out.isEmpty()) throw new BadRequestException("TEAM_EMPTY", "Dites qui est présent aujourd'hui.");
        if (out.size() > MAX_LINES) throw new BadRequestException("TEAM_LONG", MAX_LINES + " lignes au maximum.");
        if (out.stream().map(l -> l.kind() + l.name()).distinct().count() < out.size()) throw new BadRequestException("TEAM_TWICE", "Un métier ou un engin est dit deux fois.");
        return out;
    }

    /** CS15: only a word of the list, so that no name of a person can be written. */
    private static Line line(String kind, List<String> allowed, String name, BigDecimal count, BigDecimal hours, String idle) {
        String known = name == null ? null : allowed.stream().filter(n -> n.equalsIgnoreCase(name.trim())).findFirst().orElse(null);
        if (known == null) throw new BadRequestException("TEAM_WORD", "Choisissez dans la liste.");
        if (count == null || count.signum() <= 0 || count.compareTo(MOST) > 0) throw new BadRequestException("TEAM_COUNT", "Combien ? Entre 1 et 200.");
        if (idle != null && !List.of("BREAKDOWN", "WAITING", "RAIN").contains(idle)) throw new BadRequestException("LINE_IDLE", "Raison d'arrêt inconnue.");
        if (hours == null || hours.signum() < 0 || hours.compareTo(DAY_HOURS) > 0 || (hours.signum() == 0) != (idle != null)) throw new BadRequestException("TEAM_HOURS", "Combien d'heures ? Entre 1 et 24.");
        return new Line(kind, known, count, hours, idle);
    }

    @Transactional(readOnly = true)
    public Mine mine(SubPerson me) {
        LocalDate old = LocalDate.now(TUNIS).minusDays(DAYS);
        return new Mine(query.read("p.person_id = ? and p.captured_at > now() - make_interval(days => ?) order by p.captured_at desc, p.id", me.id(), KEPT_DAYS).stream().map(p -> {
            boolean silent = "PENDING".equals(p.status()) && p.day().isBefore(old);
            String state = "REPLACED".equals(p.status()) || silent ? "REFUSED" : p.status(), code = silent ? "SILENT" : "REPLACED".equals(p.status()) ? "REPLACED" : p.refuseCode();
            return new Item(p.id(), p.kind(), p.projectId(), p.contractId(), state, p.capturedAt(), p.decidedAt(), code, ProposalQuery.reason(code), p.category(), p.note(), List.of(),
                    p.people().stream().map(l -> new Present(l.name(), l.count(), l.hours())).toList(), p.machines().stream().map(l -> new Machine(l.name(), l.count(), l.hours(), l.idle())).toList());
        }).toList());
    }
}
