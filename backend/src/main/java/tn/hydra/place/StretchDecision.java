package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.EntryCancel;
import tn.hydra.field.SiteEntryIntake;
import tn.hydra.field.SiteEntryService;
import tn.hydra.field.WorkStretches;
import tn.hydra.guard.ControlGate;
import tn.hydra.place.StretchChecks.Ask;
import tn.hydra.place.StretchChecks.Read;
import tn.hydra.place.StretchChecks.Row;
import tn.hydra.place.StretchChecks.Stretch;
import tn.hydra.place.StretchMath.Measure;
import tn.hydra.place.TrenchMath.Sum;
import tn.hydra.user.AppUser;
import tools.jackson.databind.ObjectMapper;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * T379 (docs/modules/line/verifier.md VF5 to VF9): one decision for a stretch and all its articles, or nothing. Each article goes through the same door as every quantity of the site
 * ({@link SiteEntryService#accept}): the same right, the same controls, the same metres once. The figure of the site, the one of the plan and the one accepted are kept, with the sizes used.
 */
@Service
public class StretchDecision {

    private final JdbcTemplate jdbc;
    private final PlaceAccess access;
    private final StretchChecks checks;
    private final WorkStretches stretches;
    private final SiteEntryIntake intake;
    private final SiteEntryService entries;
    private final EntryCancel cancels;
    private final ControlGate gate;
    private final EventLogService audit;
    private final ObjectMapper json;

    public StretchDecision(JdbcTemplate jdbc, PlaceAccess access, StretchChecks checks, WorkStretches stretches, SiteEntryIntake intake, SiteEntryService entries, EntryCancel cancels, ControlGate gate, EventLogService audit, ObjectMapper json) {
        this.jdbc = jdbc;
        this.access = access;
        this.checks = checks;
        this.stretches = stretches;
        this.intake = intake;
        this.entries = entries;
        this.cancels = cancels;
        this.gate = gate;
        this.audit = audit;
        this.json = json;
    }

    /** Answers the next stretch that waits; null = all is checked. */
    @Transactional
    public UUID accept(AppUser me, Authentication auth, UUID entry, Ask ask) { return accept(me, auth, entry, ask, read -> null); }

    /** refuses: read again with the line held, a sentence when it may not go (T436: nobody looks at the figures of this press). */
    @Transactional
    UUID accept(AppUser me, Authentication auth, UUID entry, Ask ask, Function<Read, String> refuses) {
        if (ask == null || ask.lines() == null || ask.lines().isEmpty()) throw new BadRequestException("LINES_REQUIRED", "Choisissez au moins un article.");
        WorkStretches.Stretch said = stretches.of(me.getOrgId(), entry);
        if (said != null) stretches.lock(said.lineId());                                            // the metres read below are those that are written
        Read read = checks.read(me, auth, entry, ask);
        Stretch s = read.stretch();
        String no = refuses.apply(read);
        if (no != null) throw new BusinessRuleException("STRETCH_APART", no);
        if (s.teamAsked() && s.team() == null) throw new BadRequestException("TEAM_REQUIRED", "Dites qui a fait ce travail.");
        for (Row r : s.rows()) if (!r.full() && !none(r) && r.quantity() == null) throw new BadRequestException("QUANTITY_REQUIRED", "Écrivez la quantité de « " + r.label() + " », ou enlevez cet article.");
        UUID asked = jdbc.queryForObject("select asked_article_id from site_entry where id = ?", UUID.class, entry);
        List<Row> rows = s.rows().stream().filter(r -> !r.full() && r.quantity() != null).sorted(Comparator.comparing(r -> !r.articleId().equals(asked))).toList();
        if (rows.isEmpty()) throw new BusinessRuleException("STRETCH_COUNTED", "Ce morceau est déjà compté en entier : refusez cette saisie, un métrage ne se compte pas deux fois.");
        gate.pass(me, "site_entry", entry, read.site(), read.found(), ask.reason());

        WorkStretches.Stretch kept = new WorkStretches.Stretch(s.lineId(), s.step(), s.fromPk(), s.toPk());
        Map<UUID, UUID> before = before(entry);                                                     // what this correction replaces, by article
        UUID check = UUID.randomUUID();
        Map<Row, UUID> written = new LinkedHashMap<>();
        for (Row r : rows) {
            boolean first = written.isEmpty();
            UUID old = before.remove(r.articleId());
            UUID id = first ? entry : intake.beside(me, entry, r.articleId(), old == null || replaced(entry, old) ? null : old);
            if (first && old != null && !replaced(entry, old)) cancels.cancel(auth, old, "Remplacé par la correction du morceau");
            stretches.move(me, read.site(), id, kept);
            entries.accept(auth, id, StretchChecks.accept(r, read.contract(), ask.reason()));
            written.put(r, id);
        }
        for (UUID old : before.values()) if (!replaced(entry, old)) cancels.cancel(auth, old, "Remplacé par la correction du morceau");
        jdbc.update("insert into lin_check (id, org_id, project_id, line_id, entry_id, step, said_from, said_to, from_pk, to_pk, contract_id, sizes, measures, reason, decided_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?)",
                check, me.getOrgId(), read.site(), s.lineId(), entry, s.step(), s.saidFrom(), s.saidTo(), s.fromPk(), s.toPk(), read.contract(), json.writeValueAsString(read.sizes()), measures(read), PlaceAccess.words(ask.reason(), 500), me.getId());
        written.forEach((r, id) -> jdbc.update("insert into lin_check_article (entry_id, org_id, check_id, article_id, measure, said, planned, quantity, unit) values (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, me.getOrgId(), check, r.articleId(), r.measure().name(), r.said(), r.planned(), r.quantity(), r.unit()));
        audit.log("STRETCH_ACCEPTED", "lin_check", check, "{\"articles\":" + written.size() + "}");
        return s.next();
    }

    /** VF9: one press takes back all the articles of the stretch. Those already cancelled or corrected stay as they are. */
    @Transactional
    public void cancel(AppUser me, Authentication auth, UUID entry, String reason) {
        record Of(UUID check, UUID site) {}
        Of c = jdbc.query("select id, project_id from lin_check where entry_id = ? and org_id = ? and hydra_sees_project(project_id, ?, 'SITE_DAY_READ')", (rs, i) -> new Of(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)), entry, me.getOrgId(), me.getId())
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("STRETCH_NOT_FOUND", "Ce morceau n'est pas vérifié ici."));
        access.require(me, c.site(), PlaceAccess.PLAN);
        List<UUID> count = jdbc.queryForList("select entry_id from lin_check_article where check_id = ? and hydra_entry_counts(entry_id) = entry_id order by entry_id", UUID.class, c.check());
        if (count.isEmpty()) throw new BusinessRuleException("STRETCH_CANCELLED", "Ce morceau ne compte déjà plus.");
        for (UUID id : count) cancels.cancel(auth, id, reason);
        audit.log("STRETCH_CANCELLED", "lin_check", c.check(), "{}");
    }

    /** The plan says that there is none here: no rock on this stretch. */
    private static boolean none(Row r) { return r.quantity() == null && r.planned() != null && r.planned().signum() == 0; }

    /** The articles of the stretch that this entry corrects, that still count. */
    private Map<UUID, UUID> before(UUID entry) {
        Map<UUID, UUID> out = new HashMap<>();
        jdbc.query("""
                with recursive up as (select e.corrects_id as id from site_entry e where e.id = ? union all select e.corrects_id from up u join site_entry e on e.id = u.id)
                select a.article_id, a.entry_id from lin_check c join lin_check_article a on a.check_id = c.id where c.entry_id in (select id from up) and hydra_entry_counts(a.entry_id) = a.entry_id
                """, rs -> { out.put(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)); }, entry);
        return out;
    }

    /** The entry itself already takes the place of this one. */
    private boolean replaced(UUID entry, UUID old) {
        return !jdbc.queryForList("with recursive up as (select e.corrects_id as id from site_entry e where e.id = ? union all select e.corrects_id from up u join site_entry e on e.id = u.id) select 1 from up where id = ?", entry, old).isEmpty();
    }

    /** All that the stretch is, in metres and m³, also what no article pays yet: the rock without a price is not lost (T401). */
    private String measures(Read r) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Measure m : Measure.values()) out.put(m.name(), one(StretchMath.sum(r.whole(), m)));
        out.put("ROCK", one(r.whole().rock()));
        return json.writeValueAsString(out);
    }

    private static Map<String, Object> one(Sum s) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("m", s.metres());
        out.put("m3", Trenches.volume(s.volume()));
        return out;
    }
}
