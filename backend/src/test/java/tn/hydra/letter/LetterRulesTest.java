package tn.hydra.letter;

import org.junit.jupiter.api.Test;
import tn.hydra.common.TextFill;
import tn.hydra.letter.LetterRules.Facts;
import tn.hydra.letter.LetterRules.State;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** T95: where a letter is, its number, and the holes of a model text. */
class LetterRulesTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);

    private static LetterRules.Read out(boolean issued, boolean stamped, LocalDate on, Integer days, boolean answered, boolean closed, int later) {
        return LetterRules.read(new Facts(true, issued, DAY, stamped, on, days, answered, closed), 3, DAY.plusDays(later));
    }

    @Test
    void ours_isProvenByTheStamp_thenWaitsFromTheDayOfTheStamp() {
        assertThat(out(false, false, null, 10, false, false, 60).state()).isEqualTo(State.DRAFT);
        LetterRules.Read sent = out(true, false, null, 10, false, false, 3);
        assertThat(sent).isEqualTo(new LetterRules.Read(State.TO_PROVE, false, DAY.plusDays(3), false));
        assertThat(out(true, false, null, 10, false, false, 4).late()).isTrue();
        assertThat(out(true, false, DAY, 10, false, false, 4).state()).as("a date without the copy proves nothing").isEqualTo(State.TO_PROVE);
        assertThat(out(true, true, DAY.plusDays(2), 10, false, false, 12)).isEqualTo(new LetterRules.Read(State.WAITING, true, DAY.plusDays(12), false));
        assertThat(out(true, true, DAY.plusDays(2), 10, false, false, 13).late()).isTrue();
        assertThat(out(true, true, DAY.plusDays(2), 10, true, false, 13).state()).isEqualTo(State.DONE);
        assertThat(out(true, true, DAY.plusDays(2), null, false, false, 90).state()).isEqualTo(State.DONE);
        assertThat(out(true, false, null, 10, false, true, 90)).isEqualTo(new LetterRules.Read(State.DONE, false, null, false));
    }

    @Test
    void theirs_waitsForUs_onlyWhenAnAnswerIsAsked() {
        assertThat(LetterRules.read(new Facts(false, true, DAY, false, DAY.plusDays(1), 5, false, false), 3, DAY.plusDays(7))).isEqualTo(new LetterRules.Read(State.TO_ANSWER, false, DAY.plusDays(6), true));
        assertThat(LetterRules.read(new Facts(false, true, DAY, false, DAY.plusDays(1), null, false, false), 3, DAY.plusDays(7)).state()).isEqualTo(State.DONE);
        assertThat(LetterRules.read(new Facts(false, true, DAY, false, DAY.plusDays(1), 5, true, false), 3, DAY.plusDays(7)).state()).isEqualTo(State.DONE);
    }

    @Test
    void theNumber_isWrittenAsTheCompanyChose() {
        assertThat(LetterRules.number("PREFIX_YEAR", "COU", 2026, 21)).isEqualTo("COU-2026-0021");
        assertThat(LetterRules.number("NUMBER_YEAR", "COU", 2026, 21)).isEqualTo("021/2026");
        assertThat(LetterRules.number("NUMBER_YEAR", "COU", 2026, 1234)).isEqualTo("1234/2026");
    }

    @Test
    void whatIsNotKnown_staysVisible() {
        String t = TextFill.fill("Marché {Marché}, lieu {lieu}, {mesure}fin", Map.of("marché", "M-1", "mesure", ""));
        assertThat(t).isEqualTo("Marché M-1, lieu [à compléter : lieu], fin");
        assertThat(TextFill.hole(t)).isEqualTo("[à compléter : lieu]");
        assertThat(TextFill.hole("Marché M-1")).isNull();
    }
}
