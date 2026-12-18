package tn.hydra.cash.voucher;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tn.hydra.cash.CashService;
import tn.hydra.cash.PaymentFacade;
import tn.hydra.cash.ledger.CashLedgerController;
import tn.hydra.cash.ledger.CorrectionService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.service.FileStorage;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.process.ProcessService;
import tn.hydra.security.HydraUserDetailsService;
import tn.hydra.tenant.TenantContext;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;

/**
 * V1.9 (D150, docs/modules/tresorerie.md T23–T26): every payment request has one numbered bon, filed when it is paid, and
 * each company chooses its payment modes. Runs as hydra_app under RLS and the triggers (CI only). Fake data only.
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + VoucherTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class VoucherTest {

    static final String URL = "jdbc:postgresql://127.0.0.1:5432/hydra_test";
    static final String APP_USER = "hydra_app";

    @Autowired @Qualifier("system") private JdbcTemplate owner;
    @Autowired private JdbcTemplate app;
    @Autowired private HydraUserDetailsService logins;
    @Autowired private CashService cash;
    @Autowired private CashLedgerController ledger;
    @Autowired private PaymentFacade payments;
    @Autowired private ProcessService visas;
    @Autowired private VoucherController api;
    @MockitoSpyBean private FileStorage storage;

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
    private UUID supplier;
    private UUID pot;

    @BeforeEach
    void company() {
        org = organization();
        gerant = person(org, true, null);
        project = owner.queryForObject("insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                UUID.class, org, "PRJ-B " + UUID.randomUUID(), gerant.id());
        finance = person(org, false, "FINANCE");
        supplier = owner.queryForObject("insert into party (org_id, name, type) values (?, 'ST-1', 'SUB') returning id", UUID.class, org);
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

    // ---- T23: one number per request ----

    @Test
    void theNumberComesWithTheRequest_andStaysWhenRefusedOrCancelled() {
        int y = LocalDate.now().getYear();
        var refused = pay("100", mode("Espèces"), Map.of());
        var paid = pay("200", mode("Espèces"), Map.of());
        assertThat(card(refused)).satisfies(c -> {
            assertThat(c.number()).isEqualTo("BP-" + y + "-0001");
            assertThat(c.state()).isEqualTo("PENDING");
            assertThat(c.missing()).isEmpty();
        });
        as(gerant, auth -> visas.completeStep(auth, refused.processInstanceId(), step(refused), new ProcessService.CompleteStepRequest("ok", null)));
        as(gerant, auth -> visas.rejectStep(auth, refused.processInstanceId(), step(refused), new ProcessService.RejectStepRequest("non")));
        assertThat(card(refused).state()).isEqualTo("REFUSED");
        assertThat(card(refused).number()).isEqualTo("BP-" + y + "-0001");

        approve(paid);
        assertThat(card(paid).state()).isEqualTo("PAID");
        as(gerant, auth -> ledger.reverse(paid.movement().id(), new CorrectionService.ReverseRequest("erreur"), auth));
        assertThat(card(paid).state()).isEqualTo("CANCELLED");
        assertThat(card(pay("1", mode("Espèces"), Map.of())).number()).isEqualTo("BP-" + y + "-0003");
    }

    @Test
    void aFailedRequest_usesNoNumber() {
        assertThatThrownBy(() -> pay("999999", mode("Espèces"), Map.of())).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> pay("10", mode("Chèque"), Map.of())).hasMessageContaining("N° du chèque");
        assertThat(card(pay("10", mode("Espèces"), Map.of())).number()).endsWith("-0001");
    }

    @Test
    void requestsAtTheSameMoment_getDifferentNumbers() throws Exception {
        UUID especes = mode("Espèces");
        var pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<String>> all = new ArrayList<>();
            for (int i = 0; i < 4; i++) all.add(pool.submit(() -> card(pay("10", especes, Map.of())).number()));
            List<String> numbers = new ArrayList<>();
            for (Future<String> f : all) numbers.add(f.get(60, TimeUnit.SECONDS));
            assertThat(numbers).doesNotHaveDuplicates().allMatch(n -> n.matches("BP-\\d{4}-000[1-4]"));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void theDatabaseKeepsTheBon() {
        UUID id = pay("10", mode("Espèces"), Map.of()).movement().id();
        for (String sql : List.of("update payment_voucher set number = 'X' where movement_id = ?",
                "update payment_voucher set mode_label = 'X' where movement_id = ?", "delete from payment_voucher where movement_id = ?")) {
            assertThatThrownBy(() -> TenantContext.callAs(org, gerant.id(), () -> app.update(sql, id)))
                    .as(sql).hasMessageContaining("VOUCHER_LOCKED");
        }
    }

    // ---- T24: the PDF and its folder ----

    @Test
    void thePdfIsFiledOnce_whenTheMoneyIsPaid() {
        var p = pay("1250.5", mode("Espèces"), Map.of());
        assertThat(pdf(p)).startsWith("%PDF".getBytes());
        assertThat(card(p).documentId()).isNull();
        approve(p);
        UUID doc = card(p).documentId();
        assertThat(doc).isNotNull();
        assertThat(owner.queryForMap("""
                select f.code, d.doc_type, d.status, f.project_id from document d join doc_folder f on f.id = d.folder_id where d.id = ?
                """, doc)).containsEntry("code", "06_FIN").containsEntry("doc_type", "BON_PAIEMENT").containsEntry("project_id", project);
        assertThat(pdf(p)).isEqualTo(pdf(p));                     // the filed page, not a new one
        assertThat(card(p).documentId()).isEqualTo(doc);
        assertThat(bons()).isEqualTo(1);
    }

    @Test
    void aStorageFailure_neverStopsThePayment_andTheNextOpeningFilesIt() {
        Mockito.doThrow(new IllegalStateException("stockage coupé")).when(storage).save(contains("/06_FIN/"), any(), any());
        var p = pay("10", mode("Espèces"), Map.of());
        approve(p);
        assertThat(card(p).state()).isEqualTo("PAID");
        assertThat(card(p).documentId()).isNull();
        assertThat(pdf(p)).startsWith("%PDF".getBytes());         // still readable
        Mockito.reset(storage);
        pdf(p);
        assertThat(card(p).documentId()).isNotNull();
        assertThat(bons()).isEqualTo(1);
    }

    // ---- T25: the proof ----

    @Test
    void aCashBon_waitsForItsSignedPaper() {
        var p = pay("10", mode("Espèces"), Map.of());
        approve(p);
        assertThat(card(p).missing()).containsExactly("SIGNED");
        assertThat(list("TODO").items()).singleElement().extracting(VoucherQuery.Row::movementId).isEqualTo(p.movement().id());
        assertThatThrownBy(() -> proof(p, "bon.exe")).isInstanceOf(BadRequestException.class);
        assertThat(proof(p, "bon.jpg").missing()).isEmpty();
        assertThat(list("TODO").items()).isEmpty();
    }

    @Test
    void aSupplierPaidWithoutInvoice_missesItsInvoice() {
        owner.update("update party set type = 'SUPPLIER' where id = ?", supplier);
        var p = pay("10", mode("Autre"), Map.of());
        approve(p);
        assertThat(card(p).missing()).containsExactlyInAnyOrder("DOCUMENT", "INVOICE");
    }

    @Test
    void aRefusedBon_takesNoProof() {
        var p = pay("10", mode("Espèces"), Map.of());
        as(gerant, auth -> visas.completeStep(auth, p.processInstanceId(), step(p), new ProcessService.CompleteStepRequest("ok", null)));
        as(gerant, auth -> visas.rejectStep(auth, p.processInstanceId(), step(p), new ProcessService.RejectStepRequest("non")));
        assertThatThrownBy(() -> proof(p, "bon.jpg")).hasMessageContaining("refusé ou annulé");
    }

    // ---- T26: each company has its own payment modes ----

    @Test
    void theCompanyAddsItsOwnModeAndFields() {
        PaymentModes.Settings s = settings(gerant);
        assertThat(s.modes()).extracting(PaymentModes.Mode::label).contains("Espèces", "Chèque", "Virement", "Traite");
        List<PaymentModes.Mode> modes = new ArrayList<>(s.modes());
        modes.add(0, new PaymentModes.Mode(null, "AUTRE", "Paiement mobile", "NONE", true, List.of(
                new PaymentModes.Field(null, "Opérateur", "CHOICE", true, List.of("OP-1", "OP-2")),
                new PaymentModes.Field("ref", "N° de transaction", "TEXT", true, null))));
        save(new PaymentModes.Settings("ORDRE DE DÉPENSE", "Note", "A4", List.of("LOT"),
                List.of(new PaymentModes.Field(null, "Code analytique", "NUMBER", false, null)), modes, s.version()));

        UUID mobile = mode("Paiement mobile");
        Map<String, String> keys = keys(mobile);
        assertThatThrownBy(() -> pay("10", mobile, Map.of())).hasMessageContaining("Opérateur");
        assertThatThrownBy(() -> pay("10", mobile, Map.of(keys.get("Opérateur"), "OP-9", "ref", "T1"))).hasMessageContaining("valeur incorrecte");
        var p = pay("10", mobile, Map.of(keys.get("Opérateur"), "OP-1", "ref", "T1", keys.get("Code analytique"), "12,5"));
        assertThat(p.movement().paymentMode()).isEqualTo("AUTRE");  // the family: controls and visa rules still work
        assertThat(p.movement().paymentRef()).isEqualTo("T1");
        approve(p);
        assertThat(card(p)).satisfies(c -> {
            assertThat(c.modeLabel()).isEqualTo("Paiement mobile");
            assertThat(c.missing()).isEmpty();
            assertThat(c.details()).containsExactly(new PaymentModes.Detail("Opérateur", "OP-1"),
                    new PaymentModes.Detail("N° de transaction", "T1"), new PaymentModes.Detail("Code analytique", "12,5"));
        });
    }

    @Test
    void aHiddenMode_isNoLongerOffered_andOldBonsDoNotChange() {
        var p = pay("10", mode("Espèces"), Map.of());
        approve(p);
        UUID id = mode("Espèces");
        PaymentModes.Settings s = settings(gerant);
        save(with(s, s.modes().stream().map(m -> m.id().equals(id)
                ? new PaymentModes.Mode(id, m.kind(), "Cash", "NONE", false, m.fields()) : m).toList()));
        assertThatThrownBy(() -> pay("10", id, Map.of())).hasMessageContaining("n'est plus disponible");
        assertThat(card(p).modeLabel()).isEqualTo("Espèces");
        assertThat(card(p).missing()).containsExactly("SIGNED");
    }

    @Test
    void wrongSettings_areRefused() {
        PaymentModes.Settings s = settings(gerant);
        PaymentModes.Mode first = s.modes().get(0);
        refused("ne change plus", s, new PaymentModes.Mode(first.id(), "CHEQUE", first.label(), "BANK", true, List.of()));
        refused("ne se supprime pas", s, null);
        refused("s'appellent", s, new PaymentModes.Mode(first.id(), first.kind(), "virement", first.proof(), true, List.of()));
        refused("choix possibles", s, new PaymentModes.Mode(first.id(), first.kind(), first.label(), first.proof(), true,
                List.of(new PaymentModes.Field(null, "Liste", "CHOICE", false, List.of()))));
        save(s);
        assertThatThrownBy(() -> save(s)).hasMessageContaining("Une autre personne");
        assertThat(as(gerant, auth -> api.sample(auth)).getBody()).startsWith("%PDF".getBytes());
    }

    // ---- list and rights ----

    @Test
    void theList_filters_totalsAndExports() {
        var a = pay("100", mode("Espèces"), Map.of());
        pay("40", mode("Espèces"), Map.of());
        approve(a);
        UUID none = owner.queryForObject("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, party_id, label,
                                           status, created_by) values (?, 'OUT', 7, 'TND', current_date, ?, ?, ?, 'Sans bon', 'POSTED', ?) returning id
                """, UUID.class, org, pot, project, supplier, gerant.id());
        assertThat(list("ALL").total()).isEqualTo(2);
        assertThat(list("ALL").totalAmount()).isEqualByComparingTo("140");
        assertThat(list("NONE").items()).singleElement().extracting(VoucherQuery.Row::movementId).isEqualTo(none);
        var filtered = as(finance, auth -> api.list("ALL", project, supplier, "PAID", LocalDate.now(), LocalDate.now(), "bp-", 0, 50, auth));
        assertThat(filtered.items()).singleElement().extracting(VoucherQuery.Row::movementId).isEqualTo(a.movement().id());
        assertThat(as(finance, auth -> api.export("ALL", null, null, null, null, null, null, auth)).getBody()).isNotEmpty();
    }

    @Test
    void onlyTheRightPeople_ofTheRightCompany() {
        var p = pay("10", mode("Espèces"), Map.of());
        UUID id = p.movement().id();
        Person nobody = person(org, false, null);
        assertThatThrownBy(() -> as(nobody, auth -> api.card(id, auth))).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> as(nobody, auth -> api.list("ALL", null, null, null, null, null, null, 0, 50, auth))).isInstanceOf(AccessDeniedException.class);
        Person reader = person(org, false, "COMPTABLE_EXT");
        assertThat(as(reader, auth -> api.card(id, auth)).number()).isNotNull();
        assertThatThrownBy(() -> as(reader, auth -> api.proof(id, new MockMultipartFile("file", "bon.jpg", "image/jpeg", new byte[] {1}), auth)))
                .isInstanceOf(AccessDeniedException.class);
        PaymentModes.Settings mine = settings(finance);
        assertThatThrownBy(() -> as(finance, auth -> api.save(mine, auth))).isInstanceOf(AccessDeniedException.class);

        // Same permission, but on no chantier of this company.
        Person elsewhere = person(org, false, "CHEF_PROJET");
        owner.update("delete from project_member where user_id = ?", elsewhere.id());
        assertThatThrownBy(() -> as(elsewhere, auth -> api.pdf(id, auth))).isInstanceOf(ResourceNotFoundException.class);
        assertThat(as(elsewhere, auth -> api.list("ALL", null, null, null, null, null, null, 0, 50, auth)).total()).isZero();

        UUID otherOrg = organization();
        Person stranger = person(otherOrg, true, null);
        assertThatThrownBy(() -> as(stranger, auth -> api.pdf(id, auth))).isInstanceOf(ResourceNotFoundException.class);
        assertThat(as(stranger, auth -> api.list("ALL", null, null, null, null, null, null, 0, 50, auth)).total()).isZero();
        assertThat(settings(stranger).modes()).extracting(PaymentModes.Mode::id)
                .doesNotContainAnyElementsOf(settings(gerant).modes().stream().map(PaymentModes.Mode::id).toList());
    }

    // ---- helpers ----

    private PaymentFacade.SubmitPaymentResponse pay(String amount, UUID mode, Map<String, String> details) {
        return as(finance, auth -> payments.submitPayment(auth, new PaymentFacade.SubmitPaymentRequest(pot, new BigDecimal(amount),
                LocalDate.now(), project, supplier, "Test V1.9", null, null, null, null, null, null, null, null, null, null, null,
                "Test", new PaymentModes.Choice(mode, details))));
    }

    private void approve(PaymentFacade.SubmitPaymentResponse p) {
        for (int i = 0; i < 3; i++) {
            UUID step = step(p);
            as(gerant, auth -> visas.completeStep(auth, p.processInstanceId(), step, new ProcessService.CompleteStepRequest("ok", null)));
        }
    }

    private UUID step(PaymentFacade.SubmitPaymentResponse p) {
        return owner.queryForObject("select id from process_step_instance where instance_id = ? and status = 'PENDING' order by step_order limit 1",
                UUID.class, p.processInstanceId());
    }

    private VoucherService.Card card(PaymentFacade.SubmitPaymentResponse p) {
        return as(finance, auth -> api.card(p.movement().id(), auth));
    }

    private byte[] pdf(PaymentFacade.SubmitPaymentResponse p) {
        return as(finance, auth -> api.pdf(p.movement().id(), auth)).getBody();
    }

    private VoucherService.Card proof(PaymentFacade.SubmitPaymentResponse p, String name) {
        return as(finance, auth -> api.proof(p.movement().id(), new MockMultipartFile("file", name, "image/jpeg", new byte[] {1, 2, 3}), auth));
    }

    private VoucherQuery.Page list(String tab) {
        return as(finance, auth -> api.list(tab, null, null, null, null, null, null, 0, 50, auth));
    }

    private int bons() {
        return owner.queryForObject("select count(*) from document where org_id = ? and doc_type = 'BON_PAIEMENT'", Integer.class, org);
    }

    private PaymentModes.Settings settings(Person p) {
        return as(p, auth -> api.settings(auth));
    }

    private PaymentModes.Settings save(PaymentModes.Settings s) {
        return as(gerant, auth -> api.save(s, auth));
    }

    private static PaymentModes.Settings with(PaymentModes.Settings s, List<PaymentModes.Mode> modes) {
        return new PaymentModes.Settings(s.title(), s.footer(), s.paper(), s.hidden(), s.fields(), modes, s.version());
    }

    /** The first mode replaced by another one (or removed) is refused with this message. */
    private void refused(String message, PaymentModes.Settings s, PaymentModes.Mode first) {
        List<PaymentModes.Mode> modes = new ArrayList<>(s.modes().subList(1, s.modes().size()));
        if (first != null) modes.add(0, first);
        assertThatThrownBy(() -> save(with(s, modes))).hasMessageContaining(message);
    }

    private UUID mode(String label) {
        return settings(finance).modes().stream().filter(m -> m.label().equals(label)).findFirst().orElseThrow().id();
    }

    private Map<String, String> keys(UUID mode) {
        PaymentModes.Settings s = settings(finance);
        Map<String, String> out = new java.util.HashMap<>();
        s.modes().stream().filter(m -> m.id().equals(mode)).flatMap(m -> m.fields().stream()).forEach(f -> out.put(f.label(), f.key()));
        s.fields().forEach(f -> out.put(f.label(), f.key()));
        return out;
    }

    private UUID organization() {
        return owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class, "V19 SOC-A " + UUID.randomUUID());
    }

    private Person person(UUID company, boolean isOwner, String role) {
        String email = "v19." + UUID.randomUUID() + "@hydra.test";
        UUID id = owner.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active)
                values (?, ?, 'x', 'Personne', ?, true) returning id
                """, UUID.class, company, email, isOwner);
        if (role != null) {
            owner.update("insert into user_role (user_id, role_id) select ?, r.id from role r where r.org_id is null and r.code = ?", id, role);
            owner.update("insert into project_member (project_id, user_id, project_role) values (?, ?, 'ENGINEER')", project, id);
        }
        return new Person(company, id, email);
    }

    private <T> T as(Person p, Function<Authentication, T> call) {
        Authentication auth = new UsernamePasswordAuthenticationToken(p.email(), null, logins.loadUserByUsername(p.email()).getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
        try {
            return TenantContext.callAs(p.org(), p.id(), () -> call.apply(auth));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
