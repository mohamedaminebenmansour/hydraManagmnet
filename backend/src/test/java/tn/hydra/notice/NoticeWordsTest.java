package tn.hydra.notice;

import org.junit.jupiter.api.Test;
import tn.hydra.home.HomeQuery;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** T81: the words and the hours of the morning e-mail, without a server. */
class NoticeWordsTest {

    private static final Path SCREEN = Path.of("../frontend/src/app/features/home/home-lines.ts");
    private static final Pattern KIND = Pattern.compile("(?m)^  ([A-Z_]+): \\{ icon: '\\w+', one: '((?:[^'\\\\]|\\\\.)*)', many: '((?:[^'\\\\]|\\\\.)*)'");

    /** A kind added on the home page without its words here, or changed on one side only, fails. */
    @Test
    void theEmailSaysTheWordsOfTheHomePage() throws IOException {
        Map<String, List<String>> screen = new TreeMap<>();
        for (Matcher m = KIND.matcher(Files.readString(SCREEN)); m.find(); ) {
            screen.put(m.group(1), List.of(m.group(2).replace("\\'", "'"), m.group(3).replace("\\'", "'")));
        }
        assertThat(screen).as("the pattern still finds the lines").hasSizeGreaterThan(25);
        assertThat(new TreeMap<>(NoticeWords.all())).isEqualTo(screen);
    }

    @Test
    void subject_countsAll_andSaysWhatIsLate() {
        assertThat(NoticeWords.subject(List.of(line("CASH_MOVEMENT", 3, 1), line("BANK", 2, 0)))).isEqualTo("HYDRA : 5 points vous attendent, dont 1 en retard");
        assertThat(NoticeWords.subject(List.of(line("BANK", 1, 0)))).isEqualTo("HYDRA : 1 point vous attend");
        assertThat(NoticeWords.subject(List.of(line("BANK", 1, 1)))).isEqualTo("HYDRA : 1 point vous attend, en retard");
        assertThat(NoticeWords.line(line("NEW_KIND", 2, 0)).text()).isEqualTo("Demandes à traiter");
    }

    /** T349: a last day that comes is not late. */
    @Test
    void reservesToWrite_areUrgent_notLate() {
        assertThat(NoticeWords.line(line("ORDER_RESERVES", 1, 1)).late()).isEqualTo("à faire vite");
        assertThat(NoticeWords.line(line("ORDER_RESERVES", 3, 1)).late()).isEqualTo("1 à faire vite");
        assertThat(NoticeWords.subject(List.of(line("ORDER_RESERVES", 1, 1), line("BANK", 1, 1)))).isEqualTo("HYDRA : 2 points vous attendent, dont 1 en retard");
    }

    /** MM6, MM8. Tunis is one hour after UTC all year. 23/12/2026 is a Wednesday, 27/12/2026 a Sunday. */
    @Test
    void theHour_isTheOneOfTunis_forFourHours_neverOnSunday() {
        LocalTime seven = LocalTime.of(7, 0);
        assertThat(NoticeRules.dailyDue(seven, Instant.parse("2026-12-23T05:59:59Z"))).isFalse();
        assertThat(NoticeRules.dailyDue(seven, Instant.parse("2026-12-23T06:00:00Z"))).isTrue();
        assertThat(NoticeRules.dailyDue(seven, Instant.parse("2026-12-23T09:59:00Z"))).as("the server was off at 7").isTrue();
        assertThat(NoticeRules.dailyDue(seven, Instant.parse("2026-12-23T10:00:00Z"))).as("too late").isFalse();
        assertThat(NoticeRules.dailyDue(seven, Instant.parse("2026-12-26T07:00:00Z"))).as("Saturday").isTrue();
        assertThat(NoticeRules.dailyDue(seven, Instant.parse("2026-12-27T07:00:00Z"))).as("Sunday").isFalse();
    }

    private static HomeQuery.Line line(String code, long count, long late) {
        return new HomeQuery.Line(code, count, late, null, null, null, null);
    }
}
