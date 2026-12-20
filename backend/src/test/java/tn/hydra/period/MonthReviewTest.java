package tn.hydra.period;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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
import tn.hydra.cash.count.CashCountService;
import tn.hydra.cash.count.CashCountService.CountRequest;
import tn.hydra.cash.ledger.BankPotService;
import tn.hydra.cash.ledger.BankPotService.HolderRequest;
import tn.hydra.cash.ledger.TransitService;
import tn.hydra.cash.rib.PartyRibService;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.period.MonthChecks.Check;
import tn.hydra.period.MonthReviewService.MonthReview;
import tn.hydra.period.MonthReviewService.Override;
import tn.hydra.period.PeriodCloseService.CloseRequest;
import tn.hydra.security.HydraUserDetailsService;
import tn.hydra.tenant.TenantContext;

import java.io.ByteArrayInputStream;
import java.io.IOException;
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
 * V1.6 (D146, docs/modules/tresorerie.md T21–T22): the page « Valider le mois » and the close read the same controls; the
 * gérant's overrides are listed. Runs as hydra_app under RLS (CI only). Fake data only.
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + MonthReviewTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class MonthReviewTest {

    static final String URL = "jdbc:postgresql://127.0.0.1:5432/hydra_test";
    static final String APP_USER = "hydra_app";

    @Autowired @Qualifier("system") private JdbcTemplate owner;
    @Autowired private HydraUserDetailsService logins;
    @Autowired private CashService cash;
    @Autowired private BankPotService pots;
    @Autowired private TransitService transit;
    @Autowired private CashCountService counts;
    @Autowired private PartyRibService ribs;
    @Autowired private PeriodController periods;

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

    private final String month = YearMonth.now().toString();
    private UUID org;
    private UUID project;
    private Person gerant;
    private Person finance1;
    private Person finance2;
    private Person chef;
    private UUID office;
    private UUID box;

    /** Office: 10 000 received last month, 1 000 sent to the chantier box this month. */
    @BeforeEach
    void company() {
        org = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "V16 SOC-A " + UUID.randomUUID());
        gerant = person("Gérant", true, null);
        project = owner.queryForObject("insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                UUID.class, org, "PRJ-B " + UUID.randomUUID(), gerant.id());
        finance1 = person("Trésorier 1", false, "FINANCE");
        finance2 = person("Trésorier 2", false, "FINANCE");
        chef = person("Chef ST-1", false, "CHEF_PROJET");
        office = as(gerant, auth -> cash.ensureCompanyPot(auth).id());
        box = as(gerant, auth -> cash.ensureProjectPot(auth, project).id());
        as(gerant, auth -> pots.setHolder(auth, box, new HolderRequest(chef.id())));
        owner.update("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, created_by)
                values (?, 'IN', 10000, 'TND', ?, ?, 'POSTED', ?)
                """, org, YearMonth.now().minusMonths(1).atDay(10), office, gerant.id());
        UUID t = posted("TRANSFER", "1000", office, box);
        as(chef, auth -> transit.confirm(auth, t, null));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void aCleanMonth_showsTheMoneyOfEachBox_andCloses() {
        MonthReview r = review(gerant, null);
        // D154: the only block is that the current month is not over; the gérant closes it with a reason.
        assertThat(r.blocks()).extracting(Check::code).containsExactly("MONTH_NOT_OVER");
        assertThat(r.overrides()).isEmpty();
        assertThat(r.pots()).filteredOn(p -> p.id().equals(office)).singleElement().satisfies(p -> {
            assertThat(p.opening()).isEqualByComparingTo("10000");
            assertThat(p.in()).isEqualByComparingTo("0");
            assertThat(p.out()).isEqualByComparingTo("1000");
            assertThat(p.closing()).isEqualByComparingTo("9000");
        });
        // Last month has money and is still open: worth a look, not a block.
        assertThat(r.warnings()).extracting(Check::code).contains("PREVIOUS_OPEN");
        assertThat(as(gerant, auth -> periods.close(auth, new CloseRequest(month, null, "arrêt du chantier"))).closed()).isTrue();
        assertThat(review(gerant, null).state().closed()).isTrue();
    }

    @Test
    void everyBlockIsListed_andTheCloseRefusesTheSameOnes() {
        posted("TRANSFER", "200", office, box);                       // not received
        as(chef, auth -> counts.count(auth, box, new CountRequest(null, new BigDecimal("900"), null, null)));   // 100 missing
        MonthReview r = review(gerant, null);
        assertThat(r.blocks()).extracting(Check::code).containsExactly("TRANSIT_OPEN", "GAP_OPEN", "MONTH_NOT_OVER");
        assertThat(r.canForce()).isTrue();
        assertThatThrownBy(() -> as(gerant, auth -> periods.close(auth, new CloseRequest(month, null))))
                .hasMessage(r.blocks().get(0).message());
        as(gerant, auth -> periods.close(auth, new CloseRequest(month, null, "Porteur \"absent\"")));
        Override o = review(gerant, null).overrides().get(0);
        assertThat(o.kind()).isEqualTo("Mois clôturé malgré un contrôle");
        assertThat(o.person()).isEqualTo("Gérant");
        assertThat(o.reason()).isEqualTo("Porteur \"absent\"");
        assertThat(owner.queryForObject("select details ->> 'forcedWith' from event_log where action = 'PERIOD_CLOSED' and org_id = ?",
                String.class, org)).contains("TRANSIT_OPEN", "GAP_OPEN");
    }

    @Test
    void theGerantsOwnApprovalsAreListed_forTheCompanyOnly() {
        UUID supplier = owner.queryForObject("insert into party (org_id, name, type) values (?, 'Fournisseur ST-1', 'SUPPLIER') returning id",
                UUID.class, org);
        as(gerant, auth -> {
            UUID rib = ribs.propose(auth, supplier, new PartyRibService.ProposeRequest("00000000000000000303", null, null, null)).waiting().id();
            return ribs.decide(auth, rib, new PartyRibService.DecideRequest(true, "PHONE", null));
        });
        assertThat(review(gerant, null).overrides()).singleElement()
                .satisfies(o -> assertThat(o.subject()).isEqualTo("Fournisseur ST-1"));
        MonthReview chantier = review(gerant, project);
        assertThat(chantier.overrides()).isEmpty();
        assertThat(chantier.pots()).extracting(MonthReviewService.Pot::id).containsExactly(box);
    }

    @Test
    void draftsLeftInTheMonthAreShown() {
        as(finance1, auth -> cash.createMovement(auth, movement("TRANSFER", "50", office, box)));
        assertThat(review(gerant, null).warnings()).extracting(Check::code).contains("DRAFT_LEFT");
    }

    @Test
    void theExcelPackHasItsFourSheets() throws IOException {
        byte[] file = as(gerant, auth -> periods.export(auth, month, null)).getBody();
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(file))) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(4);
            assertThat(wb.getSheetAt(0).getSheetName()).isEqualTo("Contrôles");
            assertThat(wb.getSheet("Opérations").getLastRowNum()).isEqualTo(1);
        }
    }

    @Test
    void onlyWhoClosesTheMonthSeesIt_andNeverAnotherCompany() {
        assertThatThrownBy(() -> review(chef, null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> as(chef, auth -> periods.export(auth, month, null))).isInstanceOf(AccessDeniedException.class);
        UUID other = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "V16 SOC-B " + UUID.randomUUID());
        UUID foreign = owner.queryForObject("insert into project (org_id, name, created_by) values (?, 'PRJ-C', ?) returning id",
                UUID.class, other, gerant.id());
        assertThatThrownBy(() -> review(gerant, foreign)).isInstanceOf(ResourceNotFoundException.class);
    }

    // ── helpers ─────────────────────────────────────────────────────────────────────────────────────────────────

    private MonthReview review(Person p, UUID onProject) {
        return as(p, auth -> periods.review(auth, month, onProject));
    }

    private UUID posted(String type, String amount, UUID from, UUID to) {
        UUID id = as(finance1, auth -> cash.createMovement(auth, movement(type, amount, from, to)).id());
        as(finance2, auth -> cash.postMovement(auth, id));
        return id;
    }

    private static CreateMovementRequest movement(String type, String amount, UUID from, UUID to) {
        return new CreateMovementRequest(type, new BigDecimal(amount), LocalDate.now(), from, to, null, null, "Test V1.6",
                null, null, null, null, null, null, null, null, null, null, null, null);
    }

    private Person person(String name, boolean isOwner, String role) {
        String email = "v16." + UUID.randomUUID() + "@hydra.test";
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
