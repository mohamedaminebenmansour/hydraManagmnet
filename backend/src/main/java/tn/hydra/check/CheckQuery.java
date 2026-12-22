package tn.hydra.check;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * T38 « Deux preuves »: runs the controls this person may see, filters and pages their lines. Calculated at each reading, nothing is stored:
 * a repaired gap is gone at the next reading.
 */
@Service
public class CheckQuery {

    /** checked: every line looked at in the period. olderGaps: gaps before the period, said so that nobody believes there is none (DC8). */
    public record Summary(String code, String question, String sideA, String sideB, String rule, int checked, int gaps, BigDecimal gapTotal,
                          int noProof, int olderGaps, String leftOut) {}

    public record Page(List<Check.Line> items, int total, BigDecimal gapTotal, int gaps, int noProof, int ok, int page, int size) {}

    public record Detail(Check.Line line, String sideA, String sideB, String rule, List<Check.Proof> proofsA, List<Check.Proof> proofsB) {}

    /** all: the whole history; without it, the current month (DC8). */
    public record Filter(String state, UUID projectId, String q, boolean all) {}

    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final Set<String> STATES = Set.of(Check.GAP, Check.NO_PROOF, Check.OK);
    /** Worst first: the biggest gap, then what nobody can compare, then the agreements; the newest first inside. */
    private static final Comparator<Check.Line> WORST_FIRST = Comparator
            .comparingInt((Check.Line l) -> Check.GAP.equals(l.state()) ? 0 : Check.NO_PROOF.equals(l.state()) ? 1 : 2)
            .thenComparing(l -> l.gap() == null ? BigDecimal.ZERO : l.gap(), Comparator.reverseOrder())
            .thenComparing(Check.Line::since, Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(Check.Line::key);

    private final List<Check> checks;
    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    /** Spring gives every control, in the order of its @Order. */
    public CheckQuery(List<Check> checks, JdbcTemplate jdbc, AppUserRepository users) {
        this.checks = checks;
        this.jdbc = jdbc;
        this.users = users;
    }

    public AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }

    @Transactional(readOnly = true)
    public List<Summary> summaries(AppUser me, boolean all) {
        return checks.stream().filter(c -> may(me, c)).map(c -> {
            List<Check.Line> every = c.lines(me), shown = every.stream().filter(l -> inPeriod(l, all)).toList();
            int gaps = count(shown, Check.GAP);
            return new Summary(c.code(), c.question(), c.sideA(), c.sideB(), c.rule(), shown.size(), gaps, total(shown), count(shown, Check.NO_PROOF),
                    count(every, Check.GAP) - gaps, c.leftOut(me));
        }).toList();
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, String code, Filter f, int page, int size) {
        if (page < 0) page = 0;
        if (size <= 0 || size > 200) size = 50;
        // The counts ignore the state, so every choice of the screen shows its number.
        List<Check.Line> lines = filtered(me, find(me, code), f), kept = ofState(lines, f.state());
        List<Check.Line> items = kept.stream().skip((long) page * size).limit(size).toList();
        return new Page(items, kept.size(), total(kept), count(lines, Check.GAP), count(lines, Check.NO_PROOF), count(lines, Check.OK), page, size);
    }

    @Transactional(readOnly = true)
    public Detail detail(AppUser me, String code, String key) {
        Check c = find(me, code);
        Check.Line line = c.lines(me).stream().filter(l -> l.key().equals(key)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("CHECK_LINE_NOT_FOUND", "Ligne de contrôle introuvable."));
        Check.Proofs p = c.proofs(me, key);
        return new Detail(line, c.sideA(), c.sideB(), c.rule(), p.a(), p.b());
    }

    @Transactional(readOnly = true)
    public byte[] export(AppUser me, String code, Filter f) {
        Check c = find(me, code);
        List<Check.Line> lines = ofState(filtered(me, c, f), f.state());
        List<Object[]> rows = new ArrayList<>(lines.stream().map(l -> new Object[] {l.label(), l.who(), l.projectName(), l.amountA(), l.amountB(), l.gap(),
                l.since(), word(l.state())}).toList());
        rows.add(new Object[] {"Total des écarts", null, null, null, null, total(lines), null, null});
        return ExcelTable.write("Deux preuves", new String[] {"Objet", "Tiers", "Chantier", "Preuve 1 : " + c.sideA(), "Preuve 2 : " + c.sideB(), "Écart",
                "Dernier paiement", "État"}, rows);
    }

    private List<Check.Line> filtered(AppUser me, Check c, Filter f) {
        List<String> words = f.q() == null ? List.of() : List.of(plain(f.q()).split("\\s+")).stream().filter(w -> !w.isEmpty()).toList();
        return c.lines(me).stream().filter(l -> inPeriod(l, f.all())).filter(l -> f.projectId() == null || l.projectIds().contains(f.projectId()))
                .filter(l -> words.stream().allMatch(w -> plain(l.label() + " " + l.who() + " " + l.projectName()).contains(w))).sorted(WORST_FIRST).toList();
    }

    private static List<Check.Line> ofState(List<Check.Line> lines, String state) {
        if (state == null || state.isBlank()) return lines;
        if (!STATES.contains(state)) throw new BadRequestException("INVALID_STATUS", "Statut inconnu : " + state);
        return lines.stream().filter(l -> state.equals(l.state())).toList();
    }

    /** A control this person may not see does not exist for them (spec §4). */
    private Check find(AppUser me, String code) {
        return checks.stream().filter(c -> c.code().equals(code) && may(me, c)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("CHECK_NOT_FOUND", "Contrôle introuvable."));
    }

    private boolean may(AppUser me, Check c) {
        return Boolean.TRUE.equals(me.getIsOwner())
                || Boolean.TRUE.equals(jdbc.queryForObject("select hydra_has_permission(?, ?)", Boolean.class, me.getId(), c.permission()));
    }

    private static boolean inPeriod(Check.Line l, boolean all) {
        return all || l.since() == null || !l.since().isBefore(LocalDate.now(TUNIS).withDayOfMonth(1));
    }

    private static int count(List<Check.Line> lines, String state) {
        return (int) lines.stream().filter(l -> state.equals(l.state())).count();
    }

    private static BigDecimal total(List<Check.Line> lines) {
        return lines.stream().map(Check.Line::gap).filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO.setScale(3), BigDecimal::add);
    }

    static String word(String state) {
        return switch (state) { case Check.GAP -> "Écart"; case Check.NO_PROOF -> "Pas de preuve"; default -> "D'accord"; };
    }

    /** No accents, no capitals: « Réseau » is found by « reseau ». */
    private static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
}
