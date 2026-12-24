package tn.hydra.market.extra;

import org.junit.jupiter.api.Test;
import tn.hydra.market.claim.ClaimRules;
import tn.hydra.market.extra.ExtraRules.State;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** T122: where a work in addition is. */
class ExtraRulesTest {

    private static final BigDecimal TEN = BigDecimal.TEN;
    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);

    @Test
    void theStateFollowsThePrice_thenTheRequest() {
        assertThat(ExtraRules.state(false, false, null, null)).isEqualTo(State.TO_PRICE);
        assertThat(ExtraRules.state(false, false, null, TEN)).isEqualTo(State.TO_ASK);
        assertThat(ExtraRules.state(false, false, ClaimRules.State.TO_ASK, TEN)).isEqualTo(State.LETTER);
        assertThat(ExtraRules.state(false, false, ClaimRules.State.WAITING, TEN)).isEqualTo(State.WAITING);
        assertThat(ExtraRules.state(false, false, ClaimRules.State.DROPPED, TEN)).isEqualTo(State.DROPPED);
        assertThat(ExtraRules.state(false, true, null, TEN)).isEqualTo(State.DROPPED);
        assertThat(ExtraRules.state(true, false, null, TEN)).isEqualTo(State.CANCELLED);
    }

    @Test
    void itIsLate_onlyWhileTheClientReceivedNothing() {
        assertThat(ExtraRules.late(State.TO_PRICE, DAY, 7, DAY.plusDays(7))).isFalse();
        assertThat(ExtraRules.late(State.TO_PRICE, DAY, 7, DAY.plusDays(8))).isTrue();
        assertThat(ExtraRules.late(State.LETTER, DAY, 7, DAY.plusDays(8))).isTrue();
        assertThat(ExtraRules.late(State.WAITING, DAY, 7, DAY.plusDays(80))).isFalse();
        assertThat(ExtraRules.late(State.DROPPED, DAY, 7, DAY.plusDays(80))).isFalse();
    }

    @Test
    void theAmount_isRoundedToTheMillime() {
        assertThat(ExtraRules.amount(new BigDecimal("3.333"), new BigDecimal("1.111"))).isEqualByComparingTo("3.703");
        assertThat(ExtraRules.amount(TEN, null)).isNull();
    }

    @Test
    void twoPeopleWriteTheSameWork_withOtherAccents() {
        assertThat(ExtraRules.sameWords("Démolir un mur de clôture", "demolir le mur de cloture")).isTrue();
        assertThat(ExtraRules.sameWords("Traversée de route", "Traverse de route")).isTrue();
        assertThat(ExtraRules.sameWords("Pose PEHD DN110", "Pose PEHD DN160")).isFalse();
        assertThat(ExtraRules.sameWords("Démolir un mur", "Traversée de route")).isFalse();
    }
}
