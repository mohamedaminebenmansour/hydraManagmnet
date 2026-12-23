package tn.hydra.market.delay;

import java.math.BigDecimal;
import java.time.LocalDate;

/** T94 (DA7 to DA9): where a stop is, what is missing, and what is late. Pure. */
public final class StopRules {

    /** OURS: the client owes no day for this cause. */
    public enum State { TO_REQUEST, WAITING, ACCEPTED, REFUSED, OURS }

    /** What the state is read from. answered: a service order or an avenant names this stop. */
    public record Facts(boolean claimable, boolean weather, LocalDate startedOn, LocalDate endedOn, LocalDate requestedOn, LocalDate refusedOn, boolean answered, int proofs, int requestPapers,
                        BigDecimal rain, BigDecimal wind) {}

    /** due: the last day to ask, or the day the answer was awaited; null when nothing is awaited. proof: what is missing in the file, null when nothing. */
    public record Read(State state, boolean open, LocalDate due, boolean late, String proof) {}

    private StopRules() {}

    public static Read read(Facts f, int requestDays, int answerDays, LocalDate today) {
        State s = f.answered() ? State.ACCEPTED : f.refusedOn() != null ? State.REFUSED : !f.claimable() ? State.OURS : f.requestedOn() != null ? State.WAITING : State.TO_REQUEST;
        LocalDate due = s == State.TO_REQUEST ? f.startedOn().plusDays(requestDays) : s == State.WAITING ? f.requestedOn().plusDays(answerDays) : null;
        return new Read(s, f.endedOn() == null, due, due != null && today.isAfter(due), missing(f, s));
    }

    /** Asked too late for the contract: the client may refuse for this reason alone. */
    public static boolean askedLate(LocalDate startedOn, LocalDate requestedOn, int requestDays) {
        return requestedOn != null && requestedOn.isAfter(startedOn.plusDays(requestDays));
    }

    private static String missing(Facts f, State s) {
        if (s == State.OURS || s == State.ACCEPTED) return null;
        if (f.proofs() == 0) return "Aucune preuve jointe : ajoutez une photo ou le journal de chantier";
        if (f.weather() && f.rain() == null && f.wind() == null) return "Le chiffre de pluie ou de vent manque";
        if (f.requestedOn() != null && f.requestPapers() == 0) return "La demande avec le cachet du client manque : elle n'est pas prouvée";
        return null;
    }
}
