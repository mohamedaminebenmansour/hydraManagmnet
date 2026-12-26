package tn.hydra.takeout;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T201 (PA2): {@code takeout/lists.txt}, read once. The format is described at the top of that file. */
@Component
public class TakeoutLists {

    /** One table and its sheet. parent: « column > table », for a table without a company; shared: the records of HYDRA itself are taken too. */
    public record Sheet(String table, String name, String parentColumn, String parent, boolean shared) { }

    private final Map<String, List<Sheet>> books = new LinkedHashMap<>();
    private final Map<String, Sheet> sheets = new LinkedHashMap<>();
    /** « table » or « table.column », and why it stays. */
    private final Map<String, String> left = new LinkedHashMap<>();

    public TakeoutLists() {
        String text;
        try (InputStream in = TakeoutLists.class.getResourceAsStream("/takeout/lists.txt")) {
            text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        List<Sheet> book = null;
        for (String line : text.lines().map(String::trim).filter(l -> !l.isEmpty() && !l.startsWith("#")).toList()) {
            if (line.startsWith("[")) {
                books.put(line.substring(1, line.length() - 1), book = new ArrayList<>());
                continue;
            }
            String[] sides = line.split(" = ", 2), parts = sides.length == 2 ? sides[1].split(" \\| ", 2) : null;
            if (parts == null || book == null) throw new IllegalStateException("takeout/lists.txt: " + line);
            if (parts[0].equals("-")) {
                left.put(sides[0], parts[1]);
                continue;
            }
            String[] parent = parts.length == 2 && !parts[1].equals("shared") ? parts[1].split(" > ", 2) : new String[2];
            Sheet sheet = new Sheet(sides[0], parts[0], parent[0], parent[1], parts.length == 2 && parts[1].equals("shared"));
            book.add(sheet);
            sheets.put(sheet.table(), sheet);
        }
    }

    public Map<String, List<Sheet>> books() { return books; }

    public Map<String, String> left() { return left; }

    /** The lines of one company: always asked for, also where the database would hide the others by itself. */
    public String of(UUID org, Sheet s) {
        if (s.table().equals("organization")) return "x.id = '" + org + "'";
        if (s.parent() != null) return "x." + s.parentColumn() + " in (select x.id from " + s.parent() + " x where " + of(org, sheets.get(s.parent())) + ")";
        return s.shared() ? "(x.org_id = '" + org + "' or x.org_id is null)" : "x.org_id = '" + org + "'";
    }
}
