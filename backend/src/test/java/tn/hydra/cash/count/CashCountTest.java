package tn.hydra.cash.count;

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
import tn.hydra.cash.count.CashCountQuery.Filter;
import tn.hydra.cash.count.CashCountService.BoxSettings;
import tn.hydra.cash.count.CashCountService.CountRequest;
import tn.hydra.cash.count.CashCountService.CountResult;
import tn.hydra.cash.count.CashCountService.SignRequest;
import tn.hydra.cash.count.CashCountService.SurpriseRequest;
import tn.hydra.cash.count.CashGapService.DecideRequest;
import tn.hydra.cash.ledger.BankPotService;
import tn.hydra.cash.ledger.BankPotService.HolderRequest;
import tn.hydra.cash.ledger.TransitService;
import tn.hydra.period.PeriodCloseService;
import tn.hydra.process.MyActionsService;
import tn.hydra.security.HydraUserDetailsService;
import tn.hydra.tenant.TenantContext;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * V1.4 (D144, docs/modules/tresorerie.md T15–T18): blind count, surprise count, gap decided by the gérant, handover,
 * transit gap, month close. Runs as hydra_app under RLS and the triggers (CI only). Fake data only.
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + CashCountTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class CashCountTest {

    static final String URL = "jdbc:postgresql://127.0.0.1:5432/hydra_test";
    static final String APP_USER = "hydra_app";
    private static final Filter ALL = new Filter(null, null, null, null, null, null);

    @Autowired @Qualifier("system") private JdbcTemplate owner;
    @Autowired private JdbcTemplate app;
    @Autowired private HydraUserDetailsService logins;
    @Autowired private CashService cash;
    @Autowired private BankPotService pots;
    @Autowired private TransitService transit;
    @Autowired private CashCountService counts;
    @Autowired private CashGapService gaps;
    @Autowired private CashCountQuery query;
    @Autowired private PeriodCloseService periods;
    @Autowired private MyActionsService actions;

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
    private Person chef2;
    private UUID office;
    private UUID box;

    /** Office box 10 000 (no holder); chantier box held by the chef, with 1 000 received. */
    @BeforeEach
    void company() {
        org = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "V14 SOC-A " + UUID.randomUUID());
        gerant = person("Gérant", true, null);
        project = owner.queryForObject("insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                UUID.class, org, "PRJ-B " + UUID.randomUUID(), gerant.id());
        finance1 = person("Trésorier 1", false, "FINANCE");
        finance2 = person("Trésorier 2", false, "FINANCE");
        chef = person("Chef ST-1", false, "CHEF_PROJET");
        chef2 = person("Chef ST-2", false, "CHEF_PROJET");
        office = as(gerant, auth -> cash.ensureCompanyPot(auth).id());
        box = as(gerant, auth -> cash.ensureProjectPot(auth, project).id());
        as(gerant, auth -> pots.setHolder(auth, box, new HolderRequest(chef.id())));
        posted("IN", "10000", null, office);
        UUID t = posted("TRANSFER", "1000", office, box);
        as(chef, auth -> transit.confirm(auth, t, null));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void theHolderCounts_withNotesAndCoins_andNoGapMeansNothingToDecide() {
        CountResult r = as(chef, auth -> counts.count(auth, box,
                new CountRequest(Map.of("50", 19, "20", 2, "5", 1, "1", 4, "0.5", 2), null, null, null)));
        assertThat(r.number()).startsWith("PV-" + LocalDate.now().getYear());
        assertThat(r.counted()).isEqualByComparingTo("1000");
        assertThat(r.expected()).isEqualByComparingTo("1000");
        assertThat(r.gapId()).isNull();
        var list = as(chef, auth -> query.counts(auth, ALL, 0, 50));
        assertThat(list.total()).isEqualTo(1);
        assertThat(list.items().get(0).signature()).isEqualTo("SELF");
        assertThat(as(chef, auth -> counts.box(auth, box)).lastNumber()).isEqualTo(r.number());
        refused("Pièce ou billet inconnu", () -> as(chef, auth -> counts.count(auth, box,
                new CountRequest(Map.of("3", 1), null, null, null))));
    }

    @Test
    void onlyTheHolderCountsTheirBox_andAnOfficeBoxWithoutHolderIsCountedByFinance() {
        assertThatThrownBy(() -> as(finance1, auth -> counts.count(auth, box, total("1000"))))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(as(finance1, auth -> counts.count(auth, office, total("9000"))).gap()).isEqualByComparingTo("0");
    }

    @Test
    void aMissingAmount_isDecidedByTheGerant_asACost_orOwedByTheHolder() {
        CountResult r = as(chef, auth -> counts.count(auth, box, total("940")));
        assertThat(r.gap()).isEqualByComparingTo("-60");
        assertThat(r.gapStatus()).isEqualTo("OPEN");
        assertThat(balance(box)).as("nothing moves before the decision").isEqualByComparingTo("1000");
        done(() -> as(chef, auth -> { gaps.explain(auth, r.gapId(), new CashGapService.ExplainRequest("monnaie rendue en trop")); return 0; }));

        as(gerant, auth -> gaps.decide(auth, r.gapId(), new DecideRequest("HOLDER", "à rembourser", null)));
        assertThat(balance(box)).isEqualByComparingTo("940");
        assertThat(as(gerant, auth -> cash.balance(auth, box)).real()).as("a debt is not a cost").isEqualByComparingTo("0");
        refused("déjà décidé", () -> as(gerant, auth -> gaps.decide(auth, r.gapId(), new DecideRequest("COMPANY", null, null))));

        CountResult again = as(chef, auth -> counts.count(auth, box, total("900")));
        as(gerant, auth -> gaps.decide(auth, again.gapId(), new DecideRequest("COMPANY", null, null)));
        assertThat(balance(box)).isEqualByComparingTo("900");
        assertThat(as(gerant, auth -> cash.balance(auth, box)).real()).isEqualByComparingTo("-40");
        var page = as(gerant, auth -> query.gaps(auth, ALL, 0, 50));
        assertThat(page.missing()).isEqualByComparingTo("100");
        assertThat(page.surplus()).isEqualByComparingTo("0");
        byte[] excelGaps = as(gerant, auth -> query.exportGaps(auth, ALL));
        assertThat(excelGaps).isNotEmpty();
        byte[] excelCounts = as(gerant, auth -> query.exportCounts(auth, ALL));
        assertThat(excelCounts).isNotEmpty();
    }

    @Test
    void aGapUnderTheTolerance_isWrittenOffAtOnce_andStaysVisible() {
        CountResult r = as(chef, auth -> counts.count(auth, box, total("999.500")));
        assertThat(r.gapStatus()).isEqualTo("DECIDED");
        assertThat(balance(box)).isEqualByComparingTo("999.5");
        assertThat(as(gerant, auth -> query.gaps(auth, ALL, 0, 50)).items().get(0).automatic()).isTrue();
    }

    @Test
    void aNewCount_replacesTheOpenGap_soItNeverCountsTwice() {
        CountResult first = as(chef, auth -> counts.count(auth, box, total("900")));
        CountResult second = as(chef, auth -> counts.count(auth, box, total("950")));
        refused("plus récent", () -> as(gerant, auth -> gaps.decide(auth, first.gapId(), new DecideRequest("COMPANY", null, null))));
        as(gerant, auth -> gaps.decide(auth, second.gapId(), new DecideRequest("COMPANY", null, null)));
        assertThat(balance(box)).isEqualByComparingTo("950");
    }

    @Test
    void theFirstCount_canOpenTheBox_laterOnesCannot() {
        CountResult first = as(chef, auth -> counts.count(auth, box, total("1300")));
        refused("rien à mettre à la charge", () -> as(gerant, auth -> gaps.decide(auth, first.gapId(), new DecideRequest("HOLDER", "x", null))));
        as(gerant, auth -> gaps.decide(auth, first.gapId(), new DecideRequest("OPENING", null, null)));
        assertThat(balance(box)).isEqualByComparingTo("1300");
        assertThat(as(gerant, auth -> cash.balance(auth, box)).real()).isEqualByComparingTo("0");
        CountResult later = as(chef, auth -> counts.count(auth, box, total("1400")));
        refused("premier comptage", () -> as(gerant, auth -> gaps.decide(auth, later.gapId(), new DecideRequest("OPENING", null, null))));
    }

    @Test
    void aSurpriseCount_isSecret_madeBySomeoneElse_andSignedByTheHolder() {
        refused("propre caisse", () -> as(gerant, auth -> counts.askSurprise(auth, box, new SurpriseRequest(chef.id(), null))));
        UUID asked = as(gerant, auth -> counts.askSurprise(auth, box, new SurpriseRequest(finance1.id(), null)));
        assertThat(types(finance1)).contains("CASH_COUNT");
        assertThat(types(chef)).doesNotContain("CASH_COUNT");
        assertThat(as(chef, auth -> query.counts(auth, ALL, 0, 50)).total()).isZero();
        assertThat(as(finance1, auth -> counts.box(auth, box)).requestId()).isEqualTo(asked);

        refused("ne vous est pas adressée", () -> as(finance2, auth -> counts.count(auth, box,
                new CountRequest(null, new BigDecimal("1000"), null, asked))));
        CountResult r = as(finance1, auth -> counts.count(auth, box, new CountRequest(null, new BigDecimal("1000"), null, asked)));
        assertThat(r.id()).isEqualTo(asked);
        assertThat(types(finance1)).doesNotContain("CASH_COUNT");
        assertThat(types(chef)).contains("CASH_SIGN");
        refused("pourquoi", () -> as(chef, auth -> { counts.sign(auth, asked, new SignRequest(false, null)); return 0; }));
        as(chef, auth -> { counts.sign(auth, asked, new SignRequest(true, null)); return 0; });
        assertThat(types(chef)).doesNotContain("CASH_SIGN");
        assertThat(as(chef, auth -> query.counts(auth, ALL, 0, 50)).items().get(0).signature()).isEqualTo("AGREED");
    }

    @Test
    void aCountIsAProof_theDatabaseRefusesAnyChange() {
        CountResult r = as(chef, auth -> counts.count(auth, box, total("900")));
        assertThatThrownBy(() -> sql("update cash_count set counted_amount = 1000 where id = ?", r.id()))
                .hasMessageContaining("COUNT_LOCKED");
        assertThatThrownBy(() -> sql("delete from cash_count where id = ?", r.id())).hasMessageContaining("COUNT_LOCKED");
        assertThatThrownBy(() -> sql("update cash_gap set amount = -1 where id = ?", r.gapId())).hasMessageContaining("GAP_LOCKED");
        assertThatThrownBy(() -> sql("delete from cash_gap where id = ?", r.gapId())).hasMessageContaining("GAP_LOCKED");
    }

    @Test
    void aBoxWithMoney_changesHolderOnACountOfTheDay_signedByTheNewHolder() {
        refused("comptée aujourd'hui", () -> as(gerant, auth -> pots.setHolder(auth, box, new HolderRequest(chef2.id()))));
        CountResult r = as(chef, auth -> counts.count(auth, box, total("1000")));
        as(gerant, auth -> pots.setHolder(auth, box, new HolderRequest(chef2.id())));
        assertThat(types(chef2)).contains("CASH_SIGN");
        as(chef2, auth -> { counts.sign(auth, r.id(), new SignRequest(true, null)); return 0; });
        assertThat(types(chef2)).doesNotContain("CASH_SIGN");
        // The gérant may go on without a count, with a reason that is kept.
        as(gerant, auth -> pots.setHolder(auth, box, new HolderRequest(chef.id(), "porteur absent")));
        assertThat(owner.queryForObject("select count(*) from event_log where entity_id = ? and details::text like '%withoutCount%'",
                Integer.class, box)).isEqualTo(1);
    }

    @Test
    void aTransitGap_isDecided_andTheMoneyLandsSomewhere() {
        UUID t1 = posted("TRANSFER", "500", office, box);
        as(chef, auth -> transit.confirm(auth, t1, new TransitService.ConfirmRequest(new BigDecimal("450"), "il manque 50")));
        UUID g1 = openGap();
        as(gerant, auth -> gaps.decide(auth, g1, new DecideRequest("COMPANY", null, null)));
        assertThat(balance(box)).isEqualByComparingTo("1450");
        assertThat(balance(office)).isEqualByComparingTo("8500");
        assertThat(as(gerant, auth -> cash.balance(auth, box)).real()).isEqualByComparingTo("-50");
        assertThat(as(gerant, auth -> cash.balance(auth, box)).transitGap()).isEqualByComparingTo("0");
        refused("déjà décidé", () -> as(gerant, auth -> cash.voidMovement(auth, t1, new CashService.VoidRequest("erreur"))));

        UUID t2 = posted("TRANSFER", "300", office, box);
        as(chef, auth -> transit.confirm(auth, t2, new TransitService.ConfirmRequest(new BigDecimal("200"), null)));
        UUID g2 = openGap();
        as(gerant, auth -> gaps.decide(auth, g2, new DecideRequest("RETURNED", null, null)));
        assertThat(balance(office)).isEqualByComparingTo("8300");
        assertThat(balance(box)).isEqualByComparingTo("1650");
    }

    @Test
    void theMonth_doesNotCloseWithAnOpenGap_orABoxNotCounted_unlessTheGerantForcesIt() {
        CountResult r = as(chef, auth -> counts.count(auth, box, total("900")));
        String month = YearMonth.now().toString();
        refused("attendent une décision", () -> as(gerant, auth -> periods.close(auth, new PeriodCloseService.CloseRequest(month, null))));
        as(gerant, auth -> gaps.decide(auth, r.gapId(), new DecideRequest("COMPANY", null, null)));
        as(gerant, auth -> counts.configure(auth, office, new BoxSettings(null, 7)));
        owner.update("update cash_pot set count_since = now() - interval '60 days' where id = ?", office);
        refused("non comptée", () -> as(gerant, auth -> periods.close(auth, new PeriodCloseService.CloseRequest(month, null))));
        assertThat(as(gerant, auth -> periods.close(auth, new PeriodCloseService.CloseRequest(month, null, "absence"))).closed()).isTrue();
    }

    @Test
    void aBoxNotCountedForTooLong_isReminded_thenReceivesNoMoreMoney() {
        as(gerant, auth -> counts.configure(auth, box, new BoxSettings(new BigDecimal("1500"), 7)));
        assertThat(as(chef, auth -> counts.box(auth, box)).toRefill()).isEqualByComparingTo("500");
        assertThat(types(chef)).doesNotContain("CASH_COUNT");
        owner.update("update cash_pot set count_since = now() - interval '10 days' where id = ?", box);
        assertThat(types(chef)).contains("CASH_COUNT");
        assertThat(as(chef, auth -> counts.box(auth, box)).overdue()).isTrue();
        posted("TRANSFER", "10", office, box);
        owner.update("update cash_pot set count_since = now() - interval '20 days' where id = ?", box);
        refused("n'a pas été comptée", () -> posted("TRANSFER", "10", office, box));
        as(chef, auth -> counts.count(auth, box, total("1000")));
        assertThat(types(chef)).doesNotContain("CASH_COUNT");
        posted("TRANSFER", "10", office, box);
    }

    @Test
    void finance_doesNotDecide_andAnotherCompanySeesNothing() {
        CountResult r = as(chef, auth -> counts.count(auth, box, total("900")));
        assertThat(types(gerant)).contains("CASH_GAP");
        assertThat(types(finance1)).doesNotContain("CASH_GAP");
        assertThat(logins.loadUserByUsername(finance1.email()).getAuthorities().toString()).doesNotContain("CASH_GAP_DECIDE");
        UUID other = owner.queryForObject("insert into organization (name) values ('V14 SOC-C') returning id", UUID.class);
        Integer seen = TenantContext.callAs(other, null, () -> app.queryForObject(
                "select (select count(*) from cash_count) + (select count(*) from cash_gap where id = ?)", Integer.class, r.gapId()));
        assertThat(seen).isZero();
    }

    private UUID openGap() {
        return owner.queryForObject("select id from cash_gap where org_id = ? and status = 'OPEN'", UUID.class, org);
    }

    private List<String> types(Person p) {
        return as(p, auth -> actions.list(auth, "TODO", null, null, 0, 100)).items().stream()
                .map(MyActionsService.Action::subjectType).toList();
    }

    private static CountRequest total(String amount) {
        return new CountRequest(null, new BigDecimal(amount), null, null);
    }

    private BigDecimal balance(UUID pot) {
        return as(gerant, auth -> cash.balance(auth, pot)).balance();
    }

    private UUID posted(String type, String amount, UUID from, UUID to) {
        UUID id = as(finance1, auth -> cash.createMovement(auth, new CreateMovementRequest(type, new BigDecimal(amount),
                LocalDate.now(), from, to, null, null, "Test V1.4", null, null, null, null, null, null, null, null,
                null, null, null, null, null)).id());
        as(finance2, auth -> cash.postMovement(auth, id));
        return id;
    }

    private int sql(String sql, UUID id) {
        return as(gerant, auth -> app.update(sql, id));
    }

    private static void done(Runnable call) {
        call.run();
    }

    private static void refused(String message, org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).hasMessageContaining(message);
    }

    private Person person(String name, boolean isOwner, String role) {
        String email = "v14." + UUID.randomUUID() + "@hydra.test";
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
