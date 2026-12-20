package tn.hydra.purchase.match;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T23: the comparison alone. Percentage AND amount, all invoices together, and the total against its lines. */
class GapsTest {

    private static final MatchRule.Rule RULE = MatchRule.DEFAULT;   // 1 %, 50 TND per line

    @Test
    void neverMoreThanReceived_allInvoicesTogether() {
        assertThat(Gaps.of(line("10", "10", "0", "5", "5"), RULE)).isEmpty();
        assertThat(codes(Gaps.of(line("12", "10", "0", "5", "5"), RULE))).containsExactly("QTY");
        assertThat(Gaps.of(line("12", "10", "0", "5", "5"), RULE).get(0).text()).isEqualTo("Facturé 12, reçu 10 : 2 en trop.");
        assertThat(Gaps.of(line("4", "10", "8", "5", "5"), RULE).get(0).text()).isEqualTo("Facturé 12 (dont 8 sur d'autres factures), reçu 10 : 2 en trop.");
    }

    @Test
    void aPriceMayExceedByThePercentageAndTheAmount() {
        assertThat(Gaps.of(line("10", "10", "0", "10.1", "10"), RULE)).isEmpty();                              // 1 %
        assertThat(codes(Gaps.of(line("10", "10", "0", "10.2", "10"), RULE))).containsExactly("PRICE");       // 2 %
        assertThat(codes(Gaps.of(line("1000", "1000", "0", "100.9", "100"), RULE))).containsExactly("PRICE"); // 0,9 % but 900 TND
        assertThat(Gaps.of(line("10", "10", "0", "9", "10"), RULE)).isEmpty();                                // cheaper is fine
        assertThat(Gaps.of(line("10", "10", "0", "99", null), RULE)).isEmpty();                               // no price on the order
    }

    @Test
    void anotherUnit_isSaid_notCompared() {
        Gaps.Line l = new Gaps.Line(UUID.randomUUID(), "Ciment", "t", n("5"), n("300"), n("1500"), true, "sac", n("100"), n("100"), n("5"), n("0"), n("12"));
        assertThat(codes(Gaps.of(l, RULE))).containsExactly("UNIT");
    }

    @Test
    void theTotalOfThePaper_isTheSumOfTheLines() {
        List<Gaps.Line> lines = List.of(line("10", "10", "0", "100", "100"));
        assertThat(Gaps.whole(lines, n("1004"), true, n("1000"), n("0"))).isEmpty();
        assertThat(codes(Gaps.whole(lines, n("1200"), true, n("1000"), n("0")))).containsExactly("TOTAL");
    }

    @Test
    void withoutDetail_theAmountIsComparedWithWhatWasReceived() {
        Gaps.Line free = new Gaps.Line(UUID.randomUUID(), "Selon facture", "forfait", n("1"), n("700"), n("700"), false, null, null, null, n("1"), n("0"), null);
        assertThat(Gaps.whole(List.of(free), n("700"), true, n("1000"), n("300"))).isEmpty();
        assertThat(codes(Gaps.whole(List.of(free), n("700"), true, n("1000"), n("400")))).containsExactly("VALUE");
        List<Gaps.Gap> unknown = Gaps.whole(List.of(free), n("700"), true, null, n("0"));
        assertThat(codes(unknown)).containsExactly("NOT_COMPARED");
        assertThat(unknown.get(0).soft()).isTrue();
        assertThat(Gaps.whole(List.of(free), n("700"), false, null, n("0"))).isEmpty();      // no order: nothing to compare
    }

    private static Gaps.Line line(String qty, String received, String before, String price, String orderPrice) {
        return new Gaps.Line(UUID.randomUUID(), "Ciment", "sac", n(qty), n(price), n(qty).multiply(n(price)), true, "Sac", n("1000"), n(received), n(qty), n(before),
                orderPrice == null ? null : n(orderPrice));
    }

    private static List<String> codes(List<Gaps.Gap> gaps) { return gaps.stream().map(Gaps.Gap::code).toList(); }

    private static BigDecimal n(String s) { return new BigDecimal(s); }
}
