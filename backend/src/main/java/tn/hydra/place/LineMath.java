package tn.hydra.place;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The arithmetic of a line (docs/modules/place/lignes.md LI3, LI5). Pure: no database, no money, nothing learned. */
final class LineMath {

    private static final double EARTH = 6_371_000;

    private LineMath() { }

    /** A part of a line, in metres from its start. */
    record Span(double from, double to) {}

    /** ground, pipe, depth in metres and diameter in millimetres, as the plan says them (T361); absent when it does not. */
    record Point(String label, double pk, Double lat, Double lng, @JsonInclude(JsonInclude.Include.NON_NULL) Double ground, @JsonInclude(JsonInclude.Include.NON_NULL) Double pipe,
                 @JsonInclude(JsonInclude.Include.NON_NULL) Double depth, @JsonInclude(JsonInclude.Include.NON_NULL) Double diameter) {
        Point(String label, double pk, Double lat, Double lng) { this(label, pk, lat, lng, null, null, null, null); }
        boolean levelled() { return ground != null || pipe != null || depth != null || diameter != null; }
        Point withLevels(Point p) { return new Point(label, pk, lat, lng, p.ground, p.pipe, p.depth, p.diameter); }
    }

    /** pk: the place on the line that is the nearest. away: metres between the position and the line. */
    record Near(double pk, double away) {}

    /** Parts put together: the same metres said twice are counted once. */
    static List<Span> union(List<Span> spans) {
        List<Span> out = new ArrayList<>();
        for (Span s : spans.stream().sorted(Comparator.comparingDouble(Span::from)).toList()) {
            Span last = out.isEmpty() ? null : out.getLast();
            if (last == null || s.from() > last.to()) out.add(s);
            else if (s.to() > last.to()) out.set(out.size() - 1, new Span(last.from(), s.to()));
        }
        return out;
    }

    static double length(List<Span> spans) { return union(spans).stream().mapToDouble(s -> s.to() - s.from()).sum(); }

    /** What these parts add to what was already there. */
    static double added(List<Span> before, List<Span> now) {
        List<Span> all = new ArrayList<>(before);
        all.addAll(now);
        return length(all) - length(before);
    }

    static double common(List<Span> spans, Span s) {
        return union(spans).stream().mapToDouble(x -> Math.max(0, Math.min(x.to(), s.to()) - Math.max(x.from(), s.from()))).sum();
    }

    /** What is left of a part when what was already said is taken out: pieces of a decimetre are noise. */
    static List<Span> minus(Span s, List<Span> said) {
        List<Span> out = new ArrayList<>();
        double at = s.from();
        for (Span x : union(said)) {
            if (x.to() <= at) continue;
            if (x.from() >= s.to()) break;
            if (x.from() - at >= 0.1) out.add(new Span(at, x.from()));
            at = Math.max(at, x.to());
        }
        if (s.to() - at >= 0.1) out.add(new Span(at, s.to()));
        return out;
    }

    /** SQ6: between two parts said, one metre at least. Before the first and after the last there is no hole: the work may have started there. */
    static List<Span> holes(List<Span> said) {
        List<Span> all = union(said), out = new ArrayList<>();
        for (int i = 1; i < all.size(); i++) if (all.get(i).from() - all.get(i - 1).to() >= 1) out.add(new Span(all.get(i - 1).to(), all.get(i).from()));
        return out;
    }

    /** Metres from a place to the nearest end of what was said; 0 = the work is there. Null: nothing was said. */
    static Double toReach(List<Span> said, Span place) {
        if (said.isEmpty()) return null;
        return union(said).stream().mapToDouble(x -> Math.max(0, Math.max(place.from() - x.to(), x.from() - place.to()))).min().orElseThrow();
    }

    /** The position of a distance on the line. Null: the two points around it have none. */
    static double[] at(List<Point> points, double pk) {
        for (int i = 1; i < points.size(); i++) {
            Point a = points.get(i - 1), b = points.get(i);
            if (pk > b.pk() + 0.01 && i < points.size() - 1) continue;
            if (a.lat() == null || b.lat() == null) return null;
            double t = b.pk() == a.pk() ? 0 : Math.clamp((pk - a.pk()) / (b.pk() - a.pk()), 0.0, 1.0);
            return new double[] {a.lat() + t * (b.lat() - a.lat()), a.lng() + t * (b.lng() - a.lng())};
        }
        return null;
    }

    /** Metres between two positions of the earth; exact enough for a chantier. */
    static double metres(double lat1, double lng1, double lat2, double lng2) {
        double x = Math.toRadians(lng2 - lng1) * Math.cos(Math.toRadians((lat1 + lat2) / 2)), y = Math.toRadians(lat2 - lat1);
        return EARTH * Math.hypot(x, y);
    }

    /** The nearest place of the line, measured along the line and never in a straight line. Null: the line has no two following points with a position. */
    static Near near(List<Point> points, double lat, double lng) {
        Near best = null;
        double k = Math.cos(Math.toRadians(lat));
        for (int i = 1; i < points.size(); i++) {
            Point a = points.get(i - 1), b = points.get(i);
            if (a.lat() == null || b.lat() == null) continue;
            double ax = Math.toRadians(a.lng() - lng) * k * EARTH, ay = Math.toRadians(a.lat() - lat) * EARTH, bx = Math.toRadians(b.lng() - lng) * k * EARTH, by = Math.toRadians(b.lat() - lat) * EARTH;
            double dx = bx - ax, dy = by - ay, square = dx * dx + dy * dy, t = square == 0 ? 0 : Math.clamp(-(ax * dx + ay * dy) / square, 0.0, 1.0);
            double away = Math.hypot(ax + t * dx, ay + t * dy);
            if (best == null || away < best.away()) best = new Near(a.pk() + t * (b.pk() - a.pk()), away);
        }
        return best;
    }

    /** « 0+352 » */
    static String pk(double pk) {
        long m = Math.round(pk);
        return m / 1000 + "+" + String.format("%03d", m % 1000);
    }

    static BigDecimal round(double metres) { return BigDecimal.valueOf(metres).setScale(2, RoundingMode.HALF_UP); }
}
