package tn.hydra.timeline;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * F3 (TRA-05), T83: reads the database history (change_log, V61) of one record and its lines, ready to display for a non-developer:
 * one entry per save, French words, names instead of ids. Rules HI1–HI8: docs/modules/platform/historique.md.
 * {@link RecordGate} has checked that this person may read the record.
 */
@Service
public class ChangeHistoryService {

    /** One page of the history. */
    public record History(List<Save> saves, boolean hasMore) {
        /** T210 (SR1): the names of other people become « Le bureau »; the reader keeps his own. */
        History without(String mine, String office) {
            return new History(saves.stream().map(s -> new Save(s.at(), s.userName().equals(mine) || s.origin() != null && s.userName().equals("HYDRA") ? s.userName() : office, s.origin(), s.reason(),
                    s.items().stream().map(i -> new Item(i.action(), i.target(), i.changes().stream().filter(c -> !DECIDED.equals(c.field())).toList())).toList(), s.more())).toList(), hasMore);
        }
    }

    private static final String DECIDED = "Décidé par";

    /** Everything written in the same save (HI3). more: how many items are not listed (HI6). */
    public record Save(String at, String userName, String origin, String reason, List<Item> items, int more) { }

    /** One record or line of a save. */
    public record Item(String action, String target, List<Change> changes) { }

    /** One field: before → after (null when there is no value). */
    public record Change(String field, String before, String after) { }

    private record SaveKey(long tx, OffsetDateTime at) { }

    static final int PAGE = 20;
    static final int ITEMS = 30;

    private static final Map<String, String> ORIGINS = Map.of(
            "API", "Écran", "IMPORT", "Import", "SYSTEM", "Automatique", "SQL", "SQL direct");

    private static final Map<String, String> ACTIONS = Map.of(
            "INSERT", "Création", "UPDATE", "Modification", "DELETE", "Suppression");

