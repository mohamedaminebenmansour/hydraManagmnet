package tn.hydra.place;

import org.junit.jupiter.api.Test;
import tn.hydra.exception.BadRequestException;
import tn.hydra.place.LineMath.Point;
import tn.hydra.place.LineMath.Span;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** The arithmetic of T252, T253 and T255, without a database. Invented numbers only. */
class PlaceMathTest {

    @Test
    void theSameMetres_saidTwice_areCountedOnce() {
        List<Span> before = List.of(new Span(0, 48), new Span(100, 120));
        assertThat(LineMath.length(List.of(new Span(0, 48), new Span(30, 60), new Span(10, 20)))).isEqualTo(60);
        assertThat(LineMath.added(before, List.of(new Span(40, 110)))).isEqualTo(52);
        assertThat(LineMath.added(before, List.of(new Span(5, 20)))).isZero();
        assertThat(LineMath.common(before, new Span(40, 105))).isEqualTo(13);
    }

    @Test
    void aPosition_isPutOnTheLine_alongIt_notInAStraightLine() {
        double metre = 1 / 111_194.9;                                                     // degrees of latitude in one metre
        List<Point> bend = List.of(new Point("P1", 0, 36.0, 10.0), new Point("P2", 100, 36.0 + 100 * metre, 10.0), new Point("P3", 200, 36.0 + 100 * metre, 10.0 + 100 * metre / Math.cos(Math.toRadians(36))));
        LineMath.Near n = LineMath.near(bend, 36.0 + 105 * metre, 10.0 + 50 * metre / Math.cos(Math.toRadians(36)));
        assertThat(n.pk()).isCloseTo(150, within(0.5));
        assertThat(n.away()).isCloseTo(5, within(0.2));
        assertThat(LineMath.near(List.of(new Point("A", 0, null, null), new Point("B", 10, null, null)), 36, 10)).as("no positions, no proposal").isNull();
    }

    @Test
    void pointsFromExcel_wrongRowsAreSaid_nothingIsGuessed() {
        PointsText.Read good = PointsText.read("Point\tDistance\tLat\tLong\nP1\t0\t36,80\t10,18\nP2\t0+048,5\t36.8004\t10,18\n\nP3\t1 250\n");
        assertThat(good.problems()).isEmpty();
        assertThat(good.points()).extracting(Point::pk).containsExactly(0.0, 48.5, 1250.0);
        PointsText.Read bad = PointsText.read("P1;0\nP1;10\nP2;x\nP3;5;36,8\nP4;0\nP5;20;545123;4012345");
        assertThat(bad.problems()).hasSize(5).anyMatch(p -> p.startsWith("Ligne 2 : le point « P1 »")).anyMatch(p -> p.contains("n'est pas un nombre")).anyMatch(p -> p.contains("coordonnées nationales"));
        PointsText.Read placed = PointsText.read("A;;36.0;10.0\nB;;36.001;10.0");
        assertThat(placed.calculated()).isTrue();
        assertThat(placed.points().getLast().pk()).isCloseTo(111.2, within(0.1));
        assertThat(PointsText.read("P1;0").problems()).isNotEmpty();
    }

    @Test
    void aRoundReservoir_isCut_andItsQuantitiesAddUp() {
        List<PieceModel.Piece> p = PieceModel.cut(new PieceModel.Ask("ROUND", 10.0, null, 4.0, 0.3, 0.4, 0.2, 6, 2, 100.0));
        assertThat(p).hasSize(1 + 12 + 1);
        double wall = p.stream().filter(x -> x.kind().equals("WALL")).mapToDouble(x -> x.concreteM3().doubleValue()).sum();
        assertThat(wall).as("ring × height").isCloseTo(Math.PI * (10.6 * 10.6 - 100) / 4 * 4, within(0.01));
        assertThat(p.getFirst().steelKg().doubleValue()).isCloseTo(p.getFirst().concreteM3().doubleValue() * 100, within(0.1));
        assertThat(p).extracting(PieceModel.Piece::level).startsWith(0, 1).endsWith(3);
        assertThat(PieceModel.cut(new PieceModel.Ask("SQUARE", 4.0, 3.0, 2.0, 0.2, 0.3, null, 1, 1, null))).extracting(PieceModel.Piece::label).containsExactly("Radier", "Voile");
        assertThatThrownBy(() -> PieceModel.cut(new PieceModel.Ask("ROUND", 10.0, null, null, 0.3, 0.4, null, 6, 1, null))).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> PieceModel.cut(new PieceModel.Ask("ROUND", 10.0, null, 4.0, 0.3, 0.4, null, 24, 8, null))).isInstanceOf(BadRequestException.class);
    }
}
