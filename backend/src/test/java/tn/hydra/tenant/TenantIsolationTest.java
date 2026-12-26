package tn.hydra.tenant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * F1: the database keeps companies apart (V59).
 * The catalogue test discovers every table: a new table without a policy, or without org_id and
 * not in the decided lists below, makes it fail. The behaviour test acts as hydra_app (the role the
 * app uses from F2 on) inside one transaction that is rolled back, so nothing stays in the database.
 */
@SpringBootTest
class TenantIsolationTest {

    /** Tables without org_id whose rows follow a parent row (policy through the parent). */
    private static final Set<String> CHILD_TABLES = Set.of(
            "cash_movement_document", "doc_folder", "document_revision", "document_tag", "folder_access",
            "process_step_instance", "process_step_document", "project_member", "project_process_template",
            "project_role_assignee", "user_role", "process_template_step", "role_permission");

    /** Tables without org_id and without a company policy, each for a stated reason. */
    private static final Set<String> NOT_TENANT_TABLES = Set.of(
            "organization",             // the company itself: policy on id, checked below
            "permission",               // reference data, read-only for hydra_app
            "incompatible_role_pair",   // reference data, read-only for hydra_app
            "flyway_schema_history",    // migrations only, no access for hydra_app
            "spring_session",           // read before login (DB-ROLES.md)
            "spring_session_attributes");

    @Value("${spring.datasource.url}") private String url;
    @Value("${spring.datasource.username}") private String user;
    @Value("${spring.datasource.password}") private String password;

