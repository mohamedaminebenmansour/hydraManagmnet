package tn.hydra.check;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.BusinessRuleException;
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
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * T38 « Deux preuves »: runs the controls this person may see, filters and pages their lines. Calculated at each reading, nothing is stored:
 * a repaired gap is gone at the next reading.
 */
@Service
public class CheckQuery {

    /** checked: every line looked at in the period. accepted: gaps
     * somebody accepted with a reason. olderGaps: gaps before the period, said so that nobody believes there is none (DC8). */
    public record Summary(String code, String question, String sideA, String sideB, String rule, int checked, int gaps, BigDecimal gapTotal,
                          int noProof, int accepted, int olderGaps, String leftOut, String followedBy) {}

    public record Page(List<Check.Line> items, int total, BigDecimal gapTotal, int gaps, int noProof, int accepted, int ok, int page, int size) {}

    public record Detail(Check.Line line, String sideA, String sideB, String rule, List<Check.Proof> proofsA, List<Check.Proof> proofsB,
                         CheckDecisions.Decision decision, boolean decisionHolds, boolean mayDecide, String whyNot) {}

    /** all: the whole history; without it, the current month (DC8). */
    public record Filter(String state, UUID projectId, String q, boolean all) {}

    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final Set<String> STATES = Set.of(Check.GAP, Check.NO_PROOF, Check.ACCEPTED, Check.OK);
    /** Worst first: the biggest gap, then what nobody can compare, then the agreements; the newest first inside. */
    private static final Comparator<Check.Line> WORST_FIRST = Comparator
            .comparingInt((Check.Line l) -> rank(l.state()))
            .thenComparing(l -> l.gap() == null ? BigDecimal.ZERO : l.gap(), Comparator.reverseOrder())
            .thenComparing(Check.Line::since, Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(Check.Line::key);

    private final List<Check> checks;
    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final CheckRules rules;
    private final CheckDecisions decisions;

    /** Spring gives every control, in the order of its @Order. */
    public CheckQuery(List<Check> checks, JdbcTemplate jdbc, AppUserRepository users, CheckRules rules, CheckDecisions decisions) {
        this.checks = checks;
        this.jdbc = jdbc;
        this.users = users;
        this.rules = rules;
        this.decisions = decisions;
    }

    public AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }

    @Transactional(readOnly = true)
    public List<Summary> summaries(AppUser me, boolean all) {
        Map<String, CheckRules.Rule> settings = rules.of(me.getOrgId());
        return checks.stream().filter(c -> may(me, c, settings)).map(c -> {
            CheckRules.Rule rule = settings.get(c.code());
            List<Check.Line> every = decided(me, c, rule), shown = every.stream().filter(l -> inPeriod(l, all)).toList();
            int gaps = count(shown, Check.GAP);
            return new Summary(c.code(), c.question(), c.sideA(), c.sideB(), c.rule(), shown.size(), gaps, total(shown), count(shown, Check.NO_PROOF),
                    count(shown, Check.ACCEPTED),                    count(every, Check.GAP) - gaps, c.leftOut(me), rule.userName());
        }).toList();
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, String code, Filter f, int page, int size) {
        if (page < 0) page = 0;
        if (size <= 0 || size > 200) size = 50;
        // The counts ignore the state, so every choice of the screen shows its number.
        List<Check.Line> lines = filtered(me, find(me, code), f), kept = ofState(lines, f.state());
        List<Check.Line> items = kept.stream().skip((long) page * size).limit(size).toList();
        return new Page(items, kept.size(), total(kept), count(lines, Check.GAP), count(lines, Check.NO_PROOF),
                count(lines, Check.ACCEPTED), count(lines, Check.OK), page, size);
    }

    @Transactional(readOnly = true)
    public Detail detail(AppUser me, String code, String key) {
        Check c = find(me, code);
        CheckRules.Rule rule = rules.of(me.getOrgId()).get(code);
        Check.Line line = line(me, c, rule, key);
        Check.Proofs p = c.proofs(me, key, rule.limit());
        CheckDecisions.Decision d = decisions.of(me.getOrgId(), code).get(key);
        boolean gap = Check.GAP.equals(line.state()), follows = decisions.follows(me, rule), may = gap && decisions.may(me, rule, line.authors());
        return new Detail(line, c.sideA(), c.sideB(), c.rule(), p.a(), p.b(), d, Check.ACCEPTED.equals(line.state()), may || !gap && d != null && follows,
                gap && follows && !may ? "Vous avez fait une de ces opérations : une autre personne doit accepter l'écart." : null);
    }

    /** DC5. The line is read again here: what is accepted is the gap of now, not the one of the screen; asked: the gap the person saw. */
    @Transactional
    public void accept(AppUser me, String code, String key, BigDecimal asked, String reason) {
        Check c = find(me, code);
        CheckRules.Rule rule = rules.of(me.getOrgId()).get(code);
        Check.Line line = line(me, c, rule, key);
        if (Check.GAP.equals(line.state()) && (asked == null || asked.compareTo(line.gap()) != 0)) {
            throw new BusinessRuleException("CHECK_GAP_CHANGED", "L'écart a changé depuis que vous l'avez lu : rouvrez la ligne.");
        }
        decisions.accept(me, rule, line, reason);
    }

    @Transactional
    public void cancel(AppUser me, String code, UUID decision) {
        find(me, code);
        decisions.cancel(me, rules.of(me.getOrgId()).get(code), decision);
    }

