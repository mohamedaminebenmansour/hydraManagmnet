package tn.hydra.withholding;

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
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** T100 to T102 (docs/modules/cash/retenue-a-la-source.md): the tax kept on a payment, owed to the State, with its certificate. Through the real server, fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class WithholdingTest {

    private static final String TAXES = "/api/purchase-taxes";
    private static final String INVOICES = "/api/factures";
    private static final String REGISTER = "/api/withholdings";
    private static final String GOODS = "1 %";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis"));
    private final String month = YearMonth.from(today).toString();
    private TestCompany co;
    private String owner, payer, second;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        owner = co.signIn(co.gerant);
        payer = co.signIn(co.member("FINANCE"));
        second = co.signIn(co.member("FINANCE"));
    }

    // ── §3 of the spec ──────────────────────────────────────────────────────────────────────────────────────────

    @Test
    void theSupplierIsSettled_theBankPaysLess_theStateIsOwedTheRest() {
        rule(GOODS);
        String f = invoice("1000", "190", "1");                                                              // 1 191,000 TTC
        BigDecimal before = co.bankBalance();
        String seen = ok(co.get(owner, "/api/cash/operations/check?kind=OUT&fromPotId=" + co.bank + "&projectId=" + co.site + "&amount=1191&factureId=" + f + "&partyId=" + co.supplier));
        assertThat(num(seen, "$.withholding.base")).isEqualByComparingTo("1190");
        assertThat(num(seen, "$.withholding.net")).isEqualByComparingTo("1179.1");
        UUID m = pay("1191", f, null);
        assertThat(num(jdbc.queryForObject("select amount from cash_movement where id = ?", BigDecimal.class, m))).isEqualTo("1179.1");
        assertThat(num(before.subtract(co.bankBalance()))).isEqualTo("1179.1");
        String paid = ok(co.get(owner, INVOICES + "/" + f));
        assertThat(num(paid, "$.balance.leftToPay")).isEqualByComparingTo("0");
        assertThat(num(paid, "$.balance.paid")).isEqualByComparingTo("1191");
        assertThat(num(paid, "$.payments[0].withheld")).isEqualByComparingTo("11.9");
        String r = register();
        assertThat(num(r, "$.left")).isEqualByComparingTo("11.9");
        assertThat(JsonPath.<String>read(r, "$.months[0].month")).isEqualTo(month);
        assertThat(JsonPath.<String>read(r, "$.months[0].state")).isEqualTo("DUE");
        assertThat(JsonPath.<String>read(r, "$.months[0].dueOn")).isEqualTo(YearMonth.from(today).plusMonths(1).atDay(28).toString());
        assertThatThrownBy(() -> jdbc.update("update payment_withholding set amount = 1 where movement_id = ?", m)).hasMessageContaining("WITHHOLDING_LOCKED");
        assertThat(co.post(owner, "/api/cash/movements/" + m + "/voucher", "{}").statusCode()).isLessThan(500);
    }

    /** RS6: 600 of an invoice of 1 190 is withheld; an invoice of 999 is not. RS5: the stamp leaves the base in proportion. */
    @Test
    void theMinimumLooksAtTheInvoice_notAtThePart() {
        rule(GOODS);
        String big = invoice("1000", "190", "1");
        UUID first = pay("595.5", big, null);
        assertThat(withheld(first)).isEqualTo("5.95");                                                         // base 595,000
        UUID second = pay("595.5", big, null);
        assertThat(withheld(second)).isEqualTo("5.95");
        assertThat(num(ok(co.get(owner, INVOICES + "/" + big)), "$.balance.leftToPay")).isEqualByComparingTo("0");
        assertThat(num(register(), "$.left")).isEqualByComparingTo("11.9");
        assertThat(withheld(pay("999.999", null, null))).isEqualTo("0");
        assertThat(withheld(pay("1000", null, null))).isEqualTo("10");
    }

    /** RS5: 1 190 + 1 190 + 1 191 of an invoice of 3 571 with a stamp of 1, at 1 %: 35,700 in all, not 35,701. */
    @Test
    void theLastPartTakesTheRest() {
        rule(GOODS);
        String f = invoice("3000", "570", "1");
        assertThat(withheld(pay("1190", f, null))).isEqualTo("11.897");
        UUID again = pay("1190", f, null);
        ok(co.post(owner, "/api/cash/movements/" + again + "/reverse", "{\"reason\":\"Mauvais compte\"}"));                // a cancelled part does not count
        assertThat(withheld(pay("1190", f, null))).isEqualTo("11.897");
        UUID last = pay("1191", f, null);
        assertThat(withheld(last)).isEqualTo("11.906");
        assertThat(num(register(), "$.left")).isEqualByComparingTo("35.7");
        assertThat(jdbc.queryForObject("select sum(base) from payment_withholding_state where facture_id = ?::uuid and state = 'PAID'", BigDecimal.class, f)).isEqualByComparingTo("3570");
    }

    /** RS1, RS2: the law changes: a new minimum and a new rate from today, what is paid stays. */
    @Test
    void aNewRuleTouchesOnlyWhatFollows() {
        rule(GOODS);
        UUID old = pay("2000", null, null);
        String id = taxId(GOODS);
        ok(co.post(owner, TAXES + "/" + id + "/values", "{\"value\":2,\"from\":\"" + today + "\",\"fromAmount\":3000,\"reason\":\"Loi de test\"}"));
        assertThat(withheld(old)).isEqualTo("20");
        assertThat(withheld(pay("2999", null, null))).isEqualTo("0");
        assertThat(withheld(pay("3000", null, null))).isEqualTo("60");
        refused(co.post(owner, TAXES + "/" + id + "/values", "{\"value\":2,\"from\":\"" + today.plusDays(1) + "\",\"fromAmount\":3000,\"belowAmount\":2000,\"reason\":\"Loi de test\"}"), 400, "PURCHASE_TAX_LIMITS");
    }

    /** RS3, RS9: unknown regime is said, not guessed; the rule chosen once is kept; another amount needs a reason. */
    @Test
    void thePayerDecides() {
        String seen = ok(co.get(owner, "/api/cash/operations/check?kind=OUT&fromPotId=" + co.bank + "&projectId=" + co.site + "&amount=2000&partyId=" + co.supplier));
        assertThat(JsonPath.<String>read(seen, "$.withholding.origin")).isEqualTo("UNKNOWN");
        assertThat(num(seen, "$.withholding.net")).isEqualByComparingTo("2000");
        String id = taxId(GOODS);
        assertThat(withheld(pay("2000", null, "{\"ruleId\":\"" + id + "\",\"none\":false}"))).isEqualTo("20");
        assertThat(withheld(pay("3000", null, null))).as("kept for the next time").isEqualTo("30");
        assertThat(withheld(pay("3000", null, "{\"none\":true}"))).isEqualTo("0");
        refused(send("4000", null, "{\"none\":false,\"amount\":35}"), 400, "WITHHOLDING_REASON");
        assertThat(withheld(pay("4000", null, "{\"none\":false,\"amount\":35,\"reason\":\"Accord du comptable\"}"))).isEqualTo("35");
        refused(send("4000", null, "{\"none\":false,\"amount\":4000,\"reason\":\"Erreur\"}"), 400, "WITHHOLDING_AMOUNT");
        jdbc.update("update party set withholding_tax_id = null, withholding_none = 'Attestation d''exonération' where id = ?", co.supplier);
        assertThat(withheld(pay("5000", null, null))).isEqualTo("0");
    }

    /** T291b: a ticket of the site keeps the tax of its third party as the form of the office does, and never without being able to say no. */
    @Test
    void aTicketOfTheSite_keepsTheTaxToo() throws Exception {
        rule(GOODS);
        UUID box = co.id("insert into cash_pot (org_id, type, project_id, name) values (?, 'PROJECT', ?, 'Caisse A') returning id", co.org, co.site);
        co.id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, created_by) values (?, 'IN', 9000, 'TND', current_date, ?, 'POSTED', ?) returning id", co.org, box, co.gerant);
        UUID paid = ticket(box, "2000", "");
        assertThat(withheld(paid)).isEqualTo("20");
        assertThat(num(jdbc.queryForObject("select amount from cash_movement where id = ?", BigDecimal.class, paid))).as("what leaves the box").isEqualTo("1980");
        assertThat(num(jdbc.queryForObject("select claimed_amount - assessed_amount from cash_movement where id = ?", BigDecimal.class, paid))).as("the ticket said the same amount").isEqualTo("0");
        assertThat(withheld(ticket(box, "999", ""))).as("under the minimum of the rule").isEqualTo("0");
        assertThat(withheld(ticket(box, "2000", ",\"withholding\":{\"none\":true}"))).as("proposed, never imposed").isEqualTo("0");
    }

    private UUID ticket(UUID box, String amount, String more) throws Exception {
        UUID entry = UUID.randomUUID();
        assertThat(co.postEntry(payer, "{\"id\":\"" + entry + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"CASH\",\"amount\":" + amount + "}", null).statusCode()).isEqualTo(201);
        ok(co.post(owner, "/api/field-entries/" + entry + "/accept", "{\"cash\":{\"potId\":\"" + box + "\",\"amount\":" + amount + ",\"date\":\"" + today + "\",\"partyId\":\"" + co.supplier
                + "\",\"nature\":\"MATERIEL\",\"label\":\"Tubes\"" + more + "}}"));
        return co.id("select movement_id from site_entry where id = ?", entry);
    }

    /** RS9: an invoice that already carries a typed « Retenue » is not withheld twice. */
    @Test
    void aTypedRetenueIsNotDoubled() {
        rule(GOODS);
        String f = invoice("1000", "190", "1");
        jdbc.update("update facture set withheld_amount = 11.9 where id = ?::uuid and status = 'DRAFT'", f);
        String seen = ok(co.get(owner, "/api/cash/operations/check?kind=OUT&fromPotId=" + co.bank + "&projectId=" + co.site + "&amount=1000&factureId=" + f + "&partyId=" + co.supplier));
        assertThat(JsonPath.<String>read(seen, "$.withholding.why")).contains("déjà une retenue");
        assertThat(num(seen, "$.withholding.amount")).isEqualByComparingTo("0");
    }

    /** RS10: a cancelled payment owes nothing any more, and the invoice is to pay again. */
    @Test
    void aReversedPaymentFreesEverything() {
        rule(GOODS);
        String f = invoice("1000", "190", "1");
        UUID m = pay("1191", f, null);
        ok(co.post(owner, "/api/cash/movements/" + m + "/reverse", "{\"reason\":\"Mauvais compte\"}"));
        assertThat(num(register(), "$.left")).isEqualByComparingTo("0");
        assertThat(num(ok(co.get(owner, INVOICES + "/" + f)), "$.balance.leftToPay")).isEqualByComparingTo("1191");
    }

    /** RS8, RS10: the State is paid once, for its month, and the chantier does not pay twice. */
    @Test
    void payingTheState() {
        rule(GOODS);
        pay("2000", null, null);
        pay("3000", null, null);
        double cost = cost();
        assertThat(cost).as("the gross is the cost").isEqualTo(5000);
        UUID state = move("70", null);
        String choices = ok(co.get(owner, REGISTER + "/" + month + "/candidates"));
        assertThat(JsonPath.<List<String>>read(choices, "$[*].movementId")).containsExactly(state.toString());
        String settle = REGISTER + "/" + month + "/settlements";
        refused(co.post(owner, settle, "{\"movementId\":\"" + state + "\",\"amount\":50.001}"), 400, "WITHHOLDING_SETTLE_AMOUNT");
        String link = JsonPath.read(ok(co.post(owner, settle, "{\"movementId\":\"" + state + "\"}")), "$.id");
        String r = register();
        assertThat(num(r, "$.left")).isEqualByComparingTo("0");
        assertThat(JsonPath.<String>read(r, "$.months[0].state")).isEqualTo("DONE");
        assertThat(num(r, "$.months[0].settlements[0].amount")).isEqualByComparingTo("50");
        refused(co.post(owner, settle, "{\"movementId\":\"" + state + "\"}"), 409, "WITHHOLDING_MONTH_DONE");
        assertThat(cost()).isEqualTo(cost);
        assertThat(co.delete(owner, REGISTER + "/settlements/" + link).statusCode()).isEqualTo(204);
        assertThat(num(register(), "$.left")).isEqualByComparingTo("50");
        refused(co.post(owner, settle, "{\"movementId\":\"" + move("90", co.supplier) + "\"}"), 409, "WITHHOLDING_PAYMENT_NOT_FREE");
    }

    /** RS11, RS13. */
    @Test
    void aCertificateIsGiven_thenCancelled() {
        rule(GOODS);
        pay("2000", null, null);
        pay("3000", null, null);
        List<String> lines = JsonPath.read(register(), "$.lines[*].id");
        String body = "{\"lines\":[\"" + String.join("\",\"", lines) + "\"],\"number\":\"TEJ-1\",\"issuedOn\":\"" + today + "\"}";
        String id = JsonPath.read(ok(co.post(owner, REGISTER + "/certificates", body)), "$.id");
        assertThat(num(register(), "$.toCertify")).isEqualByComparingTo("0");
        assertThat(jdbc.queryForObject("select amount from withholding_certificate where id = ?::uuid", BigDecimal.class, id)).isEqualByComparingTo("50");
        refused(co.post(owner, REGISTER + "/certificates", body), 409, "CERTIFICATE_LINE_GONE");
        refused(co.post(owner, REGISTER + "/certificates/" + id + "/cancel", "{\"reason\":\"\"}"), 400, "CERTIFICATE_REASON");
        assertThat(co.post(owner, REGISTER + "/certificates/" + id + "/cancel", "{\"reason\":\"Mauvais numéro\"}").statusCode()).isEqualTo(204);
        assertThat(num(register(), "$.toCertify")).isEqualByComparingTo("2");
        refused(co.post(owner, REGISTER + "/certificates", body.replace(today.toString(), today.plusDays(1).toString())), 400, "CERTIFICATE_DATE");
        ok(co.post(owner, REGISTER + "/certificates", body));
        assertThat(co.get(owner, REGISTER + "/export?month=" + month + "&state=DONE").statusCode()).isEqualTo(200);
    }

    /** RS11: a payment cancelled after its certificate: the paper is wrong, and HYDRA says it until it is cancelled. */
    @Test
    void aCertificateIsWrong_whenItsPaymentIsCancelled() {
        rule(GOODS);
        UUID first = pay("2000", null, null), other = pay("3000", null, null);
        List<String> lines = JsonPath.read(register(), "$.lines[*].id");
        String id = JsonPath.read(ok(co.post(owner, REGISTER + "/certificates", "{\"lines\":[\"" + String.join("\",\"", lines) + "\"],\"number\":\"TEJ-1\",\"issuedOn\":\"" + today + "\"}")), "$.id");
        assertThat(JsonPath.<List<Object>>read(register(), "$.wrong")).isEmpty();
        ok(co.post(owner, "/api/cash/movements/" + first + "/reverse", "{\"reason\":\"Mauvais compte\"}"));
        assertThat(num(register(), "$.wrong[0].written")).isEqualByComparingTo("50");
        assertThat(num(register(), "$.wrong[0].now")).isEqualByComparingTo("30");
        ok(co.post(owner, "/api/cash/movements/" + other + "/reverse", "{\"reason\":\"Mauvais compte\"}"));
        assertThat(num(register(), "$.wrong[0].now")).as("still said with no payment left").isEqualByComparingTo("0");
        assertThat(JsonPath.<String>read(register(), "$.wrong[0].month")).isEqualTo(month);
        assertThat(co.get(owner, REGISTER + "/export?state=WRONG").statusCode()).isEqualTo(200);
        assertThat(co.post(owner, REGISTER + "/certificates/" + id + "/cancel", "{\"reason\":\"Paiements annulés\"}").statusCode()).isEqualTo(204);
        assertThat(JsonPath.<List<Object>>read(register(), "$.wrong")).isEmpty();
    }

    /** RS7: a payment made before its invoice, linked to it later. */
    @Test
    void anInvoiceLinkedLater_isSettledForTheWhole() {
        rule(GOODS);
        UUID m = pay("1191", null, null);
        String f = invoice("1000", "190", "1");
        ok(co.post(owner, INVOICES + "/" + f + "/validate", "{\"reason\":\"Sans commande\"}"));
        ok(co.post(owner, "/api/payables/without-invoice/" + m + "/link", "{\"factureId\":\"" + f + "\"}"));
        assertThat(num(ok(co.get(owner, INVOICES + "/" + f)), "$.balance.paid")).isEqualByComparingTo("1191");
        assertThat(cost()).isEqualTo(1000);                                                                    // the HT, once (taxes outside the cost: 52 K-18)
    }

    /** RS7, RS8: a subcontractor paid 2 000 with 20 withheld has received 2 000 on his account, and the chantier costs the work accepted. */
    @Test
    void theAccountOfASubcontractorCountsTheWhole() {
        jdbc.update("update party set type = 'SUB', is_sub = true, is_supplier = false where id = ?", co.supplier);
        rule(GOODS);
        String contract = JsonPath.read(ok(co.post(owner, "/api/subcontracts", "{\"reference\":\"C-1\",\"title\":\"Pose du réseau\",\"projectId\":\"" + co.site + "\",\"partyId\":\"" + co.supplier
                + "\",\"signedOn\":null,\"priceBasis\":\"HT\",\"vatRate\":0,\"retentionRate\":0,\"advanceCapRate\":50,\"supplyRule\":\"ASK\",\"note\":null,\"version\":null,"
                + "\"lines\":[{\"code\":\"1\",\"designation\":\"Pose\",\"unit\":\"ml\",\"quantity\":1000,\"unitPrice\":20}]}")), "$.id");
        UUID m = pay("2000", null, null);
        assertThat(withheld(m)).isEqualTo("20");
        String account = ok(co.get(owner, "/api/subcontracts/" + contract));
        assertThat(account).contains("retenue à la source");
        assertThat(JsonPath.<List<Number>>read(account, "$..paid").getFirst().doubleValue()).isEqualTo(2000);
    }

    @Test
    void rightsAndIsolation() {
        rule(GOODS);
        pay("2000", null, null);
        String line = JsonPath.<List<String>>read(register(), "$.lines[*].id").getFirst();
        String finance = second, chef = co.signIn(co.member("CHEF_CHANTIER")), outside = co.signIn(co.member("COMPTABLE_EXT"));
        ok(co.get(finance, REGISTER));
        assertThat(co.get(chef, REGISTER).statusCode()).isEqualTo(403);
        assertThat(co.get(chef, REGISTER + "/export").statusCode()).isEqualTo(403);
        String body = "{\"lines\":[\"" + line + "\"],\"number\":\"TEJ-9\",\"issuedOn\":\"" + today + "\"}";
        assertThat(co.post(chef, REGISTER + "/certificates", body).statusCode()).isEqualTo(403);
        assertThat(co.post(outside, REGISTER + "/certificates", body).statusCode()).isEqualTo(403);
        assertThat(co.post(outside, REGISTER + "/" + month + "/settlements", "{}").statusCode()).isEqualTo(403);
        ok(co.post(finance, REGISTER + "/certificates", body));
        TestCompany other = new TestCompany(jdbc, encoder, port);
        String foreign = other.signIn(other.gerant);
        assertThat(JsonPath.<List<Object>>read(ok(other.get(foreign, REGISTER)), "$.lines")).isEmpty();
        refused(other.post(foreign, REGISTER + "/certificates", body), 409, "CERTIFICATE_LINE_GONE");
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private void rule(String like) { jdbc.update("update party set withholding_tax_id = ?::uuid where id = ?", taxId(like), co.supplier); }

    private String taxId(String like) {
        ok(co.get(owner, TAXES + "/all"));                                                                      // the first list is made on the first read
        return jdbc.queryForObject("""
                select t.id from purchase_tax t join purchase_tax_value v on v.purchase_tax_id = t.id and v.cancelled_at is null
                 where t.org_id = ? and t.family = 'WITHHOLDING' and v.value = ?::numeric order by t.sort_order limit 1""", String.class, co.org, like.replace(" %", ""));
    }

    private String invoice(String ht, String tva, String stamp) {
        String all = ok(co.get(owner, TAXES));
        String vat = JsonPath.<List<String>>read(all, "$[?(@.name=='TVA, taux normal')].id").getFirst(), fiscal = JsonPath.<List<String>>read(all, "$[?(@.name=='Timbre fiscal')].id").getFirst();
        String f = JsonPath.read(ok(co.post(owner, INVOICES, "{\"projectId\":\"" + co.site + "\",\"supplierPartyId\":\"" + co.supplier + "\",\"reference\":\"FA-" + UUID.randomUUID() + "\",\"invoiceDate\":\"" + today
                + "\",\"amountHt\":" + ht + ",\"lines\":[{\"description\":\"Selon facture\",\"qty\":1,\"unitPrice\":" + ht + "}],\"taxes\":[{\"taxId\":\"" + vat + "\",\"amount\":" + tva
                + "},{\"taxId\":\"" + fiscal + "\",\"amount\":" + stamp + "}]}")), "$.id");
        return f;
    }

    private HttpResponse<String> send(String amount, String facture, String withholding) {
        if (facture != null && "DRAFT".equals(co.text("select status from facture where id = ?::uuid", facture))) {
            ok(co.post(owner, INVOICES + "/" + facture + "/validate", "{\"reason\":\"Sans commande\"}"));
        }
        return co.post(payer, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":" + amount + ",\"date\":\"" + today + "\",\"fromPotId\":\"" + co.bank
                + "\",\"projectId\":\"" + co.site + "\",\"partyId\":\"" + co.supplier + "\",\"factureId\":" + (facture == null ? null : "\"" + facture + "\"") + ",\"label\":\"Fourniture\",\"nature\":\"MATERIEL\""
                + ",\"noInvoiceReason\":" + (facture == null ? "\"Facture à venir\"" : null) + ",\"paymentMode\":\"VIREMENT\",\"paymentRef\":\"V-1\",\"withholding\":" + withholding + "}");
    }

    private UUID pay(String amount, String facture, String withholding) {
        HttpResponse<String> r = send(amount, facture, withholding);
        assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
        UUID m = co.id("select id from cash_movement where org_id = ? and movement_type = 'OUT' order by created_at desc limit 1", co.org);
        for (int i = 0; i < 4 && "DRAFT".equals(co.text("select status from cash_movement where id = ?", m)); i++) {
            UUID file = co.instanceOf(m);
            String step = TestCompany.step(file, co.openStep(file), "complete");
            if (co.post(second, step, "{}").statusCode() != 200) ok(co.post(owner, step, "{}"));
        }
        assertThat(co.text("select status from cash_movement where id = ?", m)).as(r.body()).isEqualTo("POSTED");
        return m;
    }

    private UUID move(String amount, UUID party) {
        return co.id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, party_id, money_kind, label, status, created_by)
                values (?, 'OUT', ?::numeric, ?, ?, null, ?, 'REAL', 'Recette des finances', 'POSTED', ?) returning id
                """, co.org, amount, java.sql.Date.valueOf(today), co.bank, party, co.gerant);
    }

    private String withheld(UUID movement) { return num(jdbc.queryForObject("select hydra_movement_withheld(?)", BigDecimal.class, movement)); }

    private String register() { return ok(co.get(owner, REGISTER)); }

    private double cost() { return JsonPath.<Number>read(ok(co.get(owner, "/api/costs/summary?projectId=" + co.site)), "$.total.cost").doubleValue(); }

    private static String num(BigDecimal v) { return v.signum() == 0 ? "0" : v.stripTrailingZeros().toPlainString(); }

    private static BigDecimal num(String json, String path) { return new BigDecimal(JsonPath.<Object>read(json, path).toString()); }
}
