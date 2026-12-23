package tn.hydra.timeline;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T83 (HI4): compares {@code timeline/words.txt} with the real database. A new column, a new code of a {@code check} or a new right without its
 * French word makes this test fail, and says which one. « column = - » hides a column on purpose.
 */
@SpringBootTest
class HistoryWordsTest {

    /** The kinds that can write each type of the database. */
    private static final Map<String, Set<String>> FITS = Map.of(
            "uuid", Set.of("ref", "file"), "boolean", Set.of("bool"), "date", Set.of("date"), "timestamp with time zone", Set.of("time"),
            "numeric", Set.of("money", "number", "percent"), "integer", Set.of("number", "text"), "smallint", Set.of("number", "text"),
            "time without time zone", Set.of("clock"), "ARRAY", Set.of("list", "changed"), "jsonb", Set.of("changed"));
    private static final Pattern CODE = Pattern.compile("'([^']+)'::");

    @Autowired @Qualifier("system") private JdbcTemplate jdbc;
    @Autowired private HistoryWords words;

    private final List<String> tables = Arrays.stream(RecordKind.values()).flatMap(k -> k.tables().stream()).distinct().toList();

    @Test
    void everyColumnHasItsWord_andAKindThatCanWriteIt() {
        List<String> problems = new ArrayList<>();
        for (String table : tables) {
            assertThat(words.knows(table)).as("section [" + table + "]").isTrue();
            for (Map<String, Object> c : jdbc.queryForList("select column_name, data_type from information_schema.columns where table_schema = 'public' and table_name = ?", table)) {
                String column = (String) c.get("column_name"), type = (String) c.get("data_type");
                HistoryWords.Word word = words.column(table, column);
                if (word == null) problems.add(table + "." + column + ": no French word (« " + column + " = - » hides it)");
                else if (word.label() != null && FITS.containsKey(type) && !FITS.get(type).contains(word.kind())) problems.add(table + "." + column + ": " + type + " cannot be written as " + word.kind());
                else if ("ref".equals(word.kind()) && !RecordNames.knows(word.detail())) problems.add(table + "." + column + ": RecordNames does not know " + word.detail());
            }
            String title = words.title(table);
            if (title != null && words.column(table, title) == null) problems.add(table + ": title " + title);
        }
        assertThat(problems).isEmpty();
    }

    @Test
    void everyCodeOfTheDatabaseHasItsWord() {
        List<String> problems = new ArrayList<>();
        for (String table : tables) {
            for (Map<String, Object> c : jdbc.queryForList("""
                    select a.attname, pg_get_constraintdef(k.oid) as rule
                      from pg_constraint k join pg_attribute a on a.attrelid = k.conrelid and a.attnum = k.conkey[1]
                     where k.contype = 'c' and array_length(k.conkey, 1) = 1 and k.conrelid = ('public.' || ?)::regclass and pg_get_constraintdef(k.oid) like '%= ANY%'
                    """, table)) {
                String column = (String) c.get("attname");
                HistoryWords.Word word = words.column(table, column);
                if (word == null || word.label() == null || word.kind().equals("changed")) continue;
                CODE.matcher((String) c.get("rule")).results().map(m -> m.group(1)).filter(code -> !word.codes().containsKey(code))
                        .forEach(code -> problems.add(table + "." + column + ": " + code));
            }
        }
        var rights = words.column("role_permission", "permission_id").codes();
        jdbc.queryForList("select id from permission", String.class).stream().filter(p -> !rights.containsKey(p)).forEach(p -> problems.add("right " + p));
        assertThat(problems).as("codes without a French word in timeline/words.txt").isEmpty();
    }

    /** A line without its parent would never be shown on the page of its record. */
    @Test
    void everyLineRecordsItsParent() {
        List<String> problems = new ArrayList<>();
        for (RecordKind kind : RecordKind.values()) {
            if (kind == RecordKind.COMPANY) continue;
            kind.tables().stream().filter(t -> !t.equals(kind.table())).forEach(t -> {
                Integer args = jdbc.queryForObject("select tgnargs from pg_trigger where tgname = 'hydra_history' and tgrelid = ('public.' || ?)::regclass", Integer.class, t);
                if (args == null || args == 0) problems.add(t + ": hydra_enable_history('" + t + "', '<parent column>')");
            });
        }
        assertThat(problems).isEmpty();
    }
}
