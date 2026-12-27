package tn.hydra.place;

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

    record Point(String label, double pk, Double lat, Double lng) {}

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
