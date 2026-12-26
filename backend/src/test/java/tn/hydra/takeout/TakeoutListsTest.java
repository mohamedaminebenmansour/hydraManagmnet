package tn.hydra.takeout;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/** T201 (PA2): a table nobody thought of never stays behind in silence. */
@SpringBootTest
class TakeoutListsTest {

    @Autowired private JdbcTemplate jdbc;

    private final TakeoutLists lists = new TakeoutLists();

    @Test
    void everyTableOfTheDatabase_isTaken_orSaysWhyNot() {
        Set<String> said = new TreeSet<>(lists.left().keySet().stream().filter(t -> !t.contains(".")).toList());
        lists.books().values().forEach(b -> b.forEach(s -> assertThat(said.add(s.table())).as("twice in takeout/lists.txt: " + s.table()).isTrue()));
        assertThat(said).as("add the new table to resources/takeout/lists.txt: its sheet, or « - | why »")
                .containsExactlyElementsOf(new TreeSet<>(jdbc.queryForList("select tablename from pg_tables where schemaname = 'public'", String.class)));
    }

    @Test
    void everySheet_isAskedByItsCompany_andExcelAcceptsItsName() {
        Set<String> own = new HashSet<>(jdbc.queryForList("select table_name from information_schema.columns where table_schema = 'public' and column_name = 'org_id'", String.class));
        Set<String> common = new HashSet<>(jdbc.queryForList("select table_name from information_schema.columns where table_schema = 'public' and column_name = 'org_id' and is_nullable = 'YES'", String.class));
        for (List<TakeoutLists.Sheet> book : lists.books().values()) {
            assertThat(book.stream().map(s -> s.name().toLowerCase()).toList()).doesNotHaveDuplicates().allMatch(n -> n.length() <= 31 && !n.matches(".*[\\\\/?*\\[\\]:].*"));
            for (TakeoutLists.Sheet s : book) {
                if (s.table().equals("organization")) continue;
                assertThat(own.contains(s.table())).as(s.table() + ": a parent, only when it has no org_id").isEqualTo(s.parent() == null);
                if (s.shared()) assertThat(common).contains(s.table());
            }
        }
    }

    @Test
    void everySecret_staysHere() {
        List<String> secrets = jdbc.queryForList("select table_name || '.' || column_name from information_schema.columns where table_schema = 'public' and column_name ~ '(password|token|code|secret).*(hash|box)'", String.class);
        assertThat(secrets).isNotEmpty().allMatch(c -> lists.left().containsKey(c) || lists.left().containsKey(c.substring(0, c.indexOf('.'))));
    }
}
