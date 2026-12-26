package tn.hydra.letter;

import java.time.LocalDate;

/** T95 (LR3 to LR5): where a letter is, what is missing and what is late. Pure. */
public final class LetterRules {

    public enum State { DRAFT, TO_SEND, TO_PROVE, WAITING, TO_ANSWER, DONE }

    /** sentOn: said by a person, for a reminder (T191). reminder: « envoyée » is enough, the stamp is welcome. */
    public record Reminder(boolean reminder, LocalDate sentOn) {}

    /** out: ours. stamped: the copy with the stamp (or the receipt of the post) is joined. receivedOn: the day of the stamp, or the day the letter reached us. answered: a letter answers it. */
    public record Facts(boolean out, boolean issued, LocalDate datedOn, boolean stamped, LocalDate receivedOn, Integer answerDays, boolean answered, boolean closed) {}

    /** proven: only for ours. due: the last day of the next step; null when nothing is awaited. */
    public record Read(State state, boolean proven, LocalDate due, boolean late) {}

    private LetterRules() {}

    /** T191 (RL3): a reminder waits to be sent, then nothing more: its follow-up is « Prochaine relance ». */
    public static Read read(Facts f, Reminder r, int stampDays, LocalDate today) {
        Read letter = read(f, stampDays, today);
        if (!r.reminder() || letter.state() == State.DRAFT || f.closed()) return letter;
        return r.sentOn() == null && !letter.proven() ? new Read(State.TO_SEND, false, f.datedOn().plusDays(1), today.isAfter(f.datedOn().plusDays(1))) : new Read(State.DONE, letter.proven(), null, false);
    }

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
