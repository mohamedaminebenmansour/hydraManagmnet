package tn.hydra.takeout;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.timeline.HistoryWords;
import tn.hydra.timeline.RecordNames;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T201 (PA4): the lines of one table as a person reads them: French titles, the name of the other record in place of its number, the numbers last. */
@Component
class TakeoutRows {

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    /** The same words in every list; the others come from the words of « Historique ». */
    private static final Map<String, String> COMMON = Map.of("id", "Identifiant", "created_by", "Écrit par", "created_at", "Écrit le", "updated_by", "Changé par", "updated_at", "Changé le", "org_id", "Entreprise",
            "version", "Version");

    /** to: the table it points to, when that table has names. number: the technical numbers, at the end of the sheet. */
    private record Column(String name, String type, String title, HistoryWords.Word word, String to, boolean number) { }

    private final JdbcTemplate jdbc;
    private final HistoryWords words;
    private final RecordNames names;
    private final TakeoutLists lists;

    TakeoutRows(JdbcTemplate jdbc, HistoryWords words, RecordNames names, TakeoutLists lists) {
        this.jdbc = new JdbcTemplate(jdbc.getDataSource());     // the same transaction, read by packets
        this.jdbc.setFetchSize(500);
        this.words = words;
        this.names = names;
        this.lists = lists;
    }

    /** known: the names already read for this download, by table. Returns the number of lines. */
    long write(TakeoutBook book, UUID org, TakeoutLists.Sheet sheet, Map<String, Map<String, String>> known) {
        List<Column> columns = columns(sheet.table());
        for (Column c : columns) if (c.to() != null) known.computeIfAbsent(c.to(), t -> names.all(org, t));
        book.sheet(sheet.name(), columns.stream().map(Column::title).toList());
        long[] lines = {0};
        String order = columns.stream().anyMatch(c -> c.name().equals("created_at")) ? " order by x.created_at" : "";
        jdbc.query("select " + String.join(", ", columns.stream().map(c -> "x." + c.name()).toList()) + " from " + sheet.table() + " x where " + lists.of(org, sheet) + order, r -> {
            List<Object> values = new ArrayList<>(columns.size());
            for (int i = 0; i < columns.size(); i++) values.add(value(r, i + 1, columns.get(i), known));
            book.add(values);
            lines[0]++;
        });
        return lines[0];
    }

    private static Object value(ResultSet r, int at, Column c, Map<String, Map<String, String>> known) throws SQLException {
        if (c.to() != null) {
            String id = r.getString(at);
            return id == null ? null : known.get(c.to()).getOrDefault(id, id);
        }
        return switch (c.type()) {
            case "bool" -> r.getObject(at) == null ? null : r.getBoolean(at) ? "Oui" : "Non";
            case "numeric" -> r.getBigDecimal(at);
            case "int2", "int4", "int8", "float4", "float8" -> r.getObject(at);
            case "date" -> r.getObject(at, LocalDate.class);
            case "timestamptz" -> r.getObject(at, OffsetDateTime.class) instanceof OffsetDateTime t ? t.atZoneSameInstant(TUNIS).toLocalDateTime() : null;
            case "timestamp" -> r.getObject(at, LocalDateTime.class);
            default -> {
                String s = r.getString(at);
                yield s == null || c.word() == null ? s : c.word().codes().getOrDefault(s, s);
            }
        };
    }

    private List<Column> columns(String table) {
        Map<String, String> to = new HashMap<>();
        jdbc.query("""
                select a.attname, c.confrelid::regclass::text from pg_constraint c join pg_attribute a on a.attrelid = c.conrelid and a.attnum = c.conkey[1]
                 where c.contype = 'f' and c.conrelid = ?::regclass and cardinality(c.conkey) = 1
                """, r -> { if (RecordNames.knows(r.getString(2))) to.put(r.getString(1), r.getString(2)); }, table);
        List<Column> read = new ArrayList<>(), numbers = new ArrayList<>();
        jdbc.query("select column_name, udt_name from information_schema.columns where table_schema = 'public' and table_name = ? and udt_name <> 'bytea' order by ordinal_position", r -> {
            String name = r.getString(1), type = r.getString(2);
            if (lists.left().containsKey(table + "." + name)) return;
            HistoryWords.Word word = words.knows(table) ? words.column(table, name) : null;
            String title = word != null && word.label() != null ? word.label() : COMMON.getOrDefault(name, name);
            boolean number = type.equals("uuid");
            if (to.containsKey(name)) read.add(new Column(name, type, title, word, to.get(name), false));
            if (number) numbers.add(new Column(name, type, title.equals(COMMON.get("id")) ? title : "N° interne : " + title, null, null, true));
            else read.add(new Column(name, type, title, word, null, false));
        }, table);
        read.addAll(numbers);
        return read;
    }
}
