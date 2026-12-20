package tn.hydra.purchase.match;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T23 (D157): an invoice against what was received and ordered, through the real server. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class InvoiceMatchTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();

    private UUID org;
    private UUID gerant;
    private UUID site;
    private UUID supplier;
    private UUID order;
    private UUID orderLine;
    private String finance;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A') on conflict do nothing", org);
        gerant = user(null, true);
        site = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'Fournisseur ST-1') returning id", org);
        UUID item = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, ?, 'Ciment', 'sac', ?) returning id",
                org, "C" + UUID.randomUUID().toString().substring(0, 8), gerant);
        order = id("""
                insert into purchase_order (org_id, project_id, supplier_party_id, reference, status, created_by)
                values (?, ?, ?, 'DEV-1', 'DRAFT', ?) returning id
                """, org, site, supplier, gerant);
        orderLine = id("""
                insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by)
                values (?, ?, ?, 20, 'sac', 10, ?) returning id
                """, org, order, item, gerant);
        jdbc.update("update purchase_order set status = 'CONFIRMED' where id = ?", order);
        finance = signIn(user("FINANCE", false));
    }

    @Test
    void whatWasReceived_fillsTheInvoice_andPassesInOneClick() {
        receive(10);
        String lines = ok(get(finance, "/api/factures/to-invoice?bcId=" + order));
        assertThat(JsonPath.<Number>read(lines, "$[0].toInvoice").doubleValue()).isEqualTo(10.0);
        assertThat(JsonPath.<Number>read(lines, "$[0].unitPrice").doubleValue()).isEqualTo(10.0);
        assertThat(JsonPath.<String>read(lines, "$[0].state")).isEqualTo("MISSING_FACTURE");

        UUID invoice = invoice("10", "10", "100");
        assertThat(JsonPath.<String>read(match(finance, invoice), "$.needs")).isEqualTo("NOTHING");
        assertThat(JsonPath.<String>read(ok(validate(finance, invoice, null)), "$.status")).isEqualTo("VALIDATED");
        assertThat(JsonPath.<Number>read(ok(get(finance, "/api/factures/to-invoice?bcId=" + order)), "$[0].toInvoice").doubleValue()).isEqualTo(0.0);
    }

    @Test
    void twelveInvoicedForTenReceived_needsAReason_thatThePayerReads() {
        receive(10);
        UUID invoice = invoice("12", "10", "120");
        String m = match(finance, invoice);
        assertThat(JsonPath.<String>read(m, "$.needs")).isEqualTo("REASON");
        assertThat(JsonPath.<List<String>>read(m, "$.lines[0].gaps[*].code")).containsExactly("QTY");

        HttpResponse<String> refused = validate(finance, invoice, null);
        assertThat(refused.statusCode()).isEqualTo(409);
        assertThat(refused.body()).contains("MATCH_REASON_REQUIRED").contains("2 en trop");
        ok(validate(finance, invoice, "Deux sacs livrés demain"));
        assertThat(JsonPath.<String>read(match(finance, invoice), "$.reason")).isEqualTo("Deux sacs livrés demain");
        assertThat(jdbc.queryForObject("select count(*) from event_log where entity_id = ? and action = 'STOCK_FACTURE_GAP_ACCEPTED'", Integer.class, invoice)).isEqualTo(1);

        UUID bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        String before = ok(get(finance, "/api/cash/operations/check?kind=OUT&amount=10&fromPotId=" + bank + "&partyId=" + supplier + "&projectId=" + site + "&factureId=" + invoice));
        assertThat(before).contains("Deux sacs livrés demain");
    }

    @Test
    void twoInvoices_countTogether() {
        receive(10);
        ok(validate(finance, invoice("8", "10", "80"), null));
        UUID second = invoice("4", "10", "40");
        assertThat(JsonPath.<String>read(match(finance, second), "$.lines[0].gaps[0].text")).contains("dont 8 sur d'autres factures");
        assertThat(validate(finance, second, " ").statusCode()).isEqualTo(409);
    }

    @Test
    void theCompanyChooses_warnOrBlock() {
        receive(10);
        assertThat(put(finance, "{\"mode\":\"WARN\",\"pricePct\":1,\"priceMax\":50}").statusCode()).isEqualTo(403);
        String owner = signIn(gerant);
        ok(put(owner, "{\"mode\":\"BLOCK\",\"pricePct\":1,\"priceMax\":50}"));
        UUID invoice = invoice("12", "10", "120");
        assertThat(JsonPath.<String>read(match(finance, invoice), "$.needs")).isEqualTo("BLOCKED");
        assertThat(validate(finance, invoice, "Je suis sûr").body()).contains("MATCH_BLOCKED");
        ok(validate(owner, invoice, "Accord avec le fournisseur"));

        ok(put(owner, "{\"mode\":\"WARN\",\"pricePct\":5,\"priceMax\":50}"));
        UUID other = invoice("3", "10", "30");
        assertThat(JsonPath.<List<Object>>read(match(finance, other), "$.lines[0].gaps")).isNotEmpty();      // still shown
        ok(validate(finance, other, null));
    }

    @Test
    void aLineOfAnotherOrder_isRefused_andAForgottenOrderIsSaid() {
        receive(10);
        assertThat(create(finance, null, orderLine, "1", "10", "10").body()).contains("FACTURE_LINE_ORDER_MISMATCH");
        UUID alone = uuid(ok(create(finance, null, null, "1", "10", "10")));
        String m = match(finance, alone);
        assertThat(JsonPath.<List<String>>read(m, "$.gaps[*].code")).containsExactly("NO_ORDER", "ORDER");
        assertThat(JsonPath.<String>read(m, "$.needs")).isEqualTo("REASON");
        assertThat(validate(finance, alone, null).body()).contains("MATCH_REASON_REQUIRED");
        ok(validate(finance, alone, "Petit achat payé au comptoir"));
    }

    @Test
    void anInvoiceWithoutOrder_followsTheCompanyRule() {
        String owner = signIn(gerant);
        ok(put(owner, "{\"mode\":\"BLOCK\",\"pricePct\":1,\"priceMax\":50}"));
        UUID alone = uuid(ok(create(finance, null, null, "1", "10", "10")));
        assertThat(JsonPath.<String>read(match(finance, alone), "$.needs")).isEqualTo("BLOCKED");
        assertThat(validate(finance, alone, "Je suis sûr").body()).contains("MATCH_BLOCKED");

        ok(put(owner, "{\"mode\":\"WARN\",\"pricePct\":1,\"priceMax\":50}"));
        assertThat(JsonPath.<String>read(match(finance, alone), "$.gaps[0].code")).isEqualTo("NO_ORDER");   // still said
        ok(validate(finance, alone, null));
    }

    @Test
    void anExcessIsSaidOnce_onItsLine_notAgainOnTheTotal() {
        receive(10);
        UUID invoice = invoice("12", "10", "120");
        String m = match(finance, invoice);
        assertThat(JsonPath.<List<String>>read(m, "$.lines[0].gaps[*].code")).containsExactly("QTY");
        assertThat(JsonPath.<List<String>>read(m, "$.gaps[*].code")).doesNotContain("VALUE");
    }

    @Test
    void theList_hasTotalsPerState_andStaysInTheCompany() {
        receive(10);
        String list = ok(get(finance, "/api/purchase-orders/match?status=MISSING_FACTURE"));
        assertThat(JsonPath.<Number>read(list, "$.total").intValue()).isEqualTo(1);
        assertThat(JsonPath.<Number>read(list, "$.toInvoiceValue").doubleValue()).isEqualTo(100.0);
        assertThat(JsonPath.<Number>read(list, "$.statusCounts.MISSING_FACTURE").intValue()).isEqualTo(1);
        assertThat(get(finance, "/api/purchase-orders/match?status=X").statusCode()).isEqualTo(400);
        assertThat(get(finance, "/api/purchase-orders/match/export").statusCode()).isEqualTo(200);
        UUID invoice = invoice("12", "10", "120");
        assertThat(get(signIn(user("HSE", false)), "/api/factures/" + invoice + "/match").statusCode()).isEqualTo(403);

        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        String other = signIn(user(null, true));
        assertThat(JsonPath.<Number>read(ok(get(other, "/api/purchase-orders/match")), "$.total").intValue()).isZero();
        assertThat(get(other, "/api/factures/" + invoice + "/match").statusCode()).isEqualTo(404);
        assertThat(get(other, "/api/factures/to-invoice?bcId=" + order).statusCode()).isEqualTo(404);
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private void receive(int quantity) {
        UUID depot = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt', ?) returning id", org, site, gerant);
        UUID bl = id("""
                insert into bon_livraison (org_id, project_id, bc_id, supplier_party_id, status, received_at, location_id, created_by)
                values (?, ?, ?, ?, 'POSTED', now(), ?, ?) returning id
                """, org, site, order, supplier, depot, gerant);
        jdbc.update("""
                insert into bon_livraison_line (org_id, bon_livraison_id, bc_line_id, item_id, qty_received, uom, created_by)
                select org_id, ?, id, item_id, ?, uom, created_by from purchase_order_line where id = ?
                """, bl, quantity, orderLine);
    }

    private UUID invoice(String qty, String price, String ht) {
        return uuid(ok(create(finance, order, orderLine, qty, price, ht)));
    }

    private HttpResponse<String> create(String session, UUID bc, UUID line, String qty, String price, String ht) {
        return post(session, "/api/factures", "{\"projectId\":\"" + site + "\",\"supplierPartyId\":\"" + supplier + "\",\"bcId\":" + text(bc)
                + ",\"reference\":\"FA-" + UUID.randomUUID() + "\",\"amountHt\":" + ht + ",\"amountTva\":0,\"amountTtc\":" + ht
                + ",\"lines\":[{\"bcLineId\":" + text(line) + ",\"description\":\"Ciment\",\"qty\":" + qty + ",\"uom\":\"sac\",\"unitPrice\":" + price + "}]}");
    }

    private static String text(UUID id) { return id == null ? "null" : "\"" + id + "\""; }

    private String match(String session, UUID invoice) { return ok(get(session, "/api/factures/" + invoice + "/match")); }

    private HttpResponse<String> validate(String session, UUID invoice, String reason) {
        return post(session, "/api/factures/" + invoice + "/validate", reason == null ? "{}" : "{\"reason\":\"" + reason + "\"}");
    }

    private UUID user(String role, boolean owner) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into app_user (id, org_id, email, password_hash, full_name, is_owner, is_active, must_change_password)
                values (?, ?, ?, ?, 'MO-A', ?, true, false)
                """, id, org, email(id), encoder.encode(secret), owner);
        if (role != null) {
            jdbc.update("insert into user_role (user_id, role_id) select ?, id from role where org_id is null and code = ?", id, role);
            jdbc.update("insert into project_member (project_id, user_id, project_role) values (?, ?, 'VIEWER')", site, id);
        }
        return id;
    }

    private static String email(UUID id) { return id + "@hydra.test"; }

    private UUID id(String sql, Object... args) { return jdbc.queryForObject(sql, UUID.class, args); }

    // ── server ──────────────────────────────────────────────────────────────────────────────────────────────────

    private static UUID uuid(String body) { return UUID.fromString(JsonPath.read(body, "$.id")); }

    private static String ok(HttpResponse<String> r) {
        assertThat(r.statusCode()).as(r.body()).isBetween(200, 201);
        return r.body();
    }

    private String signIn(UUID user) {
        HttpResponse<String> r = post("", "/api/auth/login", "{\"email\":\"" + email(user) + "\",\"password\":\"" + secret + "\"}");
        assertThat(r.statusCode()).as("login " + r.body()).isEqualTo(200);
        return r.headers().allValues("set-cookie").stream().filter(c -> !c.startsWith("XSRF-TOKEN="))
                .map(c -> c.substring(0, c.indexOf(';'))).findFirst().orElseThrow();
    }

    private HttpResponse<String> get(String session, String path) {
        return send(HttpRequest.newBuilder(uri(path)).header("Cookie", session).GET());
    }

    private HttpResponse<String> post(String session, String path, String body) {
        String csrf = UUID.randomUUID().toString();
        return send(HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json").header("X-XSRF-TOKEN", csrf)
                .header("Cookie", "XSRF-TOKEN=" + csrf + (session.isEmpty() ? "" : "; " + session)).POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    private HttpResponse<String> put(String session, String rule) {
        String csrf = UUID.randomUUID().toString();
        return send(HttpRequest.newBuilder(uri("/api/factures/match-rule")).header("Content-Type", "application/json").header("X-XSRF-TOKEN", csrf)
                .header("Cookie", "XSRF-TOKEN=" + csrf + "; " + session).PUT(HttpRequest.BodyPublishers.ofString(rule)));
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
