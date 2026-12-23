package tn.hydra.market;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/** T27: the words of the market states, the same as the screens (`market-words.ts`) so the Excel says what the page says. */
final class MarketWords {

    private MarketWords() {}

    /** « 1 500,000 »: always three decimals, plain spaces like the quantities. */
    static String money(BigDecimal v) {
        DecimalFormat f = new DecimalFormat("#,##0.000", DecimalFormatSymbols.getInstance(Locale.FRANCE));
        return f.format(v.setScale(3, RoundingMode.HALF_UP)).replace('\u202f', ' ').replace('\u00a0', ' ');
    }

    static String tnd(BigDecimal v) {
        return money(v) + " TND";
    }

    static String day(java.time.LocalDate d) {
        return d == null ? "" : d.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
    }

    static String qty(BigDecimal v) {
        DecimalFormat f = new DecimalFormat("#,##0.####", DecimalFormatSymbols.getInstance(Locale.FRANCE));
        return f.format(v.setScale(4, RoundingMode.HALF_UP)).replace('\u202f', ' ').replace('\u00a0', ' ');
    }

    /** T65: the same words as `coming-words.ts`. */
    static String caution(String kind) {
        return switch (kind) {
            case "BID" -> "Caution provisoire";
            case "FINAL" -> "Caution définitive";
            case "ADVANCE" -> "Caution d'avance";
            case "RETENTION" -> "Caution de retenue de garantie";
            default -> "Autre caution";
        };
    }

    static String state(String code) {
        return switch (code == null ? "" : code) {
            case "TO_COLLECT" -> "À encaisser";
            case "RECEIVED_MORE" -> "Reçu en plus";
            case "UP_TO_DATE" -> "À jour";
            default -> "";
        };
    }
}
