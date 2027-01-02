package tn.hydra.history;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * F3 (V61): every table records its changes in change_log, except a decided list. A new table
 * without the history trigger makes this test fail: add {@code select hydra_enable_history('t');}
 * to its migration, or add it to hydra_history_excluded() and to EXCLUDED below with a reason.
 * The trigger checks run in one transaction that is rolled back.
 */
@SpringBootTest
class HistoryCoverageTest {

    /** Same list as hydra_history_excluded() in V61, each for the reason written there. */
    private static final Set<String> EXCLUDED = Set.of(
            "change_log", "event_log", "domain_event", "flyway_schema_history",
            "spring_session", "spring_session_attributes", "password_token",
            "ctl_account", "ctl_line", "ctl_st_account", "ctl_st_line", "ctl_recap", "answer_voice", "site_message_part", "sound_heard", "voice_phone", "push_device", "support_view", "site_worker_name", "press_key");

    @Value("${spring.datasource.url}") private String url;
    @Value("${spring.datasource.username}") private String user;
    @Value("${spring.datasource.password}") private String password;

    @Test
    void everyTable_recordsItsHistory_orIsExcludedOnPurpose() throws SQLException {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            List<String> problems = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("""
                    select c.relname,
                           exists (select 1 from pg_trigger t where t.tgrelid = c.oid
                                    and t.tgname = 'hydra_history' and not t.tgisinternal)
                      from pg_class c join pg_namespace n on n.oid = c.relnamespace
                     where n.nspname = 'public' and c.relkind = 'r'
                    """); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String table = rs.getString(1);
                    boolean recorded = rs.getBoolean(2);
                    if (EXCLUDED.contains(table) && recorded) problems.add(table + ": excluded but has a history trigger");
                    if (!EXCLUDED.contains(table) && !recorded) problems.add(table + ": no history trigger "
                            + "(add select hydra_enable_history('" + table + "') to its migration)");
                }
            }
            assertThat(problems).as("tables without a decided history").isEmpty();

            try (PreparedStatement ps = c.prepareStatement("select unnest(hydra_history_excluded())");
                 ResultSet rs = ps.executeQuery()) {
                Set<String> inDb = new TreeSet<>();
                while (rs.next()) inDb.add(rs.getString(1));
                assertThat(inDb).as("hydra_history_excluded() and EXCLUDED say the same").isEqualTo(new TreeSet<>(EXCLUDED));
            }
        }
    }

    @Test
    void update_recordsOnlyChangedColumns_masksSecrets_andSkipsNoOps() throws SQLException {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            c.setAutoCommit(false);
            try {
                UUID org = one(c, "insert into organization (name) values ('F3 trigger') returning id");
                UUID usr = one(c, "insert into app_user (org_id, email, password_hash, full_name, is_active) "
                        + "values ('" + org + "', 'f3.trigger." + UUID.randomUUID() + "@hydra.test', 'secret-1', "
                        + "'Agent F3', true) returning id");

                exec(c, "update app_user set full_name = 'Agent F3 bis', password_hash = 'secret-2', "
                        + "last_login_at = now() where id = '" + usr + "'");
                exec(c, "update app_user set full_name = 'Agent F3 bis' where id = '" + usr + "'");   // no real change
                exec(c, "update app_user set last_login_at = now() where id = '" + usr + "'");       // ignored column

                List<String[]> rows = new ArrayList<>();
                try (PreparedStatement ps = c.prepareStatement("""
                        select op, origin, coalesce(before::text, ''), coalesce(after::text, ''), org_id::text
                          from change_log where table_name = 'app_user' and row_id = ? order by id
                        """)) {
                    ps.setString(1, usr.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) rows.add(new String[]{rs.getString(1), rs.getString(2),
                                rs.getString(3), rs.getString(4), rs.getString(5)});
                    }
                }
                assertThat(rows).extracting(r -> r[0]).containsExactly("INSERT", "UPDATE");
                assertThat(rows).allSatisfy(r -> {
                    assertThat(r[1]).isEqualTo("SQL");
                    assertThat(r[4]).isEqualTo(org.toString());
                    assertThat(r[2] + r[3]).doesNotContain("secret-1").doesNotContain("secret-2");
                });
                String[] update = rows.get(1);
                assertThat(Arrays.asList(update[2], update[3]))
                        .allSatisfy(json -> assertThat(json).contains("full_name").contains("password_hash")
                                .doesNotContain("last_login_at").doesNotContain("email"));
            } finally {
                c.rollback();
            }
        }
    }

    private static UUID one(Connection c, String sql) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return (UUID) rs.getObject(1);
        }
    }

    private static void exec(Connection c, String sql) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.executeUpdate();
        }
    }
}
