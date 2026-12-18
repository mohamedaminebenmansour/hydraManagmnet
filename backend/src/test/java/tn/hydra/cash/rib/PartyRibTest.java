package tn.hydra.cash.rib;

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
import tn.hydra.cash.PartyDuplicateService;
import tn.hydra.cash.PaymentFacade;
import tn.hydra.cash.PaymentFacade.SubmitPaymentRequest;
import tn.hydra.cash.rib.PartyRibService.DecideRequest;
import tn.hydra.cash.rib.PartyRibService.PaymentRib;
import tn.hydra.cash.rib.PartyRibService.ProposeRequest;
import tn.hydra.cash.rib.PartyRibService.RibState;
import tn.hydra.process.MyActionsService;
import tn.hydra.process.ProcessService;
import tn.hydra.security.HydraUserDetailsService;
import tn.hydra.tenant.TenantContext;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * V1.5 (D145, docs/modules/tresorerie.md T19–T20): a RIB needs a second person, is never edited, and the one used is
 * kept on the transfer. Runs as hydra_app under RLS and the triggers (CI only). Invented numbers only.
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + PartyRibTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class PartyRibTest {

    static final String URL = "jdbc:postgresql://127.0.0.1:5432/hydra_test";
    static final String APP_USER = "hydra_app";
    private static final String RIB_1 = "00000000000000000101";
    private static final String RIB_2 = "00000000000000000202";
    private static final DecideRequest YES = new DecideRequest(true, "PHONE", null);

    @Autowired @Qualifier("system") private JdbcTemplate owner;
    @Autowired private JdbcTemplate app;
    @Autowired private HydraUserDetailsService logins;
    @Autowired private CashService cash;
    @Autowired private PaymentFacade payments;
    @Autowired private PartyRibService ribs;
    @Autowired private ProcessService visas;
    @Autowired private PartyDuplicateService duplicates;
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
    private UUID supplier;
    private UUID office;

    @BeforeEach
    void company() {
        org = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "V15 SOC-A " + UUID.randomUUID());
        gerant = person("Gérant", true, null);
        project = owner.queryForObject("insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                UUID.class, org, "PRJ-B " + UUID.randomUUID(), gerant.id());
        finance1 = person("Trésorier 1", false, "FINANCE");
        finance2 = person("Trésorier 2", false, "FINANCE");
        chef = person("Chef ST-1", false, "CHEF_PROJET");
        supplier = party("Fournisseur ST-1");
        office = as(gerant, auth -> cash.ensureCompanyPot(auth).id());
        owner.update("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, created_by)
                values (?, 'IN', 50000, 'TND', current_date, ?, 'POSTED', ?)
                """, org, office, gerant.id());
        owner.update("insert into company_profile (org_id, raison_sociale, version, updated_by) values (?, 'SOC-A', 0, ?)",
                org, gerant.id());
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void aNewRibWaitsForAnotherPerson() {
        RibState s = propose(finance1, supplier, RIB_1, null);
        assertThat(s.active()).isNull();
        assertThat(s.canDecide()).isFalse();
        assertThatThrownBy(() -> as(finance1, auth -> ribs.decide(auth, s.waiting().id(), YES)))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(types(gerant)).contains("PARTY_RIB");
        assertThat(types(finance1)).doesNotContain("PARTY_RIB");
        RibState ok = as(gerant, auth -> ribs.decide(auth, s.waiting().id(), YES));
        assertThat(ok.active().rib()).isEqualTo(RIB_1);
        assertThat(ok.active().ownApproval()).isFalse();
        assertThat(types(gerant)).doesNotContain("PARTY_RIB");
    }

    @Test
    void theOldRibStaysInUse_untilTheChangeIsApproved() {
        approved(supplier, RIB_1);
        assertThatThrownBy(() -> propose(finance1, supplier, RIB_2, null)).hasMessageContaining("pourquoi il change");
        assertThatThrownBy(() -> propose(finance1, supplier, RIB_1, "x")).hasMessageContaining("déjà celui du tiers");
        RibState s = propose(finance1, supplier, "0000 0000 0000 0000 0202", "Changement de banque");
        assertThat(s.active().rib()).isEqualTo(RIB_1);
        assertThatThrownBy(() -> propose(finance2, supplier, RIB_2, "encore")).hasMessageContaining("attend déjà");
        assertThatThrownBy(() -> as(gerant, auth -> ribs.decide(auth, s.waiting().id(), new DecideRequest(true, null, null))))
                .hasMessageContaining("comment vous avez vérifié");
        RibState ok = as(gerant, auth -> ribs.decide(auth, s.waiting().id(), YES));
        assertThat(ok.active().rib()).isEqualTo(RIB_2);
        assertThat(ok.history()).extracting(PartyRibService.Rib::status).containsExactly("REPLACED");
    }

    @Test
    void aRefusalNeedsAReason_andTheGerantMayApproveTheirOwn_recorded() {
        RibState s = propose(finance1, supplier, RIB_1, null);
        assertThatThrownBy(() -> as(gerant, auth -> ribs.decide(auth, s.waiting().id(), new DecideRequest(false, null, " "))))
                .hasMessageContaining("pourquoi");
        RibState no = as(gerant, auth -> ribs.decide(auth, s.waiting().id(), new DecideRequest(false, null, "Faux numéro")));
        assertThat(no.active()).isNull();
        RibState own = propose(gerant, supplier, RIB_2, null);
        assertThat(as(gerant, auth -> ribs.decide(auth, own.waiting().id(), YES)).active().ownApproval()).isTrue();
    }

    @Test
    void theDatabaseRefusesToEditOrDeleteARib() {
        approved(supplier, RIB_1);
        assertThatThrownBy(() -> as(gerant, auth -> app.update("update party_rib set rib = ? where party_id = ?", RIB_2, supplier)))
                .hasMessageContaining("RIB_LOCKED");
        assertThatThrownBy(() -> as(gerant, auth -> app.update("delete from party_rib where party_id = ?", supplier)))
                .hasMessageContaining("RIB_LOCKED");
        UUID waiting = propose(finance1, supplier, RIB_2, "Nouvelle banque").waiting().id();
        assertThatThrownBy(() -> as(finance1, auth -> app.update("""
                update party_rib set status = 'REFUSED', decided_by = ?, decided_at = now() where id = ?
                """, finance1.id(), waiting))).hasMessageContaining("chk_party_rib_refused");
    }

    @Test
    void theApproverSeesWhatIsStrange_andASiteManagerSeesOnlyTheEnd() {
        approved(party("Fournisseur ST-2"), RIB_1);
        propose(finance1, supplier, RIB_1, null);
        assertThat(as(gerant, auth -> ribs.state(auth, supplier)).warnings()).anyMatch(w -> w.contains("Fournisseur ST-2"));
        RibState seen = as(chef, auth -> ribs.state(auth, supplier));
        assertThat(seen.waiting().rib()).startsWith("••••").doesNotContain(RIB_1);
        assertThat(seen.warnings()).isEmpty();
    }

    @Test
    void theTransferKeepsTheRibOfTheDay() {
        approved(supplier, RIB_1);
        var sent = as(finance1, auth -> payments.submitPayment(auth, request()));
        UUID paid = sent.movement().id();
        PaymentRib draft = as(finance1, auth -> ribs.forMovement(auth, paid));
        assertThat(draft.paid()).isFalse();
        assertThat(draft.warnings()).anyMatch(w -> w.contains("Premier virement"));
        approve(sent.processInstanceId());
        RibState s = propose(finance1, supplier, RIB_2, "Changement de banque");
        as(gerant, auth -> ribs.decide(auth, s.waiting().id(), YES));
        PaymentRib kept = as(finance1, auth -> ribs.forMovement(auth, paid));
        assertThat(kept.paid()).isTrue();
        assertThat(kept.rib()).isEqualTo(RIB_1);
    }

    @Test
    void withoutARib_theTransferIsWarned_orRefusedWhenTheCompanyWantsIt() {
        var r = as(finance1, auth -> payments.submitPayment(auth, request()));
        assertThat(r.warnings()).anyMatch(w -> w.contains("pas de RIB validé"));
        owner.update("update company_profile set require_rib = true where org_id = ?", org);
        assertThatThrownBy(() -> as(finance1, auth -> payments.submitPayment(auth, request()))).hasMessageContaining("pas de RIB validé");
        // A visa started before the rule: the database still refuses, until the RIB is approved.
        assertThatThrownBy(() -> approve(r.processInstanceId())).hasMessageContaining("RIB_REQUIRED");
        approved(supplier, RIB_1);
        approve(r.processInstanceId());
        assertThat(as(finance1, auth -> ribs.forMovement(auth, r.movement().id())).rib()).isEqualTo(RIB_1);
    }

    @Test
    void aMergeKeepsTheRibOfTheKeptRecord() {
        UUID twin = party("Fournisseur ST-1 bis");
        approved(supplier, RIB_1);
        approved(twin, RIB_2);
        as(gerant, auth -> {
            duplicates.merge(auth, supplier, new PartyDuplicateService.MergeRequest(List.of(twin), "Même société"));
            return null;
        });
        RibState s = as(gerant, auth -> ribs.state(auth, supplier));
        assertThat(s.active().rib()).isEqualTo(RIB_1);
        assertThat(s.history()).extracting(PartyRibService.Rib::rib).containsExactly(RIB_2);
    }

    @Test
    void anotherCompanySeesNothing() {
        approved(supplier, RIB_1);
        UUID other = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "V15 SOC-B " + UUID.randomUUID());
        Integer n = TenantContext.callAs(other, gerant.id(), () -> app.queryForObject("select count(*) from party_rib", Integer.class));
        assertThat(n).isZero();
    }

    // ── helpers ─────────────────────────────────────────────────────────────────────────────────────────────────

    private RibState propose(Person by, UUID party, String rib, String reason) {
        return as(by, auth -> ribs.propose(auth, party, new ProposeRequest(rib, "Banque 1", "ST-1", reason)));
    }

    private void approved(UUID party, String rib) {
        UUID id = propose(finance1, party, rib, null).waiting().id();
        as(gerant, auth -> ribs.decide(auth, id, YES));
    }

    private List<String> types(Person p) {
        return as(p, auth -> actions.list(auth, "TODO", null, null, 0, 50)).items().stream()
                .map(MyActionsService.Action::subjectType).toList();
    }

    /** Every step still waiting, by the gérant, until the payment is posted. */
    private void approve(UUID visa) {
        for (List<UUID> step = pending(visa); !step.isEmpty(); step = pending(visa)) {
            UUID id = step.get(0);
            as(gerant, auth -> visas.completeStep(auth, visa, id, new ProcessService.CompleteStepRequest("ok", null)));
        }
    }

    private List<UUID> pending(UUID visa) {
        return owner.queryForList("""
                select id from process_step_instance where instance_id = ? and status = 'PENDING' order by step_order limit 1
                """, UUID.class, visa);
    }

    private SubmitPaymentRequest request() {
        return new SubmitPaymentRequest(office, new BigDecimal("100"), LocalDate.now(), project, supplier, "Virement test",
                null, null, null, null, "VIREMENT", null, null, null, null, null, null, "Avance");
    }

    private UUID party(String name) {
        return owner.queryForObject("insert into party (org_id, name, type, active) values (?, ?, 'SUPPLIER', true) returning id",
                UUID.class, org, name);
    }

    private Person person(String name, boolean isOwner, String role) {
        String email = "v15." + UUID.randomUUID() + "@hydra.test";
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
