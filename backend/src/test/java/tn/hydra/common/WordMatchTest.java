package tn.hydra.common;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The comparisons shared by the bordereau (T87) and the Excel lists (T82). */
class WordMatchTest {

    @Test
    void oneLetter_addedMissingOrChanged() {
        assertThat(WordMatch.oneLetterApart("Ciment", "Cimment")).isTrue();
        assertThat(WordMatch.oneLetterApart("Cimment", "Ciment")).isTrue();
        assertThat(WordMatch.oneLetterApart("Ciment", "Cement")).isTrue();
        assertThat(WordMatch.oneLetterApart("Ciment", "Ciments")).isTrue();
        assertThat(WordMatch.oneLetterApart("Ciment", "Cementt")).isFalse();
        assertThat(WordMatch.oneLetterApart("Sable", "Table")).as("short words are not compared").isFalse();
    }

    @Test
    void figuresDecide() {
        assertThat(WordMatch.figures("Tube PEHD DN110")).isNotEqualTo(WordMatch.figures("Tube PEHD DN160"));
        assertThat(WordMatch.letters("Tube PEHD, DN 110")).isEqualTo(WordMatch.letters("tube pehd DN110"));
    }
}
