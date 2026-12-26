package tn.hydra.timeline;

import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** T83 (HI4): the French words of the history, read once from {@code timeline/words.txt}. The format is described at the top of that file. */
@Component
public class HistoryWords {

    /**
     * One column. kind: text, money, number…; detail: the table of a {@code ref}, or the rights that show a RIB whole;
     * codes: the word of each code; permission: null, or the right needed to see it.
     */
    public record Word(String label, String kind, String detail, Map<String, String> codes, String permission) { }

    /** One table. permission: null, or the right needed to see its lines; title: the column that names one of them, or null. */
    record Table(String name, String permission, String title, Map<String, Word> columns) { }

    /** A column that is hidden on purpose. */
    private static final Word HIDDEN = new Word(null, "hidden", null, Map.of(), null);
    private static final Set<String> KINDS = Set.of("text", "money", "number", "percent", "date", "time", "clock", "bool", "list", "file", "changed", "rib", "ref");
    private static final Pattern SECTION = Pattern.compile("\\[(\\w+|\\*)]\\s*([^(@]*?)\\s*(?:@(\\w+))?\\s*(?:\\(title = (\\w+)\\))?");
    private static final Pattern CODES = Pattern.compile("(?:^|, )(\\w+):(.+?)(?=, \\w+:|$)");

    private final Map<String, Table> tables = new HashMap<>();

    public HistoryWords() {
        try (var in = HistoryWords.class.getResourceAsStream("/timeline/words.txt");
             var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            Table current = null;
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                if (line.isBlank() || line.startsWith("#")) continue;
                if (line.startsWith("[")) {
                    Matcher m = SECTION.matcher(line.trim());
                    if (!m.matches()) throw new IllegalStateException("timeline/words.txt: " + line);
                    current = new Table(m.group(2), m.group(3), m.group(4), new LinkedHashMap<>());
                    tables.put(m.group(1), current);
                } else {
                    String[] sides = line.split(" = ", 2);
                    if (current == null || sides.length != 2) throw new IllegalStateException("timeline/words.txt: " + line);
                    current.columns().put(sides[0].trim(), word(sides[1].trim()));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Word word(String text) {
        if (text.equals("-")) return HIDDEN;
        String[] parts = text.split(" \\| ");
        String kind = "text", detail = null, permission = null;
        Map<String, String> codes = new LinkedHashMap<>();
        for (int i = 1; i < parts.length; i++) {
            String part = parts[i].trim();
            String head = part.split(":", 2)[0];
            if (part.startsWith("@")) {
                permission = part.substring(1);
            } else if (KINDS.contains(head)) {
                kind = head;
                detail = part.contains(":") ? part.split(":", 2)[1] : null;
            } else {
                kind = "code";
                Matcher m = CODES.matcher(part);
                while (m.find()) codes.put(m.group(1), m.group(2));
                if (codes.isEmpty()) throw new IllegalStateException("timeline/words.txt: " + text);
            }
        }
        return new Word(parts[0].trim(), kind, detail, codes, permission);
    }

    /** « Bon de commande », « Ligne »… */
    public String table(String table) {
        return known(table).name();
    }

    /** The right needed to see the lines of this table, or null. */
    String permission(String table) {
        return known(table).permission();
    }

    /** The column that names a line of this table, or null. */
    public String title(String table) {
        return known(table).title();
    }

    /** The word of a column; null when nobody wrote one (never shown: HI4). A hidden column has a null label. */
    public Word column(String table, String column) {
        Word own = known(table).columns().get(column);
        return own != null ? own : tables.get("*").columns().get(column);
    }

    public boolean knows(String table) {
        return tables.containsKey(table);
    }

    private Table known(String table) {
        Table t = tables.get(table);
        if (t == null) throw new IllegalArgumentException("timeline/words.txt has no section for " + table);
        return t;
    }
}
