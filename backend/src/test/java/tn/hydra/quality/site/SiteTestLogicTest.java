package tn.hydra.quality.site;

import org.junit.jupiter.api.Test;
import tn.hydra.quality.site.SiteTestLogic.State;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** T123: the states of a test of the site, and the limits of the company. */
class SiteTestLogicTest {

    @Test
    void states() {
        assertThat(SiteTestLogic.state(false, false, false, null)).isEqualTo(State.WAITING_RESULT);
        assertThat(SiteTestLogic.state(false, false, false, false)).isEqualTo(State.TO_CHECK);
        assertThat(SiteTestLogic.state(false, false, true, true)).isEqualTo(State.BACK);
        assertThat(SiteTestLogic.state(false, true, false, true)).isEqualTo(State.REPORT);
        assertThat(SiteTestLogic.state(true, true, false, true)).isEqualTo(State.CANCELLED);
    }

    @Test
    void late_onlyWhileTheResultIsAwaited() {
        LocalDate due = LocalDate.of(2026, 12, 20);
        assertThat(SiteTestLogic.late(State.WAITING_RESULT, due, due)).isFalse();
        assertThat(SiteTestLogic.late(State.WAITING_RESULT, due, due.plusDays(1))).isTrue();
        assertThat(SiteTestLogic.late(State.TO_CHECK, null, due)).isFalse();
    }

    @Test
    void limits() {
        BigDecimal half = new BigDecimal("0.500"), fifth = new BigDecimal("0.200");
        assertThat(SiteTestLogic.outside(half, "bar", null, fifth)).isEqualTo("0,5 bar, le maximum est 0,2");
        assertThat(SiteTestLogic.outside(fifth, null, half, null)).isEqualTo("0,2, le minimum est 0,5");
        assertThat(SiteTestLogic.outside(fifth, "bar", fifth, fifth)).isNull();
        assertThat(SiteTestLogic.outside(half, "bar", null, null)).as("no limit written by the company").isNull();
    }

    /** T349 (EC9): the two dates give the age; nobody types it. */
    @Test
    void theAgeOfTheSample() {
        LocalDate poured = LocalDate.of(2026, 3, 21);
        assertThat(SiteTestLogic.age(poured, LocalDate.of(2026, 4, 2))).isEqualTo(12);
        assertThat(SiteTestLogic.age(poured, null)).isNull();
        assertThat(SiteTestLogic.tooYoung(12, 28)).isEqualTo("12 jours au lieu de 28");
        assertThat(SiteTestLogic.tooYoung(28, 28)).isNull();
        assertThat(SiteTestLogic.tooYoung(0, 0)).isNull();
        assertThat(SiteTestLogic.tooYoung(null, 28)).isNull();
    }

    @Test
    void theSameTestWrittenByTwoPeople() {
        BigDecimal q = new BigDecimal("250");
        assertThat(SiteTestLogic.looksTheSame("Regard 4 à regard 7", q, "R4 - R7", new BigDecimal("250.0"))).isTrue();
        assertThat(SiteTestLogic.looksTheSame("Regard 4", q, "regard 4", null)).isTrue();
        assertThat(SiteTestLogic.looksTheSame(null, q, "Regard 9", null)).isTrue();
        assertThat(SiteTestLogic.looksTheSame("Regard 4 à 7", q, "Regard 7 à 9", q)).as("two sections of the same length").isFalse();
    }
}
