package tn.hydra.check;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** DOUBLE_PAY without a database: which deliveries and payments are compared together. Invented figures. */
class DeliveryGroupsTest {

    private final UUID supplier = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final LocalDate day = LocalDate.of(2026, 12, 12);

    /** Example of the spec §7: one delivery of 800, paid 800 then 350. */
    @Test
    void theExampleOfTheSpec_toTheMillime() {
        DeliveryGroups.Group g = DeliveryGroups.of(List.of(part(supplier, "800.000", "45"), part(supplier, "350.000", "45")),
                List.of(invoice(supplier, "45", "800.000"))).getFirst();
        assertThat(g.billed()).isEqualByComparingTo("800");
        assertThat(g.paid()).isEqualByComparingTo("1150");
        assertThat(Check.state(g.billed(), g.paid())).isEqualTo(Check.GAP);
        assertThat(Check.gap(g.billed(), g.paid())).isEqualByComparingTo("350.000");
    }

    /** One payment for two deliveries: counting it whole on each would invent a double. */
    @Test
    void onePaymentForTwoDeliveries_isNotADouble() {
        List<DeliveryGroups.Group> all = DeliveryGroups.of(List.of(part(supplier, "900", "45", "46")),
                List.of(invoice(supplier, "45", "400"), invoice(supplier, "46", "500")));
        assertThat(all).hasSize(1);
        assertThat(all.getFirst().deliveries()).containsExactly("BL 45", "BL 46");
        assertThat(Check.state(all.getFirst().billed(), all.getFirst().paid())).isEqualTo(Check.OK);
    }

    /** 45-46, 46-47, then 47-48 seen last: one chain, whatever the order of the payments. */
    @Test
    void paymentsThatTouchEachOther_areOneGroup() {
        assertThat(DeliveryGroups.of(List.of(part(supplier, "1", "45", "46"), part(supplier, "1", "47", "48"), part(supplier, "1", "46", "47")), List.of()))
                .singleElement().satisfies(g -> {
                    assertThat(g.deliveries()).hasSize(4);
                    assertThat(g.key()).isEqualTo(supplier + ":45");
                });
    }

    @Test
    void aDeliveryWithoutInvoice_isNoProof_notZero() {
        DeliveryGroups.Group g = DeliveryGroups.of(List.of(part(supplier, "900", "45", "46")), List.of(invoice(supplier, "45", "400"))).getFirst();
        assertThat(g.billed()).isNull();
        assertThat(Check.state(g.billed(), g.paid())).isEqualTo(Check.NO_PROOF);
        assertThat(Check.gap(g.billed(), g.paid())).isNull();
    }

    @Test
    void theSameNumberAtAnotherSupplier_isAnotherDelivery() {
        List<DeliveryGroups.Group> all = DeliveryGroups.of(List.of(part(supplier, "800", "45"), part(other, "800", "45")), List.of(invoice(supplier, "45", "800")));
        assertThat(all).hasSize(2);
        assertThat(all).filteredOn(g -> g.partyId().equals(other)).singleElement().satisfies(g -> assertThat(g.billed()).isNull());
    }

    private DeliveryGroups.Part part(UUID party, String amount, String... keys) {
        return new DeliveryGroups.Part(UUID.randomUUID(), "OP-1", day, true, new BigDecimal(amount), party, "FRN-1", null, null,
                List.of(keys).stream().map(k -> "BL " + k).toList(), List.of(keys), null);
    }

    private DeliveryGroups.Invoice invoice(UUID party, String key, String net) {
        return new DeliveryGroups.Invoice(UUID.randomUUID(), "FA-" + key, day, new BigDecimal(net), party, key);
    }
}
