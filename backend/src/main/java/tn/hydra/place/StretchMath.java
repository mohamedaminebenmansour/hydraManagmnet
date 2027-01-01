package tn.hydra.place;

import tn.hydra.field.WorkStretches;
import tn.hydra.place.TrenchMath.Result;
import tn.hydra.place.TrenchMath.Sum;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

import static tn.hydra.place.TrenchMath.say;

/** T379 (docs/modules/line/verifier.md VF4): the quantity of an article, from what it pays and its unit. Pure. */
public final class StretchMath {

    /** What an article pays. TRENCH: all that is dug, rock included. DIG: ordinary ground only. */
    public enum Measure {
        TRENCH("Toute la fouille, rocher compris"), DIG("La fouille, sans le rocher"), ROCK("Le rocher"), PIPE("La longueur"), SAND("Le sable"), FILL("Le remblai");

        public final String label;

        Measure(String label) { this.label = label; }
    }

    private StretchMath() {}

    static Sum sum(Result r, Measure m) {
        return switch (m) {
            case TRENCH -> new Sum(r.pipe().metres(), r.earth().volume() == null || r.rock().volume() == null ? null : r.earth().volume().add(r.rock().volume()));
            case DIG -> r.earth();
            case ROCK -> r.rock();
            case PIPE -> new Sum(r.pipe().metres(), null);                       // a pipe is paid by its length
            case SAND -> r.sand();
            case FILL -> r.fill();
        };
    }

    static boolean cube(String unit) { return unit != null && unit.trim().toLowerCase(java.util.Locale.ROOT).matches("m\\s?[3³]|mc|m[eè]tres? cubes?"); }

    /** Metres or m³, as the article is written. Null: the plan does not give it, or the unit is neither. */
    static BigDecimal quantity(Result r, Measure m, String unit) {
        Sum s = sum(r, m);
        if (WorkStretches.length(unit)) return s.metres().setScale(2, RoundingMode.HALF_UP);
        return cube(unit) && s.volume() != null ? s.volume().setScale(2, RoundingMode.HALF_UP) : null;
    }

    /** « 76,70 + 19,30 = 96,00 m³ », or the metres; null when nothing is calculated. */
    static String formula(Result r, Measure m, String unit, TrenchSettings.Sizes sizes) {
        if (quantity(r, m, unit) == null) return null;
        if (!cube(unit)) return m == Measure.PIPE || m == Measure.TRENCH || m == Measure.FILL ? "la longueur du morceau" : m == Measure.SAND ? "la longueur avec du sable" : m == Measure.ROCK ? "les mètres en rocher" : "la longueur sans le rocher";
        if (m == Measure.TRENCH && r.rock().metres().signum() > 0) return say(r.earth().volume(), 2) + " + " + say(r.rock().volume(), 2) + " en rocher = " + say(sum(r, m).volume(), 2) + " m³";
        Map<Measure, String> row = Map.of(Measure.TRENCH, "DIG", Measure.DIG, "DIG", Measure.ROCK, "ROCK", Measure.SAND, "SAND", Measure.FILL, "FILL");
        return Trenches.rows(r, sizes).stream().filter(x -> x.key().equals(row.get(m))).findFirst().map(Trenches.Row::formula).orElse(null);
    }

    /** More than limit % apart. Nothing to compare with: no. */
    static boolean apart(BigDecimal kept, BigDecimal other, BigDecimal limit) {
        return kept != null && other != null && other.signum() > 0 && kept.subtract(other).abs().multiply(BigDecimal.valueOf(100)).compareTo(other.multiply(limit)) > 0;
    }
}
