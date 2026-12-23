package tn.hydra.market.claim;

import org.junit.jupiter.api.Test;
import tn.hydra.market.claim.ClaimRules.State;
import tn.hydra.market.claim.LateInterest.Payment;
import tn.hydra.market.claim.LateInterest.Rate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** R-54-12 (docs/modules/market/argent-a-reclamer.md): the pure rules. */
class ClaimRulesTest {

    private static final LocalDate DUE = LocalDate.of(2026, 3, 31), TODAY = LocalDate.of(2026, 6, 30);
    private static final List<Rate> SEVEN = List.of(new Rate(LocalDate.of(2025, 1, 1), new BigDecimal("7.3")));

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static LateInterest.Read read(List<Payment> paid, String left, List<Rate> rates, int year) { return LateInterest.of(DUE, paid, d(left), TODAY, rates, year); }

    /** The example of the spec: 100 000 paid 50 days late at 7.3 % = 1 000. */
    @Test
    void aBillPaidLate() {
        LateInterest.Read r = read(List.of(new Payment(DUE.plusDays(50), d("100000"))), "0", SEVEN, 365);
        assertThat(r.days()).isEqualTo(50);
        assertThat(r.amount()).isEqualByComparingTo("1000");
        assertThat(read(List.of(new Payment(DUE.plusDays(50), d("100000"))), "0", SEVEN, 360).amount()).isEqualByComparingTo("1013.889");
        assertThat(read(List.of(new Payment(DUE, d("100000"))), "0", SEVEN, 365).days()).isZero();
    }

    /** Each part counts its own days; what is left counts until today. */
    @Test
    void aBillPaidInParts() {
        LateInterest.Read r = read(List.of(new Payment(DUE.minusDays(3), d("20000")), new Payment(DUE.plusDays(10), d("50000"))), "30000", SEVEN, 365);
        assertThat(r.days()).isEqualTo(91);
        assertThat(r.amount()).isEqualByComparingTo("646");                                                    // 50 000 × 10 d = 100, 30 000 × 91 d = 546
    }

    /** The rate changes on the way: each day has the rate of that day. No rate for the first day = no amount. */
    @Test
    void theRateOfTheDay() {
        List<Rate> two = List.of(new Rate(DUE.plusDays(11), d("3.65")), SEVEN.getFirst());
        assertThat(read(List.of(new Payment(DUE.plusDays(50), d("100000"))), "0", two, 365).amount()).isEqualByComparingTo("600");   // 10 d × 20 + 40 d × 10
        LateInterest.Read none = read(List.of(), "100000", List.of(new Rate(DUE.plusDays(2), d("7"))), 365);
        assertThat(none.amount()).isNull();
        assertThat(none.missing()).isEqualTo(DUE.plusDays(1));
    }

    @Test
    void whatCanBeAsked() {
        assertThat(ClaimRules.updateDays(DUE, DUE.plusDays(120), 120)).isNull();
        assertThat(ClaimRules.updateDays(DUE, DUE.plusDays(121), 120)).isEqualTo(121);
        assertThat(ClaimRules.updateDays(null, DUE, 120)).isNull();
        assertThat(ClaimRules.advance(d("150000"), d("10"))).isEqualByComparingTo("15000");
        assertThat(ClaimRules.advance(BigDecimal.ZERO, d("10"))).isNull();
    }

    @Test
    void whereAClaimIs() {
        assertThat(ClaimRules.read(false, null, null, false, 30, TODAY).state()).isEqualTo(State.TO_ASK);
        ClaimRules.Read waiting = ClaimRules.read(false, TODAY.minusDays(31), null, false, 30, TODAY);
        assertThat(waiting.state()).isEqualTo(State.WAITING);
        assertThat(waiting.late()).isTrue();
        assertThat(ClaimRules.read(false, TODAY.minusDays(30), null, false, 30, TODAY).late()).isFalse();
        assertThat(ClaimRules.read(false, TODAY, TODAY, true, 30, TODAY).state()).isEqualTo(State.ACCEPTED);
        assertThat(ClaimRules.read(false, TODAY, TODAY, false, 30, TODAY).state()).isEqualTo(State.REFUSED);
        assertThat(ClaimRules.read(true, null, null, false, 30, TODAY).state()).isEqualTo(State.DROPPED);
    }
}
