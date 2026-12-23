package tn.hydra.notice;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/** T81: when the morning e-mail may leave. Pure: the clock is an argument. */
final class NoticeRules {

    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    /** MM8: the server was off at the hour. Later than this, the e-mail of the morning is only noise. */
    static final Duration LATE = Duration.ofHours(4);
    static final int TRIES = 3;
    static final LocalTime FIRST = LocalTime.of(5, 0);
    static final LocalTime LAST = LocalTime.NOON;

    private NoticeRules() {}

    static LocalDate today(Instant now) {
        return LocalDate.ofInstant(now, TUNIS);
    }

    /** MR1: the report leaves on Monday, at the same hour and with the same limit. */
    static boolean due(NoticeKind kind, LocalTime at, Instant now) {
        return dailyDue(at, now) && (kind == NoticeKind.DAILY || now.atZone(TUNIS).getDayOfWeek() == DayOfWeek.MONDAY);
    }

    /** MM6, MM8: every day but Sunday, from the chosen hour until four hours later, Tunis time. */
    static boolean dailyDue(LocalTime at, Instant now) {
        ZonedDateTime here = now.atZone(TUNIS);
        if (here.getDayOfWeek() == DayOfWeek.SUNDAY) return false;
        LocalTime t = here.toLocalTime();
        return !t.isBefore(at) && t.isBefore(at.plus(LATE));
    }
}
