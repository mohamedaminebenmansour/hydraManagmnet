package tn.hydra.cash.operation;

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

/** The approver decides from the list: the same payments as « Mes actions », with the warnings the sender saw. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class PaymentDecisionsTest {

    private static final String API = "/api/cash/decisions";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany c;
    private String owner;
    private String finance;

    @BeforeEach
    void company() {
        c = new TestCompany(jdbc, encoder, port);
        owner = c.signIn(c.gerant);
        finance = c.signIn(c.member("FINANCE"));
    }

    @Test
    void aPaymentOfAnInvoice_isReadyToApprove() {
        UUID pay = c.sendPayment(finance, "1000");
        invoice(pay, "1000");
        String first = ok(c.get(owner, API));
        assertThat(JsonPath.<Boolean>read(first, "$.items[0].mine")).isFalse();                  // the step of finance: never « together »
        assertThat(JsonPath.<Boolean>read(first, "$.items[0].clear")).isFalse();
        ok(c.post(finance, TestCompany.step(c.instanceOf(pay), c.openStep(c.instanceOf(pay)), "complete"), "{}"));
        String page = ok(c.get(owner, API));
        assertThat(JsonPath.<Boolean>read(page, "$.items[0].mine")).isTrue();
        assertThat(JsonPath.<Integer>read(page, "$.total")).isEqualTo(1);
        assertThat(JsonPath.<String>read(page, "$.items[0].payee")).isEqualTo("Fournisseur ST-1");
        assertThat(JsonPath.<String>read(page, "$.items[0].invoice")).isEqualTo("F-1");
        assertThat(JsonPath.<String>read(page, "$.items[0].source")).isEqualTo("INVOICE");
        // The payment is not warned about itself.
        assertThat(texts(page)).isEmpty();
        assertThat(JsonPath.<Boolean>read(page, "$.items[0].clear")).isTrue();
    }

    @Test
    void withoutInvoice_orTwice_isSaid_andNeverClear() {
        c.sendPayment(finance, "700");
        c.sendPayment(finance, "700");
        String page = ok(c.get(owner, API));
        assertThat(JsonPath.<List<Boolean>>read(page, "$.items[*].clear")).containsExactly(false, false);
        assertThat(texts(page)).anyMatch(t -> t.startsWith("Fournisseur payé sans facture")).anyMatch(t -> t.startsWith("Même bénéficiaire et même montant"));
        assertThat(JsonPath.<List<Boolean>>read(page, "$.items[*].canApprove")).containsExactly(true, true);
    }

    @Test
    void whenTheMoneyHasGone_theApproverSeesItBeforeTheClick() {
        UUID pay = c.sendPayment(finance, "40000");
        jdbc.update("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, status, created_by)
                values (?, 'OUT', 30000, current_date, ?, ?, 'POSTED', ?)
                """, c.org, c.bank, c.site, c.gerant);
        String page = ok(c.get(owner, API));
        assertThat(JsonPath.<List<String>>read(page, "$.items[0].warnings[?(@.level == 'BLOCK')].icon")).containsExactly("money");
        assertThat(JsonPath.<Boolean>read(page, "$.items[0].canApprove")).isTrue();                // two steps remain: the money may arrive
        ok(c.post(finance, TestCompany.step(c.instanceOf(pay), c.openStep(c.instanceOf(pay)), "complete"), "{}"));
        ok(c.post(owner, TestCompany.step(c.instanceOf(pay), c.openStep(c.instanceOf(pay)), "complete"), "{}"));
        assertThat(JsonPath.<Boolean>read(ok(c.get(finance, API)), "$.items[0].canApprove")).isFalse();
        TestCompany.refused(c.post(finance, TestCompany.step(c.instanceOf(pay), c.openStep(c.instanceOf(pay)), "complete"), "{}"), 409, "CAISSE_INSUFFISANTE");
    }

    @Test
    void onlyTheApprover_andOnlyHisCompany() {
        c.sendPayment(finance, "500");
        TestCompany other = new TestCompany(jdbc, encoder, port);
        assertThat(JsonPath.<Integer>read(ok(other.get(other.signIn(other.gerant), API)), "$.total")).isZero();
        assertThat(JsonPath.<Integer>read(ok(c.get(c.signIn(c.stranger()), API)), "$.total")).isZero();
        assertThat(JsonPath.<Integer>read(ok(c.get(finance, API)), "$.total"))
                .isEqualTo(JsonPath.<Integer>read(ok(c.get(finance, "/api/my-actions?type=CASH_MOVEMENT")), "$.total"));
    }

    /** The gérant's own request can be approved by him, but it is said, and it never leaves with « all together ». */
    @Test
    void ownRequest_isSaid() {
        UUID pay = c.sendPayment(owner, "300");
        invoice(pay, "300");
        assertThat(texts(ok(c.get(owner, API)))).isEmpty();                                        // preparing one's own request is normal
        ok(c.post(finance, TestCompany.step(c.instanceOf(pay), c.openStep(c.instanceOf(pay)), "complete"), "{}"));
        String page = ok(c.get(owner, API));
        assertThat(texts(page)).anyMatch(t -> t.startsWith("C'est votre propre demande"));
        assertThat(JsonPath.<Boolean>read(page, "$.items[0].clear")).isFalse();
    }

    private static List<String> texts(String page) { return JsonPath.read(page, "$.items[*].warnings[*].text"); }

    private void invoice(UUID payment, String amount) {
        UUID f = c.id("""
                insert into facture (org_id, project_id, supplier_party_id, reference, status, invoice_date, amount_ht, amount_tva, amount_ttc, created_by)
                values (?, ?, ?, 'F-1', 'VALIDATED', current_date, ?::numeric, 0, ?::numeric, ?) returning id
                """, c.org, c.site, c.supplier, amount, amount, c.gerant);
        jdbc.update("insert into payment_allocation (org_id, facture_id, movement_id, amount, created_by) values (?, ?, ?, ?::numeric, ?)",
                c.org, f, payment, amount, c.gerant);
    }
}
