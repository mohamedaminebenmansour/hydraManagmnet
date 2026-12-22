package tn.hydra.market;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** T27, rule MK1 and MK3 (docs/modules/market/spec.md §5): the calculation alone, without a database. */
class DecompteTest {

    private static final Decompte.Terms TERMS = new Decompte.Terms(bd("19"), bd("10"), false, bd("1.5"), bd("25"), bd("2500"), bd("10"));

    /** MK2: the example of the spec, to the millime. */
    @Test
    void theExampleOfTheSpec() {
        Decompte.Figures n1 = Decompte.of(TERMS, List.of(work("400", "20"), work("2", "500")), BigDecimal.ZERO, BigDecimal.ZERO);
        assertThat(n1.worksHt()).isEqualByComparingTo("9000");
        assertThat(n1.vat()).isEqualByComparingTo("1710");
        assertThat(n1.retention()).isEqualByComparingTo("1071");
        assertThat(n1.advanceRepaid()).isEqualByComparingTo("900");
        assertThat(n1.rs()).isEqualByComparingTo("160.650");
        assertThat(n1.vatWithheld()).isEqualByComparingTo("427.500");
        assertThat(n1.net()).isEqualByComparingTo("8150.850");

        Decompte.Figures n2 = Decompte.of(TERMS, List.of(work("1000", "20"), work("10", "500")), n1.worksHt(), n1.advanceRepaid());
        assertThat(n2.previousHt()).isEqualByComparingTo("9000");
        assertThat(n2.periodHt()).isEqualByComparingTo("16000");
        assertThat(n2.advanceRepaid()).isEqualByComparingTo("1600");
        assertThat(n2.net()).isEqualByComparingTo("14490.400");

        Decompte.Account a = Decompte.account(bd("25000"), bd("2500"), List.of(n1, n2), bd("10000"));
        assertThat(a.due()).isEqualByComparingTo("25141.250");
        assertThat(a.left()).isEqualByComparingTo("15141.250");
        assertThat(a.retentionKept()).isEqualByComparingTo("2975");
        assertThat(a.taxesKept()).isEqualByComparingTo("1633.750");
        assertThat(a.state()).isEqualTo("TO_COLLECT");
    }

    /** G never repays more than the advance still open, and never goes below 0 on a correction. */
    @Test
    void theAdvanceIsNeverRepaidTwice() {
        Decompte.Figures big = Decompte.of(TERMS, List.of(work("2000", "20")), BigDecimal.ZERO, bd("2000"));
        assertThat(big.advanceRepaid()).isEqualByComparingTo("500");
        Decompte.Figures back = Decompte.of(TERMS, List.of(work("300", "20")), bd("8000"), BigDecimal.ZERO);
        assertThat(back.periodHt()).isEqualByComparingTo("-2000");
        assertThat(back.advanceRepaid()).isEqualByComparingTo("0");
    }

    /** K-03: the guarantee on the HT of the period when the market says so; 0 % taxes kept for a private client. */
    @Test
    void retentionOnHt_andNoTaxKept() {
        Decompte.Terms t = new Decompte.Terms(bd("19"), bd("10"), true, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        Decompte.Figures f = Decompte.of(t, List.of(work("1", "1000.005")), BigDecimal.ZERO, BigDecimal.ZERO);
        assertThat(f.worksHt()).isEqualByComparingTo("1000.005");
        assertThat(f.vat()).isEqualByComparingTo("190.001");
        assertThat(f.retention()).isEqualByComparingTo("100.001");
        assertThat(f.net()).isEqualByComparingTo("1090.005");
    }

    /** More received than issued: « Reçu en plus ». */
    @Test
    void receivedMore() {
        assertThat(Decompte.account(bd("1000"), BigDecimal.ZERO, List.of(), bd("50")).state()).isEqualTo("RECEIVED_MORE");
    }

    private static Decompte.Work work(String q, String price) {
        return new Decompte.Work(bd(q), bd(price));
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }
}