    /** Home page: how many open gaps of this month this person follows. Same lines as the page. */
    @Transactional(readOnly = true)
    public int toSettle(AppUser me) {
        Map<String, CheckRules.Rule> settings = rules.of(me.getOrgId());
        return checks.stream().filter(c -> may(me, c, settings) && decisions.follows(me, settings.get(c.code())))
                .mapToInt(c -> count(decided(me, c, settings.get(c.code())).stream().filter(l -> inPeriod(l, false)).toList(), Check.GAP)).sum();
    }

    /** The lines of a control, with « Accepté » where a decision still covers the gap. */
    List<Check.Line> decided(AppUser me, Check c, CheckRules.Rule rule) {
        Map<String, CheckDecisions.Decision> taken = decisions.of(me.getOrgId(), c.code());
        return c.lines(me, rule.limit()).stream().map(l -> CheckDecisions.covers(taken.get(l.key()), l) ? l.accepted() : l).toList();
    }

    private Check.Line line(AppUser me, Check c, CheckRules.Rule rule, String key) {
        return decided(me, c, rule).stream().filter(l -> l.key().equals(key)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("CHECK_LINE_NOT_FOUND", "Ligne de contrôle introuvable."));
    }

    @Transactional(readOnly = true)
    public byte[] export(AppUser me, String code, Filter f) {
        Check c = find(me, code);
        List<Check.Line> lines = ofState(filtered(me, c, f), f.state());
        List<Object[]> rows = new ArrayList<>(lines.stream().map(l -> new Object[] {l.label(), l.who(), l.projectName(), l.amountA(), l.amountB(), l.gap(),
                l.since(), word(l.state())}).toList());
        rows.add(new Object[] {"Total des écarts non acceptés", null, null, null, null, total(lines), null, null});
        return ExcelTable.write("Deux preuves", new String[] {"Objet", "Tiers", "Chantier", "Preuve 1 : " + c.sideA(), "Preuve 2 : " + c.sideB(), "Écart",
                "Dernier paiement", "État"}, rows);
    }

    private List<Check.Line> filtered(AppUser me, Check c, Filter f) {
        List<String> words = f.q() == null ? List.of() : List.of(plain(f.q()).split("\\s+")).stream().filter(w -> !w.isEmpty()).toList();
        return decided(me, c, rules.of(me.getOrgId()).get(c.code())).stream().filter(l -> inPeriod(l, f.all())).filter(l -> f.projectId() == null || l.projectIds().contains(f.projectId()))
                .filter(l -> words.stream().allMatch(w -> plain(l.label() + " " + l.who() + " " + l.projectName()).contains(w))).sorted(WORST_FIRST).toList();
    }

    private static List<Check.Line> ofState(List<Check.Line> lines, String state) {
        if (state == null || state.isBlank()) return lines;
        if (!STATES.contains(state)) throw new BadRequestException("INVALID_STATUS", "Statut inconnu : " + state);
        return lines.stream().filter(l -> state.equals(l.state())).toList();
    }

    /** A control this person may not see does not exist for them (spec §4). */
    private Check find(AppUser me, String code) {
        Map<String, CheckRules.Rule> settings = rules.of(me.getOrgId());
        return checks.stream().filter(c -> c.code().equals(code) && may(me, c, settings)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("CHECK_NOT_FOUND", "Contrôle introuvable."));
    }

    /** Switched on by the company, and this person has the right of its proofs. */
    boolean may(AppUser me, Check c, Map<String, CheckRules.Rule> settings) {
        return settings.get(c.code()).active() && (Boolean.TRUE.equals(me.getIsOwner())
                || Boolean.TRUE.equals(jdbc.queryForObject("select hydra_has_permission(?, ?)", Boolean.class, me.getId(), c.permission())));
    }

    /** T38 S3: the controls the company uses, whoever asks. */
    List<Check> active(Map<String, CheckRules.Rule> settings) {
        return checks.stream().filter(c -> settings.get(c.code()).active()).toList();
    }

    /** For a stored picture: the right counts, not whether the control is still switched on. A control that no longer exists stays for the gérant. */
    boolean mayRead(AppUser me, String code, Map<String, CheckRules.Rule> settings) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return true;
        return checks.stream().filter(c -> c.code().equals(code)).findFirst()
                .map(c -> Boolean.TRUE.equals(jdbc.queryForObject("select hydra_has_permission(?, ?)", Boolean.class, me.getId(), c.permission()))).orElse(false);
    }

    private static boolean inPeriod(Check.Line l, boolean all) {
        return all || l.since() == null || !l.since().isBefore(LocalDate.now(TUNIS).withDayOfMonth(1));
    }

    static int count(List<Check.Line> lines, String state) {
        return (int) lines.stream().filter(l -> state.equals(l.state())).count();
    }

    static BigDecimal total(List<Check.Line> lines) {
        return lines.stream().filter(l -> Check.GAP.equals(l.state())).map(Check.Line::gap).reduce(BigDecimal.ZERO.setScale(3), BigDecimal::add);
    }

    static String word(String state) {
        return switch (state) { case Check.GAP -> "Écart"; case Check.NO_PROOF -> "Pas de preuve"; case Check.ACCEPTED -> "Accepté"; default -> "D'accord"; };
    }

    private static int rank(String state) {
        return switch (state) { case Check.GAP -> 0; case Check.NO_PROOF -> 1; case Check.ACCEPTED -> 2; default -> 3; };
    }

    /** No accents, no capitals: « Réseau » is found by « reseau ». */
    private static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
}
