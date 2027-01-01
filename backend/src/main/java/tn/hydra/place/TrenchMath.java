package tn.hydra.place;

import tn.hydra.place.LineMath.Point;
import tn.hydra.place.LineMath.Span;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * T378 (docs/modules/line/quantites.md TQ1 to TQ8): the volumes of a trench from the plan. Pure: no database, no price. A depth or a diameter that the plan does not give is never invented: the metres stay,
 * the volume is null and HYDRA says what is missing and where.
 */
final class TrenchMath {

    private static final MathContext EXACT = MathContext.DECIMAL64;
    private static final BigDecimal PI = new BigDecimal("3.14159265358979"), TWO = BigDecimal.valueOf(2), THOUSAND = BigDecimal.valueOf(1000);

    private TrenchMath() {}

    /** One piece with one ground, between two cuts of the plan. digFrom, digTo: depth to dig, bed included. Null: the plan does not say it. */
    public record Piece(BigDecimal from, BigDecimal to, boolean rock, boolean accepted, boolean sand, BigDecimal digFrom, BigDecimal digTo, BigDecimal width, BigDecimal dig, BigDecimal pipe, BigDecimal sandVolume, String formula) {
        BigDecimal metres() { return to.subtract(from); }
    }

    /** Metres and volume of one thing. volume null = not known. */
    public record Sum(BigDecimal metres, BigDecimal volume) {}

    public record Result(List<Piece> pieces, Sum earth, Sum rock, Sum rockAccepted, Sum pipe, Sum sand, Sum fill, Sum left, Sum trucks, List<String> missing) {}

    static Result of(List<Point> points, List<Span> stretches, List<Span> rock, List<Span> accepted, List<Span> sandSaid, TrenchSettings.Sizes s) {
        List<Piece> pieces = new ArrayList<>();
        Set<String> missing = new LinkedHashSet<>();
        for (Span stretch : LineMath.union(stretches)) {
            TreeSet<Double> cuts = new TreeSet<>(List.of(stretch.from(), stretch.to()));
            points.forEach(p -> cuts.add(p.pk()));
            for (List<Span> all : List.of(rock, accepted, sandSaid)) all.forEach(x -> { cuts.add(x.from()); cuts.add(x.to()); });
            List<Double> at = cuts.stream().filter(c -> c >= stretch.from() && c <= stretch.to()).toList();
            for (int i = 1; i < at.size(); i++) {
                if (at.get(i) - at.get(i - 1) < 0.005) continue;
                Span piece = new Span(at.get(i - 1), at.get(i));
                pieces.add(piece(points, piece, in(rock, piece), in(accepted, piece), in(sandSaid, piece), s, missing));
            }
        }
        Sum earth = sum(pieces.stream().filter(p -> !p.rock()).toList(), Piece::dig), hard = sum(pieces.stream().filter(Piece::rock).toList(), Piece::dig);
        Sum pipe = sum(pieces, Piece::pipe), sand = sum(pieces.stream().filter(Piece::sand).toList(), Piece::sandVolume);
        boolean known = earth.volume() != null && hard.volume() != null && pipe.volume() != null && sand.volume() != null;
        BigDecimal left = known ? pipe.volume().add(sand.volume()) : null, dug = known ? earth.volume().add(hard.volume()) : null;
        return new Result(pieces, earth, hard, sum(pieces.stream().filter(p -> p.rock() && p.accepted()).toList(), Piece::dig), pipe, sand, new Sum(pipe.metres(), known ? dug.subtract(left) : null), new Sum(pipe.metres(), left),
                new Sum(pipe.metres(), known ? left.multiply(s.swelling(), EXACT) : null), List.copyOf(missing));
    }

