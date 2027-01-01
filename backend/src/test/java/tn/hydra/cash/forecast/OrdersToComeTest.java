package tn.hydra.cash.forecast;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** PV12: the day and the amount of a signed order without an invoice. */
class OrdersToComeTest {

    private final LocalDate today = LocalDate.of(2026, 1, 20);

    @Test
    void theDay_isTheDelivery_thenTheDelayOfTheSupplier() {
        assertThat(OrdersToCome.payDay(null, null, false, today)).isEqualTo("2026-02-19");
        assertThat(OrdersToCome.payDay(LocalDate.of(2026, 1, 1), 15, true, today)).isEqualTo("2026-02-28");
        assertThat(OrdersToCome.payDay(LocalDate.of(2026, 2, 1), 0, false, today)).isEqualTo("2026-02-01");
    }

    @Test
    void theAmount_hasItsTva_lessWhatWasPaidAhead() {
        assertThat(OrdersToCome.ttc(new BigDecimal("1000"), new BigDecimal("19"), new BigDecimal("300"))).isEqualByComparingTo("890");
        assertThat(OrdersToCome.ttc(new BigDecimal("100"), new BigDecimal("7"), new BigDecimal("300"))).isEqualByComparingTo("0");
    }
}
