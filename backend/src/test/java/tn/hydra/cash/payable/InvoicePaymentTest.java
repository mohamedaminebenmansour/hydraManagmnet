package tn.hydra.cash.payable;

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
import tn.hydra.cash.operation.OperationQuery;
import tn.hydra.cash.operation.OperationService;
import tn.hydra.cash.ledger.CashLedgerController;
import tn.hydra.cash.ledger.CorrectionService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.process.ProcessService;
import tn.hydra.project.ProjectService;
import tn.hydra.purchase.FactureController;
import tn.hydra.purchase.FactureQuery;
import tn.hydra.purchase.FactureService;
import tn.hydra.security.HydraUserDetailsService;
import tn.hydra.tenant.TenantContext;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * V1.3 (D143, docs/modules/tresorerie.md T12–T14): an invoice is never paid twice nor too much, the same invoice is
 * never entered twice, an advance is linked later, and office costs go on the « Siège ». Runs as hydra_app under RLS
 * and the triggers (CI only). Fake data only.
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + InvoicePaymentTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class InvoicePaymentTest {

    static final String URL = "jdbc:postgresql://127.0.0.1:5432/hydra_test";
    static final String APP_USER = "hydra_app";

    @Autowired @Qualifier("system") private JdbcTemplate owner;
    @Autowired private JdbcTemplate app;
    @Autowired private HydraUserDetailsService logins;
    @Autowired private CashService cash;
    @Autowired private CashLedgerController ledger;
    @Autowired private PaymentFacade payments;
    @Autowired private ProcessService visas;
    @Autowired private FactureService invoices;
    @Autowired private FactureController invoiceApi;
    @Autowired private PayableController payables;
    @Autowired private OperationService operations;
    @Autowired private OperationQuery form;
    @Autowired private ProjectService projects;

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

    private record Person(UUID org, UUID id, String email) {}

    private UUID org;
    private UUID project;
    private Person gerant;
    private Person finance;
    private Person site;
    private UUID supplier;
    private UUID pot;

    @BeforeEach
    void company() {
        org = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "V13 SOC-A " + UUID.randomUUID());
        gerant = person(org, true, null);
        project = owner.queryForObject("insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                UUID.class, org, "PRJ-B " + UUID.randomUUID(), gerant.id());
        finance = person(org, false, "FINANCE");
        site = person(org, false, "CHEF_CHANTIER");
        supplier = supplier("Fournisseur A");
        pot = as(gerant, auth -> cash.ensureCompanyPot(auth).id());
        owner.update("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, created_by)
                values (?, 'IN', 50000, 'TND', current_date, ?, 'POSTED', ?)
                """, org, pot, gerant.id());
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    // ---- T12: what is left to pay ----

    @Test
    void partialPayments_thenTooMuchIsRefused() {
        UUID f = invoice("F-001", "1200", null);
        var first = pay(f, "500");
        assertBalance(f, "0", "500", "700");                       // in approval already counts
        approve(first.processInstanceId());
        assertBalance(f, "500", "0", "700");
        refused("Reste à payer : 700,000 TND", () -> pay(f, "800"));
        approve(pay(f, null).processInstanceId());                 // no amount = what is left
        assertBalance(f, "1200", "0", "0");
        refused("déjà entièrement payée", () -> pay(f, "1"));
        assertThat(as(finance, auth -> payables.list(null, null, null, null, null, 0, 50, auth)).total()).isZero();
    }

    @Test
    void twoPaymentsAtTheSameMoment_onlyOnePasses() throws Exception {
        UUID f = invoice("F-002", "1000", null);
        assertThat(atTheSameMoment(() -> pay(f, "800"), () -> pay(f, "800"))).containsExactlyInAnyOrder("ok", "FACTURE_OVERPAID");
        assertBalance(f, "0", "800", "200");
    }

    @Test
    void refusedVisa_reversalAndVoid_giveTheAmountBack() {
        UUID f = invoice("F-003", "900", null);
        var refusedOne = pay(f, "900");
        UUID step = pendingStep(refusedOne.processInstanceId());
        as(gerant, auth -> visas.completeStep(auth, refusedOne.processInstanceId(), step,
                new ProcessService.CompleteStepRequest("ok", null)));
        as(gerant, auth -> visas.rejectStep(auth, refusedOne.processInstanceId(), pendingStep(refusedOne.processInstanceId()),
                new ProcessService.RejectStepRequest("trop tôt")));
        assertBalance(f, "0", "0", "900");

        var reversed = pay(f, "900");
        approve(reversed.processInstanceId());
        assertBalance(f, "900", "0", "0");
        as(gerant, auth -> ledger.reverse(reversed.movement().id(), new CorrectionService.ReverseRequest("erreur"), auth));
        assertBalance(f, "0", "0", "900");

        var voided = pay(f, "900");
        approve(voided.processInstanceId());
        as(gerant, auth -> cash.voidMovement(auth, voided.movement().id(), new CashService.VoidRequest("erreur")));
        assertBalance(f, "0", "0", "900");
    }

    @Test
    void theRefusedDraft_cannotBePostedOverANewPayment() {
        UUID f = invoice("F-004", "900", null);
        var old = pay(f, "900");
        as(gerant, auth -> visas.completeStep(auth, old.processInstanceId(), pendingStep(old.processInstanceId()),
                new ProcessService.CompleteStepRequest("ok", null)));
        as(gerant, auth -> visas.rejectStep(auth, old.processInstanceId(), pendingStep(old.processInstanceId()),
                new ProcessService.RejectStepRequest("refusé")));
        approve(pay(f, "900").processInstanceId());
        refused("déjà entièrement payée", () -> as(gerant, auth -> cash.postMovement(auth, old.movement().id(), true)));
    }

    @Test
    void aPaymentInApproval_doesNotChangeUnderTheApprover() {
        UUID f = invoice("F-005", "1000", null);
        UUID m = pay(f, "100").movement().id();
        refused("en cours de validation", () -> as(finance, auth -> cash.updateMovement(auth, m,
                new CashService.UpdateMovementRequest("OUT", new BigDecimal("1000"), LocalDate.now(), pot, null, project,
                        supplier, "autre", null, null, null, null, null, null, null, null, null, null))));
    }

    @Test
    void theWithheldAmount_isNotPaid() {
        UUID f = invoice("F-006", "1000", "10");
        refused("Reste à payer : 990,000 TND", () -> pay(f, "1000"));
        approve(pay(f, "990").processInstanceId());
        assertBalance(f, "990", "0", "0");
    }

    @Test
    void anotherBeneficiary_andADraftInvoice_areRefused() {
        UUID f = invoice("F-007", "1000", null);
        UUID other = supplier("Fournisseur B");
        refused("n'est pas le fournisseur", () -> as(finance, auth -> payments.submitPayment(auth, request("100", other, f, null))));
        UUID draft = draft(supplier, "F-008", "100", null, LocalDate.now()).id();
        refused("Seule une facture validée", () -> pay(draft, "100"));
    }

    // ---- T12: the invoice ----

    @Test
    void theSameInvoice_isRefusedTwice() throws Exception {
        UUID first = draft(supplier, "F-0012", "100", null, LocalDate.now()).id();
        assertThatThrownBy(() -> draft(supplier, " f/0012 ", "100", null, LocalDate.now()))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("FACTURE_DUPLICATE");
                    assertThat(e.getExistingId()).isEqualTo(first);
                });
        draft(supplier("Fournisseur C"), "F-0012", "100", null, LocalDate.now());
        draft(supplier, "F-0012", "100", null, LocalDate.now().minusYears(1));
        as(finance, auth -> invoices.cancel(auth, first, new FactureService.CancelRequest("saisie en double")));
        draft(supplier, "F-0012", "100", null, LocalDate.now());

        assertThat(atTheSameMoment(() -> draft(supplier, "F-0099", "1", null, LocalDate.now()),
                () -> draft(supplier, "F0099", "1", null, LocalDate.now()))).containsExactlyInAnyOrder("ok", "FACTURE_DUPLICATE");
    }

    @Test
    void anIncompleteInvoice_isNotValidated() {
        UUID noSupplier = draft(null, "F-020", "100", null, LocalDate.now()).id();
        refused("fournisseur", () -> as(finance, auth -> invoices.validate(auth, noSupplier)));
        UUID noNumber = draft(supplier, null, "100", null, LocalDate.now()).id();
        refused("numéro", () -> as(finance, auth -> invoices.validate(auth, noNumber)));
        UUID noAmount = draft(supplier, "F-021", null, null, LocalDate.now()).id();
        refused("montant TTC", () -> as(finance, auth -> invoices.validate(auth, noAmount)));
    }

    @Test
    void aValidatedInvoice_isFrozen_andNotCancelledWhenPaid() {
        UUID f = invoice("F-030", "1000", null);
        for (String change : new String[] {"amount_ttc = 1", "reference = 'x'", "due_date = current_date", "withheld_amount = 5",
                "status = 'DRAFT'"}) {
            assertThatThrownBy(() -> sql("update facture set " + change + " where id = ?", f))
                    .as(change).hasMessageContaining("FACTURE_LOCKED");
        }
        assertThatThrownBy(() -> sql("update facture_line set qty = 9 where facture_id = ?", f)).hasMessageContaining("FACTURE_LOCKED");
        var p = pay(f, "400");
        refused("a un paiement", () -> as(finance, auth -> invoices.cancel(auth, f, null)));
        assertThatThrownBy(() -> sql("update facture set status = 'CANCELLED' where id = ?", f)).hasMessageContaining("FACTURE_HAS_PAYMENT");
        approve(p.processInstanceId());
        assertThatThrownBy(() -> sql("update payment_allocation set amount = 1 where facture_id = ?", f)).hasMessageContaining("CASH_LOCKED");
        UUID free = invoice("F-031", "1000", null);
        assertThat(as(finance, auth -> invoices.cancel(auth, free, null)).status()).isEqualTo("CANCELLED");
    }

    // ---- T13: paid without an invoice ----

    @Test
    void anAdvanceWithoutInvoice_staysInTheList_untilLinked() {
        var advance = as(finance, auth -> payments.submitPayment(auth, request("600", supplier, null, "Avance urgente")));
        assertThat(advance.warnings()).anyMatch(w -> w.contains("sans facture"));
        approve(advance.processInstanceId());
        var page = as(finance, auth -> payables.withoutInvoice(null, null, null, 0, 50, auth));
        assertThat(page.items()).singleElement().satisfies(r -> {
            assertThat(r.reason()).isEqualTo("Avance urgente");
            assertThat(r.notInvoiced()).isEqualByComparingTo("600");
        });

        UUID small = invoice("F-040", "400", null);
        UUID rest = invoice("F-041", "1000", null);
        assertThat(link(advance.movement().id(), small).amount()).isEqualByComparingTo("400");
        assertThat(link(advance.movement().id(), rest).amount()).isEqualByComparingTo("200");
        assertBalance(small, "400", "0", "0");
        assertBalance(rest, "200", "0", "800");
        assertThat(as(finance, auth -> payables.withoutInvoice(null, null, null, 0, 50, auth)).total()).isZero();
        refused("déjà lié", () -> link(advance.movement().id(), rest));
    }

    // ---- « À payer » list ----

    @Test
    void theList_putsLateInvoicesFirst_andTotalsTheFilteredRows() {
        UUID later = invoice("F-050", "100", null, LocalDate.now().plusDays(30));
        UUID late = invoice("F-051", "200", null, LocalDate.now().minusDays(3));
        UUID none = invoice("F-052", "300", null, null);
        UUID week = invoice("F-053", "400", null, LocalDate.now().plusDays(7));
        var all = as(finance, auth -> payables.list(null, null, null, null, null, 0, 50, auth));
        assertThat(all.items()).extracting(PayableQuery.Row::id).containsExactly(late, week, later, none);
        assertThat(all.items()).extracting(PayableQuery.Row::dueBand).containsExactly("LATE", "WEEK", "LATER", "NONE");
        assertThat(all.totalLeft()).isEqualByComparingTo("1000");
        for (String band : new String[] {"LATE", "WEEK", "LATER", "NONE"}) {
            assertThat(as(finance, auth -> payables.list(null, null, null, band, null, 0, 50, auth)).items())
                    .as(band).singleElement().extracting(PayableQuery.Row::dueBand).isEqualTo(band);
        }
        var small = as(finance, auth -> payables.list(project, supplier, null, null, "f-05", 0, 2, auth));
        assertThat(small.items()).hasSize(2);
        assertThat(small.total()).isEqualTo(4);
        assertThat(as(finance, auth -> payables.export(null, null, null, null, null, auth)).getBody()).isNotEmpty();
        assertThat(as(finance, auth -> payables.exportWithoutInvoice(null, null, null, auth)).getBody()).isNotEmpty();
        assertThatThrownBy(() -> as(site, auth -> invoiceApi.list(null, null, "VALIDATED", null, null, null, null, 0, 50, auth))).isInstanceOf(AccessDeniedException.class); // V78
    }

    @Test
    void withoutThePermission_orFromAnotherCompany_nothing() {
        UUID f = invoice("F-060", "100", null);
        assertThatThrownBy(() -> as(site, auth -> payables.list(null, null, null, null, null, 0, 50, auth)))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> as(site, auth -> operations.save(auth, payRequest(f, "10")))).isInstanceOf(AccessDeniedException.class);

        UUID otherOrg = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "V13 SOC-B " + UUID.randomUUID());
        Person stranger = person(otherOrg, true, null);
        assertThat(as(stranger, auth -> payables.list(null, null, null, null, null, 0, 50, auth)).total()).isZero();
        assertThatThrownBy(() -> as(stranger, auth -> operations.save(auth, payRequest(f, "10"))))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ---- T14: Siège ----

    @Test
    void theSiege_isOneProject_forTheMoneyPeopleOnly() {
        var options = as(gerant, auth -> projects.projectOptions(auth));
        assertThat(options.get(0).kind()).isEqualTo("SIEGE");
        UUID siege = options.get(0).id();
        as(gerant, auth -> projects.projectOptions(auth));
        assertThat(owner.queryForObject("select count(*) from project where org_id = ? and kind = 'SIEGE'", Integer.class, org)).isEqualTo(1);
        assertThat(optionIds(finance)).contains(siege);
        assertThat(optionIds(site)).doesNotContain(siege);
        List<ProjectService.ProjectResponse> chantiers = as(gerant, auth -> projects.list(auth));
        assertThat(chantiers).extracting(ProjectService.ProjectResponse::id).containsExactly(project);

        Person newFinance = person(org, false, "FINANCE");
        assertThat(optionIds(newFinance)).contains(siege);
        owner.update("delete from user_role where user_id = ?", newFinance.id());
        assertThat(owner.queryForObject("select count(*) from project_member where project_id = ? and user_id = ?",
                Integer.class, siege, newFinance.id())).isZero();

        UUID rent = as(finance, auth -> {
            UUID id = invoices.create(auth, body(siege, supplier, "LOYER-12", "800", null, LocalDate.now(), null)).id();
            return invoices.validate(auth, id, "Facture de test sans commande").id();
        });
        approve(pay(rent, "800").processInstanceId());
        assertBalance(rent, "800", "0", "0");
        assertThatThrownBy(() -> as(site, auth -> invoiceApi.list(null, null, null, null, null, null, null, 0, 50, auth))).isInstanceOf(AccessDeniedException.class); // V78
    }

    // ---- helpers ----

    private FactureService.CreateFactureRequest body(UUID onProject, UUID by, String number, String ttc, String withheld,
                                                     LocalDate date, LocalDate due) {
        return new FactureService.CreateFactureRequest(onProject, by, null, null, number, date, due, null, null,
                ttc == null ? null : new BigDecimal(ttc), null, null,
                List.of(new FactureService.CreateFactureLineRequest(null, null, null, "Ciment", BigDecimal.ONE, "sac", null, null, null)),
                withheld == null ? null : new BigDecimal(withheld));
    }

    private FactureService.FactureResponse draft(UUID by, String number, String ttc, String withheld, LocalDate date) {
        return as(finance, auth -> invoices.create(auth, body(project, by, number, ttc, withheld, date, null)));
    }

    private UUID invoice(String number, String ttc, String withheld) {
        return invoice(number, ttc, withheld, null);
    }

    private UUID invoice(String number, String ttc, String withheld, LocalDate due) {
        UUID id = as(finance, auth -> invoices.create(auth, body(project, supplier, number, ttc, withheld, LocalDate.now(), due)).id());
        return as(finance, auth -> invoices.validate(auth, id, "Facture de test sans commande")).id();
    }

    private OperationService.Request payRequest(UUID facture, String amount) {
        return new OperationService.Request(UUID.randomUUID(), "OUT", true, null, new BigDecimal(amount), LocalDate.now(), pot, null, null, null, facture, null,
                "Test V1.3", null, null, null, null, null, null, null, null, "VIREMENT", null, null);
    }

    private record Paid(Movement movement, UUID processInstanceId) {}

    private record Movement(UUID id) {}

    /** amount null: what the form proposes, which is what is left. */
    private Paid pay(UUID facture, String amount) {
        String asked = amount != null ? amount : as(finance, auth -> form.prepare(auth, "OUT", null, facture)).amount().toPlainString();
        UUID id = as(finance, auth -> operations.save(auth, payRequest(facture, asked))).id();
        return new Paid(new Movement(id), owner.queryForObject("select process_instance_id from cash_movement where id = ?", UUID.class, id));
    }

    private PaymentFacade.SubmitPaymentRequest request(String amount, UUID to, UUID facture, String reason) {
        return new PaymentFacade.SubmitPaymentRequest(pot, new BigDecimal(amount), LocalDate.now(), project, to, "Test V1.3",
                null, null, null, null, "VIREMENT", null, null, null, null, null, facture, reason);
    }

    private PayableService.LinkResult link(UUID movement, UUID facture) {
        return as(finance, auth -> payables.link(movement, new PayableService.LinkRequest(facture), auth));
    }

    private List<UUID> optionIds(Person p) {
        return as(p, auth -> projects.projectOptions(auth).stream().map(ProjectService.ProjectOption::id).toList());
    }

    /** The gérant goes through every step of the payment visa. */
    private void approve(UUID visa) {
        for (int i = 0; i < 3; i++) {
            UUID step = pendingStep(visa);
            as(gerant, auth -> visas.completeStep(auth, visa, step, new ProcessService.CompleteStepRequest("ok", null)));
        }
    }

    private UUID pendingStep(UUID visa) {
        return owner.queryForObject("""
                select id from process_step_instance where instance_id = ? and status = 'PENDING' order by step_order limit 1
                """, UUID.class, visa);
    }

    private void assertBalance(UUID facture, String paid, String inProgress, String left) {
        FactureQuery.Balance b = as(finance, auth -> invoices.detail(auth, facture)).balance();
        assertThat(b.paid()).as("payé").isEqualByComparingTo(paid);
        assertThat(b.inProgress()).as("en cours").isEqualByComparingTo(inProgress);
        assertThat(b.leftToPay()).as("reste").isEqualByComparingTo(left);
    }

    /** Runs both calls together and returns « ok » or the refusal code of each. */
    private static List<String> atTheSameMoment(Callable<?> one, Callable<?> two) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> a = pool.submit(() -> { start.await(); return one.call(); });
            Future<?> b = pool.submit(() -> { start.await(); return two.call(); });
            start.countDown();
            return List.of(outcome(a), outcome(b));
        } finally {
            pool.shutdownNow();
        }
    }

    private static String outcome(Future<?> f) throws Exception {
        try {
            f.get(60, TimeUnit.SECONDS);
            return "ok";
        } catch (ExecutionException e) {
            if (e.getCause() instanceof BusinessRuleException b) return b.getCode();
            throw e;
        }
    }

    private static void refused(String message, org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(BusinessRuleException.class).hasMessageContaining(message);
    }

    /** Direct SQL as hydra_app, as if the Java checks were bypassed. */
    private void sql(String statement, UUID id) {
        TenantContext.callAs(org, gerant.id(), () -> app.update(statement, id));
    }

    private UUID supplier(String name) {
        return owner.queryForObject("insert into party (org_id, name, type) values (?, ?, 'SUPPLIER') returning id",
                UUID.class, org, name);
    }

    private Person person(UUID company, boolean isOwner, String role) {
        String email = "v13." + UUID.randomUUID() + "@hydra.test";
        UUID id = owner.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active)
                values (?, ?, 'x', 'Personne', ?, true) returning id
                """, UUID.class, company, email, isOwner);
        if (role != null) {
            owner.update("insert into user_role (user_id, role_id) select ?, r.id from role r where r.org_id is null and r.code = ?",
                    id, role);
            owner.update("insert into project_member (project_id, user_id, project_role) values (?, ?, 'ENGINEER')", project, id);
        }
        return new Person(company, id, email);
    }

    private <T> T as(Person p, Function<Authentication, T> call) {
        UserDetails login = logins.loadUserByUsername(p.email());
        Authentication auth = new UsernamePasswordAuthenticationToken(p.email(), null, login.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
        try {
            return TenantContext.callAs(p.org(), p.id(), () -> call.apply(auth));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
