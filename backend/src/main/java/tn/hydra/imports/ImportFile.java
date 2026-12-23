package tn.hydra.imports;

import tn.hydra.common.SheetRows;
import tn.hydra.common.WordMatch;
import tn.hydra.exception.BadRequestException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** T82 (IX9): finds the line of titles and what each column is, then the lines under it. No database. */
final class ImportFile {

    static final int MAX_ROWS = 500;
    /** The titles are at the top; a few lines may come before (name of the company, date). */
    private static final int TITLES_WITHIN = 20;

    /** used: title in the file → our label. ignored: titles not taken. */
    record Sheet(Map<String, String> used, List<String> ignored, List<ImportRow> rows) {}

    private ImportFile() {}

    static Sheet read(byte[] data, String name, List<ImportField> fields) {
        List<List<String>> all = SheetRows.read(data, name, MAX_ROWS + TITLES_WITHIN + 1);
        int titles = -1;
        Map<Integer, ImportField> columns = Map.of();
        for (int r = 0; r < Math.min(all.size(), TITLES_WITHIN); r++) {
            Map<Integer, ImportField> found = columns(all.get(r), fields);
            boolean named = found.values().stream().anyMatch(f -> f == fields.getFirst());
            if (named && found.size() > columns.size()) { titles = r; columns = found; }
        }
        if (titles < 0) {
            throw new BadRequestException("IMPORT_NO_TITLES", "HYDRA ne trouve pas la ligne des titres. Il faut au moins une colonne « " + fields.getFirst().label() + " » : partez du modèle.");
        }
        List<ImportRow> rows = new ArrayList<>();
        for (int r = titles + 1; r < all.size(); r++) {
            Map<String, String> values = new LinkedHashMap<>();
            for (Map.Entry<Integer, ImportField> c : columns.entrySet()) {
                String v = c.getKey() < all.get(r).size() ? all.get(r).get(c.getKey()) : null;
                if (v != null && !v.isBlank()) values.put(c.getValue().key(), v.replaceAll("[\\s\\u00A0\\u202F]+", " ").trim());
            }
            if (!values.isEmpty()) rows.add(new ImportRow(r + 1, values, null, null));
        }
        if (rows.isEmpty()) throw new BadRequestException("IMPORT_EMPTY", "Aucune ligne sous les titres.");
        if (rows.size() > MAX_ROWS) throw new BadRequestException("IMPORT_TOO_LONG", "Ce fichier a plus de " + MAX_ROWS + " lignes. Coupez-le en plusieurs fichiers.");
        List<String> head = all.get(titles);
        Map<String, String> used = new LinkedHashMap<>();
        columns.forEach((c, f) -> used.put(head.get(c), f.label()));
        Map<Integer, ImportField> taken = columns;
        List<String> ignored = java.util.stream.IntStream.range(0, head.size()).filter(c -> !taken.containsKey(c) && !head.get(c).isBlank()).mapToObj(head::get).distinct().collect(Collectors.toList());
        return new Sheet(used, ignored, rows);
    }

    /** Each field takes one column: first the title that is exactly one of its words, then the title that contains one. */
    private static Map<Integer, ImportField> columns(List<String> row, List<ImportField> fields) {
        Map<Integer, ImportField> out = new LinkedHashMap<>();
        List<String> titles = row.stream().map(t -> WordMatch.plain(t == null ? "" : t).replaceAll("[^a-z0-9]+", " ").trim()).toList();
        for (boolean exact : new boolean[] {true, false}) {
            for (ImportField f : fields) {
                if (out.containsValue(f)) continue;
                search:
                for (String w : f.words()) {
                    if (!exact && w.length() < 3) continue;                    // « P.U. » is a price, not the unit
                    for (int c = 0; c < titles.size(); c++) {
                        String t = titles.get(c);
                        if (out.containsKey(c) || t.length() > 40) continue;
                        if (exact ? t.equals(w) : (" " + t + " ").contains(" " + w + " ")) { out.put(c, f); break search; }
                    }
                }
            }
        }
        return out;
    }
}
