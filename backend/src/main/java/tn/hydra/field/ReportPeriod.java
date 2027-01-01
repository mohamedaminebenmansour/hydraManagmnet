package tn.hydra.field;

import tn.hydra.exception.BadRequestException;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;

/** T376: what a report covers, as it is written in its address: « 2026-03-10 » (a day), « semaine-2026-03-10 » (the week of this day, from Monday to Sunday) or « 2026-03 » (a month). */
public record ReportPeriod(String kind, LocalDate from, LocalDate to) {

    public static final String DAY = "DAY", WEEK = "WEEK", MONTH = "MONTH";

    private static final String WEEK_OF = "semaine-";

    public static ReportPeriod of(String text) {
        String t = text == null ? "" : text.trim();
        try {
            if (t.startsWith(WEEK_OF)) return week(LocalDate.parse(t.substring(WEEK_OF.length())));
            return t.length() == 7 ? of(YearMonth.parse(t)) : day(LocalDate.parse(t));
        } catch (DateTimeParseException bad) {
            throw new BadRequestException("PERIOD_INVALID", "Période inconnue : écrivez un jour comme 2026-03-10, une semaine comme semaine-2026-03-10 ou un mois comme 2026-03.");
        }
    }

    static ReportPeriod day(LocalDate day) { return new ReportPeriod(DAY, day, day); }

    private static ReportPeriod week(LocalDate day) {
        LocalDate monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return new ReportPeriod(WEEK, monday, monday.plusDays(6));
    }

    static ReportPeriod of(YearMonth month) { return new ReportPeriod(MONTH, month.atDay(1), month.atEndOfMonth()); }

    public static ReportPeriod ofMonth(String month) {
        try {
            return of(YearMonth.parse(month));
        } catch (DateTimeParseException bad) {
            throw new BadRequestException("MONTH_INVALID", "Mois inconnu : écrivez-le comme 2026-03.");
        }
    }

    public boolean oneDay() { return from.equals(to); }

    /** The month of its first day, for the pages that change month by month. */
    String month() { return YearMonth.from(from).toString(); }
}