    private static Piece piece(List<Point> points, Span at, boolean rock, boolean accepted, boolean said, TrenchSettings.Sizes s, Set<String> missing) {
        boolean sand = "ALL".equals(s.sandWhere()) || said || "ROCK".equals(s.sandWhere()) && rock;
        BigDecimal from = metres(at.from()), to = metres(at.to()), length = to.subtract(from);
        Point a = null, b = null;
        for (int i = 1; i < points.size(); i++) if (points.get(i - 1).pk() <= at.from() + 0.005 && points.get(i).pk() >= at.to() - 0.005) { a = points.get(i - 1); b = points.get(i); break; }
        BigDecimal ha = depth(a), hb = depth(b), de = a == null ? null : a.diameter() != null ? mm(a.diameter()) : b.diameter() == null ? null : mm(b.diameter());
        if (a == null) missing.add("la ligne n'a pas de point ici");
        if (a != null && (ha == null || hb == null)) missing.add("la profondeur entre " + a.label() + " et " + b.label());
        if (a != null && de == null) missing.add("le diamètre entre " + a.label() + " et " + b.label());
        if (ha == null || hb == null || de == null) return new Piece(from, to, rock, accepted, sand, null, null, null, null, null, null, null);
        BigDecimal span = metres(b.pk()).subtract(metres(a.pk())), bed = "ALL".equals(s.bedWhere()) || rock ? s.bed() : BigDecimal.ZERO;
        BigDecimal d1 = between(ha, hb, from.subtract(metres(a.pk())), span).add(bed), d2 = between(ha, hb, to.subtract(metres(a.pk())), span).add(bed);
        BigDecimal width = s.widthMin().max(de.add(s.sideSpace().multiply(TWO)));
        BigDecimal dig = section(width, d1, s.slope()).add(section(width, d2, s.slope())).divide(TWO, EXACT).multiply(length, EXACT);
        BigDecimal round = PI.multiply(de, EXACT).multiply(de, EXACT).divide(BigDecimal.valueOf(4), EXACT), pipe = round.multiply(length, EXACT);
        BigDecimal high = s.bed().add(de).add(s.cover()).min(d1.min(d2));                                                         // never more sand than the trench is deep
        BigDecimal sandVolume = sand ? width.multiply(high, EXACT).subtract(round).multiply(length, EXACT).max(BigDecimal.ZERO) : BigDecimal.ZERO;
        return new Piece(from, to, rock, accepted, sand, d1, d2, width, dig, pipe, sandVolume, formula(width, d1, d2, s.slope(), length, dig));
    }

    /** « 0,60 × (1,40 + 1,57) / 2 × 40 = 35,60 m³ », with the two triangles when the sides are open. */
    private static String formula(BigDecimal width, BigDecimal d1, BigDecimal d2, BigDecimal slope, BigDecimal length, BigDecimal dig) {
        if (slope.signum() == 0) return say(width, 2) + " × (" + say(d1, 3) + " + " + say(d2, 3) + ") / 2 × " + say(length, 2) + " = " + say(dig, 2) + " m³";
        return "((" + one(width, d1, slope) + ") + (" + one(width, d2, slope) + ")) / 2 × " + say(length, 2) + " = " + say(dig, 2) + " m³";
    }

    private static String one(BigDecimal width, BigDecimal d, BigDecimal slope) { return say(width, 2) + " × " + say(d, 3) + " + " + say(slope, 2) + " × " + say(d, 3) + "²"; }

    static String say(BigDecimal v, int digits) {
        BigDecimal r = v.setScale(digits, RoundingMode.HALF_UP);
        if (digits > 2 && r.stripTrailingZeros().scale() <= 2) r = r.setScale(2, RoundingMode.HALF_UP);
        return r.toPlainString().replace('.', ',');
    }

    private static BigDecimal section(BigDecimal width, BigDecimal depth, BigDecimal slope) { return width.multiply(depth, EXACT).add(slope.multiply(depth, EXACT).multiply(depth, EXACT)); }

    private static BigDecimal between(BigDecimal a, BigDecimal b, BigDecimal at, BigDecimal span) { return span.signum() == 0 ? a : a.add(b.subtract(a).multiply(at, EXACT).divide(span, EXACT)); }

    /** Ground to the bottom of the pipe: what the plan writes, else the difference of its two levels. */
    static BigDecimal depth(Point p) {
        if (p == null) return null;
        if (p.depth() != null) return p.depth() > 0 ? exact(p.depth()) : null;
        BigDecimal d = p.ground() == null || p.pipe() == null ? null : exact(p.ground()).subtract(exact(p.pipe()));
        return d == null || d.signum() <= 0 ? null : d;                                   // a pipe above the ground has no trench
    }

    private static boolean in(List<Span> all, Span piece) { return LineMath.common(all, piece) > (piece.to() - piece.from()) / 2; }

    private static Sum sum(List<Piece> all, java.util.function.Function<Piece, BigDecimal> what) {
        BigDecimal metres = all.stream().map(Piece::metres).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (all.stream().anyMatch(p -> what.apply(p) == null)) return new Sum(metres, null);
        return new Sum(metres, all.stream().map(what).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private static BigDecimal mm(double diameter) { return exact(diameter).divide(THOUSAND, EXACT); }

    private static BigDecimal exact(double v) { return BigDecimal.valueOf(v); }

    private static BigDecimal metres(double pk) { return LineMath.round(pk); }
}
