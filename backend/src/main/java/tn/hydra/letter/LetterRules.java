package tn.hydra.letter;

import java.time.LocalDate;

/** T95 (LR3 to LR5): where a letter is, what is missing and what is late. Pure. */
public final class LetterRules {

    public enum State { DRAFT, TO_PROVE, WAITING, TO_ANSWER, DONE }

    /** out: ours. stamped: the copy with the stamp (or the receipt of the post) is joined. receivedOn: the day of the stamp, or the day the letter reached us. answered: a letter answers it. */
    public record Facts(boolean out, boolean issued, LocalDate datedOn, boolean stamped, LocalDate receivedOn, Integer answerDays, boolean answered, boolean closed) {}

    /** proven: only for ours. due: the last day of the next step; null when nothing is awaited. */
    public record Read(State state, boolean proven, LocalDate due, boolean late) {}

    private LetterRules() {}

    public static Read read(Facts f, int stampDays, LocalDate today) {
        boolean proven = f.stamped() && f.receivedOn() != null;
        LocalDate answer = f.answerDays() == null || f.receivedOn() == null ? null : f.receivedOn().plusDays(f.answerDays());
        State s = f.out() && !f.issued() ? State.DRAFT
                : f.closed() ? State.DONE
                : f.out() && !proven ? State.TO_PROVE
                : answer != null && !f.answered() ? (f.out() ? State.WAITING : State.TO_ANSWER)
                : State.DONE;
        LocalDate due = s == State.TO_PROVE ? f.datedOn().plusDays(stampDays) : s == State.WAITING || s == State.TO_ANSWER ? answer : null;
        return new Read(s, proven, due, due != null && today.isAfter(due));
    }

    /** LR1: COU-2026-0021 or 021/2026. Past the last digit the number simply gets longer. */
    public static String number(String style, String prefix, int year, int n) {
        return "NUMBER_YEAR".equals(style) ? String.format("%03d/%d", n, year) : String.format("%s-%d-%04d", prefix, year, n);
    }
}
