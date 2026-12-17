package tn.hydra.purchase;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.numbering.DocumentNumbering;
import tn.hydra.exception.BadRequestException;
import tn.hydra.security.HydraUserDetailsService;
import tn.hydra.tenant.TenantContext;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * F8 (doc 36 P11 + P12, EX-S9.4, D136): BC numbers per company and year, given at validation, without gap or
 * duplicate under load; a validated BC is frozen (service and database); « Corriger » makes a new linked draft.
 * Runs as hydra_app (CI only).
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + BcNumberingLockTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class BcNumberingLockTest {

    static final String URL = "jdbc:postgresql://127.0.0.1:5432/hydra_test";
    static final String APP_USER = "hydra_app";

    @Autowired @Qualifier("system") private JdbcTemplate owner;   // table owner, for the set-up
    @Autowired private JdbcTemplate app;                          // hydra_app, under RLS and the triggers
    @Autowired private HydraUserDetailsService logins;
    @Autowired private PurchaseOrderService bcs;
    @Autowired private DocumentNumbering numbering;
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

    private record Person(UUID id, String email) {}

    private UUID org;
    private UUID project;
    private UUID item;
    private Person acheteur;

    @BeforeEach
    void company() {
        org = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "F8 SOC-A " + UUID.randomUUID());
        UUID creator = owner.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active)
                values (?, ?, 'x', 'Gérant', true, true) returning id
                """, UUID.class, org, "f8.owner." + UUID.randomUUID() + "@hydra.test");
        project = owner.queryForObject("insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                UUID.class, org, "PRJ-A " + UUID.randomUUID(), creator);
        String email = "f8.achat." + UUID.randomUUID() + "@hydra.test";
        UUID id = owner.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active)
                values (?, ?, 'x', 'Acheteur', false, true) returning id
                """, UUID.class, org, email);
        owner.update("insert into user_role (user_id, role_id) select ?, r.id from role r where r.org_id is null and r.code = 'ACHAT'", id);
        owner.update("insert into project_member (project_id, user_id, project_role) values (?, ?, 'ENGINEER')", project, id);
        acheteur = new Person(id, email);
        item = owner.queryForObject("insert into stock_item (org_id, name, uom, created_by) values (?, 'Ciment', 'sac', ?) returning id",
                UUID.class, org, creator);
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void hundredParallelValidations_giveHundredConsecutiveNumbers() throws Exception {
        List<UUID> drafts = IntStream.range(0, 100).mapToObj(i -> draftBc("1000")).toList();
        List<String> numbers = Collections.synchronizedList(new ArrayList<>());
        ExecutorService pool = Executors.newFixedThreadPool(16);
        try {
            List<Future<?>> done = new ArrayList<>();
            for (UUID bc : drafts) {
                done.add(pool.submit(() -> numbers.add(as(acheteur, auth -> bcs.confirm(auth, bc)).number())));
            }
            for (Future<?> f : done) f.get();
        } finally {
            pool.shutdown();
        }
        int year = LocalDate.now().getYear();
        List<String> expected = IntStream.rangeClosed(1, 100)
                .mapToObj(n -> DocumentNumbering.format("BC", year, n)).toList();
        assertThat(numbers).hasSize(100).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(expected);
    }

    @Test
    void aRolledBackValidationGivesItsNumberBack() {
        int year = LocalDate.now().getYear();
        TransactionTemplate tx = new TransactionTemplate(txManager);
        String lost = TenantContext.callAs(org, acheteur.id(), () -> tx.execute(s -> {
            String n = numbering.next(org, "BC", year);
            s.setRollbackOnly();
            return n;
        }));
        String kept = TenantContext.callAs(org, acheteur.id(), () -> tx.execute(s -> numbering.next(org, "BC", year)));
        assertThat(lost).isEqualTo(DocumentNumbering.format("BC", year, 1));
        assertThat(kept).isEqualTo(lost);
        // A draft never takes a number.
        UUID bc = draftBc("500");
        assertThat(owner.queryForObject("select number from purchase_order where id = ?", String.class, bc)).isNull();
    }

    @Test
    void aValidatedBcIsFrozen_inTheServiceAndInTheDatabase() {
        UUID bc = draftBc("1000");
        as(acheteur, auth -> bcs.confirm(auth, bc));

        assertThatThrownBy(() -> as(acheteur, auth -> bcs.update(auth, bc,
                new PurchaseOrderService.UpdateBcRequest("autre", null, null, null, null, null))))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> asApp(() -> app.update(
                "update purchase_order set ordered_at = ordered_at - 1 where id = ?", bc)))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("HYDRA:BC_LOCKED");
        assertThatThrownBy(() -> asApp(() -> app.update(
                "update purchase_order_line set qty_ordered = 99 where purchase_order_id = ?", bc)))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("HYDRA:BC_LOCKED");
        assertThatThrownBy(() -> asApp(() -> app.update("delete from purchase_order where id = ?", bc)))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("HYDRA:BC_LOCKED");
        // Still allowed after validation: the expected delivery date.
        assertThat(asApp(() -> app.update(
                "update purchase_order set expected_at = current_date + 10 where id = ?", bc))).isEqualTo(1);
    }

    @Test
    void correctingCancelsTheBcAndOpensALinkedDraft() {
        UUID bc = draftBc("1000");
        String number = as(acheteur, auth -> bcs.confirm(auth, bc)).number();

        assertThatThrownBy(() -> as(acheteur, auth -> bcs.correct(auth, bc, new PurchaseOrderService.CorrectRequest(" "))))
                .isInstanceOf(BadRequestException.class);

        var copy = as(acheteur, auth -> bcs.correct(auth, bc, new PurchaseOrderService.CorrectRequest("Mauvais prix")));
        assertThat(copy.status()).isEqualTo("DRAFT");
        assertThat(copy.number()).isNull();
        assertThat(copy.replacesId()).isEqualTo(bc);
        assertThat(copy.replacesNumber()).isEqualTo(number);
        assertThat(copy.lineCount()).isEqualTo(1);
        var original = as(acheteur, auth -> bcs.detail(auth, bc));
        assertThat(original.status()).isEqualTo("CANCELLED");
        assertThat(original.number()).isEqualTo(number);
        assertThat(original.replacedById()).isEqualTo(copy.id());
    }

    // ── helpers ────────────────────────────────────────────────────────────────────────────

    private UUID draftBc(String amount) {
        UUID bc = owner.queryForObject("""
                insert into purchase_order (org_id, project_id, reference, created_by) values (?, ?, ?, ?) returning id
                """, UUID.class, org, project, "REF-" + UUID.randomUUID().toString().substring(0, 8), acheteur.id());
        owner.update("""
                insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by)
                values (?, ?, ?, 1, 'sac', ?, ?)
                """, org, bc, item, new BigDecimal(amount), acheteur.id());
        return bc;
    }

    private <T> T asApp(java.util.function.Supplier<T> call) {
        return TenantContext.callAs(org, acheteur.id(), call);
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
