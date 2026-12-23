package tn.hydra.market.delay;

import org.junit.jupiter.api.Test;
import tn.hydra.market.delay.StopRules.Facts;
import tn.hydra.market.delay.StopRules.Read;
import tn.hydra.market.delay.StopRules.State;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** T94 (DA7 to DA9). */
class StopRulesTest {

    private static final LocalDate D = LocalDate.of(2026, 3, 1);

    private static Facts facts(boolean claimable, LocalDate asked, LocalDate refused, boolean answered, int proofs, int papers, BigDecimal rain) {
        return new Facts(claimable, true, D, D.plusDays(2), asked, refused, answered, proofs, papers, rain, null);
    }

    private static Read read(Facts f, LocalDate today) { return StopRules.read(f, 15, 10, today); }

    @Test
    void whereItIs_andWhatIsLate() {
        Facts said = facts(true, null, null, false, 1, 0, BigDecimal.TEN);
        assertThat(read(said, D.plusDays(15))).isEqualTo(new Read(State.TO_REQUEST, false, D.plusDays(15), false, null));
        assertThat(read(said, D.plusDays(16)).late()).isTrue();
        Facts asked = facts(true, D.plusDays(3), null, false, 1, 1, BigDecimal.TEN);
        assertThat(read(asked, D.plusDays(13))).isEqualTo(new Read(State.WAITING, false, D.plusDays(13), false, null));
        assertThat(read(asked, D.plusDays(14)).late()).isTrue();
        assertThat(read(facts(true, D.plusDays(3), D.plusDays(9), false, 1, 1, null), D.plusDays(90)).late()).isFalse();
        assertThat(read(facts(true, D.plusDays(3), D.plusDays(9), true, 1, 1, null), D).state()).isEqualTo(State.ACCEPTED);
        assertThat(read(facts(false, null, null, false, 0, 0, null), D.plusDays(90))).isEqualTo(new Read(State.OURS, false, null, false, null));
    }

    @Test
    void whatTheProofLacks() {
        assertThat(read(facts(true, null, null, false, 0, 0, BigDecimal.TEN), D).proof()).contains("Aucune preuve");
        assertThat(read(facts(true, null, null, false, 1, 0, null), D).proof()).contains("pluie");
        assertThat(read(facts(true, D.plusDays(1), null, false, 1, 0, BigDecimal.TEN), D).proof()).contains("cachet");
        assertThat(StopRules.askedLate(D, D.plusDays(15), 15)).isFalse();
        assertThat(StopRules.askedLate(D, D.plusDays(16), 15)).isTrue();
    }
}
