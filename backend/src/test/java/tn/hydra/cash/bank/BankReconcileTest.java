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
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * V1.2 (D140, `15` §7.1, R4): bank statement import (same file refused, overlap skipped, opening gap refused or
 * forced by the gérant), sure lines linked automatically, the rest « à expliquer » until linked or turned into a
 * movement, and a company month that cannot close while a bank line is unexplained. Runs as hydra_app (CI only).
 * Fake statements built in the test (SOC-A, BQ-1).
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + BankReconcileTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class BankReconcileTest {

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
    private UUID bank;
    private final LocalDate m = YearMonth.now().minusMonths(1).atDay(1);   // last month, never in the future

    @BeforeEach
    void company() {
        org = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "V1.2 SOC-A " + UUID.randomUUID());
        gerant = person("Gérant", true, null);
        finance = person("Trésorier", false, "FINANCE");
        chef = person("Chef ST-1", false, "CHEF_PROJET");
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
    void sureLinesAreLinked_theRestIsToExplain_thenLinkedOrCreated() {
        UUID in = movement("IN", "10000", m.plusDays(2));
        UUID out1 = movement("OUT", "250", m.plusDays(8));
        UUID out2 = movement("OUT", "250", m.plusDays(9));    // same day as the bank line: proposed first
        byte[] file = csv(new String[][] {
                {day(3), "VIR RECU CLIENT A", "", "10 000,000", "10 000,000"},
                {day(5), "FRAIS TENUE COMPTE", "12,500", "", "9 987,500"},
                {day(10), "CHEQUE 0001", "250,000", "", "9 737,500"}});

        var res = as(finance, auth -> imports.importFile(auth, bank, file, "releve-1.csv", null));
        assertThat(res.linesNew()).isEqualTo(3);
        assertThat(res.matched()).isEqualTo(1);                 // only the 10 000: one candidate on both sides
        assertThat(res.unexplained()).isEqualTo(2);
        assertThat(res.closingBalance()).isEqualByComparingTo("9737.5");

        var open = as(finance, auth -> query.list(auth, new BankLineQuery.Filter(bank, null, null, null, null, null), 0, 50));
        assertThat(open.total()).isEqualTo(2);
        assertThat(open.totalAmount()).isEqualByComparingTo("-262.5");
        UUID cheque = open.items().stream().filter(l -> l.label().startsWith("CHEQUE")).findFirst().orElseThrow().id();
        UUID fees = open.items().stream().filter(l -> l.label().startsWith("FRAIS")).findFirst().orElseThrow().id();

        java.util.List<BankMatcher.Proposal> proposals = as(finance, auth -> matcher.proposals(org, cheque));
        assertThat(proposals).extracting(BankMatcher.Proposal::movementId)
                .containsExactly(out2, out1);                    // closest date first
        as(finance, auth -> reconcile.match(auth, cheque, new BankReconcileService.MatchRequest(out2)));
        assertThatThrownBy(() -> as(finance, auth -> reconcile.match(auth, fees, new BankReconcileService.MatchRequest(out1))))
                .hasMessageContaining("montants diffèrent");
        var created = as(finance, auth -> reconcile.createMovement(auth, fees,
                new BankReconcileService.CreateRequest(null, null, null, "Frais bancaires", null)));
        assertThat(created.status()).isEqualTo("MATCHED");
        assertThat(owner.queryForObject("select movement_type || ':' || amount || ':' || status from cash_movement where id = ?",
                String.class, created.movementId())).isEqualTo("OUT:12.500:POSTED");

        BankLineQuery.LinePage after = as(finance, auth -> query.list(auth, new BankLineQuery.Filter(bank, null, null, null, null, null), 0, 50));
        assertThat(after.total()).isZero();
        var summary = as(finance, auth -> query.accounts(auth)).get(0);
        assertThat(summary.bankBalance()).isEqualByComparingTo("9737.5");
        assertThat(summary.unexplained()).isZero();
        // HYDRA still has out1 (250) that the bank never showed: the gap names it.
        assertThat(summary.gap()).isEqualByComparingTo("250");
        assertThat(in).isNotNull();

        assertThatThrownBy(() -> as(finance, auth -> imports.importFile(auth, bank, file, "copie.csv", null)))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("déjà été importé");
    }

    @Test
    void overlappingStatementsNeverDoubleALine_andAGapIsRefusedUnlessTheGerantForcesIt() {
        as(finance, auth -> imports.importFile(auth, bank, csv(new String[][] {
                {day(3), "VERSEMENT", "", "1 000,000", "1 000,000"},
                {day(5), "FRAIS", "10,000", "", "990,000"}}), "nov-1.csv", null));
        var second = as(finance, auth -> imports.importFile(auth, bank, csv(new String[][] {
                {day(5), "FRAIS", "10,000", "", "990,000"},
                {day(9), "VERSEMENT", "", "10,000", "1 000,000"}}), "nov-2.csv", null));
        assertThat(second.linesSkipped()).isEqualTo(1);
        assertThat(second.linesNew()).isEqualTo(1);

        byte[] gap = csv(new String[][] {{day(20), "VIREMENT", "", "100,000", "1 500,000"}});   // starts at 1 400, not 1 000
        assertThatThrownBy(() -> as(finance, auth -> imports.importFile(auth, bank, gap, "dec.csv",
                new BankImportService.ImportRequest(null, null, "page manquante"))))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("écart");
        var forced = as(gerant, auth -> imports.importFile(auth, bank, gap, "dec.csv",
                new BankImportService.ImportRequest(null, null, "Relevé de la banque vérifié")));
        assertThat(forced.forced()).isTrue();
        assertThat(owner.queryForObject("select forced_reason from bank_statement where id = ?", String.class,
                forced.statementId())).isEqualTo("Relevé de la banque vérifié");
    }

    @Test
    void aMonthWithAnUnexplainedBankLineDoesNotClose() {
        as(finance, auth -> imports.importFile(auth, bank, csv(new String[][] {
                {day(4), "FRAIS", "5,000", "", "-5,000"}}), "frais.csv", null));
        String month = YearMonth.from(m).toString();
        assertThatThrownBy(() -> as(gerant, auth -> periods.close(auth, new PeriodCloseService.CloseRequest(month, null))))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("à expliquer");
        UUID line = owner.queryForObject("select id from bank_line where org_id = ?", UUID.class, org);
        as(finance, auth -> reconcile.createMovement(auth, line, null));
        assertThat(as(gerant, auth -> periods.close(auth, new PeriodCloseService.CloseRequest(month, null))).closed()).isTrue();
    }

    @Test
    void onlyBankReconcileReadsTheBank_andOnlyItsOwnCompany() {
        assertThatThrownBy(() -> as(chef, auth -> controller.accounts(auth))).isInstanceOf(AccessDeniedException.class);
        java.util.List<BankLineQuery.AccountSummary> accounts = as(finance, auth -> controller.accounts(auth));
        assertThat(accounts).hasSize(1);
        as(finance, auth -> imports.importFile(auth, bank, csv(new String[][] {
                {day(4), "FRAIS", "5,000", "", "-5,000"}}), "a.csv", null));
        UUID otherOrg = org;
        company();                                                   // a second company, its own people
        assertThat(otherOrg).isNotEqualTo(org);
        BankLineQuery.LinePage mine = as(finance, auth -> query.list(auth, new BankLineQuery.Filter(null, "ALL", null, null, null, null), 0, 50));
        assertThat(mine.total()).isZero();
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
