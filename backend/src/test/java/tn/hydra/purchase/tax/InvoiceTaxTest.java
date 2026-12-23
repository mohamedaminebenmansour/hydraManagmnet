package tn.hydra.purchase.tax;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T93 (docs/modules/purchase/taxes-achat.md): the company changes its purchase taxes, and an invoice keeps those of its day. Through the real server, fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class InvoiceTaxTest {

    private static final String TAXES = "/api/purchase-taxes";
    private static final String INVOICES = "/api/factures";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();
    private final LocalDate today = LocalDate.now(java.time.ZoneId.of("Africa/Tunis"));

    private UUID org;
    private UUID site;
    private UUID supplier;
    private String owner;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        UUID gerant = user(null, true);
        site = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'Fournisseur A') returning id", org);
        owner = signIn(gerant);
    }

    /** §4 of the spec: HT 1 000 + FODEC 10 + TVA 19 % on 1 010 + stamp 1 = 1 202,900. TVA and TTC are made by the server. */
    @Test
    void fodecEntersTheBaseOfTheTva() {
        String f = ok(post(owner, INVOICES, invoice(today, "1000", tax("FODEC", "10"), tax("TVA, taux normal", "191.900"), tax("Timbre fiscal", "1"))));
        assertThat(num(f, "$.amountTva")).isEqualByComparingTo("191.9");
        assertThat(num(f, "$.amountTtc")).isEqualByComparingTo("1202.9");
        assertThat(num(f, "$.taxes[1].base")).isEqualByComparingTo("1010");
        assertThat(num(f, "$.taxes[1].expected")).isEqualByComparingTo("191.9");
        assertThat(num(f, "$.balance.netToPay")).isEqualByComparingTo("1202.9");
    }

    /** PX2, PX3: the new value starts on its day; the invoice of before keeps its own, and the validated one cannot change any more. */
    @Test
    void aNewValueTouchesOnlyWhatFollows() {
        String old = ok(post(owner, INVOICES, invoice(today.minusDays(20), "1000", tax("FODEC", "10"))));
        ok(post(owner, TAXES + "/" + taxId("FODEC") + "/values", value("2", today.minusDays(10))));
        String next = ok(post(owner, INVOICES, invoice(today, "1000", tax("FODEC", "20"))));
        assertThat(num(next, "$.taxes[0].value")).isEqualByComparingTo("2");
        String again = ok(get(owner, INVOICES + "/" + JsonPath.read(old, "$.id")));
        assertThat(num(again, "$.taxes[0].value")).isEqualByComparingTo("1");
        assertThat(num(again, "$.taxes[0].expected")).isEqualByComparingTo("10");

        ok(post(owner, INVOICES + "/" + JsonPath.read(old, "$.id") + "/validate", "{\"reason\":\"Sans commande\"}"));
        assertThatThrownBy(() -> jdbc.update("update facture_tax set amount = 0 where facture_id = ?::uuid", JsonPath.<String>read(old, "$.id"))).hasMessageContaining("FACTURE_TAX_LOCKED");
        refused(post(owner, TAXES + "/" + taxId("FODEC") + "/values", value("3", today.minusDays(10))), 409, "PURCHASE_TAX_DAY");
        done(delete(owner, TAXES + "/" + taxId("FODEC") + "/values/" + valueId("FODEC", "2")));
        assertThat(num(ok(get(owner, TAXES)), "$[4].value")).isEqualByComparingTo("1");
        refused(delete(owner, TAXES + "/" + taxId("FODEC") + "/values/" + valueId("FODEC", "1")), 409, "PURCHASE_TAX_LAST");
        assertThatThrownBy(() -> jdbc.update("update purchase_tax_value set value = 9 where org_id = ?", org)).hasMessageContaining("PURCHASE_TAX_LOCKED");
    }

    /** PX5: the general TVA of the company is typed once. */
    @Test
    void theNormalRateFollowsTheTvaOfTheCompany() {
        ok(post(owner, "/api/tax-rates", "{\"kind\":\"VAT\",\"rate\":20,\"from\":\"" + today + "\",\"general\":true,\"reason\":\"Loi de test\",\"records\":[]}"));
        assertThat(num(ok(get(owner, TAXES)), "$[0].value")).isEqualByComparingTo("20");
        assertThat(num(ok(get(owner, TAXES + "?on=" + today.minusDays(1))), "$[0].value")).isEqualByComparingTo("19");
        refused(post(owner, TAXES + "/" + taxId("TVA, taux normal") + "/values", value("18", today)), 409, "PURCHASE_TAX_FOLLOWS");
    }

    /** PX1, PX4: a tax of the company, stopped then proposed again. */
    @Test
    void theCompanyAddsAndStopsATax() {
        String eco = "{\"name\":\"Taxe carrière\",\"family\":\"OTHER\",\"mode\":\"AMOUNT\",\"inVatBase\":true,\"value\":0.8,\"from\":\"" + today + "\",\"reason\":\"Arrêté de test\"}";
        ok(post(owner, TAXES, eco));
        refused(post(owner, TAXES, eco.replace("Taxe carrière", "taxe  Carrière")), 409, "PURCHASE_TAX_EXISTS");
        String f = ok(post(owner, INVOICES, invoice(today, "100", tax("Taxe carrière", "0.8"), tax("TVA, taux réduit", "7.056"))));
        assertThat(num(f, "$.taxes[1].expected")).isEqualByComparingTo("7.056");

        done(post(owner, TAXES + "/" + taxId("Taxe carrière") + "/stop?from=" + today, "{}"));
        assertThat(JsonPath.<List<String>>read(ok(get(owner, TAXES)), "$[*].name")).doesNotContain("Taxe carrière");
        refused(post(owner, INVOICES, invoice(today, "100", tax("Taxe carrière", "0.8"))), 400, "INVOICE_TAX_NOT_IN_FORCE");
        done(post(owner, TAXES + "/" + taxId("Taxe carrière") + "/resume", "{}"));
        assertThat(JsonPath.<List<String>>read(ok(get(owner, TAXES)), "$[*].name")).contains("Taxe carrière");
        refused(post(owner, TAXES + "/" + taxId("FODEC") + "/values", value("101", today)), 400, "PURCHASE_TAX_VALUE");
    }

    /** PX6, PX8, PX9: two TVA with their bases, an amount that differs from the calculation, a tax written by hand. */
    @Test
    void thePaperWins() {
        String f = ok(post(owner, INVOICES, invoice(today, "1000", tax("TVA, taux normal", "114.001", "600"), tax("TVA, taux réduit", "28", "400"),
                "{\"name\":\"Transport taxé\",\"family\":\"OTHER\",\"amount\":5}")));
        assertThat(num(f, "$.amountTva")).isEqualByComparingTo("142.001");
        assertThat(num(f, "$.amountTtc")).isEqualByComparingTo("1147.001");
        assertThat(num(f, "$.taxes[0].expected")).isEqualByComparingTo("114");
        assertThat(JsonPath.<Object>read(f, "$.taxes[2].taxId")).isNull();

        refused(post(owner, INVOICES, invoice(today, "1000", tax("FODEC", "10"), tax("FODEC", "10"))), 400, "INVOICE_TAX_TWICE");
        refused(post(owner, INVOICES, invoice(today, "1000", tax("FODEC", "-1"))), 400, "INVOICE_TAX_AMOUNT");
        refused(post(owner, INVOICES, invoice(today, "1000", tax("FODEC", "10")).replace("\"taxes\"", "\"amountTtc\":999,\"taxes\"")), 400, "INVOICE_TOTAL_MISMATCH");
    }

    /** PX10: a draft with taxes takes no other total without them; without taxes, the amounts typed stay (old callers). */
    @Test
    void aDraftKeepsItsTotalAndItsTaxesTogether() {
        String id = JsonPath.read(ok(post(owner, INVOICES, invoice(today, "1000", tax("FODEC", "10")))), "$.id");
        refused(patch(owner, INVOICES + "/" + id, "{\"amountHt\":2000}"), 400, "INVOICE_TAXES_REQUIRED");
        ok(patch(owner, INVOICES + "/" + id, "{\"notes\":\"Vue\"}"));
        String f = ok(patch(owner, INVOICES + "/" + id, "{\"amountHt\":2000,\"taxes\":[" + tax("FODEC", "20") + "]}"));
        assertThat(num(f, "$.amountTtc")).isEqualByComparingTo("2020");
        assertThat(JsonPath.<List<Object>>read(f, "$.taxes")).hasSize(1);

        String before = ok(post(owner, INVOICES, invoice(today, "100").replace("\"taxes\":[]", "\"amountTva\":19,\"amountTtc\":120")));
        assertThat(num(before, "$.amountTtc")).isEqualByComparingTo("120");
        assertThat(JsonPath.<List<Object>>read(before, "$.taxes")).isEmpty();
    }

    /** Rights and isolation: Finance reads the list of a day but does not change it; a site manager sees nothing; another company has its own list. */
    @Test
    void whoMayRead() {
        String finance = signIn(user("FINANCE", false)), chef = signIn(user("CHEF_CHANTIER", false));
        ok(get(finance, TAXES));
        assertThat(get(finance, TAXES + "/all").statusCode()).isEqualTo(403);
        assertThat(post(finance, TAXES + "/" + taxId("FODEC") + "/values", value("2", today)).statusCode()).isEqualTo(403);
        assertThat(get(chef, TAXES).statusCode()).isEqualTo(403);

        String mine = taxId("FODEC"), mineValue = valueId("FODEC", "1");
        company();
        refused(post(owner, TAXES + "/" + mine + "/values", value("2", today)), 404, "PURCHASE_TAX_NOT_FOUND");
        refused(delete(owner, TAXES + "/" + mine + "/values/" + mineValue), 404, "PURCHASE_TAX_NOT_FOUND");
        refused(post(owner, INVOICES, invoice(today, "1000", "{\"taxId\":\"" + mine + "\",\"amount\":10}")), 400, "INVOICE_TAX_NOT_IN_FORCE");
        assertThat(taxId("FODEC")).isNotEqualTo(mine);
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private String invoice(LocalDate day, String ht, String... taxes) {
        return "{\"projectId\":\"" + site + "\",\"supplierPartyId\":\"" + supplier + "\",\"reference\":\"FA-" + UUID.randomUUID() + "\",\"invoiceDate\":\"" + day + "\",\"amountHt\":" + ht
                + ",\"lines\":[{\"description\":\"Selon facture\",\"qty\":1,\"unitPrice\":" + ht + "}],\"taxes\":[" + String.join(",", taxes) + "]}";
    }

    private String tax(String name, String amount) { return "{\"taxId\":\"" + taxId(name) + "\",\"amount\":" + amount + "}"; }

    private String tax(String name, String amount, String base) { return "{\"taxId\":\"" + taxId(name) + "\",\"amount\":" + amount + ",\"base\":" + base + "}"; }

    private static String value(String value, LocalDate from) { return "{\"value\":" + value + ",\"from\":\"" + from + "\",\"reason\":\"Loi de test\"}"; }

    private String taxId(String name) { return JsonPath.<List<String>>read(ok(get(owner, TAXES + "/all")), "$[?(@.name=='" + name + "')].id").get(0); }

    private String valueId(String name, String value) {
        return JsonPath.<List<String>>read(ok(get(owner, TAXES + "/all")), "$[?(@.name=='" + name + "')].values[?(@.value==" + value + ")].id").get(0);
    }

    private static void refused(HttpResponse<String> r, int status, String code) {
        assertThat(r.statusCode()).as(r.body()).isEqualTo(status);
        assertThat(r.body()).contains(code);
    }

    private static void done(HttpResponse<String> r) { assertThat(r.statusCode()).as(r.body()).isEqualTo(204); }

    private UUID user(String role, boolean isOwner) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into app_user (id, org_id, email, password_hash, full_name, is_owner, is_active, must_change_password)
                values (?, ?, ?, ?, 'MO-A', ?, true, false)
                """, id, org, id + "@hydra.test", encoder.encode(secret), isOwner);
        if (role != null) jdbc.update("insert into user_role (user_id, role_id) select ?, id from role where org_id is null and code = ?", id, role);
        return id;
    }

    private UUID id(String sql, Object... args) { return jdbc.queryForObject(sql, UUID.class, args); }

    private static BigDecimal num(String json, String path) {
        return new BigDecimal(JsonPath.<Object>read(json, path).toString());
    }

    // ── server ──────────────────────────────────────────────────────────────────────────────────────────────────

    private static String ok(HttpResponse<String> r) {
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        return r.body();
    }

    private String signIn(UUID user) {
        String csrf = UUID.randomUUID().toString();
        HttpResponse<String> r = send(HttpRequest.newBuilder(uri("/api/auth/login")).header("Content-Type", "application/json").header("X-XSRF-TOKEN", csrf)
                .header("Cookie", "XSRF-TOKEN=" + csrf).POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"" + user + "@hydra.test\",\"password\":\"" + secret + "\"}")));
        assertThat(r.statusCode()).as("login " + r.body()).isEqualTo(200);
        return r.headers().allValues("set-cookie").stream().filter(c -> !c.startsWith("XSRF-TOKEN="))
                .map(c -> c.substring(0, c.indexOf(';'))).findFirst().orElseThrow();
    }

    private HttpResponse<String> get(String session, String path) {
        return send(HttpRequest.newBuilder(uri(path)).header("Cookie", session).GET());
    }

    private HttpResponse<String> patch(String session, String path, String body) {
        return write(session, path, "PATCH", body);
    }

    private HttpResponse<String> post(String session, String path, String body) {
        return write(session, path, "POST", body);
    }

    private HttpResponse<String> delete(String session, String path) {
        return write(session, path, "DELETE", null);
    }

    private HttpResponse<String> write(String session, String path, String method, String body) {
        String csrf = UUID.randomUUID().toString();
        return send(HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json").header("X-XSRF-TOKEN", csrf)
                .header("Cookie", "XSRF-TOKEN=" + csrf + "; " + session)
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)));
    }

    private URI uri(String path) { return URI.create("http://127.0.0.1:" + port + path); }

    private HttpResponse<String> send(HttpRequest.Builder request) {
        try {
            return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
