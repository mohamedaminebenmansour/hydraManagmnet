package tn.hydra.history;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.purchase.PurchaseOrderService;
import tn.hydra.tenant.TenantContext;
import tn.hydra.timeline.ChangeHistoryService;
import tn.hydra.timeline.RecordKind;
import tn.hydra.timeline.RecordReader;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * F3 (doc 36 §P3 test): a change by the app, by an import and by direct SQL as hydra_app gives three
 * history rows with the right origin; hydra_app cannot change or delete the history; a company never
 * reads another company's history. Runs as hydra_app like AppRoleFlowsTest (CI only, skipped elsewhere).
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + ChangeHistoryTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class ChangeHistoryTest {

    static final String URL = "jdbc:postgresql://127.0.0.1:5432/hydra_test";
    static final String APP_USER = "hydra_app";

    @Autowired private JdbcTemplate app;                                    // hydra_app
    @Autowired @Qualifier("system") private JdbcTemplate owner;             // table owner
    @Autowired private PurchaseOrderService purchaseOrders;
    @Autowired private ChangeContext changeContext;
    @Autowired private ChangeHistoryService history;
    @Autowired private PlatformTransactionManager txManager;

    @BeforeAll
    static void appRoleCanLogIn() {
        String password = System.getenv("HYDRA_APP_TEST_PASSWORD");
        assumeTrue(password != null && !password.isBlank() && System.getenv("DB_PASSWORD") != null,
                "HYDRA_APP_TEST_PASSWORD / DB_PASSWORD not set (CI only): skipped");
        boolean ok;
        try (Connection c = DriverManager.getConnection(URL, APP_USER, password)) {
            ok = c.isValid(2);
        } catch (SQLException e) {
            ok = false;
        }
        assumeTrue(ok, "hydra_app cannot log in on this database (created by CI only): skipped");
    }

    private record Bc(UUID org, UUID user, String email, UUID po, UUID line) {}

    /** A company with an owner, a project, an article and a DRAFT purchase order with one line. */
    private Bc company(String label) {
        UUID org = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "F3 " + label);
        String email = "f3." + label.toLowerCase() + "." + UUID.randomUUID() + "@hydra.test";
        UUID user = owner.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active)
                values (?, ?, 'x', 'Gérant F3', true, true) returning id
                """, UUID.class, org, email);
        UUID project = owner.queryForObject(
                "insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                UUID.class, org, "Projet F3 " + label + " " + UUID.randomUUID(), user);
        UUID item = owner.queryForObject(
                "insert into stock_item (org_id, name, uom, created_by) values (?, 'Ciment', 'sac', ?) returning id",
                UUID.class, org, user);
        UUID po = owner.queryForObject("""
                insert into purchase_order (org_id, project_id, status, reference, created_by)
                values (?, ?, 'DRAFT', 'BC-F3', ?) returning id
                """, UUID.class, org, project, user);
        UUID line = owner.queryForObject("""
                insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, created_by)
                values (?, ?, ?, 10, 'sac', ?) returning id
                """, UUID.class, org, po, item, user);
        return new Bc(org, user, email, po, line);
    }

    private static Authentication auth(Bc c) {
        return new UsernamePasswordAuthenticationToken(c.email(), null, List.of(
                new SimpleGrantedAuthority("ROLE_OWNER"),
                new SimpleGrantedAuthority("PERM_STOCK_VIEW"),
                new SimpleGrantedAuthority("PERM_STOCK_MOVE")));
    }

    private void setQty(Bc c, String qty) {
        purchaseOrders.updateLine(auth(c), c.po(), c.line(),
                new PurchaseOrderService.UpdateLineRequest(new BigDecimal(qty), null, null, null));
    }

    private List<Map<String, Object>> lineUpdates(Bc c) {
        return owner.queryForList("""
                select origin, user_id, parent_id, before ->> 'qty_ordered' as b, after ->> 'qty_ordered' as a
                  from change_log
                 where table_name = 'purchase_order_line' and row_id = ? and op = 'UPDATE'
                 order by id
                """, c.line().toString());
    }

    @Test
    void appImportAndSqlChanges_areRecordedWithTheirOrigin() throws SQLException {
        Bc c = company("Origins");

        // 1. by the app (screen / API)
        TenantContext.runAs(c.org(), c.user(), () -> setQty(c, "12"));

        // 2. by an import: same service call, inside a transaction marked as an import
        TenantContext.runAs(c.org(), c.user(), () -> new TransactionTemplate(txManager).executeWithoutResult(s -> {
            changeContext.asImport();
            setQty(c, "14");
        }));

        // 3. by direct SQL as hydra_app (company set by hand, nothing else)
        try (Connection sql = DriverManager.getConnection(URL, APP_USER, System.getenv("HYDRA_APP_TEST_PASSWORD"));
             PreparedStatement org = sql.prepareStatement("select set_config('app.org_id', ?, false)");
             PreparedStatement upd = sql.prepareStatement(
                     "update purchase_order_line set qty_ordered = 16 where id = ?")) {
            org.setString(1, c.org().toString());
            org.execute();
            upd.setObject(1, c.line());
            assertThat(upd.executeUpdate()).isEqualTo(1);
        }

        List<Map<String, Object>> rows = lineUpdates(c);
        assertThat(rows).extracting(r -> r.get("origin")).containsExactly("API", "IMPORT", "SQL");
        assertThat(rows).extracting(r -> r.get("b")).containsExactly("10.000", "12.000", "14.000");
        assertThat(rows).extracting(r -> r.get("a")).containsExactly("12.000", "14.000", "16.000");
        assertThat(rows.get(0).get("user_id")).isEqualTo(c.user());
        assertThat(rows.get(1).get("user_id")).isEqualTo(c.user());
        assertThat(rows.get(2).get("user_id")).isNull();
        assertThat(rows).allSatisfy(r -> assertThat(r.get("parent_id")).isEqualTo(c.po().toString()));

        // The BC history shows them in French, newest first.
        List<ChangeHistoryService.Save> shown = TenantContext.callAs(c.org(), c.user(), () -> {
            purchaseOrders.requireReadable(auth(c), c.po());
            return history.read(new RecordReader(c.org(), Set.of()), RecordKind.ORDER, c.po().toString(), 0).saves();
        });
        List<ChangeHistoryService.Save> updates = shown.stream().filter(e -> e.items().getFirst().action().equals("Modification")).toList();
        assertThat(updates).extracting(ChangeHistoryService.Save::origin).containsExactly("SQL direct", "Import", "Écran");
        assertThat(updates.get(2).userName()).isEqualTo("Gérant F3");
        assertThat(updates.get(2).items()).containsExactly(new ChangeHistoryService.Item("Modification", "Ligne : Ciment",
                List.of(new ChangeHistoryService.Change("Quantité", "10", "12"))));
    }

    @Test
    void hydraApp_cannotChangeOrDeleteTheHistory() throws SQLException {
        Bc c = company("AppendOnly");
        TenantContext.runAs(c.org(), c.user(), () -> setQty(c, "11"));
        try (Connection sql = DriverManager.getConnection(URL, APP_USER, System.getenv("HYDRA_APP_TEST_PASSWORD"));
             PreparedStatement org = sql.prepareStatement("select set_config('app.org_id', ?, false)")) {
            org.setString(1, c.org().toString());
            org.execute();
            for (String attack : List.of(
                    "delete from change_log",
                    "update change_log set origin = 'API'",
                    "truncate change_log",
                    "insert into change_log (table_name, op, origin) values ('x', 'INSERT', 'API')")) {
                try (Statement st = sql.createStatement()) {
                    assertThatThrownBy(() -> st.execute(attack)).as(attack)
                            .isInstanceOf(SQLException.class)
                            .hasMessageContaining("permission denied");
                }
            }
        }
        assertThat(lineUpdates(c)).hasSize(1);
    }

    @Test
    void aCompany_neverReadsAnotherCompanysHistory() {
        Bc a = company("HistA");
        Bc b = company("HistB");
        TenantContext.runAs(a.org(), a.user(), () -> setQty(a, "13"));

        Integer seenByB = TenantContext.callAs(b.org(), b.user(), () -> app.queryForObject(
                "select count(*) from change_log where row_id = ?", Integer.class, a.line().toString()));
        assertThat(seenByB).isZero();

        TenantContext.runAs(b.org(), b.user(), () ->
                assertThatThrownBy(() -> purchaseOrders.requireReadable(auth(b), a.po()))
                        .isInstanceOf(ResourceNotFoundException.class));
    }

    @Test
    void historyNeedsStockView() {
        Bc c = company("NoPerm");
        Authentication noPerm = new UsernamePasswordAuthenticationToken(c.email(), null, List.of());
        TenantContext.runAs(c.org(), c.user(), () ->
                assertThatThrownBy(() -> purchaseOrders.requireReadable(noPerm, c.po()))
                        .isInstanceOf(BusinessRuleException.class)
                        .extracting(e -> ((BusinessRuleException) e).getCode()).isEqualTo("FORBIDDEN"));
    }
}
