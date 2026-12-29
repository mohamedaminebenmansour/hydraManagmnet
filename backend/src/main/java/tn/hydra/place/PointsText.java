package tn.hydra.place;

import tn.hydra.exception.BadRequestException;
import tn.hydra.place.LineMath.Point;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * The points of a line pasted from Excel (docs/modules/place/lignes.md LI1, LI12): name and distance, then what is known: position, levels, depth, diameter. The titles say which column is which;
 * without titles the order is the one of {@link Col}. Each wrong row is said with its number and nothing is guessed; a column that is not kept is said too.
 */
final class PointsText {

    static final int MAX = 2000;
    /** LI13: ground - pipe and the depth written may differ by this, in metres. */
    private static final double TOLERANCE = 0.02;

    /** notes: what the person must know, nothing is refused for it. calculated: the distances come from the positions, not from the plan. levels: the text speaks of levels, even with an empty column. */
    record Read(List<Point> points, List<String> problems, List<String> notes, boolean calculated, boolean levels) {}

    /** The columns, in the order read when there are no titles. The first title that fits wins: « diamètre du tuyau » is a diameter. */
    private enum Col {
        LABEL("Point", "point|\\bnom\\b|regard|noeud|piquet|repere|designation|chambre|numero|^n$"),
        PK("Distance", "^(?!.*partiel).*(\\bpk\\b|distance|abscisse|cumul)"),
        LAT("Latitude", "^lat(itude)?\\b"),
        LNG("Longitude", "^(lng|lon|long|longitude)$|^longitude\\b"),
        GROUND("TN", "\\btn\\b|terrain|\\bsol\\b"),
        PIPE("Fil d'eau", "fil d ?eau|\\bfe\\b|radier"),
        DEPTH("Profondeur", "profondeur|^prof\\b|^h$"),
        DIAMETER("Diamètre", "diam|^(dn|de)( mm)?$|^mm$");

        final String title;
        private final Pattern words;
        Col(String title, String words) { this.title = title; this.words = Pattern.compile(words); }
    }

    private static final Set<Col> LEVELS = Set.of(Col.GROUND, Col.PIPE, Col.DEPTH, Col.DIAMETER);

    private PointsText() { }

    static Read read(String text) {
        if (text == null || text.isBlank()) throw new BadRequestException("POINTS_EMPTY", "Collez les points : un par ligne.");
        String[] rows = text.strip().split("\\R");
        if (rows.length > MAX + 1) throw new BadRequestException("POINTS_TOO_MANY", MAX + " points au plus par ligne de travail.");
        List<Point> points = new ArrayList<>();
        List<String> problems = new ArrayList<>(), notes = new ArrayList<>();
        Set<String> labels = new HashSet<>();
        Set<String> lost = new TreeSet<>();
        String[] first = cells(rows[0]);
        boolean titled = first.length > 1 && !first[1].isBlank() && number(first[1]) == null, calculated = false;
        Map<Col, Integer> at = titled ? titles(first) : usual();
        for (int i = titled ? 1 : 0; i < rows.length; i++) {
            if (rows[i].isBlank()) continue;
            String[] c = cells(rows[i]);
            String row = "Ligne " + (i + 1) + " : ", label = cell(c, at.get(Col.LABEL));
            for (int k = 0; k < c.length; k++) if (!c[k].isBlank() && !at.containsValue(k)) lost.add(titled && k < first.length && !first[k].isBlank() ? "« " + first[k].trim() + " »" : "n° " + (k + 1));
            if (label.isEmpty() || label.length() > 30) { problems.add(row + "le nom du point a de 1 à 30 lettres."); continue; }
            if (!labels.add(label.toLowerCase(Locale.ROOT))) { problems.add(row + "le point « " + label + " » est déjà plus haut."); continue; }
            Map<Col, Double> v = new EnumMap<>(Col.class);
            String wrong = null;
            for (Col col : Col.values()) {
                String said = col == Col.LABEL ? "" : cell(c, at.get(col));
                if (said.isEmpty()) continue;
                Double n = number(col == Col.DIAMETER ? said.replaceFirst("(?i)^(dn|de|ø)\\s*", "").replaceFirst("(?i)\\s*mm$", "") : said);
                if (n == null && wrong == null) wrong = col == Col.PK ? "la distance « " + said + " » n'est pas un nombre." : "« " + said + " » n'est pas un nombre (" + col.title + ").";
                v.put(col, n);
            }
            if (wrong != null) { problems.add(row + wrong); continue; }
            Double pk = v.get(Col.PK), lat = v.get(Col.LAT), lng = v.get(Col.LNG);
            Point last = points.isEmpty() ? null : points.getLast();
            if ((lat == null) != (lng == null)) { problems.add(row + "il faut la latitude et la longitude, ou aucune des deux."); continue; }
            if (lat != null && (Math.abs(lat) > 90 || Math.abs(lng) > 180)) {
                problems.add(row + "ce ne sont pas des degrés GPS (coordonnées nationales ? niveaux ?). Collez aussi la ligne des titres, et les positions en latitude et longitude."); continue;
            }
            if (pk == null) {
                if (lat == null || last != null && last.lat() == null) { problems.add(row + "il manque la distance depuis le début."); continue; }
                pk = last == null ? 0.0 : last.pk() + LineMath.metres(last.lat(), last.lng(), lat, lng);
                calculated = true;
            }
            if (pk < 0 || pk > 99_999_999) { problems.add(row + "la distance est hors limites."); continue; }
            if (last != null && pk <= last.pk()) { problems.add(row + "la distance doit être plus grande que celle du point d'avant."); continue; }
            if (!titled && lat != null && last != null && last.lat() != null && LineMath.metres(last.lat(), last.lng(), lat, lng) > (pk - last.pk()) * 1.5 + 200) {
                problems.add(row + "ces positions sont bien plus loin l'une de l'autre que la distance écrite. Si ce sont des niveaux, collez aussi la ligne des titres."); continue;
            }
            String level = level(v);
            if (level != null) { problems.add(row + level); continue; }
            points.add(new Point(label, Math.round(pk * 100) / 100.0, lat, lng, thousandth(v.get(Col.GROUND)), thousandth(v.get(Col.PIPE)), thousandth(v.get(Col.DEPTH)), v.get(Col.DIAMETER)));
        }
        if (problems.isEmpty() && points.size() < 2) problems.add("Il faut deux points au moins : le début et la fin.");
        if (!lost.isEmpty()) notes.add((lost.size() == 1 ? "Colonne non gardée : " : "Colonnes non gardées : ") + String.join(", ", lost) + ".");
        List<String> above = points.stream().filter(p -> p.ground() != null && p.pipe() != null && p.pipe() > p.ground()).map(Point::label).toList();
        if (!above.isEmpty()) notes.add("Tuyau plus haut que le sol : " + String.join(", ", above.stream().limit(5).toList()) + (above.size() > 5 ? "…" : "") + ". Les colonnes TN et fil d'eau sont peut-être échangées.");
        boolean levels = titled && LEVELS.stream().anyMatch(at::containsKey) || points.stream().anyMatch(Point::levelled);
        return new Read(points, problems.size() > 20 ? problems.subList(0, 20) : problems, notes, calculated, levels);
    }

