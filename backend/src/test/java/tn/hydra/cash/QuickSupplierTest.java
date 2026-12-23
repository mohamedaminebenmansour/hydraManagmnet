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

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** T92 (docs/modules/cash/fournisseur-rapide.md): a supplier in a few seconds, completed later, blocked when needed. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class QuickSupplierTest {

    private static final String PARTIES = "/api/parties", TAX = "1234567/A/A/M/000";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private String owner;
    private String buyer;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A') on conflict (org_id) do nothing", co.org);
        owner = co.signIn(co.gerant);
        buyer = co.signIn(co.member("ACHAT"));
    }

    /** FR2: ON at the start, the gérant can switch it off; it opens the creation of a supplier and nothing else. */
    @Test
    void aBuyerCreates_untilTheCompanySaysNo() {
        assertThat(JsonPath.<Boolean>read(ok(co.get(buyer, PARTIES + "/rights")), "$.creates")).as("ON at the start").isTrue();
        TestCompany bare = new TestCompany(jdbc, encoder, port);                     // no company page filled yet: the same answer
        assertThat(JsonPath.<Boolean>read(ok(bare.get(bare.signIn(bare.member("ACHAT")), PARTIES + "/rights")), "$.creates")).isTrue();
        String made = ok(co.post(buyer, PARTIES, "{\"name\":\"ST-7\",\"type\":\"SUB\"}"));
        assertThat(JsonPath.<String>read(made, "$.type")).as("an order names a supplier, nothing else").isEqualTo("SUPPLIER");
        String id = JsonPath.read(made, "$.id");
        refused(co.post(buyer, PARTIES, "{\"name\":\"Sté ST-7\"}"), 409, "PARTY_DUPLICATE");

        assertThat(co.put(buyer, PARTIES + "/" + id, "{\"name\":\"ST-8\"}").statusCode()).isEqualTo(403);
        assertThat(co.put(buyer, PARTIES + "/" + id + "/terms", terms(true, false, "SUPPLIER", "null")).statusCode()).isEqualTo(403);
        assertThat(co.post(buyer, PARTIES + "/" + id + "/block", "{\"reason\":\"x\"}").statusCode()).isEqualTo(403);
        assertThat(co.post(buyer, PARTIES + "/" + id + "/rib", "{\"rib\":\"01234567890123456789\"}").statusCode()).as("the bank account keeps its own right").isEqualTo(403);

        buyersMay(false);
        assertThat(JsonPath.<Boolean>read(ok(co.get(buyer, PARTIES + "/rights")), "$.creates")).isFalse();
        assertThat(co.post(buyer, PARTIES, "{\"name\":\"ST-9\"}").statusCode()).isEqualTo(403);
        String site = co.signIn(co.member("CHEF_CHANTIER"));
        assertThat(co.post(site, PARTIES, "{\"name\":\"ST-9\"}").statusCode()).isEqualTo(403);
    }

    /** FR4: the tax id is written when the first invoice arrives, only where there is none. */
    @Test
    void whatIsMissing_isSaid_andAddedOnce() {
        String id = JsonPath.read(ok(co.post(buyer, PARTIES, "{\"name\":\"ST-7\"}")), "$.id");
        assertThat(missing()).contains("ST-7 : Matricule fiscal, Téléphone");
        ok(co.post(buyer, PARTIES + "/" + id + "/complete", "{\"taxId\":\"" + TAX + "\"}"));
        assertThat(missing()).contains("ST-7 : Téléphone");
        refused(co.post(buyer, PARTIES + "/" + id + "/complete", "{\"taxId\":\"7654321/B/A/M/000\"}"), 409, "PARTY_NOTHING_TO_COMPLETE");
        refused(co.post(buyer, PARTIES + "/" + co.supplier + "/complete", "{\"taxId\":\"" + TAX + "\"}"), 409, "PARTY_TAX_ID_USED");
        ok(co.post(buyer, PARTIES + "/" + id + "/complete", "{\"phone\":\"+216 00 000 001\"}"));
        assertThat(missing()).noneMatch(w -> w.startsWith("ST-7"));
        jdbc.update("update company_profile set require_rib = true where org_id = ?", co.org);
        assertThat(missing()).as("asked only when a transfer needs it").contains("ST-7 : RIB validé");
    }

    /** FR3: one record, two roles; both lists show it. */
    @Test
    void oneCompany_severalRoles_andItsTerms() {
        String url = PARTIES + "/" + co.supplier + "/terms";
        String t = ok(co.put(owner, url, terms(true, true, "SUPPLIER", "30")));
        assertThat(JsonPath.<Boolean>read(t, "$.sub")).isTrue();
        assertThat(names("?type=SUB")).contains("Fournisseur ST-1");
        assertThat(names("?type=SUPPLIER")).contains("Fournisseur ST-1");
        assertThat(JsonPath.<Integer>read(ok(co.get(owner, PARTIES + "/" + co.supplier)), "$.paymentDays")).isEqualTo(30);
        assertThat(JsonPath.<String>read(ok(co.put(owner, url, terms(true, true, "SUB", "30"))), "$.main")).isEqualTo("SUB");
        ok(co.put(owner, url, terms(true, false, "SUB", "null")));
        assertThat(names("?type=SUB")).doesNotContain("Fournisseur ST-1");
        assertThat(JsonPath.<Boolean>read(ok(co.get(owner, url)), "$.paymentEndOfMonth")).as("no days: no end of month").isFalse();
        refused(co.put(owner, url, terms(true, false, "SUPPLIER", "400")), 400, "PARTY_DAYS_INVALID");
    }

    /** FR5: no new order, the draft is not confirmed, the payment warns; the debt stays payable. */
    @Test
    void aBlockedSupplier_takesNoOrder_untilUnblocked() {
        UUID item = co.id("insert into stock_item (org_id, name, uom, created_by) values (?, 'Tube PEHD', 'ML', ?) returning id", co.org, co.gerant);
        String order = "{\"projectId\":\"" + co.site + "\",\"supplierPartyId\":\"" + co.supplier + "\",\"lines\":[{\"itemId\":\"" + item + "\",\"qtyOrdered\":2,\"uom\":\"ML\",\"unitPrice\":10}]}";
        String draft = JsonPath.read(ok(co.post(owner, "/api/purchase-orders", order)), "$.id");
        String block = PARTIES + "/" + co.supplier + "/block";
        refused(co.post(owner, block, "{\"reason\":\" \"}"), 400, "PARTY_BLOCK_REASON");
        ok(co.post(owner, block, "{\"reason\":\"Tubes non conformes\"}"));

        var said = co.post(owner, "/api/purchase-orders", order);
        refused(said, 409, "SUPPLIER_BLOCKED");
        assertThat(said.body()).contains("Tubes non conformes");
        refused(co.post(owner, "/api/purchase-orders/" + draft + "/confirm", "{}"), 409, "SUPPLIER_BLOCKED");
        assertThat(co.text("select status from purchase_order where id = ?::uuid", draft)).isEqualTo("DRAFT");
        assertThat(names("?state=BLOCKED")).containsExactly("Fournisseur ST-1");

        assertThat(co.delete(owner, block).statusCode()).isEqualTo(200);
        ok(co.post(owner, "/api/purchase-orders/" + draft + "/confirm", "{}"));
    }

    @Test
    void anotherCompany_seesNothing() {
        TestCompany other = new TestCompany(jdbc, encoder, port);
        String s = other.signIn(other.gerant);
        String url = PARTIES + "/" + co.supplier;
        assertThat(other.get(s, url + "/terms").statusCode()).isEqualTo(404);
        assertThat(other.put(s, url + "/terms", terms(true, true, "SUPPLIER", "30")).statusCode()).isIn(404, 409);
        assertThat(other.post(s, url + "/block", "{\"reason\":\"x\"}").statusCode()).isEqualTo(404);
        assertThat(other.post(s, url + "/complete", "{\"phone\":\"1\"}").statusCode()).isEqualTo(404);
    }

    private void buyersMay(boolean yes) {
        String now = ok(co.get(owner, "/api/cash/settings"));
        ok(co.put(owner, "/api/cash/settings", now.replaceFirst("\"buyersCreateParty\":(true|false)", "\"buyersCreateParty\":" + yes)));
    }

    private List<String> missing() {
        String page = ok(co.get(owner, PARTIES + "/list?todo=true"));
        List<String> names = JsonPath.read(page, "$.items[*].name"), what = JsonPath.read(page, "$.items[*].missing");
        return java.util.stream.IntStream.range(0, names.size()).mapToObj(i -> names.get(i) + " : " + what.get(i)).toList();
    }

    private List<String> names(String query) { return JsonPath.read(ok(co.get(owner, PARTIES + "/list" + query)), "$.items[*].name"); }

    private static String terms(boolean supplier, boolean sub, String main, String days) {
        return "{\"supplier\":" + supplier + ",\"sub\":" + sub + ",\"main\":\"" + main + "\",\"sells\":\"Tubes, vannes\",\"contactName\":\"Contact A\",\"email\":\"a@soc-a.test\",\"paymentDays\":" + days
                + ",\"paymentEndOfMonth\":true,\"usualTva\":19}";
    }
}
