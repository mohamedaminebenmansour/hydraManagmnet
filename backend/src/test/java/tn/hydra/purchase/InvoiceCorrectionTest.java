package tn.hydra.purchase;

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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** T459 (docs/modules/purchase/corriger-une-facture.md CF1 to CF8): a wrong invoice found late is corrected in one act, and no dinar is lost. Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class InvoiceCorrectionTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany c;
    private String finance;

    @BeforeEach
    void company() {
        c = new TestCompany(jdbc, encoder, port);
        finance = c.signIn(c.member("FINANCE"));
    }

    @Test
    void notPaid_theRightInvoiceReplacesTheOldOne_whichStaysReadable() {
        UUID old = invoice("FA-1", "1200");
        refused(c.post(finance, path(old), body("", "FA-1", "1020")), 400, "CORRECTION_REASON");
        String right = ok(c.post(finance, path(old), body("Montant mal recopié", "FA-1", "1020")));
        String id = JsonPath.read(right, "$.id");
        assertThat(JsonPath.<String>read(right, "$.status")).isEqualTo("DRAFT");
        assertThat(JsonPath.<String>read(right, "$.corrects.id")).isEqualTo(old.toString());
        String was = ok(c.get(finance, "/api/factures/" + old));
        assertThat(JsonPath.<String>read(was, "$.status")).isEqualTo("CANCELLED");
        assertThat(num(was, "$.amountTtc")).as("the old figure stays readable").isEqualByComparingTo("1200");
        assertThat(JsonPath.<String>read(was, "$.correctedBy.id")).isEqualTo(id);
        assertThat(JsonPath.<String>read(was, "$.correctedBy.reason")).isEqualTo("Montant mal recopié");
        refused(c.post(finance, path(old), body("Encore", "FA-1", "1000")), 409, "FACTURE_CANCELLED");

        ok(c.post(finance, "/api/factures/" + id + "/validate", "{\"reason\":\"Papier vu\"}"));
        assertThat(num(ok(c.get(finance, "/api/payables")), "$.totalLeft")).isEqualByComparingTo("1020");
        assertThat(jdbc.queryForObject("select sum(cost) from cost_document where org_id = ? and kind = 'FACTURE'", BigDecimal.class, c.org)).as("the chantier").isEqualByComparingTo("1020");
        assertThat(c.events(UUID.fromString(id))).contains("STOCK_FACTURE_CORRECTED");
    }

    @Test
    void paid_theMoneyFollows_andTheRestIsStillDue() {
        UUID old = invoice("FA-2", "1200"), pay = paid(old, "1200", null);
        String id = JsonPath.read(ok(c.post(finance, path(old), body("Une ligne oubliée", "FA-2", "1500"))), "$.id");
        ok(c.post(finance, "/api/factures/" + id + "/validate", "{\"reason\":\"Papier vu\"}"));
        String right = ok(c.get(finance, "/api/factures/" + id));
        assertThat(num(right, "$.balance.paid")).isEqualByComparingTo("1200");
        assertThat(num(right, "$.balance.leftToPay")).isEqualByComparingTo("300");
        assertThat(JsonPath.<String>read(ok(c.get(finance, "/api/cash/movements/" + pay)), "$.factureId")).as("the payment reads the right invoice").isEqualTo(id);
    }

    @Test
    void paidTooMuch_whatNoInvoiceExplainsIsSaid() {
        UUID old = invoice("FA-3", "1200"), first = paid(old, "1000", null), second = paid(old, "200", null);
        String id = JsonPath.read(ok(c.post(finance, path(old), body("Virgule mal placée", "FA-3", "900"))), "$.id");
        ok(c.post(finance, "/api/factures/" + id + "/validate", "{\"reason\":\"Papier vu\"}"));
        assertThat(num(ok(c.get(finance, "/api/factures/" + id)), "$.balance.leftToPay")).isEqualByComparingTo("0");
        String loose = ok(c.get(finance, "/api/payables/without-invoice"));
        assertThat(num(loose, "$.total")).as("two payments").isEqualByComparingTo("2");
        assertThat(jdbc.queryForObject("select 1200 - sum(amount) from payment_allocation where movement_id in (?, ?)", BigDecimal.class, first, second)).as("300 paid without an invoice").isEqualByComparingTo("300");
        assertThat(num(ok(c.get(finance, "/api/payables")), "$.totalLeft")).isEqualByComparingTo("0");
    }

    @Test
    void theTaxKept_followsToo_orStopsTheCorrection() {
        UUID old = invoice("FA-4", "1200"), pay = paid(old, "1188", "12");
        refused(c.post(finance, path(old), body("Faux", "FA-4", "10")), 409, "CORRECT_WITHHELD");
        String id = JsonPath.read(ok(c.post(finance, path(old), body("Faux", "FA-4", "1300"))), "$.id");
        ok(c.post(finance, "/api/factures/" + id + "/validate", "{\"reason\":\"Papier vu\"}"));
        assertThat(num(ok(c.get(finance, "/api/factures/" + id)), "$.balance.leftToPay")).as("1 300 − 1 188 − 12").isEqualByComparingTo("100");
        assertThat(jdbc.queryForObject("select facture_id from payment_withholding where movement_id = ?", UUID.class, pay)).isEqualTo(UUID.fromString(id));
    }

    @Test
    void whoMay_andWhatStopsIt() {
        UUID old = invoice("FA-5", "1200");
        paid(old, "1200", null);
        UUID other = c.id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'Fournisseur Beta') returning id", c.org);
        refused(c.post(finance, path(old), body("Autre", "FA-5", "1200").replace(c.supplier.toString(), other.toString())), 409, "CORRECT_SUPPLIER");
        assertThat(c.post(c.signIn(c.member("CHEF_CHANTIER")), path(old), body("Autre", "FA-5", "1000")).statusCode()).isEqualTo(403);
        TestCompany stranger = new TestCompany(jdbc, encoder, port);
        assertThat(stranger.post(stranger.signIn(stranger.gerant), path(old), body("Autre", "FA-5", "1000")).statusCode()).isEqualTo(404);
        assertThat(JsonPath.<String>read(ok(c.get(finance, "/api/factures/" + old)), "$.status")).as("nothing changed").isEqualTo("VALIDATED");
        // Without a correction, the share of a validated payment still never changes.
        UUID free = invoice("FA-6", "1200");
        assertThatThrownBy(() -> jdbc.update("update payment_allocation set facture_id = ? where facture_id = ?", free, old)).hasMessageContaining("CASH_LOCKED");
        assertThatThrownBy(() -> jdbc.update("delete from payment_allocation where facture_id = ?", old)).hasMessageContaining("CASH_LOCKED");
    }

    private static String path(UUID id) { return "/api/factures/" + id + "/correct"; }

    private String body(String reason, String number, String ttc) {
        return "{\"reason\":\"" + reason + "\",\"invoice\":{\"projectId\":\"" + c.site + "\",\"supplierPartyId\":\"" + c.supplier + "\",\"reference\":\"" + number + "\",\"invoiceDate\":\"" + LocalDate.now()
                + "\",\"amountHt\":" + ttc + ",\"amountTva\":0,\"amountTtc\":" + ttc + ",\"lines\":[{\"description\":\"Tube\",\"qty\":1,\"uom\":\"U\",\"unitPrice\":" + ttc + "}]}}";
    }

    private UUID invoice(String number, String ttc) {
        UUID id = c.id("insert into facture (org_id, project_id, supplier_party_id, reference, amount_ht, amount_tva, amount_ttc, created_by) values (?, ?, ?, ?, ?::numeric, 0, ?::numeric, ?) returning id",
                c.org, c.site, c.supplier, number, ttc, ttc, c.gerant);
        jdbc.update("insert into facture_line (org_id, facture_id, description, qty, unit_price, line_ht, created_by) values (?, ?, 'Tube', 1, ?::numeric, ?::numeric, ?)", c.org, id, ttc, ttc, c.gerant);
        jdbc.update("update facture set status = 'VALIDATED' where id = ?", id);
        return id;
    }

    private UUID paid(UUID invoice, String amount, String tax) {
        UUID m = c.id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, party_id, facture_id, label, status, created_by) values (?, 'OUT', ?::numeric, 'TND', current_date, ?, ?, ?, ?, 'Règlement', 'DRAFT', ?) returning id",
                c.org, amount, c.bank, c.site, c.supplier, invoice, c.gerant);
        jdbc.update("insert into payment_allocation (org_id, facture_id, movement_id, amount, created_by) values (?, ?, ?, ?::numeric, ?)", c.org, invoice, m, amount, c.gerant);
        if (tax != null) jdbc.update("insert into payment_withholding (org_id, movement_id, facture_id, name, rate, settled, base, amount, expected, created_by) values (?, ?, ?, 'Retenue', 1, ?::numeric + ?::numeric, ?::numeric + ?::numeric, ?::numeric, ?::numeric, ?)",
                c.org, m, invoice, amount, tax, amount, tax, tax, tax, c.gerant);
        jdbc.update("update cash_movement set status = 'POSTED' where id = ?", m);
        return m;
    }

    private static BigDecimal num(String json, String path) { return new BigDecimal(JsonPath.read(json, path).toString()); }
}
