package tn.hydra.cash.batch;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.ZoneId;
import java.util.Locale;

/** T25: the French words of the relevés, the same on the page, in the messages and in the Excel file. */
final class BatchWords {

    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private BatchWords() {}

    /** « 1 ticket », « 3 tickets ». */
    static String count(long n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }

    /** « 1 840,500 ». */
    static String money(BigDecimal amount) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.FRANCE);
        symbols.setGroupingSeparator(' ');
        symbols.setDecimalSeparator(',');
        return new DecimalFormat("#,##0.000", symbols).format(amount == null ? BigDecimal.ZERO : amount);
    }

    static String status(String s) {
        return switch (s) {
            case "DRAFT" -> "En préparation";
            case "VALIDATED" -> "Validé";
            default -> "Abandonné";
        };
    }

    static String kind(String k) {
        return "ADVANCE".equals(k) ? "Justification d'avance" : "Caisse";
    }

    static String refill(String r) {
        return switch (r) {
            case "SKIPPED" -> "Pas de recharge";
            case "TO_SEND" -> "À envoyer";
            case "ROAD" -> "En route";
            case "RECEIVED" -> "Reçue";
            case "CANCELLED" -> "Annulée";
            default -> "—";
        };
    }
}
