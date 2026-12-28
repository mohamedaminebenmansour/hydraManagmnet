package tn.hydra.process.chain;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

/**
 * T163 (docs/modules/process/circuit-par-taille.md): which level a request goes to next, and why. Pure: the engine ({@link StepOpener}) and « Essayer »
 * ({@link CircuitTry}) ask the same question here, so what is shown is what happens.
 */
public final class ApprovalChain {

    private ApprovalChain() {}

    /** Null in the database: every step in its order, as before T163. */
    public enum Way { AUTOMATIC, HYBRID, MANUAL }

    /** Steps that prepare or execute; every other step is a visa. SERVICE (T156): « le travail est fait », said by the chantier. */
    public static final Set<String> NOT_A_VISA = Set.of("DRAFT", "POST", "SERVICE");

    /** upTo null: this level decides without limit. */
    public record Step(int order, String key, String name, String role, String roleLabel, BigDecimal upTo) {
        boolean visa() { return !NOT_A_VISA.contains(key); }
    }

    /** Who holds the role of a step on the chantier. others: somebody who is not the person who asks. */
    public record Holders(boolean anyone, boolean others) {}

    /** The visa just given. byOwner: by the gérant, who may always decide. */
    public record Given(Step step, boolean byOwner) {}

    /** amount null: a request without an amount. */
    public record Facts(BigDecimal amount, List<String> doubts) {}

    public record Passed(Step step, String why) {}

    /** opens null: nobody else is asked. note: why this step waits, or why the request ends here. toOwner: nobody else can take this step. */
    public record Next(List<Passed> passed, Step opens, String note, boolean toOwner) {}

    /** The first step of a request, or the one after {@code given}. {@code given} null after a step that is not a visa. */
    public static Next next(Way way, List<Step> rest, Given given, boolean first, Facts facts, Function<Step, Holders> who) {
        if (way == null) return new Next(List.of(), rest.isEmpty() ? null : rest.getFirst(), null, false);
        String[] note = {null};
        boolean settled = settled(way, rest, given, first, facts, note);
        List<Passed> passed = new ArrayList<>();
        for (int i = 0; i < rest.size(); i++) {
            Step s = rest.get(i);
            if (!s.visa()) {
                // T334: « le travail est fait » is passed over like a level nobody holds, but only when a visa still comes after it: something is always checked.
                boolean checkedLater = rest.subList(i + 1, rest.size()).stream().anyMatch(Step::visa);
                if ("SERVICE".equals(s.key()) && checkedLater && !who.apply(s).anyone()) { passed.add(nobody(s)); continue; }
                return act(passed, s, note[0], who);
            }
            if (settled) continue;                                        // the decision is taken: the levels above are not asked, and nothing is written for them
            Holders h = who.apply(s);
            boolean last = rest.subList(i + 1, rest.size()).stream().noneMatch(Step::visa);
            if (h.others()) return new Next(passed, s, note[0], false);
            if (last) {
                boolean owner = "OWNER".equals(s.role());
                String why = owner ? null : (h.anyone() ? "La personne qui demande est la seule à avoir le rôle « " + s.roleLabel() + " » sur ce chantier"
                        : "Personne n'a le rôle « " + s.roleLabel() + " » sur ce chantier") + " : le gérant décide.";
                return new Next(passed, s, join(note[0], why), !owner);
            }
            passed.add(h.anyone() ? new Passed(s, "Passé : c'est la personne qui demande.") : nobody(s));
        }
        return new Next(passed, null, note[0], false);
    }

    private static Passed nobody(Step s) { return new Passed(s, "Passé : personne n'a le rôle « " + s.roleLabel() + " » sur ce chantier."); }

    /** A step that must be done (T334): nobody of this role is there any more, so the gérant has it, and it is written. */
    private static Next act(List<Passed> passed, Step s, String note, Function<Step, Holders> who) {
        if (s.role() == null || s.role().isBlank() || "OWNER".equals(s.role()) || who.apply(s).anyone()) return new Next(passed, s, note, false);
        return new Next(passed, s, join(note, "Personne n'a le rôle « " + s.roleLabel() + " » sur ce chantier : le gérant décide."), true);
    }

    private static boolean settled(Way way, List<Step> rest, Given given, boolean first, Facts facts, String[] note) {
        if (way == Way.MANUAL) return false;
        if (given == null && !(first && way == Way.AUTOMATIC)) return false;
        if (given != null && given.byOwner()) {
            note[0] = "Le gérant a décidé.";
            return true;
        }
        Step level = given != null ? given.step() : rest.stream().filter(Step::visa).findFirst().orElse(null);
        if (level == null || level.upTo() != null && facts.amount() == null) return false;
        if (level.upTo() != null && facts.amount().compareTo(level.upTo()) > 0) {
            note[0] = "Au-dessus de " + money(level.upTo()) + ", la limite de « " + level.roleLabel() + " ».";
            return false;
        }
        if (!facts.doubts().isEmpty()) {
            note[0] = "À regarder : " + String.join(" ", facts.doubts());
            return false;
        }
        note[0] = level.upTo() == null ? null : (given == null ? "Rien d'anormal jusqu'à " : "« " + level.roleLabel() + " » décide jusqu'à ") + money(level.upTo()) + ".";
        return true;
    }

    private static String join(String a, String b) { return a == null ? b : b == null ? a : a + " " + b; }

    /** « 10 000 TND », « 1 250,500 TND ». */
    static String money(BigDecimal v) {
        DecimalFormatSymbols fr = new DecimalFormatSymbols(Locale.FRANCE);
        fr.setGroupingSeparator(' ');
        boolean whole = v.stripTrailingZeros().scale() <= 0;
        return new DecimalFormat(whole ? "#,##0" : "#,##0.000", fr).format(v) + " TND";
    }
}
