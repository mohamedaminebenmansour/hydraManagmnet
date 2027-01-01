package tn.hydra.mobile.manage;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.exception.BadRequestException;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.SiteEntryQuery;
import tn.hydra.field.SiteEntryQuery.EntryRow;
import tn.hydra.field.SiteEntryService;
import tn.hydra.field.WorkStretches;
import tn.hydra.guard.ControlGate;
import tn.hydra.place.StretchChecks;
import tn.hydra.place.StretchDecision;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * T382 (gestion-telephone.md GT4): the work of the site that waits for a yes. HYDRA prepares it exactly as « À vérifier » does ({@link StretchChecks}); the phone accepts it only when nothing is left to choose.
 * A quantity to correct, somebody to name, a reason to write: at the office.
 */
@Service
public class ManageWorks {

    /** why: what is missing to accept here: TEAM, QUANTITY, PHOTO, REASON (a check of the company asks one). Null = « Accepter » is possible. To refuse is always possible. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Work(UUID id, String site, String line, String step, String where, BigDecimal metres, String who, Instant at, String note, List<UUID> photos, String team, List<Counted> articles, String why, List<String> says, String seal) {}

    public record Counted(String label, BigDecimal quantity, String unit) {}

    /** office: those that are beyond the list, or that the phone cannot show. */
    record Waiting(List<Work> works, int office) {}

    /** ready: what is sent to the office rules when the answer is yes. One of the two. */
    record Ready(Work work, StretchChecks.Ask stretch, SiteEntryService.Accept plain) {}

    private static final int MOST = 15;

    private final JdbcTemplate jdbc;
    private final SiteEntryQuery entries;
    private final SiteEntryService service;
    private final WorkStretches stretches;
    private final StretchChecks checks;
    private final StretchDecision decision;

    public ManageWorks(JdbcTemplate jdbc, SiteEntryQuery entries, SiteEntryService service, WorkStretches stretches, StretchChecks checks, StretchDecision decision) {
        this.jdbc = jdbc;
        this.entries = entries;
        this.service = service;
        this.stretches = stretches;
        this.checks = checks;
        this.decision = decision;
    }

    Waiting waiting(Authentication auth, AppUser me) {
        List<EntryRow> all = new ArrayList<>(entries.list(me, new SiteEntryQuery.Filter(null, "PENDING", "WORK", null, null), 0, 200).items().stream().filter(EntryRow::canCheck).filter(e -> !e.mine()).toList());
        Set<UUID> marks = new HashSet<>(jdbc.queryForList("select k.entry_id from lin_rock_mark k join site_entry e on e.id = k.entry_id where e.org_id = ? and e.status = 'PENDING'", UUID.class, me.getOrgId()));
        all.removeIf(e -> marks.contains(e.id()));                      // nobody accepts the two ends of a rock: it is measured
        Collections.reverse(all);                                       // the one that waits since longest first
        List<Work> out = new ArrayList<>();
        int office = Math.max(0, all.size() - MOST);
        for (EntryRow e : all.subList(0, Math.min(MOST, all.size()))) {
            try {
                out.add(read(auth, me, e).work());
            } catch (BusinessRuleException | BadRequestException | ResourceNotFoundException x) {
                office++;
            }
        }
        return new Waiting(out, office);
    }

    /** The entry as HYDRA would accept it now. */
    Ready of(Authentication auth, AppUser me, UUID id) {
        EntryRow e = entries.detail(me, id).entry();
        if (!"WORK".equals(e.kind())) throw new ResourceNotFoundException("ENTRY_NOT_FOUND", "Saisie introuvable.");
        return read(auth, me, e);
    }

    void accept(Authentication auth, AppUser me, Ready r) {
        if (r.stretch() != null) decision.accept(me, auth, r.work().id(), r.stretch());
        else service.accept(auth, r.work().id(), r.plain());
    }

    private Ready read(Authentication auth, AppUser me, EntryRow e) { return stretches.of(me.getOrgId(), e.id()) != null ? stretch(auth, me, e) : plain(auth, me, e); }

    private Ready stretch(Authentication auth, AppUser me, EntryRow e) {
        StretchChecks.Stretch s = checks.look(me, auth, e.id(), null);
        List<StretchChecks.Row> rows = s.rows().stream().filter(r -> !r.full()).toList();
        String why = s.teamAsked() && s.team() == null ? "TEAM" : rows.isEmpty() || rows.stream().anyMatch(r -> r.quantity() == null) ? "QUANTITY" : null;
        String team = s.teams().stream().filter(t -> t.id().equals(s.team())).map(StretchChecks.Team::name).findFirst().orElse(null);
        Work w = work(me, e, s.line(), s.step(), s.where(), s.metres(), team, rows.stream().filter(r -> r.quantity() != null).map(r -> new Counted(r.label(), r.quantity(), r.unit())).toList(), why, s.controls());
        return new Ready(w, new StretchChecks.Ask(s.fromPk(), s.toPk(), s.team(), rows.stream().map(r -> new StretchChecks.Line(r.articleId(), r.measure(), r.quantity())).toList(), null), null);
    }

    /** A work without a line: the article and the quantity said by the site, by our own team. An article that a subcontractor does too: somebody must say who. */
    private Ready plain(Authentication auth, AppUser me, EntryRow e) {
        SiteEntryQuery.Options o = entries.options(me, e.id());
        SiteEntryQuery.Article a = o.articles().stream().filter(x -> x.key().equals(e.askedArticleKey())).findFirst().orElse(null);
        String why = a == null || e.quantity() == null || e.quantity().signum() <= 0 || a.unit() == null || e.uom() != null && !e.uom().isBlank() && !e.uom().trim().equalsIgnoreCase(a.unit().trim()) ? "QUANTITY"
                : o.contracts().stream().anyMatch(c -> c.articles().contains(a.key())) ? "TEAM" : null;
        SiteEntryService.Accept yes = why != null ? null : new SiteEntryService.Accept(null, null, new SiteEntryService.Work(a.key(), e.quantity(), a.unit()));
        List<Counted> articles = a == null || e.quantity() == null ? List.of() : List.of(new Counted(a.label(), e.quantity(), e.uom() == null ? a.unit() : e.uom()));
        return new Ready(work(me, e, null, null, null, null, null, articles, why, yes == null ? List.of() : service.check(auth, e.id(), yes)), null, yes);
    }

    private Work work(AppUser me, EntryRow e, String line, String step, String where, BigDecimal metres, String team, List<Counted> articles, String why, List<ControlGate.Point> points) {
        List<UUID> photos = jdbc.queryForList("""
                select m.id from site_media m join document_revision r on r.document_id = m.document_id and r.mime_type like 'image/%'
                 where m.entry_id = (select coalesce(x.beside_id, x.id) from site_entry x where x.id = ?) and m.org_id = ? order by m.created_at, m.id
                """, UUID.class, e.id(), me.getOrgId());
        String missing = why != null ? why : photos.isEmpty() ? "PHOTO" : points.stream().anyMatch(p -> !"WARN".equals(String.valueOf(p.mode()))) ? "REASON" : null;
        return new Work(e.id(), e.projectName(), line, step, where, metres, e.authorName(), e.capturedAt(), e.note(), photos, team, articles, missing, points.stream().map(ControlGate.Point::text).toList(),
                ManageList.seal(sealed(articles), team, where, photos.size()));
    }

    private static String sealed(List<Counted> articles) {
        StringBuilder all = new StringBuilder();
        for (Counted c : articles) all.append(ManageList.seal(c.label(), c.quantity(), c.unit()));
        return all.toString();
    }
}
