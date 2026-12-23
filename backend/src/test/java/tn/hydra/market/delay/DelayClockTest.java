package tn.hydra.market.delay;

import org.junit.jupiter.api.Test;
import tn.hydra.market.delay.DelayClock.Asked;
import tn.hydra.market.delay.DelayClock.Clock;
import tn.hydra.market.delay.DelayClock.Kind;
import tn.hydra.market.delay.DelayClock.Order;
import tn.hydra.market.delay.DelayClock.State;
import tn.hydra.market.delay.DelayClock.Terms;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** T94, the examples of docs/modules/market/delai-et-arrets.md §4. */
class DelayClockTest {

    private static final LocalDate D = LocalDate.of(2026, 3, 1);

    private static Terms terms(Integer delay, boolean monthly, boolean after, LocalDate finished) {
        return new Terms(delay, monthly, after, BigDecimal.ONE, new BigDecimal("5"), new BigDecimal("100000"), finished, 30, 15);
    }

    private static Order order(Kind k, LocalDate d) { return new Order(k, d, null); }

    private static Clock on(LocalDate today, List<Order> orders, Asked... asked) {
        return DelayClock.read(terms(100, false, false, null), orders, List.of(asked), today);
    }

    /** DA1: the order of the 1st of March, 100 days: the last day is the 8th of June. */
    @Test
    void theEndOfTheContract() {
        Clock c = on(D, List.of(order(Kind.START, D)));
        assertThat(c.end()).isEqualTo(LocalDate.of(2026, 6, 8));
        assertThat(c.daysLeft()).isEqualTo(99);
        assertThat(DelayClock.read(terms(100, false, true, null), List.of(order(Kind.START, D)), List.of(), D).end()).isEqualTo(LocalDate.of(2026, 6, 9));
        assertThat(DelayClock.read(terms(3, true, false, null), List.of(order(Kind.START, D)), List.of(), D).end()).isEqualTo(LocalDate.of(2026, 5, 31));
        assertThat(DelayClock.read(terms(1, true, false, null), List.of(order(Kind.START, LocalDate.of(2026, 1, 31))), List.of(), D).end()).isEqualTo(LocalDate.of(2026, 2, 27));
    }

    @Test
    void nothingIsGuessedWithoutAPaper() {
        assertThat(DelayClock.read(terms(null, false, false, null), List.of(order(Kind.START, D)), List.of(), D).state()).isEqualTo(State.NO_DELAY);
        Clock c = on(D, List.of());
        assertThat(c.state()).isEqualTo(State.NOT_STARTED);
        assertThat(c.end()).isNull();
    }

    /** DA3, DA4: ten days stopped by an order give ten days; a stop only asked gives a hope, never an end. */
    @Test
    void onlyAnOrderMovesTheEnd() {
        List<Order> stopped = List.of(order(Kind.START, D), order(Kind.STOP, D.plusDays(10)), order(Kind.RESTART, D.plusDays(20)));
        Clock c = on(D.plusDays(30), stopped);
        assertThat(c.stoppedDays()).isEqualTo(10);
        assertThat(c.end()).isEqualTo(LocalDate.of(2026, 6, 18));

        Clock open = on(D.plusDays(12), stopped.subList(0, 2));
        assertThat(open.state()).isEqualTo(State.STOPPED);
        assertThat(open.stoppedDays()).isEqualTo(3);                                              // days 10, 11 and 12
        assertThat(open.daysLeft()).isEqualTo(on(D.plusDays(9), stopped.subList(0, 1)).daysLeft());  // the time left does not move

        Clock asked = on(D.plusDays(30), stopped, new Asked(D.plusDays(18), D.plusDays(22)));      // two days are already given
        assertThat(asked.end()).isEqualTo(c.end());
        assertThat(asked.hoped()).isEqualTo(c.end().plusDays(3));
        assertThat(on(D.plusDays(30), stopped, new Asked(D.plusDays(12), D.plusDays(13))).hoped()).isNull();
        assertThat(on(D.plusDays(30), stopped.subList(0, 1), new Asked(D.plusDays(1), D.plusDays(4)), new Asked(D.plusDays(3), D.plusDays(6))).hoped()).isEqualTo(LocalDate.of(2026, 6, 14)); // no day twice
    }

