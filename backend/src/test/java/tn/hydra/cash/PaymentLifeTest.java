package tn.hydra.cash;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import tn.hydra.support.TestCompany;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;
import static tn.hydra.support.TestCompany.step;

/**
 * T46 (D184): what a payment does today, from the draft to the cancellation, through the page addresses only. Written before
 * CashService is split: this class must stay green, unchanged, during the whole split. Fake data only.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class PaymentLifeTest {

    private static final String API = "/api/cash/movements";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private UUID finance;
    private String asFinance;
    private String asGerant;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        finance = co.member("FINANCE");
        asFinance = co.signIn(finance);
        asGerant = co.signIn(co.gerant);
    }

    @Test
    void aDraft_isCorrected_andTheBankDoesNotMove() {
        UUID draft = draft("100");
        ok(co.put(asFinance, API + "/" + draft, co.payment("250").replace("Travaux", "Travaux juin")));
        assertThat(field(draft, "amount")).isEqualTo("250.000");
        assertThat(field(draft, "label")).isEqualTo("Travaux juin");
        assertThat(field(draft, "status")).isEqualTo("DRAFT");
        assertThat(co.bankBalance()).isEqualByComparingTo("50000");
    }

    @Test
    void aWrongCorrection_isRefused_andNothingChanges() {
        UUID draft = draft("100");
        String path = API + "/" + draft;
        assertThat(co.put(asFinance, path, co.payment("0")).statusCode()).isEqualTo(400);
        assertThat(co.put(asFinance, path, co.payment("250").replace("CHEQUE", "TROC")).statusCode()).isEqualTo(400);
        assertThat(co.put(asFinance, path, co.payment("250").replace(co.bank.toString(), UUID.randomUUID().toString())).statusCode()).isBetween(400, 404);
        assertThat(co.put(co.signIn(co.member("HSE")), path, co.payment("250")).statusCode()).isEqualTo(403);
        assertThat(field(draft, "amount")).isEqualTo("100.000");
    }

    @Test
    void aPayment_leavesTheBank_onlyAfterTheLastVisa() {
        UUID payment = co.sendPayment(asFinance, "5000");
        UUID instance = co.instanceOf(payment);
        String second = co.signIn(co.member("FINANCE"));
        assertThat(field(payment, "process_instance_id")).isEqualTo(instance.toString());

        ok(co.post(second, step(instance, co.openStep(instance), "complete"), "{}"));
        assertThat(field(payment, "status")).isEqualTo("DRAFT");
        ok(co.post(asGerant, step(instance, co.openStep(instance), "complete"), "{}"));
        assertThat(field(payment, "status")).isEqualTo("DRAFT");
        assertThat(co.bankBalance()).isEqualByComparingTo("50000");

        ok(co.post(second, step(instance, co.openStep(instance), "complete"), "{}"));
        assertThat(field(payment, "status")).isEqualTo("POSTED");
        assertThat(field(payment, "number")).isNotBlank();
        assertThat(co.bankBalance()).isEqualByComparingTo("45000");
        assertThat(co.text("select status from process_instance where id = ?", instance)).isEqualTo("COMPLETED");
    }

    @Test
    void aRefusedPayment_needsAReason_andComesBackToItsAuthor() {
        UUID payment = co.sendPayment(asFinance, "5000");
        UUID instance = co.instanceOf(payment);
        UUID visa = co.openStep(instance);
        refused(co.post(asGerant, step(instance, visa, "reject"), "{\"comment\":\" \"}"), 400, "COMMENT_REQUIRED");
        assertThat(field(payment, "process_instance_id")).isEqualTo(instance.toString());

        ok(co.post(asGerant, step(instance, visa, "reject"), "{\"comment\":\"Montant faux\"}"));
        assertThat(co.text("select status from process_instance where id = ?", instance)).isEqualTo("REJECTED");
        assertThat(field(payment, "status")).isEqualTo("DRAFT");
        assertThat(field(payment, "process_instance_id")).isNull();
        assertThat(co.events(payment)).contains("CASH_MOVEMENT_REJECTED");
        refused(co.post(asGerant, step(instance, visa, "reject"), "{\"comment\":\"encore\"}"), 409, "INSTANCE_NOT_RUNNING");
        // The printed bon carries the amount: the words may be corrected, another amount needs a new bon.
        refused(co.put(asFinance, API + "/" + payment, co.payment("4000")), 409, "VOUCHER_AMOUNT");
        ok(co.put(asFinance, API + "/" + payment, co.payment("5000").replace("Travaux", "Travaux juin")));
        assertThat(field(payment, "label")).isEqualTo("Travaux juin");
        assertThat(field(payment, "amount")).isEqualTo("5000.000");
        assertThat(co.bankBalance()).isEqualByComparingTo("50000");
    }

    @Test
    void withoutVisa_onlyTheGerant_mayForce() {
        UUID draft = draft("100");
        refused(co.post(asFinance, API + "/" + draft + "/post", "{}"), 409, "PAYMENT_REQUIRES_APPROVAL");
        refused(co.post(asFinance, API + "/" + draft + "/post?force=true", "{}"), 409, "FORBIDDEN_FORCE");
        ok(co.post(asGerant, API + "/" + draft + "/post?force=true", "{}"));
        assertThat(field(draft, "status")).isEqualTo("POSTED");
        assertThat(co.bankBalance()).isEqualByComparingTo("49900");
    }

    @Test
    void aValidatedPayment_isNeverEdited_norValidatedTwice() {
        UUID paid = paid("100");
        refused(co.put(asGerant, API + "/" + paid, co.payment("90")), 409, "POSTED_IMMUTABLE");
        refused(co.post(asGerant, API + "/" + paid + "/post?force=true", "{}"), 409, "POSTED_IMMUTABLE");
        assertThat(field(paid, "amount")).isEqualTo("100.000");
        assertThat(co.bankBalance()).isEqualByComparingTo("49900");
    }

    @Test
    void askingToCancel_cancelsNothing_theGerantDecides() {
        String reason = "{\"reason\":\"Payé deux fois\"}";
        refused(co.post(asFinance, API + "/" + draft("40") + "/request-void", reason), 409, "MOVEMENT_NOT_POSTED");

        UUID paid = paid("100");
        refused(co.post(asFinance, API + "/" + paid + "/request-void", "{\"reason\":\"\"}"), 400, "REASON_REQUIRED");
        ok(co.post(asFinance, API + "/" + paid + "/request-void", reason));
        assertThat(field(paid, "status")).isEqualTo("POSTED");
        assertThat(field(paid, "void_request_reason")).isEqualTo("Payé deux fois");
        assertThat(co.events(paid)).contains("CASH_VOID_REQUESTED");
        assertThat(co.bankBalance()).isEqualByComparingTo("49900");

        refused(co.post(asGerant, API + "/" + paid + "/void", "{\"reason\":\" \"}"), 400, "REASON_REQUIRED");
        ok(co.post(asGerant, API + "/" + paid + "/void", reason));
        assertThat(field(paid, "status")).isEqualTo("VOID");
        assertThat(co.bankBalance()).isEqualByComparingTo("50000");
        refused(co.put(asGerant, API + "/" + paid, co.payment("90")), 409, "MOVEMENT_VOID");
        refused(co.post(asGerant, API + "/" + paid + "/post?force=true", "{}"), 409, "MOVEMENT_VOID");
        refused(co.post(asGerant, API + "/" + paid + "/void", reason), 409, "MOVEMENT_NOT_POSTED");
    }

    @Test
    void theProof_isAddedToADraft_neverToAValidatedPayment() {
        UUID draft = draft("100");
        String path = API + "/" + draft + "/attachment";
        refused(co.postFile(asGerant, path, "Facture 12", "PHOTO"), 400, "INVALID_DOC_TYPE");
        assertThat(field(draft, "document_id")).isNull();
        ok(co.postFile(asGerant, path, "Facture 12", "FACTURE"));
        assertThat(co.text("select title from document where id = ?", UUID.fromString(field(draft, "document_id")))).isEqualTo("Facture 12");
        refused(co.postFile(asGerant, API + "/" + paid("50") + "/attachment", "Facture 12", "FACTURE"), 409, "MOVEMENT_NOT_EDITABLE");
    }

    @Test
    void theBoxOfTheChantier_andTheCentralBox_areCreatedOnce() {
        String site = "/api/cash/pots/ensure-project/" + co.site;
        String box = ok(co.post(asFinance, site, "{}"));
        assertThat(JsonPath.<String>read(box, "$.name")).isEqualTo("Caisse PRJ-A");
        assertThat(JsonPath.<String>read(ok(co.post(asFinance, site, "{}")), "$.id")).isEqualTo(JsonPath.read(box, "$.id"));
        assertThat(co.post(co.signIn(co.member("HSE")), site, "{}").statusCode()).isEqualTo(403);
        assertThat(co.post(asGerant, "/api/cash/pots/ensure-project/" + UUID.randomUUID(), "{}").statusCode()).isGreaterThanOrEqualTo(400);

        String central = ok(co.post(asGerant, "/api/cash/pots/ensure-company", "{}"));
        assertThat(JsonPath.<String>read(ok(co.post(asGerant, "/api/cash/pots/ensure-company", "{}")), "$.id")).isEqualTo(JsonPath.read(central, "$.id"));
    }

    @Test
    void anotherCompany_seesAndChangesNothing() {
        UUID draft = draft("100");
        UUID paid = paid("50");
        TestCompany other = new TestCompany(jdbc, encoder, port);
        String stranger = other.signIn(other.gerant);
        assertThat(other.get(stranger, API + "/" + draft).statusCode()).isEqualTo(404);
        assertThat(other.put(stranger, API + "/" + draft, other.payment("1")).statusCode()).isEqualTo(404);
        assertThat(other.post(stranger, API + "/" + paid + "/request-void", "{\"reason\":\"x\"}").statusCode()).isEqualTo(404);
        assertThat(other.post(stranger, API + "/" + paid + "/void", "{\"reason\":\"x\"}").statusCode()).isEqualTo(404);
        assertThat(field(draft, "amount")).isEqualTo("100.000");
        assertThat(field(paid, "status")).isEqualTo("POSTED");
    }

    private UUID draft(String amount) {
        ok(co.post(asFinance, API, co.payment(amount)));
        return co.id("select id from cash_movement where org_id = ? and movement_type = 'OUT' order by created_at desc limit 1", co.org);
    }

    private UUID paid(String amount) {
        UUID id = draft(amount);
        ok(co.post(asGerant, API + "/" + id + "/post?force=true", "{}"));
        return id;
    }

    private String field(UUID movement, String column) {
        return co.text("select " + column + "::text from cash_movement where id = ?", movement);
    }
}
