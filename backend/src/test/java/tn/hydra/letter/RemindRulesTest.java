package tn.hydra.letter;

import org.junit.jupiter.api.Test;
import tn.hydra.letter.RemindRules.Next;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** T191: the days and the figures of a reminder, in French and Arabic. */
class RemindRulesTest {

    private static final LocalDate DAY = LocalDate.of(2027, 1, 8);

    @Test
    void next_afterTheDelayOfTheCompany() {
        assertThat(RemindRules.next(false, null, true, 7, DAY)).isEqualTo(Next.NONE);
        assertThat(RemindRules.next(true, DAY.minusDays(30), true, 7, DAY)).isEqualTo(Next.SAY_SENT);
        assertThat(RemindRules.next(false, DAY.minusDays(6), true, 7, DAY)).isEqualTo(Next.WAIT);
        assertThat(RemindRules.next(false, DAY.minusDays(7), true, 7, DAY)).isEqualTo(Next.AGAIN);
        assertThat(RemindRules.next(false, DAY.minusDays(70), false, 7, DAY)).as("paid, delivered or begun").isEqualTo(Next.NONE);
    }

    @Test
    void days_inBothLanguages() {
        assertThat(RemindRules.daysText(1, false)).isEqualTo("1 jour");
        assertThat(RemindRules.daysText(13, false)).isEqualTo("13 jours");
        assertThat(RemindRules.daysText(1, true)).isEqualTo("يوم واحد");
        assertThat(RemindRules.daysText(2, true)).isEqualTo("يومين");
        assertThat(RemindRules.daysText(7, true)).isEqualTo("7 أيام");
        assertThat(RemindRules.daysText(13, true)).isEqualTo("13 يوما");
        assertThat(RemindRules.daysText(100, true)).isEqualTo("100 يوم");
        assertThat(RemindRules.daysText(105, true)).isEqualTo("105 أيام");
    }

    @Test
    void money_andQuantities() {
        assertThat(RemindRules.money(new BigDecimal("12713"))).isEqualTo("12\u00a0713,000");
        assertThat(RemindRules.money(new BigDecimal("1234567.8"))).isEqualTo("1\u00a0234\u00a0567,800");
        assertThat(RemindRules.quantity(new BigDecimal("1200.000"))).isEqualTo("1\u00a0200");
        assertThat(RemindRules.quantity(new BigDecimal("0.500"))).isEqualTo("0,5");
    }
}
