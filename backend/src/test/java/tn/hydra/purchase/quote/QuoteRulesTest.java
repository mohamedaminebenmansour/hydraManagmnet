package tn.hydra.purchase.quote;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** DV3 to DV9, DV12 (docs/modules/purchase/devis.md), without a server. Invented figures. */
class QuoteRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 24);

    private static BigDecimal n(String s) { return s == null ? null : new BigDecimal(s); }

    private static QuoteRules.Amounts line(String qty, String price, String discount, String printed) { return new QuoteRules.Amounts(n(qty), n(price), n(discount), n(printed)); }

    @Test
    void theTotal_followsBothDiscounts_andIsUnknownWhileAPriceIsMissing() {
        assertThat(QuoteRules.lineTotal(n("3"), n("33.333"), n("10"))).isEqualByComparingTo("89.999");
        assertThat(QuoteRules.total(List.of(line("10", "100", "15", null), line("1", "50", null, null)), n("2"))).isEqualByComparingTo("882");
        assertThat(QuoteRules.total(List.of(line("10", "100", null, null), line("1", null, null, null)), null)).isNull();
    }

    @Test
    void aLineThatDoesNotFallRight_isAGap_butARoundedUnitPriceIsNot() {
        assertThat(QuoteRules.gaps(List.of(line("24", "11.828", null, "283.860")), null, null, n("283.860"))).isEmpty();     // the supplier multiplied 11.8275
        assertThat(QuoteRules.gaps(List.of(line("21", "2.130", null, "468.600")), null, null, null)).singleElement()
                .satisfies(g -> { assertThat(g.line()).isEqualTo(1); assertThat(g.calculated()).isEqualByComparingTo("44.730"); });
    }

    @Test
    void thePrintedTotal_mayHoldTheTransportOrNot() {
        List<QuoteRules.Amounts> lines = List.of(line("10", "100", null, null));
        assertThat(QuoteRules.gaps(lines, null, n("60"), n("1000"))).isEmpty();
        assertThat(QuoteRules.gaps(lines, null, n("60"), n("1060"))).isEmpty();
        assertThat(QuoteRules.gaps(lines, null, n("60"), n("1100"))).hasSize(1);
    }

    @Test
    void aBarOf6m_isComparedByTheMetre() {
        assertThat(QuoteRules.ourPrice(n("60"), null, null, n("6"))).isEqualByComparingTo("10");
        assertThat(QuoteRules.cost(n("1000"), n("10"), null, null, n("6"))).isEqualByComparingTo("1666.667");              // never 1 000 × 1,667
        assertThat(QuoteRules.unitKey(" M³ ")).isEqualTo(QuoteRules.unitKey("m3")).isNotEqualTo(QuoteRules.unitKey("ml"));
    }

    @Test
    void theExampleOfTheSpecification() {
        Comparison.Need pipe = need("Conduite", "1000"), valve = need("Vanne", "1");
        Comparison.Result r = Comparison.of(List.of(pipe, valve), List.of(offer("FRN-A", "600", null, null, l(pipe, "10"), l(valve, "500")), offer("FRN-B", "0", null, null, l(pipe, "12"), l(valve, "400"))), null, TODAY);
        assertThat(r.columns()).extracting(Comparison.Column::supplier).containsExactly("FRN-A", "FRN-B");
        assertThat(r.columns().get(0).total()).isEqualByComparingTo("11100");
        assertThat(r.columns().get(0).best()).isTrue();
        assertThat(r.columns().get(1).total()).isEqualByComparingTo("12400");
        assertThat(r.columns().get(1).best()).isFalse();
        assertThat(r.split().total()).isEqualByComparingTo("11000");
        assertThat(r.split().saves()).isEqualByComparingTo("100");
        assertThat(r.split().parts()).extracting(Comparison.Part::supplier).containsExactly("FRN-A", "FRN-B");
    }

    @Test
    void anUnknownTransport_isNeverTheCheapest_andAMissingMaterialComesAfter() {
        Comparison.Need pipe = need("Conduite", "100"), valve = need("Vanne", "1");
        Comparison.Result r = Comparison.of(List.of(pipe, valve), List.of(offer("PARTIAL", "0", null, null, l(pipe, "1")), offer("UNKNOWN", null, null, null, l(pipe, "5"), l(valve, "10")),
                offer("WHOLE", "0", null, null, l(pipe, "6"), l(valve, "10"))), null, TODAY);
        assertThat(r.columns()).extracting(Comparison.Column::supplier).containsExactly("UNKNOWN", "WHOLE", "PARTIAL");
        assertThat(r.columns()).filteredOn(Comparison.Column::best).extracting(Comparison.Column::supplier).containsExactly("WHOLE");
        assertThat(r.columns().get(2).missing()).isEqualTo(1);
        assertThat(r.split().parts()).extracting(Comparison.Part::supplier).containsExactly("PARTIAL", "WHOLE");
    }

    @Test
    void expired_late_andTooSmallAQuantity_areSaid() {
        Comparison.Need pipe = need("Conduite", "100");
        Comparison.OfferLine small = new Comparison.OfferLine(pipe.itemId(), n("6"), n("10"), n("60"), null);
        Comparison.Offer o = new Comparison.Offer(UUID.randomUUID(), UUID.randomUUID(), "FRN-A", null, TODAY.minusDays(20), TODAY.minusDays(1), null, BigDecimal.ZERO, 10, 60, List.of(small));
        Comparison.Column c = Comparison.of(List.of(pipe), List.of(o), TODAY.plusDays(5), TODAY).columns().getFirst();
        assertThat(c.expired()).isTrue();
        assertThat(c.late()).isTrue();
        assertThat(c.cells().getFirst().shortOf()).isEqualByComparingTo("60");
    }

    @Test
    void aMaterialIsProposed_onlyWhenEveryNumberOfItsNameIsInTheWords() {
        List<SupplierNames.Item> items = List.of(item("Conduite PEHD DN 110"), item("Conduite PEHD DN 160"), item("Vanne DN 110"));
        assertThat(SupplierNames.propose("Tube PEHD DN110 PN10", items)).extracting(SupplierNames.Item::name).containsExactly("Conduite PEHD DN 110");
        assertThat(SupplierNames.propose("Ciment", items)).isEmpty();
    }

    @Test
    void oneReference_onTwoLengths_isTwoNames() {
        assertThat(SupplierNames.key("REF-1", "Manchette DN 100/250")).isNotEqualTo(SupplierNames.key("REF-1", "Manchette DN 100/750"));
        assertThat(SupplierNames.key("ref-1", " manchette  dn 100/250")).isEqualTo(SupplierNames.key("REF-1", "Manchette DN 100/250"));
        assertThat(SupplierNames.key(null, "PN 1.6")).isNotEqualTo(SupplierNames.key(null, "PN 16"));
    }

    private static SupplierNames.Item item(String name) { return new SupplierNames.Item(UUID.randomUUID(), name, "m"); }

    private static Comparison.Need need(String item, String quantity) { return new Comparison.Need(UUID.randomUUID(), UUID.randomUUID(), item, "U", n(quantity)); }

    private static Comparison.OfferLine l(Comparison.Need need, String price) { return new Comparison.OfferLine(need.itemId(), BigDecimal.ONE, null, n(price), null); }

    private static Comparison.Offer offer(String supplier, String transport, LocalDate until, Integer days, Comparison.OfferLine... lines) {
        return new Comparison.Offer(UUID.randomUUID(), UUID.randomUUID(), supplier, null, TODAY, until, null, n(transport), days, null, List.of(lines));
    }
}
