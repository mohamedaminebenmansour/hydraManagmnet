package tn.hydra.cash.bank;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/** D154: which operations already entered make the amount of a bank line. No database. */
class BankGroupFinderTest {

    @Test
    void theSmallestGroupFirst_thenTheOrderGiven() {
        assertThat(BankGroupFinder.pick(new long[] {300, 200, 500}, 500)).containsExactly(2);
        assertThat(BankGroupFinder.pick(new long[] {300, 200, 200}, 500)).containsExactly(0, 1);
        assertThat(BankGroupFinder.pick(new long[] {100, 250, 150, 90}, 500)).containsExactly(0, 1, 2);
    }

    @Test
    void nothingWhenTheSumIsNotExact_orNeedsMoreThanSix() {
        assertThat(BankGroupFinder.pick(new long[] {300, 199}, 500)).isEmpty();
        assertThat(BankGroupFinder.pick(new long[] {}, 500)).isEmpty();
        assertThat(BankGroupFinder.pick(new long[] {1, 1, 1, 1, 1, 1, 1}, 7)).isEmpty();
        assertThat(BankGroupFinder.pick(new long[] {1, 1, 1, 1, 1, 1, 1}, 6)).hasSize(6);
    }

    @Test
    void manySimilarAmounts_neverBlockTheScreen() {
        long[] same = new long[40];
        Arrays.setAll(same, i -> 1_000_003L + 2L * i);
        long start = System.nanoTime();
        assertThat(BankGroupFinder.pick(same, 4_000_001L)).isEmpty();
        assertThat(System.nanoTime() - start).isLessThan(5_000_000_000L);
    }
}
