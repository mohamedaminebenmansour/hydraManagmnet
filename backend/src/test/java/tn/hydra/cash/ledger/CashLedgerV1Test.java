package tn.hydra.cash.ledger;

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
import tn.hydra.cash.CashService;
import tn.hydra.cash.CashService.CreateMovementRequest;
import tn.hydra.cash.CashService.MovementResponse;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.RibKey;
import tn.hydra.exception.BadRequestException;
import tn.hydra.security.HydraUserDetailsService;
import tn.hydra.tenant.TenantContext;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Money V1.1 (docs/modules/tresorerie.md T1–T5, D139): type of money, transit confirmed by the holder,
 * « Contre-passer », lock and closed months (service and database), two people above the limit, bank accounts.
 * Runs as hydra_app under RLS and the triggers (CI only). Fake data only (SOC-A, PRJ-B, BQ-1).
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + CashLedgerV1Test.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class CashLedgerV1Test {

    static final String URL = "jdbc:postgresql://127.0.0.1:5432/hydra_test";
    static final String APP_USER = "hydra_app";

    @Autowired @Qualifier("system") private JdbcTemplate owner;
    @Autowired private JdbcTemplate app;
    @Autowired private HydraUserDetailsService logins;
    @Autowired private CashService cash;
    @Autowired private CashLedgerController ledger;
    @Autowired private BankPotService banks;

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
    private Person gerant;
    private Person finance1;
    private Person finance2;
    private Person chef;
    private UUID bank;
    private UUID box;

    @BeforeEach
    void company() {
        org = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "V1 SOC-A " + UUID.randomUUID());
        gerant = person("Gérant", true, null);
        project = owner.queryForObject("insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                UUID.class, org, "PRJ-B " + UUID.randomUUID(), gerant.id());
        finance1 = person("Trésorier 1", false, "FINANCE");
        finance2 = person("Trésorier 2", false, "FINANCE");
        chef = person("Chef ST-1", false, "CHEF_PROJET");
        bank = as(gerant, auth -> ledger.createBank(new BankPotService.CreateBankPotRequest("Banque A", "BQ-1",
                rib("0101010000000000001")), auth).getBody().id());
        box = as(gerant, auth -> cash.ensureProjectPot(auth, project).id());
        as(gerant, auth -> banks.setHolder(auth, box, new BankPotService.HolderRequest(chef.id())));
        UUID in = as(finance1, auth -> cash.createMovement(auth, move("IN", "10000", LocalDate.now(), null, bank, null)).id());
        as(finance2, auth -> cash.postMovement(auth, in));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void transferToAHeldBox_waitsForTheHolder_andATransferIsAlwaysInternal() {
        UUID t = as(finance1, auth -> cash.createMovement(auth, move("TRANSFER", "2000", LocalDate.now(), bank, box, "LOAN")).id());
        assertThat(as(finance1, auth -> cash.getMovement(auth, t)).moneyKind()).isEqualTo("INTERNAL");
        assertThat(as(finance2, auth -> cash.postMovement(auth, t)).status()).isEqualTo("IN_TRANSIT");

        var bankBalance = as(gerant, auth -> cash.balance(auth, bank));
        assertThat(bankBalance.balance()).isEqualByComparingTo("8000");
        assertThat(bankBalance.real()).isEqualByComparingTo("10000");       // written − non-real = real
        assertThat(bankBalance.nonReal()).isEqualByComparingTo("-2000");
        assertThat(bankBalance.transitOut()).isEqualByComparingTo("2000");
        var boxBefore = as(gerant, auth -> cash.balance(auth, box));
        assertThat(boxBefore.balance()).isEqualByComparingTo("0");
        assertThat(boxBefore.transitIn()).isEqualByComparingTo("2000");

        assertThatThrownBy(() -> as(finance1, auth -> ledger.confirm(t, null, auth)))
                .isInstanceOf(AccessDeniedException.class);
        MovementResponse got = as(chef, auth -> ledger.confirm(t,
                new TransitService.ConfirmRequest(new BigDecimal("1500"), "il manque 500"), auth).getBody());
        assertThat(got.status()).isEqualTo("POSTED");
        assertThat(got.receivedAmount()).isEqualByComparingTo("1500");
        assertThat(as(gerant, auth -> cash.balance(auth, box)).balance()).isEqualByComparingTo("1500");
        assertThat(as(gerant, auth -> cash.balance(auth, bank)).balance()).isEqualByComparingTo("8000");
    }

    @Test
    void aboveTheLimit_anotherPersonPosts() {
        UUID small = as(finance1, auth -> cash.createMovement(auth, move("IN", "500", LocalDate.now(), null, bank, null)).id());
        assertThat(as(finance1, auth -> cash.postMovement(auth, small)).status()).isEqualTo("POSTED");

        UUID big = as(finance1, auth -> cash.createMovement(auth, move("IN", "2000", LocalDate.now(), null, bank, null)).id());
        assertThatThrownBy(() -> as(finance1, auth -> cash.postMovement(auth, big)))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("une autre personne");
        assertThat(as(finance2, auth -> cash.postMovement(auth, big)).status()).isEqualTo("POSTED");

        UUID own = as(gerant, auth -> cash.createMovement(auth, move("IN", "3000", LocalDate.now(), null, bank, null)).id());
        assertThat(as(gerant, auth -> cash.postMovement(auth, own)).status()).isEqualTo("POSTED");
        assertThat(owner.queryForObject("""
                select count(*) from event_log where entity_id = ? and action = 'CASH_MOVEMENT_POSTED'
                   and details::text like '%ownPost%'
                """, Integer.class, own)).isEqualTo(1);
        assertThat(as(gerant, auth -> cash.getMovement(auth, own)).number()).startsWith("OP-" + LocalDate.now().getYear());
    }

    @Test
    void closedMonth_refusesVoid_andReverseCorrectsWithALinkedMovement() {
        LocalDate lastMonth = YearMonth.now().minusMonths(1).atDay(10);
        UUID old = as(finance1, auth -> cash.createMovement(auth, move("IN", "700", lastMonth, null, bank, "LOAN")).id());
        as(finance2, auth -> cash.postMovement(auth, old));
        owner.update("insert into period_close (org_id, month, closed_by) values (?, ?, ?)",
                org, YearMonth.now().minusMonths(1).atDay(1), gerant.id());

        assertThatThrownBy(() -> as(gerant, auth -> cash.voidMovement(auth, old, new CashService.VoidRequest("erreur"))))
                .hasMessageContaining("PERIOD_CLOSED");
        assertThatThrownBy(() -> as(finance1, auth -> cash.createMovement(auth, move("IN", "1", lastMonth, null, bank, null))))
                .hasMessageContaining("PERIOD_CLOSED");
        assertThatThrownBy(() -> TenantContext.callAs(org, gerant.id(),
                () -> app.update("update cash_movement set amount = 1 where id = ?", old)))
                .hasMessageContaining("CASH_LOCKED");

        assertThatThrownBy(() -> as(gerant, auth -> ledger.reverse(old, new CorrectionService.ReverseRequest(" "), auth)))
                .isInstanceOf(BadRequestException.class);
        MovementResponse rev = as(gerant, auth -> ledger.reverse(old,
                new CorrectionService.ReverseRequest("Prêt saisi deux fois"), auth).getBody());
        assertThat(rev.movementType()).isEqualTo("OUT");
        assertThat(rev.reversesId()).isEqualTo(old);
        assertThat(rev.moneyKind()).isEqualTo("LOAN");
        assertThat(rev.movementDate()).isEqualTo(LocalDate.now());
        assertThat(as(gerant, auth -> cash.getMovement(auth, old)).status()).isEqualTo("POSTED");   // still visible
        assertThat(as(gerant, auth -> cash.balance(auth, bank)).balance()).isEqualByComparingTo("10000");
        assertThatThrownBy(() -> as(gerant, auth -> ledger.reverse(old, new CorrectionService.ReverseRequest("encore"), auth)))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("déjà");
    }

    @Test
    void openMonth_voidStillWorks() {
        UUID m = as(finance1, auth -> cash.createMovement(auth, move("IN", "300", LocalDate.now(), null, bank, null)).id());
        as(finance2, auth -> cash.postMovement(auth, m));
        assertThat(as(gerant, auth -> cash.voidMovement(auth, m, new CashService.VoidRequest("doublon"))).status())
                .isEqualTo("VOID");
    }

    @Test
    void bankAccounts_needThePermission_andTheRibIsMaskedForOthers() {
        assertThatThrownBy(() -> as(finance1, auth -> ledger.createBank(
                new BankPotService.CreateBankPotRequest("Banque B", "BQ-2", null), auth)))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> as(gerant, auth -> ledger.createBank(
                new BankPotService.CreateBankPotRequest("Banque B", "BQ-2", "123"), auth)))
                .isInstanceOf(BadRequestException.class);
        String badKey = rib("0202020000000000002").substring(0, 18)
                + String.format("%02d", (RibKey.expectedKey(rib("0202020000000000002")) + 1) % 98);
        var created = as(gerant, auth -> ledger.createBank(
                new BankPotService.CreateBankPotRequest("Banque B", "BQ-2", badKey), auth).getBody());
        assertThat(created.ribKeyWarning()).isTrue();

        var seenByChef = as(chef, auth -> cash.listPots(auth)).stream()
                .filter(p -> p.id().equals(bank)).findFirst().orElseThrow();
        assertThat(seenByChef.ribMasked()).startsWith("•••• ").hasSize(9);
        assertThat(as(gerant, auth -> banks.get(auth, bank)).rib()).hasSize(20);
    }

    /** A fake RIB from 18 digits (bank, branch, account) and its right key. */
    private static String rib(String first18OrMore) {
        String first18 = (first18OrMore + "000000000000000000").substring(0, 18);
        String withZeroKey = first18 + "00";
        return first18 + String.format("%02d", RibKey.expectedKey(withZeroKey));
    }

    private static CreateMovementRequest move(String type, String amount, LocalDate day, UUID from, UUID to, String kind) {
        return new CreateMovementRequest(type, new BigDecimal(amount), day, from, to, null, null,
                "Test V1", null, null, null, null, null, null, null, null, null, null, null, null, kind);
    }

    private Person person(String name, boolean isOwner, String role) {
        String email = "v1." + UUID.randomUUID() + "@hydra.test";
        UUID id = owner.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active)
                values (?, ?, 'x', ?, ?, true) returning id
                """, UUID.class, org, email, name, isOwner);
        if (role != null) {
            owner.update("insert into user_role (user_id, role_id) select ?, r.id from role r where r.org_id is null and r.code = ?",
                    id, role);
        }
        if (project != null) {
            owner.update("insert into project_member (project_id, user_id, project_role) values (?, ?, 'ENGINEER')", project, id);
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