    /** LI13: what the plan says must agree with itself. */
    private static String level(Map<Col, Double> v) {
        Double ground = v.get(Col.GROUND), pipe = v.get(Col.PIPE), depth = v.get(Col.DEPTH), wide = v.get(Col.DIAMETER);
        if (ground != null && Math.abs(ground - 4250) > 4750 || pipe != null && Math.abs(pipe - 4250) > 4750 || depth != null && Math.abs(depth) > 50) return "un niveau ou une profondeur est hors limites : ils s'écrivent en mètres.";
        if (wide != null && (wide < 10 || wide > 5000)) return "le diamètre s'écrit en millimètres : 160, pas 0,16.";
        if (ground == null || pipe == null || depth == null || Math.abs(ground - pipe - depth) <= TOLERANCE + 1e-9) return null;
        return String.format(Locale.FRANCE, "TN − fil d'eau = %.2f, mais la profondeur écrite est %.2f.", ground - pipe, depth);
    }

    private static Map<Col, Integer> usual() {
        Map<Col, Integer> out = new EnumMap<>(Col.class);
        for (Col c : Col.values()) out.put(c, c.ordinal());
        return out;
    }

    private static Map<Col, Integer> titles(String[] first) {
        Map<Col, Integer> out = new EnumMap<>(Col.class);
        List<Integer> unknown = new ArrayList<>();
        for (int i = 0; i < first.length; i++) {
            String said = Normalizer.normalize(first[i].replace('Ø', 'D').replace("œ", "oe"), Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
            Col is = null;
            for (Col c : List.of(Col.DIAMETER, Col.DEPTH, Col.PIPE, Col.GROUND, Col.PK, Col.LAT, Col.LNG, Col.LABEL)) if (is == null && !out.containsKey(c) && c.words.matcher(said).find()) is = c;
            if (is != null) out.put(is, i); else unknown.add(i);
        }
        if (unknown.size() == first.length) return usual();                                           // titles of another language: the usual order
        for (Col c : List.of(Col.LABEL, Col.PK)) if (!out.containsKey(c) && unknown.contains(c.ordinal())) out.put(c, c.ordinal());
        return out;
    }

    private static String[] cells(String row) { return row.split(row.indexOf('\t') >= 0 ? "\t" : ";", -1); }

    /** « - » in Excel is an empty box. */
    private static String cell(String[] c, Integer i) { return i == null || i >= c.length || c[i].trim().matches("[-–—]") ? "" : c[i].trim(); }

    private static Double thousandth(Double d) { return d == null ? null : (Double) (Math.round(d * 1000) / 1000.0); }

    /** « 352,5 », « 1 250 » and « 0+352 » are numbers of a chantier. Null: words. */
    private static Double number(String said) {
        String s = said.replaceAll("[\\s\\u00a0\\u202f]", "").replace(',', '.');
        try {
            if (s.matches("\\d+\\+\\d{1,3}(\\.\\d+)?")) return Integer.parseInt(s.substring(0, s.indexOf('+'))) * 1000 + Double.parseDouble(s.substring(s.indexOf('+') + 1));
            return s.matches("-?\\d+(\\.\\d+)?") ? Double.valueOf(s) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
