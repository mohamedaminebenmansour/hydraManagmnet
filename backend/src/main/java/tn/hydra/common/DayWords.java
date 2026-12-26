package tn.hydra.common;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/** T42: a day the way a person says it, « vendredi 8 janvier, dans 13 jours ». The year only when it is not this year or the next months. */
public final class DayWords {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRANCE), FULL = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRANCE),
            MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.FRANCE);

    private DayWords() {}

    /** « vendredi 1er janvier », with the year when the day is more than six months away. */
    public static String day(LocalDate d, LocalDate today) {
        String said = d.format(Math.abs(ChronoUnit.DAYS.between(today, d)) > 183 ? FULL : DAY);
        return d.getDayOfMonth() == 1 ? said.replaceFirst(" 1 ", " 1er ") : said;
    }

    /** « mars 2026 ». */
    public static String month(LocalDate d) { return d.format(MONTH); }

    /** « vendredi 8 janvier, dans 13 jours », « vendredi 8 janvier, il y a 3 jours », « aujourd'hui, vendredi 8 janvier ». */
    public static String near(LocalDate d, LocalDate today) {
        long n = ChronoUnit.DAYS.between(today, d);
        if (n == 0) return "aujourd'hui, " + day(d, today);
        if (n == 1) return "demain, " + day(d, today);
        if (n == -1) return "hier, " + day(d, today);
        return day(d, today) + (n > 0 ? ", dans " + n + " jours" : ", il y a " + -n + " jours");
    }
}
