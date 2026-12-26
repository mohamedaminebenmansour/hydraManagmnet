package tn.hydra.letter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** T191 (docs/modules/letter/relancer.md): the days and the figures of a reminder, in French and Arabic. Pure. */
public final class RemindRules {

    public enum Kind { CLIENT_BILL, SUPPLIER_ORDER, SUB_CONTRACT }

    /** Written and not said sent; wait for the delay; the delay went by; nothing more to do. */
    public enum Next { SAY_SENT, WAIT, AGAIN, NONE }

    private RemindRules() {}

    /** RL8. sent: the last one that was sent; null when none. */
    public static Next next(boolean unsent, LocalDate sent, boolean late, int delay, LocalDate today) {
        if (unsent) return Next.SAY_SENT;
        if (sent == null || !late) return Next.NONE;
        return today.isBefore(sent.plusDays(delay)) ? Next.WAIT : Next.AGAIN;
    }

    public static long days(LocalDate since, LocalDate today) {
        return Math.max(0, ChronoUnit.DAYS.between(since, today));
    }

    /** « 1 jour », « 13 jours »; in Arabic the form after « بعد » or « منذ »: one, two, three to ten, eleven to ninety-nine, and round hundreds. */
    public static String daysText(long n, boolean arabic) {
        if (!arabic) return n + (n > 1 ? " jours" : " jour");
        if (n == 1) return "يوم واحد";
        if (n == 2) return "يومين";
        long rest = n % 100;
        return n + (rest >= 3 && rest <= 10 ? " أيام" : rest >= 11 ? " يوما" : " يوم");
    }

    /** 12 713,000: the same figure in both texts, never cut at the end of a line. */
    public static String money(BigDecimal v) {
        String[] p = v.setScale(3, java.math.RoundingMode.HALF_UP).toPlainString().split("\\.");
        return p[0].replaceAll("(?<=\\d)(?=(\\d{3})+$)", "\u00a0") + "," + p[1];
    }

    static String quantity(BigDecimal v) {
        BigDecimal s = v.stripTrailingZeros();
        String[] p = (s.scale() < 0 ? s.setScale(0) : s).toPlainString().split("\\.");
        return p[0].replaceAll("(?<=\\d)(?=(\\d{3})+$)", "\u00a0") + (p.length > 1 ? "," + p[1] : "");
    }
}
