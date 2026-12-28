package tn.hydra.cash.movement;

import tn.hydra.exception.BadRequestException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** T297: money that leaves or arrives is never written years ahead. A post-dated cheque keeps its place; a draft keeps any date. */
public final class MoneyDay {

    /** The longest post-dated cheque. Under a year, so that the next year typed by mistake is always seen. */
    private static final int MONTHS = 6;

    private MoneyDay() {}

    public static boolean tooFar(LocalDate day) { return day != null && day.isAfter(LocalDate.now(ZoneId.of("Africa/Tunis")).plusMonths(MONTHS)); }

    /** Before a payment is sent, and again when it is posted. */
    public static void require(LocalDate day) {
        if (tooFar(day)) throw new BadRequestException("DATE_TOO_FAR", words(day));
    }

    public static String words(LocalDate day) {
        return "La date du " + day.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + " est à plus de " + MONTHS + " mois : vérifiez l'année.";
    }
}
