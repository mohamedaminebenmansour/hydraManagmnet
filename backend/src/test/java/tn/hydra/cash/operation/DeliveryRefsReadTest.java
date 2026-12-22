package tn.hydra.cash.operation;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** BL1: how the typed numbers are separated. No database. */
class DeliveryRefsReadTest {

    @Test
    void severalNumbers_areSeparated_andTheSameOneCountsOnce() {
        assertThat(DeliveryRefs.read(" BL 12/2026,  BL   13 ;BL 13\n14,, ")).containsExactly("BL 12/2026", "BL 13", "14");
        assertThat(DeliveryRefs.read(null)).isEmpty();
        assertThat(DeliveryRefs.read(" , ")).isEmpty();
    }

    @Test
    void whatIsNotANumber_isRefused() {
        assertThatThrownBy(() -> DeliveryRefs.read("BL 1, ---")).hasMessageContaining("illisible");
        assertThatThrownBy(() -> DeliveryRefs.read("x".repeat(41))).hasMessageContaining("illisible");
        assertThatThrownBy(() -> DeliveryRefs.read(String.join(",", java.util.stream.IntStream.rangeClosed(1, 21).mapToObj(i -> "BL" + i).toList())))
                .hasMessageContaining("20");
    }
}