    @Test
    void everyTable_hasADecidedProtection() throws SQLException {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            List<String> problems = new ArrayList<>();
            for (Object[] t : rows(c, """
                    select c.relname, c.relrowsecurity, c.relforcerowsecurity,
                           exists (select 1 from information_schema.columns k
                                    where k.table_schema = 'public' and k.table_name = c.relname
                                      and k.column_name = 'org_id'),
                           exists (select 1 from pg_policies p
                                    where p.schemaname = 'public' and p.tablename = c.relname
                                      and (coalesce(p.qual, '') || coalesce(p.with_check, ''))
                                          like '%hydra_current_org%'),
                           exists (select 1 from pg_policies p
                                    where p.schemaname = 'public' and p.tablename = c.relname)
                      from pg_class c join pg_namespace n on n.oid = c.relnamespace
                     where n.nspname = 'public' and c.relkind = 'r'
                    """)) {
                String name = (String) t[0];
                boolean rls = (Boolean) t[1], forced = (Boolean) t[2], hasOrg = (Boolean) t[3];
                boolean orgPolicy = (Boolean) t[4], anyPolicy = (Boolean) t[5];
                if (hasOrg) {
                    if (!rls || !forced || !orgPolicy) problems.add(name + ": org_id without forced RLS policy on hydra_current_org()");
                } else if (CHILD_TABLES.contains(name)) {
                    if (!rls || !forced || !anyPolicy) problems.add(name + ": child table without forced RLS policy");
                } else if (!NOT_TENANT_TABLES.contains(name)) {
                    problems.add(name + ": no org_id and not in a decided list (add org_id + policy, or decide in TenantIsolationTest)");
                }
            }
            assertThat(problems).as("tables without a decided protection").isEmpty();

            // VI-10 (V185): the company is hidden from the planner, which then plans for the average company: 3 seconds became 168.
            assertThat(rows(c, """
                    select tablename, policyname from pg_policies
                     where schemaname = 'public' and coalesce(qual, '') || coalesce(with_check, '') ~* 'select hydra_current_org'
                    """)).as("write « org_id = hydra_current_org() », without « select »").isEmpty();

            assertThat(rows(c, """
                    select c.relname from pg_class c join pg_namespace n on n.oid = c.relnamespace
                     where n.nspname = 'public' and c.relkind = 'v'
                       and not coalesce(c.reloptions @> array['security_invoker=true'], false)
                    """)).as("views that ignore the policies (need security_invoker)").isEmpty();

            assertThat(rows(c, "select rolsuper, rolbypassrls from pg_roles where rolname = 'hydra_app'"))
                    .singleElement().satisfies(r -> assertThat(r).containsExactly(false, false));
        }
    }

    @Test
    void companyA_cannotSeeOrChange_companyB() throws SQLException {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            c.setAutoCommit(false);
            try {
                Fixture a = fixture(c, "A");
                Fixture b = fixture(c, "B");

                exec(c, "set local role hydra_app");
                setOrg(c, a.org);

                assertThat(ids(c, "organization", "id", a.org, b.org)).containsExactly(a.org);
                assertThat(ids(c, "app_user", "id", a.user, b.user)).containsExactly(a.user);
                assertThat(ids(c, "project", "id", a.project, b.project)).containsExactly(a.project);
                assertThat(ids(c, "cash_pot", "id", a.pot, b.pot)).containsExactly(a.pot);
                assertThat(ids(c, "doc_folder", "id", a.folder, b.folder)).containsExactly(a.folder);
                assertThat(ids(c, "project_member", "project_id", a.project, b.project)).containsExactly(a.project);

                assertThat(update(c, "update project set name = 'x' where id = ?", b.project)).isZero();
                assertThat(update(c, "update organization set name = 'x' where id = ?", b.org)).isZero();
                assertThat(update(c, "delete from cash_pot where id = ?", b.pot)).isZero();
                assertThat(update(c, "delete from doc_folder where id = ?", b.folder)).isZero();

                assertRefused(c, "insert into cash_pot (org_id, type, name) values (?, 'COMPANY', 'intrus')", b.org);
                assertRefused(c, "insert into doc_folder (project_id, name) values (?, 'intrus')", b.project);
                assertRefused(c, "update project set org_id = ? where id = '" + a.project + "'", b.org);

                setOrg(c, null);
                assertThat(ids(c, "project", "id", a.project, b.project)).as("no company set: nothing visible").isEmpty();
                assertThat(ids(c, "doc_folder", "id", a.folder, b.folder)).isEmpty();
            } finally {
                c.rollback();
            }
        }
    }

    // ---------------------------------------------------------------------------------------

    private record Fixture(UUID org, UUID user, UUID project, UUID pot, UUID folder) {}

    /** Inserted as the table owner (the test connection), before switching to hydra_app. */
    private static Fixture fixture(Connection c, String label) throws SQLException {
        UUID org = one(c, "insert into organization (name) values (?) returning id", "Isolation " + label);
        UUID usr = one(c, "insert into app_user (org_id, email, password_hash, full_name) values (?, ?, 'x', ?) returning id",
                org, "isolation-" + label.toLowerCase() + "-" + UUID.randomUUID() + "@test.invalid", "User " + label);
        UUID project = one(c, "insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                org, "Projet " + label, usr);
        UUID pot = one(c, "insert into cash_pot (org_id, type, name) values (?, 'COMPANY', ?) returning id", org, "Caisse " + label);
        UUID folder = one(c, "insert into doc_folder (project_id, name) values (?, ?) returning id", project, "Dossier " + label);
        update(c, "insert into project_member (project_id, user_id) values (?, '" + usr + "')", project);
        return new Fixture(org, usr, project, pot, folder);
    }

    private static void setOrg(Connection c, UUID org) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("select set_config('app.org_id', ?, true)")) {
            ps.setString(1, org == null ? "" : org.toString());
            ps.execute();
        }
    }

    private static List<UUID> ids(Connection c, String table, String col, UUID x, UUID y) throws SQLException {
        List<UUID> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "select distinct " + col + " from " + table + " where " + col + " in (?, ?)")) {
            ps.setObject(1, x);
            ps.setObject(2, y);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(rs.getObject(1, UUID.class));
            }
        }
        return out;
    }

    private static void assertRefused(Connection c, String sql, Object arg) throws SQLException {
        Savepoint sp = c.setSavepoint();
        assertThatThrownBy(() -> update(c, sql, arg))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("row-level security");
        c.rollback(sp);
    }

    private static UUID one(Connection c, String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getObject(1, UUID.class);
            }
        }
    }

    private static int update(Connection c, String sql, Object arg) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, arg);
            return ps.executeUpdate();
        }
    }

    private static void exec(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }

    private static List<Object[]> rows(Connection c, String sql) throws SQLException {
        List<Object[]> out = new ArrayList<>();
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            int n = rs.getMetaData().getColumnCount();
            while (rs.next()) {
                Object[] r = new Object[n];
                for (int i = 0; i < n; i++) r[i] = rs.getObject(i + 1);
                out.add(r);
            }
        }
        return out;
    }
}
