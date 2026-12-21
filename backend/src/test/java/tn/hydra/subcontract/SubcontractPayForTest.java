package tn.hydra.subcontract;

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

/** T24c (docs/modules/subcontract/spec.md, rules ST16 and ST17): « Pour qui ? » on a payment, the release of the retention. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class SubcontractPayForTest {

    private static final String API = "/api/subcontracts";
    private static final String MONEY = "/api/cash/operations";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();
    private final LocalDate today = LocalDate.now(SubcontractAccess.TUNIS);

    private UUID org;
    private UUID gerant;
    private UUID site;
    private UUID st1;
    private UUID loueur;
    private UUID bank;
    private String owner;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        gerant = user(null, true);
        site = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        st1 = id("insert into party (org_id, type, name) values (?, 'SUB', 'ST-1') returning id", org);
        loueur = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'Loueur engins') returning id", org);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, created_by)
                values (?, 'IN', 50000, 'TND', current_date, ?, 'POSTED', ?) returning id
                """, org, bank, gerant);
        owner = signIn(gerant);
    }

    /** ST16: a payment to the loueur « pour » ST-1 waits on his account and on the home page once it is paid, until it is linked. */
    @Test
    void aPaymentMadeForHim_waitsOnHisAccount_onceItIsPaid() {
        String id = JsonPath.read(ok(post(owner, API, contract())), "$.id");
        // The money form lists the subcontractors of the chantier, also for who only writes payments.
        String finance = signIn(member(user("FINANCE", false)));
        assertThat(JsonPath.<List<String>>read(ok(get(finance, API + "/on-site?projectId=" + site)), "$[*].id")).containsExactly(st1.toString());

        // « Ce qui va se passer » says it before sending.
        assertThat(ok(get(owner, MONEY + "/check?kind=OUT&amount=1190&fromPotId=" + bank + "&projectId=" + site + "&partyId=" + loueur + "&forPartyId=" + st1)))
                .contains("Pour ST-1 : une fois payé, il attendra sur son compte, à déduire ou offrir.");
        // Wrong « pour qui ? »: the one paid, a receipt, a third party of another company.
        assertThat(post(owner, MONEY, payment(true, loueur, loueur)).statusCode()).isEqualTo(400);
        assertThat(post(owner, MONEY, payment(true, st1, UUID.randomUUID())).statusCode()).isEqualTo(400);
        assertThat(post(owner, MONEY, "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"IN\",\"send\":false,\"amount\":10,\"date\":\"" + today
                + "\",\"toPotId\":\"" + bank + "\",\"projectId\":\"" + site + "\",\"forPartyId\":\"" + st1 + "\"}").statusCode()).isEqualTo(400);

        // A draft keeps it, and its correction may drop it.
        UUID draft = UUID.fromString(JsonPath.read(ok(post(owner, MONEY, payment(false, loueur, st1))), "$.id"));
        assertThat(JsonPath.<String>read(ok(get(owner, MONEY + "/" + draft)), "$.forPartyId")).isEqualTo(st1.toString());
        ok(post(owner, MONEY, payment(false, loueur, null).replace("\"send\":false", "\"send\":false,\"replaces\":\"" + draft + "\"")));
        assertThat(jdbc.queryForObject("select for_party_id from cash_movement where id = ?", UUID.class, draft)).isNull();

        // Sent for visa: not on his account yet (no money left).
        UUID paid = UUID.fromString(JsonPath.read(ok(post(owner, MONEY, payment(true, loueur, st1))), "$.id"));
        assertThat(JsonPath.<Integer>read(ok(get(owner, API + "/" + id)), "$.account.handed")).isZero();
        jdbc.update("update cash_movement set status = 'POSTED', process_instance_id = null where id = ?", paid);

        String d = ok(get(owner, API + "/" + id));
        assertThat(JsonPath.<Integer>read(d, "$.account.handed")).isEqualTo(1);
        assertThat(JsonPath.<String>read(d, "$.account.state")).isEqualTo("TO_DECIDE");
        assertThat(JsonPath.<List<String>>read(d, "$.handed[*].refId")).containsExactly(paid.toString());
        assertThat(JsonPath.<List<String>>read(d, "$.handed[*].source")).containsExactly("PAYMENT");
        assertThat(JsonPath.<List<String>>read(d, "$.sentence")).contains("1 paiement fait pour ST-1 n'est pas encore rattaché à son compte.");
        assertThat(JsonPath.<Boolean>read(ok(get(owner, API + "/" + id + "/candidates")), "$[0].mine")).isTrue();
        assertThat(JsonPath.<List<String>>read(ok(get(owner, "/api/home")), "$.lines[?(@.code == 'SUB_DECIDE')].target")).containsExactly(id);
        // A validated payment keeps its « pour qui ? ».
        assertThatThrownBy(() -> jdbc.update("update cash_movement set for_party_id = null where id = ?", paid)).hasMessageContaining("CASH_LOCKED");

        ok(post(owner, API + "/" + id + "/charges", "{\"source\":\"PAYMENT\",\"refId\":\"" + paid + "\"}"));
        String after = ok(get(owner, API + "/" + id));
        assertThat(JsonPath.<Integer>read(after, "$.account.handed")).isZero();
        assertThat(JsonPath.<List<String>>read(after, "$.charges[*].source")).containsExactly("PAYMENT");
    }

    /** ST17: the retention is released at the réception définitive (after validated work) or against a bank guarantee, with its paper. */
    @Test
    void theRetention_isReleasedByReception_orByAGuarantee() {
        String id = JsonPath.read(ok(post(owner, API, contract())), "$.id");
        assertThat(put(owner, API + "/" + id + "/reception", release(today, "RECEPTION_DEFINITIVE", "PV 12", 0)).statusCode()).isEqualTo(409);  // no work
        assertThat(put(owner, API + "/" + id + "/reception", release(today, "CAUTION", null, 0)).statusCode()).isEqualTo(400);    // no n°
        assertThat(put(owner, API + "/" + id + "/reception", release(today.plusDays(1), "CAUTION", "CB-7", 0)).statusCode()).isEqualTo(400);
        assertThat(put(owner, API + "/" + id + "/reception", release(today.minusDays(40), "CAUTION", "CB-7", 0)).statusCode()).isEqualTo(400);  // before signature
        assertThat(put(owner, API + "/" + id + "/reception", release(today, "CAUTION", "CB-7", 0)).statusCode()).isEqualTo(204);
        String d = ok(get(owner, API + "/" + id));
        assertThat(JsonPath.<String>read(d, "$.contract.releaseBasis")).isEqualTo("CAUTION");
        assertThat(JsonPath.<String>read(d, "$.contract.releaseRef")).isEqualTo("CB-7");
        assertThat(put(owner, API + "/" + id + "/reception", release(today, "CAUTION", "CB-8", 1)).statusCode()).isEqualTo(409);     // already
        String conducteur = signIn(member(user("CONDUCTEUR", false)));
        assertThat(put(conducteur, API + "/" + id + "/reception", "{\"receivedOn\":null,\"version\":1}").statusCode()).isEqualTo(403);
        assertThat(put(owner, API + "/" + id + "/reception", "{\"receivedOn\":null,\"version\":1}").statusCode()).isEqualTo(204);
        String back = ok(get(owner, API + "/" + id));
        assertThat(JsonPath.<Object>read(back, "$.contract.releaseBasis")).isNull();
        assertThat(JsonPath.<Object>read(back, "$.contract.receivedOn")).isNull();
        assertThat(get(owner, API + "/" + id + "/statement.pdf").body()).startsWith("%PDF");
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private String contract() {
        return "{\"reference\":\"ST-A-1\",\"title\":\"Pose du réseau\",\"projectId\":\"" + site + "\",\"partyId\":\"" + st1 + "\",\"signedOn\":\""
                + today.minusDays(30) + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":5,\"advanceCapRate\":10,\"supplyRule\":\"ASK\","
                + "\"note\":null,\"lines\":[{\"code\":\"1.1\",\"designation\":\"Terrassement\",\"unit\":\"m³\",\"quantity\":5000,\"unitPrice\":8}],\"version\":null}";
    }

    private String payment(boolean send, UUID paid, UUID forWhom) {
        return "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":" + send + ",\"amount\":1190,\"date\":\"" + today + "\",\"fromPotId\":\""
                + bank + "\",\"projectId\":\"" + site + "\",\"partyId\":\"" + paid + "\",\"label\":\"Location pelle\",\"paymentMode\":\"CHEQUE\","
                + "\"paymentRef\":\"0001\",\"noInvoiceReason\":\"Facture à venir\",\"forPartyId\":" + (forWhom == null ? "null" : "\"" + forWhom + "\"") + "}";
    }

    private String release(LocalDate on, String basis, String ref, int version) {
        return "{\"receivedOn\":\"" + on + "\",\"basis\":\"" + basis + "\",\"reference\":" + (ref == null ? "null" : "\"" + ref + "\"")
                + ",\"version\":" + version + "}";
    }

    private UUID user(String role, boolean isOwner) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into app_user (id, org_id, email, password_hash, full_name, is_owner, is_active, must_change_password)
                values (?, ?, ?, ?, 'MO-A', ?, true, false)
                """, id, org, id + "@hydra.test", encoder.encode(secret), isOwner);
        if (role != null) jdbc.update("insert into user_role (user_id, role_id) select ?, id from role where org_id is null and code = ?", id, role);
        return id;
    }

    private UUID member(UUID user) {
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, user);
        return user;
    }

    private UUID id(String sql, Object... args) { return jdbc.queryForObject(sql, UUID.class, args); }

    private static BigDecimal num(String json, String path) {
        return new BigDecimal(JsonPath.<Object>read(json, path).toString());
    }

    // ── server ──────────────────────────────────────────────────────────────────────────────────────────────────

    private static String ok(HttpResponse<String> r) {
        assertThat(r.statusCode()).as(r.body()).isIn(200, 201);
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

    private HttpResponse<String> put(String session, String path, String body) {
        return write(session, path, "PUT", body);
    }

    private HttpResponse<String> post(String session, String path, String body) {
        return write(session, path, "POST", body);
    }

    private HttpResponse<String> write(String session, String path, String method, String body) {
        String csrf = UUID.randomUUID().toString();
        return send(HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json").header("X-XSRF-TOKEN", csrf)
                .header("Cookie", "XSRF-TOKEN=" + csrf + "; " + session).method(method, HttpRequest.BodyPublishers.ofString(body)));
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