    /**
     * The rows of the record and of its lines. A save is a transaction: its number and its hour together, because a restored database counts its
     * transactions again from the start. The hour of a transaction is the same for all its rows.
     */
    private static final String ROWS = """
            with own as (
              select l.id, l.tx_id, l.occurred_at from change_log l
               where l.org_id = :org and (%s)),
            saves as (
              select tx_id, occurred_at, max(id) as last from own group by tx_id, occurred_at order by last desc limit :limit offset :offset),
            items as (
              select o.id, s.last, row_number() over (partition by s.last order by o.id) as n, count(*) over (partition by s.last) as total
                from own o join saves s on s.tx_id = o.tx_id and s.occurred_at = o.occurred_at)
            select l.id, l.tx_id, l.occurred_at, l.table_name, l.row_id, l.op, l.reason, l.origin, i.total, u.full_name,
                   k.key, l.before ->> k.key as before_value, l.after ->> k.key as after_value
              from items i
              join change_log l on l.id = i.id
              left join app_user u on u.id = l.user_id
              left join lateral jsonb_object_keys(coalesce(l.before, '{}'::jsonb) || coalesce(l.after, '{}'::jsonb)) as k(key) on true
             where i.n <= :items
             order by i.last desc, l.id, k.key
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final HistoryWords words;
    private final RecordNames names;

    ChangeHistoryService(JdbcTemplate jdbc, HistoryWords words, RecordNames names) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
        this.words = words;
        this.names = names;
    }

    /** One page of the history of a record, newest first. id is ignored for the company, which has no other. */
    @Transactional(readOnly = true)
    public History read(RecordReader reader, RecordKind kind, String id, int page) {
        var args = new MapSqlParameterSource("org", reader.org()).addValue("limit", PAGE + 1).addValue("offset", (long) Math.max(page, 0) * PAGE)
                .addValue("items", ITEMS).addValue("root", kind.table()).addValue("id", id).addValue("lines", kind.lines()).addValue("all", kind.tables());
        List<Map<String, Object>> rows = jdbc.queryForList(ROWS.formatted(where(kind)), args);

        Map<SaveKey, List<List<Map<String, Object>>>> saves = new LinkedHashMap<>();
        long last = -1;
        for (Map<String, Object> r : rows) {
            var items = saves.computeIfAbsent(new SaveKey((Long) r.get("tx_id"), at(r)), k -> new ArrayList<>());
            long change = (Long) r.get("id");
            if (change != last) items.add(new ArrayList<>());
            last = change;
            items.getLast().add(r);
        }
        Map<String, String> found = new HashMap<>();
        var writer = new ValueWriter((table, ref) -> found.computeIfAbsent(table + ":" + ref, k -> names.name(reader.org(), table, ref)), reader);
        List<Save> shown = saves.values().stream().limit(PAGE).map(items -> save(items, reader, writer)).filter(s -> !s.items().isEmpty()).toList();
        return new History(shown, saves.size() > PAGE);
    }

    private static String where(RecordKind kind) {
        if (kind == RecordKind.COMPANY) return "l.table_name in (:all)";
        var sql = new StringBuilder("(l.table_name = :root and l.row_id = :id)");
        if (!kind.lines().isEmpty()) sql.append(" or (l.table_name in (:lines) and l.parent_id = :id)");
        for (RecordKind.Deep d : kind.deep()) {
            sql.append(" or (l.table_name = '").append(d.table()).append("' and l.parent_id in (select m.row_id from change_log m where m.org_id = :org and m.table_name = '")
                    .append(d.middle()).append("' and m.parent_id = :id))");
        }
        return sql.toString();
    }

    private Save save(List<List<Map<String, Object>>> items, RecordReader reader, ValueWriter writer) {
        Map<String, Object> head = items.getFirst().getFirst();
        int total = ((Number) head.get("total")).intValue();
        String origin = (String) head.get("origin");
        String who = (String) head.get("full_name");
        return new Save(at(head).atZoneSameInstant(ValueWriter.TUNIS).format(ValueWriter.TIME),
                who != null ? who : "SYSTEM".equals(origin) ? "HYDRA" : "—",
                ORIGINS.get(origin),
                items.stream().map(i -> (String) i.getFirst().get("reason")).filter(Objects::nonNull).findFirst().orElse(null),
                items.stream().map(i -> item(i, reader, writer)).filter(Objects::nonNull).toList(),
                Math.max(0, total - ITEMS));
    }

    /** One changed row; null when nothing of it may be shown (a technical column, or a right that is missing). */
    private Item item(List<Map<String, Object>> fields, RecordReader reader, ValueWriter writer) {
        Map<String, Object> head = fields.getFirst();
        String table = (String) head.get("table_name"), op = (String) head.get("op");
        if (words.permission(table) != null && !reader.has(words.permission(table))) return null;
        List<Change> changes = new ArrayList<>();
        for (Map<String, Object> f : fields) {
            String column = (String) f.get("key");
            HistoryWords.Word word = column == null ? null : words.column(table, column);
            if (word == null || word.label() == null || column.equals(words.title(table)) && !"UPDATE".equals(op)) continue;
            if (word.permission() != null && !reader.has(word.permission())) continue;
            String before = writer.write(word, (String) f.get("before_value")), after = writer.write(word, (String) f.get("after_value"));
            if (before == null && after == null) continue;
            changes.add(new Change(word.label(), before, after));
        }
        if (changes.isEmpty() && "UPDATE".equals(op)) return null;
        String name = title(table, fields, reader, writer);
        return new Item(ACTIONS.get(op), words.table(table) + (name == null ? "" : " : " + name), changes);
    }

    /** The name of a line: its article, its number… A change holds the changed columns only, so the name comes from the row itself. */
    private String title(String table, List<Map<String, Object>> fields, RecordReader reader, ValueWriter writer) {
        String column = words.title(table);
        if (column == null) return null;
        String raw = fields.stream().filter(f -> column.equals(f.get("key"))).map(f -> (String) (f.get("after_value") != null ? f.get("after_value") : f.get("before_value")))
                .filter(Objects::nonNull).findFirst().orElse(null);
        String rowId = (String) fields.getFirst().get("row_id");
        if (raw == null && rowId != null) raw = "project_member".equals(table) ? rowId : names.live(table, column, rowId); // V106: a member has no id, its row is the person
        if (raw == null && rowId != null) raw = deleted(reader, table, column, rowId);
        return writer.write(words.column(table, column), raw);
    }

    /** The line was removed since: its removal holds the whole row. */
    private String deleted(RecordReader reader, String table, String column, String rowId) {
        return jdbc.queryForList("select l.before ->> :column from change_log l where l.org_id = :org and l.table_name = :table and l.row_id = :row and l.op = 'DELETE' order by l.id desc limit 1",
                new MapSqlParameterSource("org", reader.org()).addValue("column", column).addValue("table", table).addValue("row", rowId), String.class).stream().filter(Objects::nonNull).findFirst().orElse(null);
    }

    private static OffsetDateTime at(Map<String, Object> row) {
        Object at = row.get("occurred_at");
        return at instanceof java.sql.Timestamp t ? t.toInstant().atOffset(java.time.ZoneOffset.UTC) : (OffsetDateTime) at;
    }
}
