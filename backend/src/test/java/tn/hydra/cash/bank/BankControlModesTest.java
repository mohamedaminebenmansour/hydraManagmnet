package tn.hydra.cash.bank;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.period.PeriodCloseService;
import tn.hydra.security.HydraUserDetailsService;
import tn.hydra.tenant.TenantContext;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * D141: « Créer l'opération » from a bank line above the company's limit, by someone who is not the gérant —
 * NONE: created; REVIEW (default): created, then « Vu » by another person who closes the month; APPROVAL: only
 * proposed, another person validates it. Only the gérant changes the setting. Runs as hydra_app (CI only).
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + BankControlModesTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class BankControlModesTest {

    static final String URL = "jdbc:postgresql://127.0.0.1:5432/hydra_test";
    static final String APP_USER = "hydra_app";
    static final DateTimeFormatter FR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Autowired @Qualifier("system") private JdbcTemplate owner;
    @Autowired private HydraUserDetailsService logins;
    @Autowired private BankImportService imports;
    @Autowired private BankReconcileService reconcile;
    @Autowired private BankLineQuery query;
    @Autowired private BankMatcher matcher;
    @Autowired private BankController controller;
    @Autowired private PeriodCloseService periods;
    @Autowired private tn.hydra.cash.ledger.CashLedgerController ledger;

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
    private Person gerant;
    private Person finance;
    private Person chef;
    private Person finance2;
    private Person direction;
    private UUID bank;
    private final LocalDate m = YearMonth.now().minusMonths(1).atDay(1);   // last month, never in the future

    @BeforeEach
    void company() {
        org = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "V1.2 SOC-A " + UUID.randomUUID());
        gerant = person("Gérant", true, null);
        finance = person("Trésorier", false, "FINANCE");
        chef = person("Chef ST-1", false, "CHEF_PROJET");
        finance2 = person("Trésorier 2", false, "FINANCE");
        direction = person("Direction", false, "DIRECTION");
        owner.update("insert into company_profile (org_id, raison_sociale, version, updated_by) values (?, 'SOC-A', 0, ?)",
                org, gerant.id());
        bank = UUID.randomUUID();
        owner.update("insert into cash_pot (id, org_id, type, name, bank_name, currency, active) values (?, ?, 'BANK', 'BQ-1', 'Banque A', 'TND', true)",
                bank, org);
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void onlyTheGerantChangesTheRules_andDefaultIsReview() {
        var s = as(finance, auth -> ledger.settings(auth));
        assertThat(s.bankCreateControl()).isEqualTo("REVIEW");
        assertThat(s.selfPostLimit()).isEqualByComparingTo("1000");
        assertThatThrownBy(() -> as(finance, auth -> ledger.updateSettings(
                new tn.hydra.cash.ledger.CashSettingsService.CashSettings(new BigDecimal("5000"), "NONE"), auth)))
                .isInstanceOf(AccessDeniedException.class);
        var changed = as(gerant, auth -> ledger.updateSettings(
                new tn.hydra.cash.ledger.CashSettingsService.CashSettings(new BigDecimal("5000"), "approval"), auth));
        assertThat(changed.bankCreateControl()).isEqualTo("APPROVAL");
        assertThat(owner.queryForObject("select count(*) from event_log where entity_id = ? and action = 'CASH_SETTINGS_CHANGED'",
                Integer.class, org)).isEqualTo(1);
    }

    @Test
    void review_createdAtOnce_thenSeenByAnotherPerson() {
        UUID line = oneLine("2 000,000");
        var r = as(finance, auth -> reconcile.createMovement(auth, line, null));
        assertThat(r.status()).isEqualTo("MATCHED");
        assertThat(owner.queryForObject("select review_needed from bank_line where id = ?", Boolean.class, line)).isTrue();
        BankLineQuery.LinePage toReview = as(direction, auth -> query.list(auth,
                new BankLineQuery.Filter(bank, "TO_REVIEW", null, null, null, null), 0, 50));
        assertThat(toReview.total()).isEqualTo(1);
        // The line is explained: the month closes even before the check.
        String month = YearMonth.from(m).toString();
        assertThat(as(gerant, auth -> periods.close(auth, new PeriodCloseService.CloseRequest(month, null))).closed()).isTrue();
        assertThatThrownBy(() -> as(finance, auth -> controller.reviewed(line, auth))).isInstanceOf(AccessDeniedException.class);
        as(direction, auth -> controller.reviewed(line, auth));
        assertThat(owner.queryForObject("select reviewed_by from bank_line where id = ?", UUID.class, line)).isEqualTo(direction.id());
    }

    @Test
    void approval_proposedFirst_thenValidatedByAnotherPerson() {
        setControl("APPROVAL");
        UUID line = oneLine("2 000,000");
        var proposed = as(finance, auth -> reconcile.createMovement(auth, line,
                new BankReconcileService.CreateRequest(null, null, null, "Loyer dépôt", null)));
        assertThat(proposed.status()).isEqualTo("PROPOSED");
        assertThat(owner.queryForObject("select status from bank_line where id = ?", String.class, line)).isEqualTo("UNMATCHED");
        assertThatThrownBy(() -> as(finance, auth -> reconcile.createMovement(auth, line, null)))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("autre personne");
        var done = as(finance2, auth -> reconcile.createMovement(auth, line, null));
        assertThat(done.status()).isEqualTo("MATCHED");
        assertThat(owner.queryForObject("select label from cash_movement where id = ?", String.class, done.movementId()))
                .isEqualTo("Loyer dépôt");                                      // what was proposed
        assertThat(owner.queryForObject("select proposed_by from bank_line where id = ?", UUID.class, line)).isNull();
    }

    @Test
    void none_andTheGerant_andSmallAmounts_areCreatedAtOnce() {
        setControl("APPROVAL");
        UUID small = oneLine("500,000");
        assertThat(as(finance, auth -> reconcile.createMovement(auth, small, null)).status()).isEqualTo("MATCHED");
        UUID big = oneLineAfter("2 000,000", "-2 500,000", 6);
        assertThat(as(gerant, auth -> reconcile.createMovement(auth, big, null)).status()).isEqualTo("MATCHED");
        setControl("NONE");
        UUID other = oneLineAfter("3 000,000", "-5 500,000", 8);
        assertThat(as(finance, auth -> reconcile.createMovement(auth, other, null)).status()).isEqualTo("MATCHED");
        assertThat(owner.queryForObject("select review_needed from bank_line where id = ?", Boolean.class, other)).isFalse();
    }

    /** T37 A4 (BL9): the supplier and the delivery note follow the proposal, then the payment; the next one sees them. */
    @Test
    void aPaymentFromTheBank_namesItsDelivery() {
        setControl("APPROVAL");
        UUID supplier = owner.queryForObject("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'FRN-1') returning id", UUID.class, org);
        UUID line = oneLine("2 000,000");
        assertThatThrownBy(() -> as(finance, auth -> reconcile.createMovement(auth, line, request(null, "BL 45")))).hasMessageContaining("Choisissez le fournisseur");
        assertThatThrownBy(() -> as(finance, auth -> reconcile.createMovement(auth, line, request(UUID.randomUUID(), "BL 45")))).hasMessageContaining("introuvable");
        assertThat(as(finance, auth -> reconcile.createMovement(auth, line, request(supplier, "BL-0045, BL 46"))).status()).isEqualTo("PROPOSED");
        var waiting = as(finance2, auth -> query.list(auth, new BankLineQuery.Filter(bank, "TO_APPROVE", null, null, null, null), 0, 50)).items().get(0);
        assertThat(waiting.proposedRefs()).isEqualTo("BL-0045, BL 46");
        assertThat(waiting.proposedParty()).isEqualTo("FRN-1");

        UUID paid = as(finance2, auth -> reconcile.createMovement(auth, line, null)).movementId();
        assertThat(owner.queryForObject("select array_to_string(delivery_refs, '|') from cash_movement where id = ? and party_id = ?", String.class, paid, supplier))
                .isEqualTo("BL-0045|BL 46");
        List<String> same = as(finance, auth -> controller.deliveries(supplier, "45", auth));
        List<String> other = as(finance, auth -> controller.deliveries(supplier, "47", auth));
        assertThat(same).singleElement().asString().contains("déjà payé 2 000,000 TND");
        assertThat(other).isEmpty();
    }

    private static BankReconcileService.CreateRequest request(UUID party, String refs) {
        return new BankReconcileService.CreateRequest("MATERIEL", party, null, "Sable", null, null, refs);
    }

    private void setControl(String c) {
        owner.update("update company_profile set bank_create_control = ? where org_id = ?", c, org);
    }

    /** A first statement with one debit line; returns the line id. */
    private UUID oneLine(String debit) {
        as(finance, auth -> imports.importFile(auth, bank, csv(new String[][] {
                {day(4), "VIREMENT EMIS", debit, "", "-" + debit}}), "a.csv", null));
        return owner.queryForObject("select id from bank_line where org_id = ? order by created_at desc limit 1", UUID.class, org);
    }

    /** A next statement with one debit line (balance given), dated day d. */
    private UUID oneLineAfter(String debit, String balance, int d) {
        as(finance, auth -> imports.importFile(auth, bank, csv(new String[][] {
                {day(d), "VIREMENT EMIS " + d, debit, "", balance}}), "b" + d + ".csv", null));
        return owner.queryForObject("select id from bank_line where org_id = ? and line_no = 2 and op_date = ?",
                UUID.class, org, m.plusDays(d - 1L));
    }

    private String day(int d) {
        return m.plusDays(d - 1L).format(FR);
    }

    private static byte[] csv(String[][] lines) {
        StringBuilder b = new StringBuilder("Date;Libellé;Débit;Crédit;Solde\n");
        for (String[] l : lines) b.append(String.join(";", l)).append('\n');
        return b.toString().getBytes(StandardCharsets.UTF_8);
    }

    private UUID movement(String type, String amount, LocalDate day) {
        UUID id = UUID.randomUUID();
        boolean in = "IN".equals(type);
        owner.update("""
                insert into cash_movement (id, org_id, movement_type, amount, currency, movement_date, from_pot_id,
                  to_pot_id, status, created_by)
                values (?, ?, ?, ?, 'TND', ?, ?, ?, 'POSTED', ?)
                """, id, org, type, new BigDecimal(amount), day, in ? null : bank, in ? bank : null, gerant.id());
        return id;
    }

    private Person person(String name, boolean isOwner, String role) {
        String email = "v12." + UUID.randomUUID() + "@hydra.test";
        UUID id = owner.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active)
                values (?, ?, 'x', ?, ?, true) returning id
                """, UUID.class, org, email, name, isOwner);
        if (role != null) {
            owner.update("insert into user_role (user_id, role_id) select ?, r.id from role r where r.org_id is null and r.code = ?",
                    id, role);
        }
        return new Person(id, email);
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
