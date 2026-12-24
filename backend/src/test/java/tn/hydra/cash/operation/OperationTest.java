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
 * T21 (D156): the one money form through the real server. The rules under test: a value is written only when it is sure, what
 * is announced is what happens, one key is one operation, a refused request is corrected or given up. Fake data only.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class OperationTest {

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
    void withoutTheRight_nothing() {
        String hse = signIn(user("HSE", false));
        assertThat(get(hse, API + "/who").statusCode()).isEqualTo(403);
        assertThat(get(hse, API + "/prepare?kind=OUT").statusCode()).isEqualTo(403);
        assertThat(get(hse, API + "/check?kind=OUT").statusCode()).isEqualTo(403);
        assertThat(post(hse, API, payment(UUID.randomUUID(), "10", null)).statusCode()).isEqualTo(403);
    }

    @Test
    void anInvoice_fillsWhatIsSure_andSaysWhere() {
        UUID invoice = invoice("FA-112", 1190);
        String s = signIn(finance);
        String who = get(s, API + "/who?q=112").body();
        assertThat(JsonPath.<String>read(who, "$[0].factureId")).isEqualTo(invoice.toString());
        assertThat(JsonPath.<String>read(get(s, API + "/who?q=fournisseur").body(), "$[0].name")).isEqualTo("Fournisseur ST-1");

        String p = get(s, API + "/prepare?kind=OUT&factureId=" + invoice).body();
        assertThat(JsonPath.<Number>read(p, "$.amount").doubleValue()).isEqualTo(1190.0);
        assertThat(JsonPath.<String>read(p, "$.partyId")).isEqualTo(supplier.toString());
        assertThat(JsonPath.<String>read(p, "$.projectId")).isEqualTo(site.toString());
        assertThat(JsonPath.<String>read(p, "$.label")).isEqualTo("Facture FA-112");
        assertThat(JsonPath.<String>read(p, "$.partLabel")).isEqualTo("Facture FA-112, versement 1");
        assertThat(JsonPath.<Object>read(p, "$.accountId")).isNull();                       // nothing paid yet: no habit

        // Without an invoice: the open ones are proposed, no amount and no chantier is written.
        String free = get(s, API + "/prepare?kind=OUT&partyId=" + supplier).body();
        assertThat(JsonPath.<Object>read(free, "$.amount")).isNull();
        assertThat(JsonPath.<Object>read(free, "$.projectId")).isNull();
        assertThat(JsonPath.<List<String>>read(free, "$.openInvoices[*].reference")).containsExactly("FA-112");

        ok(post(s, API, payment(UUID.randomUUID(), "190", invoice)));
        String next = get(s, API + "/prepare?kind=OUT&factureId=" + invoice).body();
        assertThat(JsonPath.<Number>read(next, "$.invoice.netToPay").doubleValue()).isEqualTo(1190.0);   // T138: where the invoice is, said by the server
        assertThat(JsonPath.<Number>read(next, "$.invoice.paid").doubleValue() + JsonPath.<Number>read(next, "$.invoice.inProgress").doubleValue()).isEqualTo(190.0);
        assertThat(JsonPath.<Number>read(next, "$.amount").doubleValue()).isEqualTo(1000.0);
        assertThat(JsonPath.<String>read(next, "$.label")).isEqualTo("Facture FA-112, solde");
        assertThat(JsonPath.<String>read(next, "$.accountId")).isEqualTo(bank.toString());   // the habit of this person
        assertThat(JsonPath.<String>read(next, "$.accountOrigin")).isNotBlank();
    }

    @Test
    void whatIsAnnounced_isWhatHappens() {
        String s = signIn(finance);
        String ok = check(s, "kind=OUT&amount=100&fromPotId=" + bank + "&projectId=" + site + "&partyId=" + supplier);
        assertThat(texts(ok)).anyMatch(t -> t.startsWith("À approuver par")).anyMatch(t -> t.contains("50 000,000 TND, puis 49 900,000 TND"))
                .anyMatch(t -> t.contains("sans facture"));
        assertThat(JsonPath.<Boolean>read(ok, "$.canSend")).isTrue();

        // Too much money: refused before and after sending, with the same sentence.
        String much = check(s, "kind=OUT&amount=60000&fromPotId=" + bank + "&projectId=" + site);
        assertThat(JsonPath.<Boolean>read(much, "$.canSend")).isFalse();
        HttpResponse<String> refused = post(s, API, payment(UUID.randomUUID(), "60000", null));
        assertThat(refused.statusCode()).isEqualTo(409);
        assertThat(texts(much)).anyMatch(t -> refused.body().contains(t));

        // The same payment again: a warning, never a block.
        ok(post(s, API, payment(UUID.randomUUID(), "100", null)));
        String again = check(s, "kind=OUT&amount=100&fromPotId=" + bank + "&projectId=" + site + "&partyId=" + supplier);
        assertThat(texts(again)).anyMatch(t -> t.startsWith("Même bénéficiaire et même montant"));
        assertThat(JsonPath.<Boolean>read(again, "$.canSend")).isTrue();

        YearMonth last = YearMonth.now().minusMonths(1);
        jdbc.update("insert into period_close (org_id, month, closed_by) values (?, ?, ?)", org, last.atDay(1), gerant);
        String closed = check(s, "kind=IN&amount=5&toPotId=" + bank + "&date=" + last.atDay(3));
        assertThat(JsonPath.<Boolean>read(closed, "$.canSend")).isFalse();
        assertThat(texts(closed)).anyMatch(t -> t.contains("est clôturé"));
    }

    @Test
    void aDoubleClick_paysOnce() {
        String s = signIn(finance);
        UUID key = UUID.randomUUID();
        String first = ok(post(s, API, payment(key, "100", null)));
        String second = ok(post(s, API, payment(key, "100", null)));
        assertThat(JsonPath.<String>read(second, "$.id")).isEqualTo(JsonPath.read(first, "$.id"));
        assertThat(JsonPath.<String>read(second, "$.state")).isEqualTo("SENT");
        assertThat(count("select count(*) from cash_movement where org_id = ? and movement_type = 'OUT'", org)).isEqualTo(1);
        // Someone else's key is not an answer.
        assertThat(post(signIn(gerant), API, payment(key, "100", null)).statusCode()).isEqualTo(409);
        // A refused sending uses no key: the person corrects and sends the same form.
        UUID other = UUID.randomUUID();
        assertThat(post(s, API, payment(other, "60000", null)).statusCode()).isEqualTo(409);
        ok(post(s, API, payment(other, "60", null)));
    }

    @Test
    void aRefusedRequest_isSentAgain_orGivenUp_byItsAuthor() {
        UUID invoice = invoice("FA-9", 500);
        String s = signIn(finance);
        UUID first = uuid(ok(post(s, API, payment(UUID.randomUUID(), "500", invoice))));
        assertThat(post(s, API + "/" + first + "/cancel", "{}").statusCode()).isEqualTo(409);       // a visa is judging it
        refuse(first);
        assertThat(get(s, "/api/home").body()).contains("CASH_TO_FIX");
        assertThat(post(signIn(user("FINANCE", false)), API + "/" + first + "/cancel", "{}").statusCode()).isEqualTo(403);

        String body = payment(UUID.randomUUID(), "450", invoice).replace("\"send\":true", "\"send\":true,\"replaces\":\"" + first + "\"");
        UUID second = uuid(ok(post(s, API, body)));
        assertThat(second).isNotEqualTo(first);
        assertThat(status(first)).isEqualTo("VOID");
        assertThat(status(second)).isEqualTo("DRAFT");
        assertThat(get(s, "/api/home").body()).doesNotContain("CASH_TO_FIX");

        refuse(second);
        assertThat(JsonPath.<String>read(ok(post(s, API + "/" + second + "/cancel", "{\"reason\":\"Plus besoin\"}")), "$.state")).isEqualTo("CANCELLED");
        assertThat(status(second)).isEqualTo("VOID");
        assertThat(get(s, "/api/home").body()).doesNotContain("CASH_TO_FIX");
        // The whole invoice can be paid again.
        assertThat(JsonPath.<Number>read(get(s, API + "/prepare?kind=OUT&factureId=" + invoice).body(), "$.amount").doubleValue()).isEqualTo(500.0);
    }

    @Test
    void aRefusal_isReadByItsAuthor_withItsReason() {
        String s = signIn(finance);
        UUID sent = uuid(ok(post(s, API, payment(UUID.randomUUID(), "300", null))));
        assertThat(JsonPath.<Boolean>read(ok(get(s, API + "/" + sent)), "$.canCancel")).isFalse();            // a visa is judging it
        String visa = jdbc.queryForObject("""
                select '/api/processes/' || i.id || '/steps/' || s.id || '/reject' from process_instance i
                  join process_step_instance s on s.instance_id = i.id and s.status = 'PENDING' where i.subject_id = ?
                """, String.class, sent);
        ok(post(signIn(gerant), visa, "{\"comment\":\"Le montant ne correspond pas au devis\"}"));

        String mine = ok(get(s, API + "/" + sent));
        assertThat(JsonPath.<String>read(mine, "$.refusal")).isEqualTo("Le montant ne correspond pas au devis");
        assertThat(JsonPath.<String>read(mine, "$.noInvoiceReason")).isEqualTo("Avance");
        assertThat(JsonPath.<Boolean>read(mine, "$.canCancel")).isTrue();
        assertThat(JsonPath.<Boolean>read(ok(get(signIn(user("FINANCE", false)), API + "/" + sent)), "$.canCancel")).isFalse();
        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        assertThat(get(signIn(user(null, true)), API + "/" + sent).statusCode()).isEqualTo(404);
    }

    @Test
    void aTransfer_waitsForTheHolder_andALargeReceiptForSomeoneElse() {
        UUID holder = user("CHEF_PROJET", false);
        jdbc.update("update cash_pot set holder_id = ? where id = ?", holder, box);
        String s = signIn(finance);
        assertThat(texts(check(s, "kind=TRANSFER&amount=200&fromPotId=" + bank + "&toPotId=" + box))).anyMatch(t -> t.contains("confirme la réception"));
        String sent = ok(post(s, API, "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"TRANSFER\",\"send\":true,\"amount\":200,\"date\":\""
                + today + "\",\"fromPotId\":\"" + bank + "\",\"toPotId\":\"" + box + "\"}"));
        assertThat(JsonPath.<String>read(sent, "$.state")).isEqualTo("IN_TRANSIT");

        assertThat(JsonPath.<Boolean>read(check(s, "kind=IN&amount=900000&toPotId=" + bank), "$.canPost")).isFalse();
        assertThat(JsonPath.<Boolean>read(check(s, "kind=IN&amount=5&toPotId=" + bank), "$.canPost")).isTrue();
    }

    @Test
    void suggestions_comeFromWhatThisPersonMayRead() {
        String s = signIn(finance);
        ok(post(s, API, payment(UUID.randomUUID(), "10", null).replace("\"label\":null", "\"label\":\"Location grue semaine 2\"")));
        assertThat(get(s, API + "/labels?kind=OUT&q=grue").body()).contains("Location grue semaine 2");
        assertThat(get(s, API + "/labels?kind=OUT&partyId=" + supplier).body()).contains("Location grue semaine 2");
        assertThat(get(s, API + "/labels?kind=IN&q=grue").body()).isEqualTo("[]");
        UUID invoice = invoice("FA-1", 100);
        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        String other = signIn(user(null, true));
        assertThat(get(other, API + "/labels?kind=OUT&q=grue").body()).isEqualTo("[]");
        assertThat(get(other, API + "/who?q=fournisseur").body()).isEqualTo("[]");
        assertThat(get(other, API + "/prepare?kind=OUT&factureId=" + invoice).statusCode()).isEqualTo(404);
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private String payment(UUID key, String amount, UUID invoice) {
        return "{\"key\":\"" + key + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":" + amount + ",\"date\":\"" + today + "\",\"fromPotId\":\"" + bank
                + "\",\"projectId\":\"" + site + "\",\"partyId\":\"" + supplier + "\",\"factureId\":" + (invoice == null ? "null" : "\"" + invoice + "\"")
                + ",\"label\":null,\"paymentMode\":\"CHEQUE\",\"paymentRef\":\"0001\",\"noInvoiceReason\":\"Avance\"}";
    }

    private UUID invoice(String reference, int total) {
        return id("""
                insert into facture (org_id, project_id, supplier_party_id, reference, invoice_date, due_date, amount_ht, amount_ttc, status, created_by)
                values (?, ?, ?, ?, current_date - 10, current_date, ?, ?, 'VALIDATED', ?) returning id
                """, org, site, supplier, reference, total, total, gerant);
    }

    private void refuse(UUID movement) {
        jdbc.update("update process_instance set status = 'REJECTED', updated_at = now() where subject_id = ?", movement);
    }

    private String status(UUID movement) {
        return jdbc.queryForObject("select status from cash_movement where id = ?", String.class, movement);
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
