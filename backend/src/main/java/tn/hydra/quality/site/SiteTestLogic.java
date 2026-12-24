package tn.hydra.quality.site;

import tn.hydra.common.WordMatch;

import java.math.BigDecimal;
import java.time.LocalDate;

/** T123 (EC1 to EC8): where a test of the site is, and what a measure says. Pure. */
public final class SiteTestLogic {

    /** REPORT: it counts as a test report. */
    public enum State { WAITING_RESULT, TO_CHECK, BACK, REPORT, CANCELLED }

    private SiteTestLogic() {}

    public static State state(boolean cancelled, boolean report, boolean back, Boolean conform) {
        if (cancelled) return State.CANCELLED;
        if (report) return State.REPORT;
        if (back) return State.BACK;
        return conform == null ? State.WAITING_RESULT : State.TO_CHECK;
    }

    /** The laboratory should have answered. */
    public static boolean late(State s, LocalDate due, LocalDate today) {
        return s == State.WAITING_RESULT && due != null && today.isAfter(due);
    }

    /** « 0,5 bar, le maximum est 0,2 », or null when the value is inside the limits of the company. */
    public static String outside(BigDecimal value, String unit, BigDecimal min, BigDecimal max) {
        String u = unit == null || unit.isBlank() ? "" : " " + unit;
        if (min != null && value.compareTo(min) < 0) return number(value) + u + ", le minimum est " + number(min);
        if (max != null && value.compareTo(max) > 0) return number(value) + u + ", le maximum est " + number(max);
        return null;
    }

    /** EC4: the same quantity, or the same place written another way, or one of the two said no place. */
    static boolean looksTheSame(String place, BigDecimal quantity, String otherPlace, BigDecimal otherQuantity) {
        if (place == null || otherPlace == null) return true;
        return (quantity != null && otherQuantity != null && quantity.compareTo(otherQuantity) == 0 && WordMatch.figures(place).equals(WordMatch.figures(otherPlace))) || WordMatch.letters(place).equals(WordMatch.letters(otherPlace));
    }

    static String number(BigDecimal v) { return v.stripTrailingZeros().toPlainString().replace('.', ','); }

    static String word(State s) {
        return switch (s) {
            case WAITING_RESULT -> "Résultat attendu";
            case TO_CHECK -> "À vérifier";
            case BACK -> "À corriger";
            case REPORT -> "PV enregistré";
            case CANCELLED -> "Annulé";
        };
    }
}
