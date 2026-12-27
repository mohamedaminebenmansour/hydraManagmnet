package tn.hydra.place;

import org.junit.jupiter.api.Test;
import tn.hydra.place.LineMath.Point;
import tn.hydra.place.LineMath.Span;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The arithmetic of T265, T266 and T271, without a database. Invented numbers only. */
class LineOrderTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);
    private static final SpecialPlaces.Limits LIMITS = new SpecialPlaces.Limits(7, 200);

    private static Lines.Part part(double from, double to, int daysAgo, String why) {
        return new Lines.Part(null, "SEEN", BigDecimal.valueOf(from), BigDecimal.valueOf(to), TODAY.minusDays(daysAgo), null, null, false, false, false, why);
    }

    @Test
    void whatNobodySaid_isWhatIsLeft_whenTheRestIsTakenOut() {
        assertThat(LineMath.minus(new Span(0, 100), List.of(new Span(20, 40), new Span(30, 60)))).containsExactly(new Span(0, 20), new Span(60, 100));
        assertThat(LineMath.minus(new Span(20, 50), List.of(new Span(0, 60)))).isEmpty();
        assertThat(LineMath.minus(new Span(0, 10), List.of(new Span(20, 30)))).containsExactly(new Span(0, 10));
        assertThat(LineMath.minus(new Span(0, 10), List.of(new Span(0, 9.95)))).as("five centimetres are noise").isEmpty();
    }

    @Test
    void aHole_isBetweenTwoParts_neverBeforeTheFirst() {
        assertThat(LineMath.holes(List.of(new Span(100, 150)))).as("the work may start at the low end").isEmpty();
        assertThat(LineMath.holes(List.of(new Span(100, 150), new Span(150.4, 160), new Span(0, 60)))).containsExactly(new Span(60, 100));
        List<Lines.Hole> h = Lines.holes(List.of(part(0, 60, 9, null), part(100, 150, 4, "Rocher"), part(150, 200, 1, "Autre")));
        assertThat(h).hasSize(1);
        assertThat(h.getFirst().since()).as("a hole exists when its second side is said").isEqualTo(TODAY.minusDays(4));
        assertThat(h.getFirst().why()).isEqualTo("Rocher");
    }

    @Test
    void theWarning_isTheDistance_dividedByTheMetresOfADayOfWork() {
        List<Lines.Part> dug = List.of(part(0, 100, 30, null), part(100, 150, 3, null), part(150, 200, 1, null));
        SpecialPlaces.Arrival near = SpecialPlaces.arrival(dug, new Span(400, 420), LIMITS, TODAY);
        assertThat(near.perDay()).as("100 m in two days of work").isEqualTo(50);
        assertThat(near.days()).isEqualTo(4);
        assertThat(near.state()).isEqualTo("SOON");
        assertThat(SpecialPlaces.arrival(dug, new Span(900, 900), LIMITS, TODAY).state()).isEqualTo("FAR");
        assertThat(SpecialPlaces.arrival(dug, new Span(190, 210), LIMITS, TODAY).state()).isEqualTo("THERE");
        assertThat(SpecialPlaces.arrival(List.of(), new Span(10, 20), LIMITS, TODAY).state()).as("nobody has started").isEqualTo("FAR");
        List<Lines.Part> once = List.of(part(0, 100, 1, null));
        assertThat(SpecialPlaces.arrival(once, new Span(250, 260), LIMITS, TODAY)).as("one day is not a speed: the metres speak").isEqualTo(new SpecialPlaces.Arrival("SOON", 150L, null, null));
        assertThat(SpecialPlaces.arrival(once, new Span(350, 360), LIMITS, TODAY).state()).isEqualTo("FAR");
        assertThat(SpecialPlaces.arrival(List.of(part(300, 400, 2, null), part(400, 500, 1, null)), new Span(100, 200), LIMITS, TODAY).metres()).as("the work may come from the other side").isEqualTo(100);
    }

    @Test
    void aDistance_hasAPosition_whenThePointsAroundItHaveOne() {
        List<Point> line = List.of(new Point("P1", 0, 36.0, 10.0), new Point("P2", 100, 36.001, 10.002), new Point("P3", 200, null, null));
        assertThat(LineMath.at(line, 50)[0]).isCloseTo(36.0005, within(1e-9));
        assertThat(LineMath.at(line, 100)[1]).isCloseTo(10.002, within(1e-9));
        assertThat(LineMath.at(line, 150)).isNull();
        assertThat(Lines.stretch(line, 30, 100)).isEqualTo("de P1 + 30 m à P2");
        assertThat(Lines.stretch(line, 100, 100)).isEqualTo("à P2");
    }
}