    @Test
    void anExtensionAndAnOrderToCome() {
        assertThat(on(D, List.of(order(Kind.START, D), new Order(Kind.EXTENSION, D, 30))).end()).isEqualTo(LocalDate.of(2026, 7, 8));
        Clock c = on(D.plusDays(5), List.of(order(Kind.START, D), order(Kind.STOP, D.plusDays(9))));
        assertThat(c.state()).isEqualTo(State.RUNNING);
        assertThat(c.stoppedDays()).isZero();
    }

    /** DA5: 100 000 at 1 per thousand is 100 a day, at most 5 %, so 5 000 after 50 days. */
    @Test
    void thePenalty() {
        List<Order> start = List.of(order(Kind.START, D));
        LocalDate end = LocalDate.of(2026, 6, 8);
        assertThat(on(end, start).penalty()).isEqualByComparingTo("0");
        assertThat(on(end, start).daysLeft()).isZero();
        assertThat(on(end.plusDays(1), start).penalty()).isEqualByComparingTo("100");
        assertThat(on(end.plusDays(1), start).state()).isEqualTo(State.LATE);
        assertThat(on(end.plusDays(1), start).capOn()).isEqualTo(end.plusDays(50));
        assertThat(on(end.plusDays(49), start).state()).isEqualTo(State.LATE);
        assertThat(on(end.plusDays(50), start).penalty()).isEqualByComparingTo("5000");
        assertThat(on(end.plusDays(50), start).state()).isEqualTo(State.CAPPED);
        assertThat(on(end.plusDays(90), start).penalty()).isEqualByComparingTo("5000");
        Terms noAmount = new Terms(100, false, false, BigDecimal.ONE, BigDecimal.ZERO, null, null, 30, 15);
        assertThat(DelayClock.read(noAmount, start, List.of(), end.plusDays(3)).penalty()).isNull();
        assertThat(DelayClock.read(noAmount, start, List.of(), end.plusDays(3)).capOn()).isNull();
    }

    @Test
    void alertsAndTheEndOfTheWork() {
        List<Order> start = List.of(order(Kind.START, D));
        LocalDate end = LocalDate.of(2026, 6, 8);
        assertThat(on(end.minusDays(31), start).state()).isEqualTo(State.RUNNING);
        assertThat(on(end.minusDays(30), start).state()).isEqualTo(State.SOON);
        assertThat(on(end.minusDays(15), start).state()).isEqualTo(State.URGENT);
        Clock done = DelayClock.read(terms(100, false, false, end.plusDays(2)), start, List.of(), end.plusDays(40));
        assertThat(done.state()).isEqualTo(State.FINISHED);
        assertThat(done.lateDays()).isEqualTo(2);
        assertThat(done.penalty()).isEqualByComparingTo("200");
    }

    /** DA2. */
    @Test
    void aSeriesOfPapersMakesSense() {
        assertThat(DelayClock.problem(List.of(order(Kind.START, D), order(Kind.STOP, D), order(Kind.RESTART, D.plusDays(1)), order(Kind.STOP, D.plusDays(1))))).isNull();
        assertThat(DelayClock.problem(List.of(order(Kind.STOP, D)))).contains("commencement");
        assertThat(DelayClock.problem(List.of(order(Kind.START, D), order(Kind.RESTART, D)))).contains("reprise");
        assertThat(DelayClock.problem(List.of(order(Kind.START, D), order(Kind.STOP, D), order(Kind.STOP, D.plusDays(1))))).contains("déjà arrêtés");
        assertThat(DelayClock.problem(List.of(order(Kind.START, D), order(Kind.START, D)))).contains("déjà un ordre");
    }
}
