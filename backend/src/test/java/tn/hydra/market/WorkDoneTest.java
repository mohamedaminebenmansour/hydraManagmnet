package tn.hydra.market;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T86 (MK11): the billed quantities of one article, each at the price of its day. Pure calculation. */
class WorkDoneTest {

    private static final UUID OLD = UUID.randomUUID(), NEW = UUID.randomUUID();

    @Test
    void aNewPriceCountsForWhatFollows() {
        List<WorkDone.Part> done = add(add(List.of(), OLD, "20", "600"), NEW, "25", "100");
        assertThat(WorkDone.quantity(done)).isEqualByComparingTo("700");
        assertThat(WorkDone.amount(done)).isEqualByComparingTo("14500");
        assertThat(done).hasSize(2);
    }

    @Test
    void theSamePrice_isOnePart() {
        List<WorkDone.Part> done = add(add(List.of(), OLD, "20", "600"), NEW, "20.000", "100");
        assertThat(done).hasSize(1);
        assertThat(WorkDone.amount(done)).isEqualByComparingTo("14000");
    }

    /** A correction takes back the latest work first: 150 less = 100 at 25, then 50 at 20. */
    @Test
    void aCorrection_takesBackTheLatestWorkFirst() {
        List<WorkDone.Part> done = add(add(add(List.of(), OLD, "20", "600"), NEW, "25", "100"), NEW, "25", "-150");
        assertThat(done).hasSize(1);
        assertThat(WorkDone.quantity(done)).isEqualByComparingTo("550");
        assertThat(WorkDone.amount(done)).isEqualByComparingTo("11000");
    }

    @Test
    void belowZero_staysNegative_soThatItIsRefused() {
        assertThat(WorkDone.quantity(add(add(List.of(), OLD, "20", "10"), NEW, "25", "-15"))).isEqualByComparingTo("-5");
        assertThat(WorkDone.amount(List.of())).isEqualByComparingTo("0");
    }

    private static List<WorkDone.Part> add(List<WorkDone.Part> parts, UUID line, String price, String quantity) {
        return WorkDone.add(parts, line, new BigDecimal(price), new BigDecimal(quantity));
    }
}
