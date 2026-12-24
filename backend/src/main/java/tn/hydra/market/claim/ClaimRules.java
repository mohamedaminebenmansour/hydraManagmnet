package tn.hydra.market.claim;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** R-54-12: when something can be asked, and where a claim is. Pure. */
public final class ClaimRules {

    public enum Kind { ADVANCE, PRICE_UPDATE, LATE_INTEREST, INDEMNITY, EXTRA_WORK }

    /** FOUND: HYDRA proposes it, nobody decided yet. TO_ASK: decided, the client has not received the request. DROPPED: the company chose not to ask. */
    public enum State { FOUND, TO_ASK, WAITING, ACCEPTED, REFUSED, DROPPED }

    /** due: the day the answer was awaited; null when nothing is awaited. */
    public record Read(State state, LocalDate due, boolean late) {}

    private ClaimRules() {}

    public static Read read(boolean dropped, LocalDate askedOn, LocalDate answeredOn, boolean accepted, int answerDays, LocalDate today) {
        if (dropped) return new Read(State.DROPPED, null, false);
        if (answeredOn != null) return new Read(accepted ? State.ACCEPTED : State.REFUSED, null, false);
        if (askedOn == null) return new Read(State.TO_ASK, null, false);
        LocalDate due = askedOn.plusDays(answerDays);
        return new Read(State.WAITING, due, today.isAfter(due));
    }

    /** AR3: the days between the offer and the order to start, when they are more than the limit; else null. */
    public static Long updateDays(LocalDate offer, LocalDate start, int limit) {
        if (offer == null || start == null) return null;
        long days = ChronoUnit.DAYS.between(offer, start);
        return days > limit ? days : null;
    }

    /** AR2: an estimate on the amount HT. The person writes the amount that is asked. */
    public static BigDecimal advance(BigDecimal marketHt, BigDecimal percent) {
        if (marketHt == null || marketHt.signum() <= 0 || percent == null) return null;
        return marketHt.multiply(percent).divide(BigDecimal.valueOf(100), 3, RoundingMode.HALF_UP);
    }
}
