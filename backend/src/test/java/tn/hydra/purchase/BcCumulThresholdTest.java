package tn.hydra.purchase;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import tn.hydra.security.HydraUserDetailsService;
import tn.hydra.tenant.TenantContext;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * V1.0 (D138): the BC visa threshold (5 000 TND, D135) is compared with the 30-day total of the same supplier on
 * the same chantier, so splitting a purchase into small BCs does not avoid the visa. Runs as hydra_app (CI only).
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + BcCumulThresholdTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class BcCumulThresholdTest {

    static final String URL = "jdbc:postgresql://127.0.0.1:5432/hydra_test";
    static final String APP_USER = "hydra_app";

    @Autowired @Qualifier("system") private JdbcTemplate owner;
    @Autowired private HydraUserDetailsService logins;
    @Autowired private PurchaseOrderService bcs;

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

    private UUID org;
    private UUID project;
    private UUID item;
    private UUID supplierA;
    private UUID supplierB;
    private UUID acheteur;
    private String acheteurEmail;

    @BeforeEach
    void company() {
        org = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "V1.0 SOC-A " + UUID.randomUUID());
        UUID creator = owner.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active)
                values (?, ?, 'x', 'Gérant', true, true) returning id
                """, UUID.class, org, "v10.owner." + UUID.randomUUID() + "@hydra.test");
        project = owner.queryForObject("insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                UUID.class, org, "PRJ-A " + UUID.randomUUID(), creator);
        acheteurEmail = "v10.achat." + UUID.randomUUID() + "@hydra.test";
        acheteur = owner.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active)
                values (?, ?, 'x', 'Acheteur', false, true) returning id
                """, UUID.class, org, acheteurEmail);
        owner.update("insert into user_role (user_id, role_id) select ?, r.id from role r where r.org_id is null and r.code = 'ACHAT'", acheteur);
        owner.update("insert into project_member (project_id, user_id, project_role) values (?, ?, 'ENGINEER')", project, acheteur);
        item = owner.queryForObject("insert into stock_item (org_id, name, uom, created_by) values (?, 'Ciment', 'sac', ?) returning id",
                UUID.class, org, creator);
        supplierA = owner.queryForObject("insert into party (org_id, name, type) values (?, 'Fournisseur A', 'SUPPLIER') returning id",
                UUID.class, org);
        supplierB = owner.queryForObject("insert into party (org_id, name, type) values (?, 'Fournisseur B', 'SUPPLIER') returning id",
                UUID.class, org);
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void twoSmallBcsToTheSameSupplierInThirtyDays_theSecondNeedsAVisa() {
        assertThat(confirm(draftBc(supplierA, "3000", LocalDate.now().minusDays(5))).status()).isEqualTo("CONFIRMED");
        var second = confirm(draftBc(supplierA, "3000", LocalDate.now()));
        assertThat(second.status()).isEqualTo("PENDING_APPROVAL");
        assertThat(second.approvalCumul()).isEqualByComparingTo("6000");
    }

    @Test
    void anotherSupplierOrMoreThanThirtyDaysApart_isNotAdded() {
        assertThat(confirm(draftBc(supplierA, "3000", LocalDate.now().minusDays(31))).status()).isEqualTo("CONFIRMED");
        assertThat(confirm(draftBc(supplierB, "3000", LocalDate.now())).status()).isEqualTo("CONFIRMED");
        assertThat(confirm(draftBc(supplierA, "3000", LocalDate.now())).status()).isEqualTo("CONFIRMED");
    }

    private PurchaseOrderService.BcResponse confirm(UUID bc) {
        return as(auth -> bcs.confirm(auth, bc));
    }

    private UUID draftBc(UUID supplier, String amount, LocalDate day) {
        UUID bc = owner.queryForObject("""
                insert into purchase_order (org_id, project_id, supplier_party_id, reference, ordered_at, created_by)
                values (?, ?, ?, ?, ?, ?) returning id
                """, UUID.class, org, project, supplier, "REF-" + UUID.randomUUID().toString().substring(0, 8), day, acheteur);
        owner.update("""
                insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by)
                values (?, ?, ?, 1, 'sac', ?, ?)
                """, org, bc, item, new BigDecimal(amount), acheteur);
        return bc;
    }

    private <T> T as(Function<Authentication, T> call) {
        UserDetails login = logins.loadUserByUsername(acheteurEmail);
        Authentication auth = new UsernamePasswordAuthenticationToken(acheteurEmail, null, login.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
        try {
            return TenantContext.callAs(org, acheteur, () -> call.apply(auth));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
