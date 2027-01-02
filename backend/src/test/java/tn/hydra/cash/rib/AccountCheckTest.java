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
import tn.hydra.cash.PaymentFacade;
import tn.hydra.cash.PaymentFacade.SubmitPaymentRequest;
import tn.hydra.cash.operation.OperationService;
import tn.hydra.cash.rib.PartyRibService.AccountAnswer;
import tn.hydra.cash.rib.PartyRibService.DecideRequest;
import tn.hydra.cash.rib.PartyRibService.PaymentRib;
import tn.hydra.cash.rib.PartyRibService.ProposeRequest;
import tn.hydra.cash.rib.PartyRibService.RibState;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlRules;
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
 * T461 (docs/modules/cash/compte-bancaire.md CB-1 to CB-9): a transfer to an account that is not sure waits for a second person. Runs as hydra_app under RLS. Invented numbers only.
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + AccountCheckTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class AccountCheckTest {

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
    @Autowired private ControlRules rules;
    @Autowired private OperationService operations;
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
                "T461 SOC-A " + UUID.randomUUID());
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
    void aTransferWithoutAValidatedAccount_waitsForAnotherPerson() {
        var sent = pay(finance1, "VIREMENT");
        UUID paid = sent.movement().id();
        PaymentRib seen = look(finance1, paid);
        assertThat(seen.account().state()).isEqualTo("ASK");
        assertThat(seen.account().mayAnswer()).isFalse();               // who asked is not the second person
        assertThat(types(finance2)).contains("CASH_MOVEMENT").doesNotContain("PAY_ACCOUNT");       // the payment is already theirs to accept: said once
        owner.update("update process_step_instance set assignee_role = 'DIRECTION', assignee_user_id = null where instance_id = ?", sent.processInstanceId());
        assertThat(types(finance2)).contains("PAY_ACCOUNT");
        assertThat(types(finance1)).doesNotContain("PAY_ACCOUNT");
        assertThatThrownBy(() -> approve(sent.processInstanceId())).hasMessageContaining("une autre personne vérifie d'abord ce compte");
        assertThat(status(paid)).isEqualTo("DRAFT");
        assertThatThrownBy(() -> answer(finance1, paid, "PHONE", "moi")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> answer(finance2, paid, null, "vu")).hasMessageContaining("comment vous avez vérifié");
        PaymentRib ok = answer(finance2, paid, "PHONE", null);
        assertThat(ok.account().state()).isEqualTo("SEEN");
        assertThat(ok.account().by()).isEqualTo("Trésorier 2");
        assertThat(types(finance2)).doesNotContain("PAY_ACCOUNT");
        approve(sent.processInstanceId());
        assertThat(status(paid)).isEqualTo("POSTED");
        assertThat(owner.queryForObject("select count(*) from control_pass where subject_id = ? and code = 'PAY_ACCOUNT'", Integer.class, paid)).isEqualTo(1);
    }

    @Test
    void anAccountChangedSomeDaysAgo_showsTheTwoNumbers_andTheDaysAreASetting() {
        approved(supplier, RIB_1);
        assertThat(look(finance1, pay(finance1, "VIREMENT").movement().id()).account()).isNull();   // the first one, seen by two people, is sure
        change(finance1, RIB_2);
        var sent = pay(chef, "VIREMENT");
        UUID paid = sent.movement().id();
        AccountCheck.Look a = look(finance2, paid).account();
        assertThat(a.otherRib()).isEqualTo(RIB_1);
        assertThat(a.nowRib()).isEqualTo(RIB_2);
        assertThat(a.otherIsNew()).isFalse();
        assertThat(look(chef, paid).account().nowRib()).startsWith("••••").endsWith(RIB_2.substring(16));
        assertThat(look(finance1, paid).account().mayAnswer()).isFalse();                                // who typed the new one
        assertThatThrownBy(() -> answer(finance1, paid, "PHONE", null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> approve(sent.processInstanceId())).hasMessageContaining("a changé aujourd'hui");
        rule("SECOND", 0, 0);                                                                             // 0 day: the company does not look at the age
        approve(sent.processInstanceId());
        assertThat(status(paid)).isEqualTo("POSTED");
    }

    /** The fraud itself: everything was right when the payment was sent, then the account changes. */
    @Test
    void anAccountChangedAfterTheRequest_stopsTheMoney_evenAfterACheckOfTheOldOne() {
        var sent = pay(chef, "VIREMENT");
        UUID paid = sent.movement().id();
        answer(finance2, paid, "PHONE", null);                                                            // no account yet: checked
        approved(supplier, RIB_1);
        change(finance1, RIB_2);
        assertThatThrownBy(() -> approve(sent.processInstanceId())).hasMessageContaining("une autre personne vérifie");
        answer(finance2, paid, "DOCUMENT", "attestation du jour");
        approve(sent.processInstanceId());
        assertThat(status(paid)).isEqualTo("POSTED");
        assertThat(owner.queryForObject("select count(*) from payment_account_check where movement_id = ?", Integer.class, paid)).isEqualTo(2);
    }

    @Test
    void whoDecidesTypedTheAccount_theGerantIsTold() {
        propose(finance1, supplier, RIB_1, null);
        var sent = pay(chef, "VIREMENT");
        owner.update("update process_step_instance set assignee_user_id = ? where instance_id = ?", finance2.id(), sent.processInstanceId());
        assertThat(types(gerant)).doesNotContain("PAY_ACCOUNT");
        owner.update("update process_step_instance set assignee_user_id = ? where instance_id = ?", finance1.id(), sent.processInstanceId());
        assertThat(types(gerant)).contains("PAY_ACCOUNT");
    }

    @Test
    void aNewAccountThatWaits_isADoubtToo() {
        approved(supplier, RIB_1);
        propose(finance1, supplier, RIB_2, "Changement de banque");
        AccountCheck.Look a = look(finance2, pay(chef, "VIREMENT").movement().id()).account();
        assertThat(a.otherIsNew()).isTrue();
        assertThat(a.nowRib()).isEqualTo(RIB_1);
        assertThat(a.otherRib()).isEqualTo(RIB_2);
    }

    @Test
    void theGerantAlone_passesWithAReason_keptInTheHistory() {
        RibState own = propose(gerant, supplier, RIB_1, null);
        as(gerant, auth -> ribs.decide(auth, own.waiting().id(), YES));                                   // typed and validated by one person, no word
        var sent = pay(gerant, "VIREMENT");
        UUID paid = sent.movement().id();
        AccountCheck.Look a = look(gerant, paid).account();
        assertThat(a.alone()).isTrue();
        assertThat(a.mayAnswer()).isTrue();
        assertThatThrownBy(() -> answer(gerant, paid, "PHONE", " ")).hasMessageContaining("Vous passez seul");
        answer(gerant, paid, null, "Je suis seul au bureau, banque appelée");
        approve(sent.processInstanceId());
        assertThat(status(paid)).isEqualTo("POSTED");
        assertThat(owner.queryForMap("select alone, reason, doubt from payment_account_check where movement_id = ?", paid))
                .containsEntry("alone", true).containsEntry("doubt", "OWN").containsEntry("reason", "Je suis seul au bureau, banque appelée");
        assertThat(owner.queryForObject("select count(*) from event_log where entity_id = ? and action = 'PAYMENT_ACCOUNT_CHECKED'", Integer.class, paid)).isEqualTo(1);
        assertThatThrownBy(() -> as(gerant, auth -> app.update("delete from payment_account_check where movement_id = ?", paid))).isInstanceOf(Exception.class);
    }

    @Test
    void theGerantMayNotPayByHand_aroundTheCheck() {
        var sent = pay(chef, "VIREMENT");
        assertThatThrownBy(() -> as(gerant, auth -> cash.postMovement(auth, sent.movement().id()))).isInstanceOf(Exception.class);
        assertThat(status(sent.movement().id())).isEqualTo("DRAFT");
    }

    @Test
    void cashAndCheque_areNotConcerned_norAPersonOfTheCompany() {
        for (String mode : List.of("ESPECE", "CHEQUE")) {
            var sent = pay(finance1, mode);
            assertThat(look(finance1, sent.movement().id()).account()).isNull();
            approve(sent.processInstanceId());
            assertThat(status(sent.movement().id())).isEqualTo("POSTED");
        }
        assertThat(types(finance2)).doesNotContain("PAY_ACCOUNT");
    }

    @Test
    void aSmallCompanyWritesAReason_andAnAccountTypedAfterAsksAgain() {
        rule("REASON", 0, 15);
        assertThatThrownBy(() -> send(finance1, null)).hasMessageContaining("Personne n'a validé le RIB");
        UUID first = send(finance1, "Vu la facture, RIB imprimé dessus");
        approve(visa(first));
        assertThat(status(first)).isEqualTo("POSTED");
        UUID second = send(finance1, "Toujours le même");
        approved(supplier, RIB_1);
        change(finance1, RIB_2);
        assertThatThrownBy(() -> approve(visa(second), null)).hasMessageContaining("a changé aujourd'hui");
        approve(visa(second), "J'ai appelé le fournisseur");
        assertThat(status(second)).isEqualTo("POSTED");
    }

    @Test
    void withASecondPerson_theOneWhoSendsIsNotStopped() {
        UUID sent = send(finance1, null);
        assertThat(look(finance2, sent).account().state()).isEqualTo("ASK");
        assertThat(owner.queryForObject("select count(*) from control_pass where subject_id = ? and code = 'PAY_ACCOUNT'", Integer.class, sent)).isZero();
    }

    @Test
    void theSetting_isTheSameInSqlAndInJava() {
        assertThat(Control.PAY_ACCOUNT.firstDay()).isEqualTo(Control.Mode.SECOND);
        BigDecimal days = as(gerant, auth -> rules.limit(org, Control.PAY_ACCOUNT));
        assertThat(days).isEqualByComparingTo("15");
        String view = owner.queryForObject("select pg_get_viewdef('payment_account_waits'::regclass)", String.class);
        assertThat(view).contains("'SECOND'").contains("15");
        assertThat(as(gerant, auth -> rules.of(org)).get(Control.PAY_ACCOUNT).mode()).isEqualTo(Control.Mode.SECOND);
            }

    @Test
    void anotherCompanySeesNothing() {
        UUID paid = pay(chef, "VIREMENT").movement().id();
        answer(finance2, paid, "PHONE", null);
        pay(chef, "VIREMENT");
        UUID other = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class, "T461 SOC-B " + UUID.randomUUID());
        assertThat(TenantContext.callAs(other, gerant.id(), () -> app.queryForObject("select count(*) from payment_account_check", Integer.class))).isZero();
        assertThat(TenantContext.callAs(other, gerant.id(), () -> app.queryForObject("select count(*) from payment_account_waits", Integer.class))).isZero();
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

    private PaymentFacade.SubmitPaymentResponse pay(Person by, String mode) {
        return as(by, auth -> payments.submitPayment(auth, request(mode)));
    }

    /** By the form of the office, with its checks. */
    private UUID send(Person by, String reason) {
        return as(by, auth -> operations.save(auth, new OperationService.Request(UUID.randomUUID(), "OUT", true, null, new BigDecimal("100"), LocalDate.now(), office, null, project, supplier, null, null,
                "Virement test", null, null, null, "Avance", "DIVERS", null, null, null, "VIREMENT", null, null, null, null, null, null, reason))).id();
    }

    private UUID visa(UUID movement) { return owner.queryForObject("select process_instance_id from cash_movement where id = ?", UUID.class, movement); }

    private PaymentRib look(Person p, UUID movement) { return as(p, auth -> ribs.forMovement(auth, movement)); }

    private PaymentRib answer(Person p, UUID movement, String how, String reason) { return as(p, auth -> ribs.answer(auth, movement, new AccountAnswer(how, reason))); }

    private String status(UUID movement) { return owner.queryForObject("select status from cash_movement where id = ?", String.class, movement); }

    private void change(Person by, String rib) {
        UUID id = propose(by, supplier, rib, "Changement de banque").waiting().id();
        as(gerant, auth -> ribs.decide(auth, id, YES));
    }

    private void rule(String mode, int from, int days) {
        owner.update("""
                insert into control_rule (org_id, code, mode, from_amount, limit_value, updated_by) values (?, 'PAY_ACCOUNT', ?, ?, ?, ?)
                on conflict (org_id, code) do update set mode = excluded.mode, from_amount = excluded.from_amount, limit_value = excluded.limit_value
                """, org, mode, from, days, gerant.id());
    }

    private void approve(UUID visa) { approve(visa, "ok"); }

    /** Every step still waiting, by the gérant, until the payment is posted. */
    private void approve(UUID visa, String word) {
        for (List<UUID> step = pending(visa); !step.isEmpty(); step = pending(visa)) {
            UUID id = step.get(0);
            as(gerant, auth -> visas.completeStep(auth, visa, id, new ProcessService.CompleteStepRequest(word, null)));
        }
    }

    private List<UUID> pending(UUID visa) {
        return owner.queryForList("""
                select id from process_step_instance where instance_id = ? and status = 'PENDING' order by step_order limit 1
                """, UUID.class, visa);
    }

    private SubmitPaymentRequest request(String mode) {
        return new SubmitPaymentRequest(office, new BigDecimal("100"), LocalDate.now(), project, supplier, "Virement test",
                null, null, null, null, mode, null, null, null, null, null, null, "Avance");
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
