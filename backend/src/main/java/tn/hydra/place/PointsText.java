package tn.hydra.place;

import tn.hydra.exception.BadRequestException;
import tn.hydra.place.LineMath.Point;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The points of a line pasted from Excel (docs/modules/place/lignes.md LI2): « point ; distance ; latitude ; longitude ». Only the first two are needed.
 * Each wrong row is said with its number; nothing is guessed. Without a distance, it is calculated from the positions, and it is said.
 */
final class PointsText {

    static final int MAX = 2000;

    /** calculated: the distances come from the positions, not from the plan. */
    record Read(List<Point> points, List<String> problems, boolean calculated) {}

    private PointsText() { }

    static Read read(String text) {
        if (text == null || text.isBlank()) throw new BadRequestException("POINTS_EMPTY", "Collez les points : un par ligne.");
        String[] rows = text.strip().split("\\R");
        if (rows.length > MAX + 1) throw new BadRequestException("POINTS_TOO_MANY", MAX + " points au plus par ligne de travail.");
        List<Point> points = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        Set<String> labels = new HashSet<>();
        boolean calculated = false;
        for (int i = 0; i < rows.length; i++) {
            if (rows[i].isBlank()) continue;
            String[] c = rows[i].split(rows[i].indexOf('\t') >= 0 ? "\t" : ";", -1);
            String at = "Ligne " + (i + 1) + " : ", label = c[0].trim();
            Double pk = cell(c, 1), lat = cell(c, 2), lng = cell(c, 3);
            boolean words = c.length > 1 && !c[1].isBlank() && pk == null;
            if (i == 0 && words) continue;                                                  // the titles of the columns
            if (label.isEmpty() || label.length() > 30) { problems.add(at + "le nom du point a de 1 à 30 lettres."); continue; }
            if (!labels.add(label.toLowerCase(Locale.ROOT))) { problems.add(at + "le point « " + label + " » est déjà plus haut."); continue; }
            if (words) { problems.add(at + "la distance « " + c[1].trim() + " » n'est pas un nombre."); continue; }
            if ((lat == null) != (lng == null)) { problems.add(at + "il faut la latitude et la longitude, ou aucune des deux."); continue; }
            if (lat != null && (Math.abs(lat) > 90 || Math.abs(lng) > 180)) { problems.add(at + "ce ne sont pas des degrés GPS (coordonnées nationales ?). Demandez-les en latitude et longitude."); continue; }
            Point last = points.isEmpty() ? null : points.getLast();
            if (pk == null) {
                if (lat == null || last != null && last.lat() == null) { problems.add(at + "il manque la distance depuis le début."); continue; }
                pk = last == null ? 0.0 : last.pk() + LineMath.metres(last.lat(), last.lng(), lat, lng);
                calculated = true;
            }
            if (pk < 0 || pk > 99_999_999) { problems.add(at + "la distance est hors limites."); continue; }
            if (last != null && pk <= last.pk()) { problems.add(at + "la distance doit être plus grande que celle du point d'avant."); continue; }
            points.add(new Point(label, Math.round(pk * 100) / 100.0, lat, lng));
        }
        if (problems.isEmpty() && points.size() < 2) problems.add("Il faut deux points au moins : le début et la fin.");
        return new Read(points, problems.size() > 20 ? problems.subList(0, 20) : problems, calculated);
    }

    /** « 352,5 », « 1 250 » and « 0+352 » are numbers of a chantier. Null: empty, or words. */
    private static Double cell(String[] c, int i) {
        if (i >= c.length || c[i].isBlank()) return null;
        String s = c[i].replaceAll("[\\s\\u00a0\\u202f]", "").replace(',', '.');
        try {
            if (s.matches("\\d+\\+\\d{1,3}(\\.\\d+)?")) return Integer.parseInt(s.substring(0, s.indexOf('+'))) * 1000 + Double.parseDouble(s.substring(s.indexOf('+') + 1));
            return s.matches("-?\\d+(\\.\\d+)?") ? Double.valueOf(s) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
