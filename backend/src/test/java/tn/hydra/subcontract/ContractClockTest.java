package tn.hydra.subcontract;

import org.junit.jupiter.api.Test;
import tn.hydra.subcontract.ContractClock.Clock;
import tn.hydra.subcontract.ContractClock.Cost;
import tn.hydra.subcontract.ContractClock.Level;
import tn.hydra.subcontract.ContractClock.Range;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** T177 (contrat-faits.md CF9, CF10): the days of a contract and the price of a late one. Exact to the day and to the millime. */
class ContractClockTest {

    private static final LocalDate MARCH_1 = LocalDate.of(2026, 3, 1);
    private static final BigDecimal CONTRACT = new BigDecimal("100000"), TEN = BigDecimal.TEN;
    private static final List<Level> LEVELS = List.of(new Level(10, new BigDecimal("2")), new Level(20, new BigDecimal("4")));

    @Test
    void theFirstDayCounts() {
        Clock c = ContractClock.read(MARCH_1, 40, List.of(), null, LocalDate.of(2026, 4, 9));
        assertThat(c.end()).isEqualTo(LocalDate.of(2026, 4, 9));
        assertThat(List.of(c.left(), c.late())).containsExactly(0L, 0L);
        assertThat(ContractClock.read(MARCH_1, 40, List.of(), null, LocalDate.of(2026, 4, 10)).late()).isEqualTo(1);
        assertThat(ContractClock.read(MARCH_1, 1, List.of(), null, MARCH_1).end()).isEqualTo(MARCH_1);
    }

    /** Two reasons for the same day count once; a day before the start counts for nothing. */
    @Test
    void addedDays_countOnce() {
        List<Range> r = List.of(new Range(LocalDate.of(2026, 3, 16), LocalDate.of(2026, 3, 19)), new Range(LocalDate.of(2026, 3, 18), LocalDate.of(2026, 3, 20)),
                new Range(LocalDate.of(2026, 2, 27), LocalDate.of(2026, 2, 28)));
        Clock c = ContractClock.read(MARCH_1, 40, r, null, LocalDate.of(2026, 4, 1));
        assertThat(c.added()).isEqualTo(5);
        assertThat(c.end()).isEqualTo(LocalDate.of(2026, 4, 14));
        assertThat(c.firstEnd()).isEqualTo(LocalDate.of(2026, 4, 9));
        assertThat(c.left()).isEqualTo(13);
    }

    /** The study §6: he ends on 18 April. With 4 days on us he is 5 days late, not 9. */
    @Test
    void theExampleOfTheStudy() {
        LocalDate done = LocalDate.of(2026, 4, 18), later = LocalDate.of(2026, 6, 1);
        assertThat(ContractClock.read(MARCH_1, 40, List.of(), done, later).late()).isEqualTo(9);
        Clock c = ContractClock.read(MARCH_1, 40, List.of(new Range(LocalDate.of(2026, 3, 16), LocalDate.of(2026, 3, 19))), done, later);
        assertThat(c.end()).isEqualTo(LocalDate.of(2026, 4, 13));
        assertThat(c.late()).isEqualTo(5);
        assertThat(c.finished()).isTrue();
        Cost cost = ContractClock.cost("LEVELS", null, LEVELS, null, c.late(), CONTRACT, TEN);
        assertThat(cost.amount()).isZero();
        assertThat(cost.words()).contains("5 jours de retard, moins que le premier palier (10 jours)");
    }

    @Test
    void levels_areAPartOfTheGuarantee() {
        assertThat(ContractClock.cost("LEVELS", null, LEVELS, null, 10, CONTRACT, TEN).amount()).isEqualByComparingTo("200");
        assertThat(ContractClock.cost("LEVELS", null, LEVELS, null, 19, CONTRACT, TEN).amount()).isEqualByComparingTo("200");
        assertThat(ContractClock.cost("LEVELS", null, LEVELS, null, 20, CONTRACT, TEN).amount()).isEqualByComparingTo("400");
        Cost none = ContractClock.cost("LEVELS", null, LEVELS, null, 20, CONTRACT, BigDecimal.ZERO);
        assertThat(none.amount()).as("never a 0 that nobody explained").isNull();
        assertThat(none.words()).contains("pas de garantie");
        assertThat(ContractClock.levels(ContractClock.write(List.of(new Level(5, new BigDecimal("1.50")), new Level(12, TEN))))).containsExactly(new Level(5, new BigDecimal("1.5")), new Level(12, TEN));
    }

    @Test
    void perDay_andItsCap() {
        assertThat(ContractClock.cost("DAY_AMOUNT", new BigDecimal("33.333"), List.of(), null, 7, CONTRACT, TEN).amount()).isEqualByComparingTo("233.331");
        assertThat(ContractClock.cost("DAY_RATE", BigDecimal.ONE, List.of(), null, 12, new BigDecimal("98765.432"), TEN).amount()).isEqualByComparingTo("1185.185");
        Cost most = ContractClock.cost("DAY_RATE", TEN, List.of(), new BigDecimal("5"), 12, CONTRACT, TEN);
        assertThat(most.amount()).isEqualByComparingTo("5000");
        assertThat(most.words()).contains("limité à 5 % du contrat");
        assertThat(ContractClock.cost("DAY_AMOUNT", TEN, List.of(), null, 0, CONTRACT, TEN).amount()).isZero();
    }
}
