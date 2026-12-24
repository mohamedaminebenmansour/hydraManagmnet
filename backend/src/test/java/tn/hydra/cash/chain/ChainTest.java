package tn.hydra.cash.chain;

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

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.step;

/** T71 (docs/modules/cash/chaine.md CH1 to CH6), through the page addresses. Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class ChainTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private String asGerant;
    private String asFinance;
    private UUID order;
    private UUID invoice;

    /** An order, delivered, invoiced 1 000. */
    @BeforeEach
    void aPurchase() {
        co = new TestCompany(jdbc, encoder, port);
        asGerant = co.signIn(co.gerant);
        asFinance = co.signIn(co.member("FINANCE"));
        order = co.id("insert into purchase_order (org_id, project_id, supplier_party_id, status, number, created_by) values (?, ?, ?, 'CONFIRMED', 'BC-1', ?) returning id",
                co.org, co.site, co.supplier, co.gerant);
        UUID place = co.id("insert into stock_location (org_id, name, type, created_by) values (?, 'Dépôt', 'CENTRAL', ?) returning id", co.org, co.gerant);
        co.id("insert into bon_livraison (org_id, project_id, bc_id, supplier_party_id, status, reference, received_at, location_id, created_by) values (?, ?, ?, ?, 'POSTED', 'BL-7', now(), ?, ?) returning id",
                co.org, co.site, order, co.supplier, place, co.gerant);
        invoice = co.id("""
                insert into facture (org_id, project_id, supplier_party_id, bc_id, status, reference, amount_ht, amount_tva, amount_ttc, created_by)
                values (?, ?, ?, ?, 'VALIDATED', 'F-112', 1000, 0, 1000, ?) returning id
                """, co.org, co.site, co.supplier, order, co.gerant);
    }

    @Test
    void theChain_followsThePayment_andSaysWhoMustAct() {
        String before = ok(co.get(asGerant, "/api/chain/invoices/" + invoice));
        assertThat(states(before)).containsExactly("ORDER DONE", "DELIVERY DONE", "INVOICE DONE", "PAYMENT NONE");

        UUID payment = pay("400");
        String sent = ok(co.get(asGerant, "/api/chain/payments/" + payment));
        assertThat(states(sent)).containsExactly("ORDER DONE", "DELIVERY DONE", "INVOICE DONE", "VISA WAIT", "PAYMENT WAIT");
        assertThat(JsonPath.<Object>read(sent, "$.steps[3].person") != null || JsonPath.<Object>read(sent, "$.steps[3].role") != null).as("who must act").isTrue();
        assertThat(JsonPath.<String>read(sent, "$.steps[0].ref")).isEqualTo("BC-1");

        for (int i = 0; i < 5 && "DRAFT".equals(status(payment)); i++) {
            UUID instance = co.instanceOf(payment);
            ok(co.post(asGerant, step(instance, co.openStep(instance), "complete"), "{}"));
        }
        String paid = ok(co.get(asGerant, "/api/chain/invoices/" + invoice));
        assertThat(states(paid)).containsExactly("ORDER DONE", "DELIVERY DONE", "INVOICE DONE", "VISA DONE", "PAYMENT DONE", "BANK WAIT");
        assertThat(states(ok(co.get(asGerant, "/api/chain/orders/" + order)))).isEqualTo(states(paid));
    }

    /** Paid by mistake, then reversed: the path no longer says that it is paid. */
    @Test
    void aReversedPayment_isNoLongerDone() {
        UUID pay = co.sendPayment(asFinance, "120");
        UUID instance = co.instanceOf(pay);
        for (String who : new String[] {asFinance, asGerant, asFinance}) ok(co.post(who, tn.hydra.support.TestCompany.step(instance, co.openStep(instance), "complete"), "{}"));
        String path = "$.steps[?(@.code == 'PAYMENT' || @.code == 'BANK')].state";              // nobody waits for the bank any more
        assertThat(JsonPath.<java.util.List<String>>read(ok(co.get(asGerant, "/api/chain/payments/" + pay)), path)).containsExactly("DONE", "WAIT");
        ok(co.post(asGerant, "/api/cash/movements/" + pay + "/reverse", "{\"reason\":\"Mauvais fournisseur\"}"));
        assertThat(JsonPath.<java.util.List<String>>read(ok(co.get(asGerant, "/api/chain/payments/" + pay)), path)).containsExactly("REFUSED");
    }

    @Test
    void whereItWent_theAccount_theSite_andWhatTheInvoiceStillOwes() {
        UUID payment = pay("400");
        String c = ok(co.get(asFinance, "/api/chain/payments/" + payment));
        assertThat(JsonPath.<List<String>>read(c, "$.went[*].code")).containsExactly("FROM", "COST", "INVOICE_LEFT");
        assertThat(JsonPath.<String>read(c, "$.went[0].name")).isEqualTo("BQ-1");
        assertThat(number(c, "$.went[0].amount")).isEqualTo(-400.0);
        assertThat(JsonPath.<Boolean>read(c, "$.went[0].waiting")).as("nothing left the bank yet").isTrue();
        assertThat(JsonPath.<String>read(c, "$.went[1].name")).isEqualTo("PRJ-A");
        assertThat(number(c, "$.went[2].amount")).as("as on the page of the invoice").isEqualTo(600.0);
        assertThat(withoutIds(c)).as("never a balance").doesNotContain("50000").doesNotContain("49600");

        UUID bare = UUID.fromString(JsonPath.read(ok(co.post(asFinance, "/api/cash/movements/submit-payment",
                co.payment("75").replace(",\"noInvoiceReason\":\"Avance\"", ""))), "$.movement.id"));
        assertThat(JsonPath.<List<String>>read(ok(co.get(asFinance, "/api/chain/payments/" + bare)), "$.went[*].code")).contains("NO_SOURCE").doesNotContain("INVOICE_LEFT");
    }

    @Test
    void moneySentToABox_waitsForItsHolder() {
        UUID holder = co.member("CONDUCTEUR");
        UUID box = co.id("insert into cash_pot (org_id, type, project_id, name, holder_id) values (?, 'PROJECT', ?, 'Caisse PRJ-A', ?) returning id", co.org, co.site, holder);
        UUID sent = co.id("""
                insert into cash_movement (org_id, movement_type, money_kind, amount, currency, movement_date, from_pot_id, to_pot_id, status, created_by)
                values (?, 'TRANSFER', 'INTERNAL', 200, 'TND', current_date, ?, ?, 'IN_TRANSIT', ?) returning id
                """, co.org, co.bank, box, co.gerant);
        String c = ok(co.get(asGerant, "/api/chain/payments/" + sent));
        assertThat(states(c)).containsExactly("PAYMENT DONE", "RECEIVED WAIT", "BANK WAIT");
        assertThat(JsonPath.<List<Boolean>>read(c, "$.went[*].waiting")).containsExactly(false, true);
    }

    @Test
    void aStepThatMayNotBeOpened_isAbsent_notMissing() {
        UUID payment = pay("400");
        // The buyer sees the purchase and no money; finance has no stock right: no delivery step, and nothing says there is none.
        String buyer = ok(co.get(co.signIn(co.member("ACHAT")), "/api/chain/invoices/" + invoice));
        assertThat(states(buyer)).containsExactly("ORDER DONE", "DELIVERY DONE", "INVOICE DONE");
        assertThat(withoutIds(buyer)).doesNotContain("400");
        assertThat(states(ok(co.get(asFinance, "/api/chain/payments/" + payment)))).noneMatch(s -> s.startsWith("DELIVERY"));

        String hse = co.signIn(co.member("HSE"));
        for (String path : List.of("payments/" + payment, "invoices/" + invoice, "orders/" + order)) {
            assertThat(co.get(hse, "/api/chain/" + path).statusCode()).as(path).isEqualTo(403);
        }
        TestCompany other = new TestCompany(jdbc, encoder, port);
        String them = other.signIn(other.gerant);
        for (String path : List.of("payments/" + payment, "invoices/" + invoice, "orders/" + order)) {
            assertThat(other.get(them, "/api/chain/" + path).statusCode()).as(path).isEqualTo(404);
        }
        jdbc.update("delete from project_member where project_id = ? and user_id = (select created_by from cash_movement where id = ?)", co.site, payment);
        String away = co.signIn(co.stranger());
        assertThat(co.get(away, "/api/chain/invoices/" + invoice).statusCode()).isEqualTo(403);
    }

    private UUID pay(String amount) {
        String body = co.payment(amount).replaceFirst("}$", ",\"factureId\":\"" + invoice + "\"}");
        return UUID.fromString(JsonPath.read(ok(co.post(asFinance, "/api/cash/movements/submit-payment", body)), "$.movement.id"));
    }

    private String status(UUID payment) { return co.text("select status from cash_movement where id = ?", payment); }

    private static List<String> states(String chain) {
        List<String> codes = JsonPath.read(chain, "$.steps[*].code"), states = JsonPath.read(chain, "$.steps[*].state");
        return java.util.stream.IntStream.range(0, codes.size()).mapToObj(i -> codes.get(i) + " " + states.get(i)).toList();
    }

    /** An id is drawn at random and can hold the digits of an amount: it is taken out before looking for one. */
    private static String withoutIds(String body) { return body.replaceAll("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}", "id"); }

    private static double number(String body, String path) { return JsonPath.<Number>read(body, path).doubleValue(); }
}
