package tn.hydra.guard;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * CT3, CT4: the same three steps for every module. The module says what it found; {@link #points} says it before the action, {@link #pass} decides at the
 * moment of the action: refused, a reason needed, or recorded. Call pass inside the transaction of the action: a refusal undoes everything.
 */
@Component
public class ControlGate {

    /** What a module found. instead: the amount that was probably meant, one press writes it (T338). amount: the money it is about, null when it has none (the « from » amount then does not count). */
    public record Found(Control control, BigDecimal amount, String text, BigDecimal instead) {
        public Found(Control control, BigDecimal amount, String text) { this(control, amount, text, null); }
    }

    /** What the screen shows: the check, what the company chose, and one sentence. */
    public record Point(Control code, Control.Mode mode, String label, String text, BigDecimal instead) {}

    private final JdbcTemplate jdbc;
    private final ControlRules rules;

    public ControlGate(JdbcTemplate jdbc, ControlRules rules) {
        this.jdbc = jdbc;
        this.rules = rules;
    }

    public List<Point> points(UUID orgId, List<Found> found) {
        if (found.isEmpty()) return List.of();
        Map<Control, ControlRules.Rule> all = rules.of(orgId);
        return found.stream().filter(f -> {
            ControlRules.Rule r = all.get(f.control());
            return r.mode() != Control.Mode.OFF && (f.amount() == null || f.amount().abs().compareTo(r.fromAmount()) >= 0);
        }).map(f -> new Point(f.control(), all.get(f.control()).mode(), f.control().label, f.text(), f.instead())).toList();
    }

    /** T200: what a control asks about an article is not said a second time among the warnings of the same page. */
    public static List<String> withoutSaid(List<String> warnings, List<Point> points, Control... codes) {
        List<String> said = points.stream().filter(p -> List.of(codes).contains(p.code()) && p.text().indexOf('»') > 0).map(p -> p.text().substring(0, p.text().indexOf('»'))).toList();
        return warnings.stream().filter(w -> said.stream().noneMatch(w::startsWith)).toList();
    }

    /** The action goes on, or not. subject: the paper it is about, kept with the reason. */
    public void pass(AppUser me, String subjectType, UUID subjectId, UUID projectId, List<Found> found, String reason) {
        String why = reason == null || reason.isBlank() ? null : reason.trim();
        for (Point p : mayGoOn(me, found, reason)) {
            jdbc.update("""
                    insert into control_pass (org_id, code, mode, subject_type, subject_id, project_id, message, reason, passed_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, me.getOrgId(), p.code().name(), p.mode().name(), subjectType, subjectId, projectId, p.text(), why, me.getId());
        }
    }

    /** CT11: one of these points waits for a second person. */
    public static boolean second(List<Point> points) { return points.stream().anyMatch(p -> p.mode() == Control.Mode.SECOND); }

    private static boolean asks(Control.Mode m) { return m == Control.Mode.REASON || m == Control.Mode.SECOND; }

    /** Refused, or a reason is missing: said. Nothing is written yet. */
    public List<Point> mayGoOn(AppUser me, List<Found> found, String reason) {
        List<Point> points = points(me.getOrgId(), found);
        String blocked = texts(points, Control.Mode.BLOCK);
        if (!blocked.isEmpty()) {
            throw new BusinessRuleException("CONTROL_BLOCKED", blocked + " Votre entreprise bloque ce cas (Entreprise, onglet « Contrôles »).");
        }
        String why = reason == null || reason.isBlank() ? null : reason.trim();
        if (why != null && why.length() > 500) throw new BadRequestException("CONTROL_REASON_TOO_LONG", "Le motif a 500 caractères au plus.");
        String asked = points.stream().filter(p -> asks(p.mode())).map(Point::text).collect(Collectors.joining(" "));
        if (!asked.isEmpty() && (why == null || why.length() < 3)) throw new BusinessRuleException("CONTROL_REASON_NEEDED", asked + " Écrivez le motif pour continuer.");
        return points;
    }

    private static String texts(List<Point> points, Control.Mode mode) {
        return points.stream().filter(p -> p.mode() == mode).map(Point::text).collect(Collectors.joining(" "));
    }
}
