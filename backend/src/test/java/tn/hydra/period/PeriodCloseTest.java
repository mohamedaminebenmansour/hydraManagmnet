package tn.hydra.period;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.purchase.PurchaseOrderService;
import tn.hydra.security.HydraUserDetailsService;
import tn.hydra.tenant.TenantContext;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * F8 (doc 36 P12, BR-X-16, D136): Direction closes a month (company or chantier), a BC dated in it can no longer be
 * created or validated (service and database); only the gérant re-opens, with a reason. Runs as hydra_app (CI only).
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + PeriodCloseTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class PeriodCloseTest {

    static final String URL = "jdbc:postgresql://127.0.0.1:5432/hydra_test";
    static final String APP_USER = "hydra_app";

    @Autowired @Qualifier("system") private JdbcTemplate owner;
    @Autowired private JdbcTemplate app;
    @Autowired private HydraUserDetailsService logins;
    @Autowired private PeriodController periods;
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

    private record Person(UUID id, String email) {}

    private UUID org;
    private UUID projectA;
    private UUID projectB;
    private UUID item;
    private Person gerant;
    private Person direction;
    private Person acheteur;
    private final LocalDate lastMonth = YearMonth.now().minusMonths(1).atDay(10);
    private final String lastMonthKey = YearMonth.now().minusMonths(1).toString();

    @BeforeEach
    void company() {
        org = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "F8 SOC-B " + UUID.randomUUID());
        gerant = person(null, true);
        projectA = owner.queryForObject("insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                UUID.class, org, "PRJ-A " + UUID.randomUUID(), gerant.id());
        projectB = owner.queryForObject("insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                UUID.class, org, "PRJ-B " + UUID.randomUUID(), gerant.id());
        direction = person("DIRECTION", false);
        acheteur = person("ACHAT", false);
        for (UUID p : List.of(projectA, projectB)) {
            owner.update("insert into project_member (project_id, user_id, project_role) values (?, ?, 'ENGINEER')", p, acheteur.id());
        }
        item = owner.queryForObject("insert into stock_item (org_id, name, uom, created_by) values (?, 'Tube', 'm', ?) returning id",
                UUID.class, org, gerant.id());
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void aClosedMonthRefusesBcsDatedInIt_untilTheGerantReopensIt() {
        UUID draft = draftBc(projectA, lastMonth);           // drafted before the close

        var closed = as(direction, auth -> periods.close(auth, new PeriodCloseService.CloseRequest(lastMonthKey, null)));
        assertThat(closed.closed()).isTrue();
        assertThat(closed.scope()).isEqualTo("COMPANY");

        // Service: create and validate refused, with the French reason.
        assertThatThrownBy(() -> as(acheteur, auth -> bcs.create(auth, new PurchaseOrderService.CreateBcRequest(
                projectA, null, "X", lastMonth, null, null, null, List.of()))))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("clôturé");
        assertThatThrownBy(() -> as(acheteur, auth -> bcs.confirm(auth, draft)))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("clôturé");
        // Database: the same rule, whatever writes.
        assertThatThrownBy(() -> TenantContext.callAs(org, acheteur.id(), () -> app.update(
                "insert into purchase_order (org_id, project_id, ordered_at, created_by) values (?, ?, ?, ?)",
                org, projectA, lastMonth, acheteur.id())))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("HYDRA:PERIOD_CLOSED");
        // A draft can still be moved to an open month.
        as(acheteur, auth -> bcs.update(auth, draft,
                new PurchaseOrderService.UpdateBcRequest(null, null, LocalDate.now(), null, null, null)));

        // Direction cannot re-open; the gérant must give a reason.
        assertThatThrownBy(() -> as(direction, auth -> periods.reopen(auth,
                new PeriodCloseService.ReopenRequest(lastMonthKey, null, "erreur"))))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> as(gerant, auth -> periods.reopen(auth,
                new PeriodCloseService.ReopenRequest(lastMonthKey, null, "  "))))
                .isInstanceOf(BadRequestException.class);
        var reopened = as(gerant, auth -> periods.reopen(auth,
                new PeriodCloseService.ReopenRequest(lastMonthKey, null, "Facture oubliée")));
        assertThat(reopened.closed()).isFalse();
        assertThat(reopened.reopenReason()).isEqualTo("Facture oubliée");
        assertThat(owner.queryForObject("select count(*) from event_log where action = 'PERIOD_REOPENED' and org_id = ?",
                Integer.class, org)).isEqualTo(1);

        UUID late = draftBc(projectA, lastMonth);
        assertThat(as(acheteur, auth -> bcs.confirm(auth, late)).status()).isEqualTo("CONFIRMED");
    }

    @Test
    void aChantierCloseOnlyFreezesThatChantier() {
        UUID onB = draftBc(projectB, lastMonth);
        UUID onA = draftBc(projectA, lastMonth);
        as(direction, auth -> periods.close(auth, new PeriodCloseService.CloseRequest(lastMonthKey, projectB)));
        assertThatThrownBy(() -> as(acheteur, auth -> bcs.confirm(auth, onB))).isInstanceOf(BusinessRuleException.class);
        assertThat(as(acheteur, auth -> bcs.confirm(auth, onA)).status()).isEqualTo("CONFIRMED");
        // A month that has not started cannot be closed; closing twice is refused.
        assertThatThrownBy(() -> as(direction, auth -> periods.close(auth,
                new PeriodCloseService.CloseRequest(YearMonth.now().plusMonths(1).toString(), null))))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> as(direction, auth -> periods.close(auth,
                new PeriodCloseService.CloseRequest(lastMonthKey, projectB))))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void someoneWithoutThePermissionCannotClose() {
        assertThatThrownBy(() -> as(acheteur, auth -> periods.close(auth,
                new PeriodCloseService.CloseRequest(lastMonthKey, null))))
                .isInstanceOf(AccessDeniedException.class);
    }

    // ── helpers ────────────────────────────────────────────────────────────────────────────

    private Person person(String role, boolean isOwner) {
        String email = "f8p." + (role == null ? "owner" : role.toLowerCase()) + "." + UUID.randomUUID() + "@hydra.test";
        UUID id = owner.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active)
                values (?, ?, 'x', ?, ?, true) returning id
                """, UUID.class, org, email, "Personne " + role, isOwner);
        if (role != null) {
            owner.update("insert into user_role (user_id, role_id) select ?, r.id from role r where r.org_id is null and r.code = ?",
                    id, role);
        }
        return new Person(id, email);
    }

    private UUID draftBc(UUID project, LocalDate day) {
        UUID bc = owner.queryForObject("""
                insert into purchase_order (org_id, project_id, ordered_at, created_by) values (?, ?, ?, ?) returning id
                """, UUID.class, org, project, day, acheteur.id());
        owner.update("""
                insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by)
                values (?, ?, ?, 2, 'm', ?, ?)
                """, org, bc, item, new BigDecimal("100"), acheteur.id());
        return bc;
    }

    private <T> T as(Person p, Function<Authentication, T> call) {
        UserDetails login = logins.loadUserByUsername(p.email());
        Authentication auth = new UsernamePasswordAuthenticationToken(p.email(), null, login.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
        try {
            return TenantContext.callAs(org, p.id(), () -> call.apply(auth));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
