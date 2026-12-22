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

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T37 A4 (D173): a payment names its delivery notes, and the same delivery is seen a second time. Fake data only.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class DeliveryRefsTest {

    private static final String API = "/api/cash/operations";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();
    private final LocalDate today = LocalDate.now();

    private UUID org;
    private UUID gerant;
    private UUID finance;
    private UUID site;
    private UUID bank;
    private UUID box;
    private UUID supplier;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        gerant = user(null, true);
        site = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        finance = user("FINANCE", false);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        box = id("insert into cash_pot (org_id, type, project_id, name) values (?, 'PROJECT', ?, 'Caisse PRJ-A') returning id", org, site);
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'Fournisseur ST-1') returning id", org);
        id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, created_by)
                values (?, 'IN', 50000, 'TND', current_date, ?, 'POSTED', ?) returning id
                """, org, bank, gerant);
    }

    @Test
    void theSameDelivery_isSeen_andTheSameAmountIsNot() {
        String s = signIn(finance);
        ok(post(s, API, material("800", "BL-0045, BL 46", null)));

        // Written another way, with another amount: the same paper.
        assertThat(texts(check(s, ask("350", "bl%2045")))).anyMatch(t -> t.startsWith("Bon de livraison BL-0045") && t.contains("800,000 TND"));
        // Another delivery for the same amount: two real deliveries, no false alarm.
        List<String> other = texts(check(s, ask("800", "BL-0047")));
        assertThat(other).noneMatch(t -> t.startsWith("Bon de livraison") || t.startsWith("Même bénéficiaire"));
        // Without a number nobody can tell: the amount still warns.
        assertThat(texts(check(s, ask("800", "")))).anyMatch(t -> t.startsWith("Même bénéficiaire et même montant"));
        // Said, never blocked: a delivery may be paid in two parts.
        assertThat(JsonPath.<Boolean>read(check(s, ask("350", "45")), "$.canSend")).isTrue();
    }

    @Test
    void materialsWithoutANumber_needAReason_andTheApproverReadsIt() {
        String s = signIn(finance);
        HttpResponse<String> refused = post(s, API, material("120", null, null));
        assertThat(refused.statusCode()).as(refused.body()).isEqualTo(400);
        assertThat(refused.body()).contains("numéro du bon de livraison");
        assertThat(count("select count(*) from cash_movement where org_id = ? and movement_type = 'OUT'", org)).isZero();

        UUID why = uuid(ok(post(s, API, material("120", null, "Bon perdu"))));
        String seen = ok(get(signIn(gerant), "/api/cash/movements/" + why + "/deliveries"));
        assertThat(JsonPath.<Boolean>read(seen, "$.noNumber")).isTrue();
        assertThat(JsonPath.<String>read(seen, "$.reason")).isEqualTo("Bon perdu");

        UUID first = uuid(ok(post(s, API, material("200", "12", null))));
        UUID second = uuid(ok(post(s, API, material("200", "BL 12", null))));
        String twice = ok(get(signIn(gerant), "/api/cash/movements/" + second + "/deliveries"));
        assertThat(JsonPath.<List<String>>read(twice, "$.refs")).containsExactly("BL 12");
        assertThat(JsonPath.<List<String>>read(twice, "$.warnings")).hasSize(1);
        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void aDeliveryPaidAlone_thenItsInvoice_isSaid_bothWays() {
        String s = signIn(finance);
        UUID place = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt PRJ-A', ?) returning id", org, site, gerant);
        UUID delivery = id("""
                insert into bon_livraison (org_id, project_id, supplier_party_id, status, reference, location_id, created_by)
                values (?, ?, ?, 'POSTED', 'BL-77', ?, ?) returning id
                """, org, site, supplier, place, gerant);
        UUID invoice = id("""
                insert into facture (org_id, project_id, supplier_party_id, reference, invoice_date, due_date, amount_ht, amount_ttc, status, created_by, bl_id)
                values (?, ?, ?, 'FA-77', current_date - 10, current_date, 500, 500, 'VALIDATED', ?, ?) returning id
                """, org, site, supplier, gerant, delivery);

        assertThat(texts(check(s, ask("500", "77")))).anyMatch(t -> t.contains("il est dans la facture FA-77"));
        ok(post(s, API, material("500", "BL 77", null)));
        assertThat(texts(check(s, "kind=OUT&amount=500&fromPotId=" + bank + "&projectId=" + site + "&partyId=" + supplier + "&factureId=" + invoice)))
                .anyMatch(t -> t.startsWith("Bon de livraison BL 77"));
    }

    @Test
    void anotherCompany_andAnotherSupplier_areNotCompared() {
        String s = signIn(finance);
        UUID paid = uuid(ok(post(s, API, material("90", "BL 5", null))));
        UUID other = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'Fournisseur ST-2') returning id", org);
        assertThat(texts(check(s, ask("90", "BL%205").replace(supplier.toString(), other.toString())))).noneMatch(t -> t.startsWith("Bon de livraison"));

        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        assertThat(get(signIn(user(null, true)), "/api/cash/movements/" + paid + "/deliveries").statusCode()).isEqualTo(404);
    }

    /** T37 A2 (AP1, AP2): the advance the payee still holds is said to who asks and to who approves, and never blocks. */
    @Test
    void anOpenAdvance_isSaidBeforeTheNextPayment_untilItComesBack() {
        String s = signIn(finance);
        advance(supplier, "OUT", "300");
        String asked = check(s, ask("1000", "BL-1"));
        assertThat(texts(asked)).anyMatch(t -> t.contains("garde une avance ouverte de 300,000 TND") && t.contains("il reste 700,000 TND"));
        assertThat(JsonPath.<Boolean>read(asked, "$.canSend")).isTrue();
        assertThat(texts(check(s, ask("200", "") + "&moneyKind=ADVANCE"))).anyMatch(t -> t.endsWith("Avec celle-ci : 500,000 TND."));

        UUID payment = uuid(ok(post(s, API, material("1000", "BL-1", null))));
        String approver = signIn(gerant), path = "/api/cash/movements/" + payment + "/deliveries";
        assertThat(JsonPath.<List<String>>read(ok(get(approver, path)), "$.warnings")).anyMatch(w -> w.contains("garde une avance ouverte de 300,000 TND"));

        advance(supplier, "IN", "300");
        assertThat(texts(check(s, ask("1000", "BL-1")))).noneMatch(t -> t.contains("avance ouverte"));
        assertThat(JsonPath.<List<String>>read(ok(get(approver, path)), "$.warnings")).noneMatch(w -> w.contains("avance ouverte"));
    }

    /** AP4: every payment of a subcontractor already comes off his account. */
    @Test
    void aSubcontractor_andAnotherPayee_areNotWarned() {
        String s = signIn(finance);
        UUID sub = id("insert into party (org_id, type, name) values (?, 'SUB', 'ST-2') returning id", org);
        advance(sub, "OUT", "300");
        assertThat(texts(check(s, ask("1000", "").replace(supplier.toString(), sub.toString())))).noneMatch(t -> t.contains("avance ouverte"));
        assertThat(texts(check(s, ask("1000", "")))).noneMatch(t -> t.contains("avance ouverte"));
    }

    private void advance(UUID party, String way, String amount) {
        id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, to_pot_id, project_id, party_id, money_kind, label, status, created_by)
                values (?, ?, ?::numeric, current_date, ?, ?, ?, ?, 'ADVANCE', 'Avance', 'POSTED', ?) returning id
                """, org, way, amount, "OUT".equals(way) ? bank : null, "IN".equals(way) ? bank : null, site, party, gerant);
    }

    private String material(String amount, String refs, String why) {
        return payment(UUID.randomUUID(), amount, null).replace(",\"noInvoiceReason\":\"Avance\"", ",\"nature\":\"MATERIEL\""
                + (why == null ? "" : ",\"noInvoiceReason\":\"" + why + "\"") + (refs == null ? "" : ",\"deliveryRefs\":\"" + refs + "\""));
    }

    private String ask(String amount, String refs) {
        return "kind=OUT&nature=MATERIEL&amount=" + amount + "&fromPotId=" + bank + "&projectId=" + site + "&partyId=" + supplier + "&deliveryRefs=" + refs;
    }

    private String payment(UUID key, String amount, UUID invoice) {
        return "{\"key\":\"" + key + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":" + amount + ",\"date\":\"" + today + "\",\"fromPotId\":\"" + bank
                + "\",\"projectId\":\"" + site + "\",\"partyId\":\"" + supplier + "\",\"factureId\":" + (invoice == null ? "null" : "\"" + invoice + "\"")
                + ",\"label\":null,\"paymentMode\":\"CHEQUE\",\"paymentRef\":\"0001\",\"noInvoiceReason\":\"Avance\"}";
    }

    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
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

    private String check(String session, String params) {
        HttpResponse<String> r = get(session, API + "/check?" + params);
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        return r.body();
    }

    private static List<String> texts(String body) { return JsonPath.read(body, "$.lines[*].text"); }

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

    private URI uri(String path) { return URI.create("http://127.0.0.1:" + port + path); }

    private HttpResponse<String> send(HttpRequest.Builder request) {
        try {
            return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
