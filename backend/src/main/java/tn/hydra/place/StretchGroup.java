package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.place.StretchChecks.Ask;
import tn.hydra.place.StretchChecks.Line;
import tn.hydra.place.StretchChecks.Read;
import tn.hydra.place.StretchChecks.Row;
import tn.hydra.place.StretchChecks.Stretch;
import tn.hydra.place.StretchChecks.Waiting;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * T436 (docs/modules/line/verifier.md VF10 to VF12): the simple stretches together, one press. Simple: a photo, the articles and the team already known on this step of this line, nothing already counted there,
 * no difference and no control that speaks. Everything else stays apart, with the word that says why. The press sends the figures that were on the screen: when one changed since, this stretch is not accepted.
 */
@Service
public class StretchGroup {

    /** One look at the page: what a person reads in one go, and the work of the server stays short. */
    private static final int SHOWN = 12, READ = 40;

    public record Part(UUID articleId, String label, String unit, StretchMath.Measure measure, BigDecimal said, BigDecimal planned, BigDecimal quantity) {}

    public record Simple(UUID entryId, String line, String step, String where, BigDecimal metres, Instant at, String who, List<String> photos, String team, String teamName, List<Part> parts) {}

    public record Apart(UUID entryId, String why) {}

    public record Group(List<Simple> simple, List<Apart> apart) {}

    /** lines: the figures that the person saw. */
    public record Seen(UUID entryId, String team, List<Line> lines) {}

    public record Result(int accepted, List<Apart> apart) {}

    private final JdbcTemplate jdbc;
    private final StretchChecks checks;
    private final StretchDecision decision;
    private final TransactionTemplate reading;

    public StretchGroup(JdbcTemplate jdbc, StretchChecks checks, StretchDecision decision, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.checks = checks;
        this.decision = decision;
        this.reading = new TransactionTemplate(transactions);
        this.reading.setReadOnly(true);
    }

    public Group group(AppUser me, Authentication auth, UUID projectId) {
        StretchChecks.Page page = checks.page(me, projectId);
        List<Simple> simple = new ArrayList<>();
        List<Apart> apart = new ArrayList<>();
        if (!page.mayCheck()) return new Group(simple, apart);
        for (Waiting w : page.waiting().stream().filter(w -> !w.mine()).limit(READ).toList()) {
            if (simple.size() == SHOWN) break;
            Object one = one(me, auth, w.entryId());
            if (one instanceof Simple s) simple.add(s); else apart.add(new Apart(w.entryId(), (String) one));
        }
        return new Group(simple, apart);
    }

    /** Each stretch is decided whole, or not at all; one that changed does not stop the others. */
    public Result accept(AppUser me, Authentication auth, List<Seen> seen) {
        if (seen == null || seen.isEmpty()) throw new BadRequestException("LINES_REQUIRED", "Choisissez au moins un morceau.");
        if (seen.size() > SHOWN) throw new BadRequestException("TOO_MANY", "Pas plus de " + SHOWN + " morceaux à la fois.");
        int accepted = 0;
        List<Apart> apart = new ArrayList<>();
        for (Seen s : seen) {
            if (s.lines() == null || s.lines().isEmpty()) throw new BadRequestException("LINES_REQUIRED", "Choisissez au moins un article.");
            Ask ask = new Ask(null, null, s.team(), s.lines().stream().map(l -> new Line(l.articleId(), l.measure(), null)).toList(), null);
            try {
                decision.accept(me, auth, s.entryId(), ask, read -> {
                    String why = why(me, read);
                    return why != null ? why : same(simple(read.stretch()), s) ? null : "Un chiffre a changé depuis : regardez ce morceau seul.";
                });
                accepted++;
            } catch (BusinessRuleException | BadRequestException | ResourceNotFoundException | AccessDeniedException e) {
                boolean unseen = e instanceof ResourceNotFoundException n && "ENTRY_NOT_FOUND".equals(n.getCode());     // not his: the answer does not repeat its number
                apart.add(new Apart(unseen ? null : s.entryId(), said(e)));
            }
        }
        return new Result(accepted, apart);
    }

    /** A {@link Simple}, or the sentence that says why it stays apart. */
    private Object one(AppUser me, Authentication auth, UUID entry) {
        try {
            return reading.execute(t -> {
                Read read = checks.read(me, auth, entry, new Ask(null, null, null, null, null));
                String why = why(me, read);
                return why != null ? why : simple(read.stretch());
            });
        } catch (BusinessRuleException | BadRequestException | ResourceNotFoundException | AccessDeniedException e) {
            return said(e);
        }
    }

    private static String said(RuntimeException e) { return e instanceof AccessDeniedException ? "Une autre personne vérifie ce morceau." : e.getMessage(); }

    private String why(AppUser me, Read read) {
        Stretch s = read.stretch();
        if (s.photos().isEmpty()) return "Pas de photo.";
        if (!read.found().isEmpty()) return read.found().getFirst().text();
        if (!s.controls().isEmpty()) return s.controls().getFirst().text();
        if (s.rows().stream().anyMatch(r -> r.full() || r.held() != null)) return "Des mètres sont déjà comptés ici.";
        if (s.rows().isEmpty() || jdbc.queryForList("select 1 from lin_check where org_id = ? and line_id = ? and step = ? limit 1", Integer.class, me.getOrgId(), s.lineId(), s.step()).isEmpty()) return "Première fois pour cette étape : choisissez les articles.";
        if (s.teamAsked() && s.team() == null) return "Dites qui a fait ce travail.";
        if (s.rows().stream().anyMatch(Row::outside)) return "Un article n'est pas dans le contrat de l'équipe.";
        if (s.rows().stream().anyMatch(r -> r.quantity() == null && !none(r)) || s.rows().stream().allMatch(r -> r.quantity() == null)) return "Une quantité manque.";
        if (corrects(s.entryId())) return "Une correction : comparez avec la première.";
        if (s.note() != null && s.note().strip().contains("\n")) return "Le chantier a écrit une remarque.";      // the first line is the place, written by HYDRA (PhoneWork)
        return null;
    }

    private boolean corrects(UUID entry) { return Boolean.TRUE.equals(jdbc.queryForObject("select corrects_id is not null from site_entry where id = ?", Boolean.class, entry)); }

    private static boolean none(Row r) { return r.planned() != null && r.planned().signum() == 0; }

    private static Simple simple(Stretch s) {
        return new Simple(s.entryId(), s.line(), s.step(), s.where(), s.metres(), s.at(), s.who(), s.photos(), s.team(), s.teamAsked() ? s.teams().stream().filter(t -> t.id().equals(s.team())).map(StretchChecks.Team::name).findFirst().orElse(null) : null,
                s.rows().stream().filter(r -> r.quantity() != null).map(r -> new Part(r.articleId(), r.label(), r.unit(), r.measure(), r.said(), r.planned(), r.quantity())).toList());
    }

    private static boolean same(Simple now, Seen seen) {
        return Objects.equals(now.team(), seen.team()) && seen.lines() != null && now.parts().size() == seen.lines().size() && now.parts().stream().allMatch(p -> seen.lines().stream()
                .anyMatch(l -> p.articleId().equals(l.articleId()) && p.measure() == l.measure() && l.quantity() != null && p.quantity().compareTo(l.quantity()) == 0));
    }
}
