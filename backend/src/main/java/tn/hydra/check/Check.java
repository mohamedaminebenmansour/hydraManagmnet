package tn.hydra.check;

import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T38 (docs/modules/check/spec.md DC1): one control = one question, two independent proofs, one rule. Preuve 1 must cover preuve 2 to the millime.
 * A new control is a new class; it reads the query of the module that owns the figure (DC4) and stores nothing.
 */
public interface Check {

    String OK = "OK", GAP = "GAP", NO_PROOF = "NO_PROOF";

    /**
     * One line of a control. key: the same fact keeps the same key at each reading. since: day of the last payment in it, null when there is none.
     * amountA null = no proof (DC2), never zero.
     */
    record Line(String key, String label, String who, List<UUID> projectIds, String projectName, BigDecimal amountA, BigDecimal amountB, BigDecimal gap,
                String state, LocalDate since) {}

    /** One paper of a proof. link: its page, null when this paper has none. amount null: the paper exists but gives no amount to compare. */
    record Proof(String label, String detail, LocalDate date, BigDecimal amount, String link) {}

    record Proofs(List<Proof> a, List<Proof> b) {}

    String code();

    String question();

    /** What the amounts of each side are, in words. */
    String sideA();

    String sideB();

    /** The rule printed under the result (DC3). */
    String rule();

    /** The right its proofs already ask for (spec §4). */
    String permission();

    /** Every fact looked at, in agreement or not: a page without gap must say how many lines were checked. */
    List<Line> lines(AppUser me);

    /** The papers behind one line. */
    Proofs proofs(AppUser me, String key);

    /** What this control cannot look at, in one sentence; null when nothing is left out. */
    default String leftOut(AppUser me) { return null; }

    /** DC2, DC3: exact, and a missing side is neither zero nor agreement. */
    static String state(BigDecimal a, BigDecimal b) {
        return a == null || b == null ? NO_PROOF : b.compareTo(a) > 0 ? GAP : OK;
    }

    static BigDecimal gap(BigDecimal a, BigDecimal b) {
        return GAP.equals(state(a, b)) ? b.subtract(a) : null;
    }
}
