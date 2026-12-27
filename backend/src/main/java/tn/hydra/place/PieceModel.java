package tn.hydra.place;

import tn.hydra.exception.BadRequestException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * A structure cut into pieces from its dimensions (docs/modules/place/pieces.md PC2). Geometry only, the rules are written there. It is a start: a person reads and corrects each quantity
 * with the plan, which alone is right.
 */
public final class PieceModel {

    /** Metres inside. length: the diameter of a round one. walls: pieces around. lifts: how many times the wall is poured, one above the other. steel: kg in one m³, null = not known. */
    public record Ask(String shape, Double length, Double width, Double height, Double wall, Double slab, Double roof, Integer walls, Integer lifts, Double steel) {}

    public record Piece(String label, String kind, int level, BigDecimal steelKg, BigDecimal formM2, BigDecimal concreteM3) {}

    private PieceModel() { }

    public static List<Piece> cut(Ask a) {
        if (a == null || !"ROUND".equals(a.shape()) && !"SQUARE".equals(a.shape())) throw new BadRequestException("PIECE_SHAPE", "Choisissez rond ou rectangulaire.");
        boolean round = "ROUND".equals(a.shape());
        double l = size(a.length(), 0.5, 200, round ? "Le diamètre" : "La longueur"), w = round ? l : size(a.width(), 0.5, 200, "La largeur"), h = size(a.height(), 0.3, 60, "La hauteur");
        double t = size(a.wall(), 0.05, 3, "L'épaisseur du voile"), slab = size(a.slab(), 0.05, 5, "L'épaisseur du radier"), roof = a.roof() == null || a.roof() == 0 ? 0 : size(a.roof(), 0.05, 3, "L'épaisseur de la couverture");
        int n = count(a.walls(), 1, 24, "Les morceaux de voile"), lifts = count(a.lifts(), 1, 8, "Les levées");
        if (n * lifts > 50) throw new BadRequestException("PIECE_MANY", "50 morceaux de voile au plus : au-delà, personne ne les remplit.");
        double steel = a.steel() == null ? 0 : size(a.steel(), 1, 500, "L'acier par m³");
        double inside = round ? Math.PI * l * l / 4 : l * w, outside = round ? Math.PI * (l + 2 * t) * (l + 2 * t) / 4 : (l + 2 * t) * (w + 2 * t);
        double around = round ? Math.PI * (l + 2 * t) : 2 * (l + w + 4 * t), faces = around + (round ? Math.PI * l : 2 * (l + w));
        List<Piece> out = new ArrayList<>();
        out.add(piece("Radier", "BASE", 0, outside * slab, around * slab, steel));
        double part = h / lifts / n;
        for (int lift = 1; lift <= lifts; lift++) {
            for (int i = 1; i <= n; i++) out.add(piece((n == 1 ? "Voile" : "Voile " + i) + (lifts == 1 ? "" : ", levée " + lift), "WALL", lift, (outside - inside) * part, faces * part, steel));
        }
        if (roof > 0) out.add(piece("Couverture", "ROOF", lifts + 1, outside * roof, inside + around * roof, steel));
        return out;
    }

    private static Piece piece(String label, String kind, int level, double m3, double m2, double steel) {
        BigDecimal concrete = BigDecimal.valueOf(m3).setScale(3, RoundingMode.HALF_UP);
        return new Piece(label, kind, level, steel == 0 ? null : BigDecimal.valueOf(m3 * steel).setScale(1, RoundingMode.HALF_UP), BigDecimal.valueOf(m2).setScale(2, RoundingMode.HALF_UP), concrete);
    }

    private static double size(Double v, double min, double max, String what) {
        if (v == null || v.isNaN() || v < min || v > max) throw new BadRequestException("PIECE_SIZE", what + " : un nombre de " + plain(min) + " à " + plain(max) + ".");
        return v;
    }

    private static int count(Integer v, int min, int max, String what) {
        int n = v == null ? min : v;
        if (n < min || n > max) throw new BadRequestException("PIECE_SIZE", what + " : de " + min + " à " + max + ".");
        return n;
    }

    private static String plain(double d) { return BigDecimal.valueOf(d).stripTrailingZeros().toPlainString().replace('.', ','); }
}
