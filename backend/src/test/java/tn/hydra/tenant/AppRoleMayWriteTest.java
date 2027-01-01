package tn.hydra.tenant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T419: the tests talk to the database as its owner, the server of a company as {@code hydra_app}. So a right forgotten in a migration is seen by nobody until a person presses the button.
 * Here every « insert into », « update … set » and « delete from » written in the code is read, and the database says whether {@code hydra_app} may do it.
 */
@SpringBootTest(properties = {"DB_URL=jdbc:postgresql://127.0.0.1:5432/hydra_test", "DB_USER=postgres", "DB_PASSWORD=hydra"})
class AppRoleMayWriteTest {

    private static final Pattern WRITES = Pattern.compile("\\b(insert into|update|delete from)\\s+([a-z_0-9]+)\\b(?=(.{0,1500}))", Pattern.DOTALL);
    private static final Pattern SET = Pattern.compile("^\\s+(?:as\\s+)?(?:[a-z]\\w*\\s+)?set\\s(.*?)(?:\\bwhere\\b|\\bfrom\\b|\"\\s*[,)]|\"\"\")", Pattern.DOTALL);
    private static final Pattern ON_CONFLICT = Pattern.compile("^.*?on conflict.{0,200}?do update set(.*?)(?:\\bwhere\\b|\"\"\"|\"\\s*[,)])", Pattern.DOTALL);
    private static final Pattern COLUMN = Pattern.compile("\\b([a-z_0-9]+)\\s*=(?!=)");

    @Autowired private JdbcTemplate jdbc;

    @Test
    void theServerOfACompany_mayDoWhatTheCodeWrites() throws IOException {
        Map<String, Set<String>> columns = new HashMap<>();
        jdbc.query("select table_name, column_name from information_schema.columns where table_schema = 'public'", rs -> { columns.computeIfAbsent(rs.getString(1), k -> new HashSet<>()).add(rs.getString(2)); });
        Set<String> needs = new TreeSet<>();
        List<Path> code;
        try (var all = Files.walk(Path.of("src/main/java"))) { code = all.filter(f -> f.toString().endsWith(".java")).toList(); }
        for (Path file : code) {
            Matcher m = WRITES.matcher(Files.readString(file).replaceAll("\"\\s*\\+\\s*\"", ""));
            while (m.find()) {
                String table = m.group(2), rest = m.group(3);
                if (!columns.containsKey(table)) continue;
                if (m.group(1).equals("update")) set(SET, rest, table, columns, needs);
                else needs.add(table + " " + (m.group(1).startsWith("insert") ? "INSERT" : "DELETE"));
                if (m.group(1).startsWith("insert")) set(ON_CONFLICT, rest.split("insert into", 2)[0], table, columns, needs);
            }
        }
        assertThat(needs).as("the code is really read").hasSizeGreaterThan(500).contains("lin_measure UPDATE from_pk");
        assertThat(needs.stream().filter(n -> {
            String[] x = n.split(" ");
            return !Boolean.TRUE.equals(x.length == 3 ? jdbc.queryForObject("select has_column_privilege('hydra_app', ?::text, ?::text, 'UPDATE')", Boolean.class, x[0], x[2])
                    : jdbc.queryForObject("select has_table_privilege('hydra_app', ?::text, ?::text)", Boolean.class, x[0], x[1]));
        })).as("written by the code, refused to hydra_app: grant it in a new migration").isEmpty();
    }

    private static void set(Pattern where, String rest, String table, Map<String, Set<String>> columns, Set<String> needs) {
        Matcher s = where.matcher(rest);
        if (!s.find()) return;
        Matcher c = COLUMN.matcher(s.group(1));
        while (c.find()) if (columns.get(table).contains(c.group(1))) needs.add(table + " UPDATE " + c.group(1));
    }
}
