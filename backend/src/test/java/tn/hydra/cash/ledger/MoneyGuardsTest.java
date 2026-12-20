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
 * D142 (docs/plan-metier/47-REVUE-CODE-ARGENT-V1.md): the holes found in the money ledger stay closed.
 * A = database lock, B = transit gap, C = two BCs at the same moment, M1–M6 = void, reversal, back-dated BC,
 * transit and month close. Runs as hydra_app under RLS and the triggers (CI only). Fake data only.
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + MoneyGuardsTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class MoneyGuardsTest {

    static final String URL = "jdbc:postgresql://127.0.0.1:5432/hydra_test";
    static final String APP_USER = "hydra_app";

    @Autowired @Qualifier("system") private JdbcTemplate owner;
    @Autowired private JdbcTemplate app;
    @Autowired private HydraUserDetailsService logins;
    @Autowired private CashService cash;
    @Autowired private CashLedgerController ledger;
    @Autowired private BankPotService banks;
    @Autowired private tn.hydra.period.PeriodCloseService periods;
    @Autowired private tn.hydra.purchase.PurchaseOrderService bcs;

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
    void m1_aReversedMovementAndItsReversal_cannotBeVoided() {
        UUID m = posted("IN", "700", null, bank);
        UUID rev = as(gerant, auth -> ledger.reverse(m, new CorrectionService.ReverseRequest("erreur"), auth).getBody()).id();
        refused("déjà été contre-passé", () -> voided(gerant, m));
        refused("contre-passation", () -> voided(gerant, rev));
        for (UUID id : new UUID[] {m, rev}) {
            assertThatThrownBy(() -> sql("update cash_movement set status = 'VOID' where id = ?", id))
                    .hasMessageContaining("CASH_LOCKED");
        }
        assertThat(balance(bank)).isEqualByComparingTo("10000");
    }

    @Test
    void m2_voidNeverLeavesABoxBelowZero() {
        UUID in = posted("IN", "5000", null, bank);
        posted("TRANSFER", "12000", bank, box);
        refused("Solde insuffisant", () -> voided(gerant, in));
        assertThat(balance(bank)).isEqualByComparingTo("3000");
    }

    @Test
    void m3_aboveTheLimit_onlyTheGerantCorrects() {
        owner.update("insert into role_permission (role_id, permission_id) values (?, 'CASH_VOID')", customRole());
        Person corrector = person("Correcteur", false, "FINANCE");
        owner.update("insert into user_role (user_id, role_id) values (?, ?)", corrector.id(), customRole);
        UUID big = posted("IN", "2000", null, bank);
        UUID small = posted("IN", "500", null, bank);
        refused("seul le gérant", () -> as(corrector,
                auth -> ledger.reverse(big, new CorrectionService.ReverseRequest("erreur"), auth)));
        refused("seul le gérant", () -> voided(corrector, big));
        assertThat(voided(corrector, small).status()).isEqualTo("VOID");
        assertThat(voided(gerant, big).status()).isEqualTo("VOID");
    }

    @Test
    void m6_aSendingInTransitCanBeCancelled_andTheMoneyComesBack() {
        UUID t = posted("TRANSFER", "2000", bank, box);
        assertThat(balance(bank)).isEqualByComparingTo("8000");
        assertThat(voided(gerant, t).status()).isEqualTo("VOID");
        assertThat(balance(bank)).isEqualByComparingTo("10000");
        refused("en transit", () -> as(chef, auth -> ledger.confirm(t, null, auth)));
    }

    @Test
    void b_aPartialReceipt_leavesAVisibleGap_evenAfterAReversal() {
        UUID t = posted("TRANSFER", "5000", bank, box);
        as(chef, auth -> ledger.confirm(t, new TransitService.ConfirmRequest(new BigDecimal("4800"), null), auth));
        assertThat(as(gerant, auth -> cash.balance(auth, bank)).transitGap()).isEqualByComparingTo("200");
        assertThat(as(gerant, auth -> cash.balance(auth, box)).transitGap()).isEqualByComparingTo("200");
        as(gerant, auth -> ledger.reverse(t, new CorrectionService.ReverseRequest("retour"), auth));
        assertThat(balance(box)).isEqualByComparingTo("0");
        assertThat(balance(bank)).isEqualByComparingTo("9800");
        assertThat(as(gerant, auth -> cash.balance(auth, bank)).transitGap()).isEqualByComparingTo("200");
    }

    @Test
    void m5_aMonthWithMoneyInTransit_doesNotClose_unlessTheGerantForcesIt() {
        posted("TRANSFER", "2000", bank, box);
        String month = YearMonth.now().toString();
        refused("pas encore reçus", () -> as(gerant,
                auth -> periods.close(auth, new tn.hydra.period.PeriodCloseService.CloseRequest(month, null))));
        refused("pas encore reçus", () -> as(gerant,
                auth -> periods.close(auth, new tn.hydra.period.PeriodCloseService.CloseRequest(month, project))));
        assertThat(as(gerant, auth -> periods.close(auth,
                new tn.hydra.period.PeriodCloseService.CloseRequest(month, null, "porteur en congé"))).closed()).isTrue();
    }

    @Test
    void a_theDatabaseFreezesEveryField_andOnlyAllowsTheNormalStates() {
        UUID m = posted("IN", "700", null, bank);
        for (String change : new String[] {"label = 'autre'", "note = 'x'", "currency = 'EUR'", "received_amount = 1",
                "status = 'DRAFT'", "status = 'IN_TRANSIT'", "created_by = null", "posted_by = null"}) {
            assertThatThrownBy(() -> sql("update cash_movement set " + change + " where id = ?", m))
                    .as(change).hasMessageContaining("CASH_LOCKED");
        }
        sql("update cash_movement set void_request_reason = 'doublon', void_requested_at = now() where id = ?", m);
        voided(gerant, m);
        assertThatThrownBy(() -> sql("update cash_movement set status = 'POSTED' where id = ?", m))
                .hasMessageContaining("CASH_LOCKED");
    }

    @Test
    void m4_aBackDatedBc_seesTheLaterOnes() {
        BcSetup s = bcSetup();
        assertThat(confirm(s.bc("3000", LocalDate.now())).status()).isEqualTo("CONFIRMED");
        assertThat(confirm(s.bc("3000", LocalDate.now().minusDays(10))).status()).isEqualTo("PENDING_APPROVAL");
    }

    @Test
    void c_twoBcsConfirmedAtTheSameMoment_oneNeedsAVisa() throws Exception {
        BcSetup s = bcSetup();
        UUID one = s.bc("3000", LocalDate.now());
        UUID two = s.bc("3000", LocalDate.now());
        var start = new java.util.concurrent.CountDownLatch(1);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(() -> { start.await(); return confirm(one).status(); });
            var b = pool.submit(() -> { start.await(); return confirm(two).status(); });
            start.countDown();
            assertThat(java.util.List.of(a.get(60, java.util.concurrent.TimeUnit.SECONDS),
                    b.get(60, java.util.concurrent.TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("CONFIRMED", "PENDING_APPROVAL");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void wholeMonth_balancesStayTrue() {
        posted("IN", "10000", null, bank);                                        // bank 20 000
        UUID t = posted("TRANSFER", "5000", bank, box);                           // in transit
        as(chef, auth -> ledger.confirm(t, null, auth));                          // received
        UUID out = as(finance1, auth -> cash.createMovement(auth, move("OUT", "1200", LocalDate.now(), box, null, null)).id());
        as(gerant, auth -> cash.postMovement(auth, out, true));
        UUID advance = posted("IN", "3000", null, bank, "ADVANCE");               // not real money
        assertThat(balance(bank)).isEqualByComparingTo("18000");
        as(gerant, auth -> ledger.reverse(advance, new CorrectionService.ReverseRequest("saisie en double"), auth));
        as(gerant, auth -> periods.close(auth,
                new tn.hydra.period.PeriodCloseService.CloseRequest(YearMonth.now().toString(), null, "arrêt de fin de mois avant la date")));
        assertThat(balance(bank)).isEqualByComparingTo("15000");
        assertThat(balance(box)).isEqualByComparingTo("3800");
        assertThatThrownBy(() -> voided(gerant, out)).hasMessageContaining("PERIOD_CLOSED");
    }

    // ---- helpers ----

    private UUID customRole;

    private UUID customRole() {
        customRole = owner.queryForObject("insert into role (org_id, code, label) values (?, ?, 'Correcteur') returning id",
                UUID.class, org, "CORR_" + UUID.randomUUID().toString().substring(0, 8));
        return customRole;
    }

    private UUID posted(String type, String amount, UUID from, UUID to) {
        return posted(type, amount, from, to, null);
    }

    /** Written by one treasurer, posted by the other. */
    private UUID posted(String type, String amount, UUID from, UUID to, String kind) {
        UUID id = as(finance1, auth -> cash.createMovement(auth, move(type, amount, LocalDate.now(), from, to, kind)).id());
        as(finance2, auth -> cash.postMovement(auth, id));
        return id;
    }

    private MovementResponse voided(Person p, UUID id) {
        return as(p, auth -> cash.voidMovement(auth, id, new CashService.VoidRequest("test")));
    }

    private BigDecimal balance(UUID pot) {
        return as(gerant, auth -> cash.balance(auth, pot)).balance();
    }

    private void refused(String message, org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(BusinessRuleException.class).hasMessageContaining(message);
    }

    /** Direct SQL as hydra_app, as if the Java checks were bypassed. */
    private void sql(String statement, UUID id) {
        TenantContext.callAs(org, gerant.id(), () -> app.update(statement, id));
    }

    private record BcSetup(JdbcTemplate owner, UUID org, UUID project, UUID supplier, UUID item, UUID by) {
        UUID bc(String amount, LocalDate day) {
            UUID bc = owner.queryForObject("""
                    insert into purchase_order (org_id, project_id, supplier_party_id, reference, ordered_at, created_by)
                    values (?, ?, ?, ?, ?, ?) returning id
                    """, UUID.class, org, project, supplier, "REF-" + UUID.randomUUID().toString().substring(0, 8), day, by);
            owner.update("""
                    insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by)
                    values (?, ?, ?, 1, 'sac', ?, ?)
                    """, org, bc, item, new BigDecimal(amount), by);
            return bc;
        }
    }

    private Person buyer;

    private BcSetup bcSetup() {
        buyer = person("Acheteur", false, "ACHAT");
        UUID item = owner.queryForObject("insert into stock_item (org_id, name, uom, created_by) values (?, 'Ciment', 'sac', ?) returning id",
                UUID.class, org, gerant.id());
        UUID supplier = owner.queryForObject("insert into party (org_id, name, type) values (?, 'Fournisseur A', 'SUPPLIER') returning id",
                UUID.class, org);
        return new BcSetup(owner, org, project, supplier, item, buyer.id());
    }

    private tn.hydra.purchase.PurchaseOrderService.BcResponse confirm(UUID bc) {
        return as(buyer, auth -> bcs.confirm(auth, bc));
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
