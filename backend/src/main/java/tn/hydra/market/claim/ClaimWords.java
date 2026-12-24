package tn.hydra.market.claim;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** R-54-12: the words of the claims, the same as `claim-words.ts`. */
public final class ClaimWords {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private ClaimWords() {}

    static String kind(ClaimRules.Kind k) {
        return switch (k) {
            case ADVANCE -> "Avance";
            case PRICE_UPDATE -> "Actualisation des prix";
            case LATE_INTEREST -> "Intérêts de retard";
            case INDEMNITY -> "Indemnité d'arrêt";
            case EXTRA_WORK -> "Travaux en plus";
        };
    }

    static String state(ClaimRules.State s) {
        return switch (s) {
            case FOUND -> "À réclamer";
            case TO_ASK -> "Lettre à envoyer";
            case WAITING -> "Sans réponse du client";
            case ACCEPTED -> "Accepté";
            case REFUSED -> "Refusé";
            case DROPPED -> "Pas réclamé";
        };
    }

    static String day(LocalDate d) {
        return d == null ? "" : d.format(DAY);
    }

    static String number(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString().replace('.', ',');
    }

    /** « 1 234,500 ». */
    public static String money(BigDecimal v) {
        DecimalFormatSymbols s = new DecimalFormatSymbols(Locale.FRANCE);
        s.setGroupingSeparator('\u00a0');
        s.setDecimalSeparator(',');
        return new DecimalFormat("#,##0.000", s).format(v.setScale(3, RoundingMode.HALF_UP));
    }
}
