package tn.hydra.cash.ledger;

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

/** T37 A12 (D180): a partner or a sister company pays for us. Through the real server, fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class CurrentAccountTest {

    private static final String API = "/api/cash/operations";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();
    private final LocalDate today = LocalDate.now();

    private UUID org;
    private UUID gerant;
    private UUID site;
    private UUID bank;
    private UUID supplier;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        gerant = user(null, true);
        site = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'Fournisseur ST-1') returning id", org);
        id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, created_by)
                values (?, 'IN', 50000, 'TND', current_date, ?, 'POSTED', ?) returning id
                """, org, bank, gerant);
    }

    /** T37 A12: the partner pays 500 from his own account; the cost is real, our cash does not move, and we owe him. */
    @Test
    void paidByAPartner_isACostAndADebt_neverOurCash() {
        String s = signIn(gerant);
        UUID partner = uuid(ok(post(s, "/api/cash/pots/current", "{\"name\":\"Associé MO-A\",\"of\":\"ASSOCIATE\"}")));
        String said = check(s, "kind=OUT&amount=500&fromPotId=" + partner + "&projectId=" + site + "&partyId=" + supplier);
        assertThat(texts(said)).anyMatch(t -> t.contains("la société lui doit 500,000 TND"));
        assertThat(JsonPath.<Boolean>read(said, "$.canSend")).isTrue();                     // an empty account does not refuse it

        id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, party_id, status, created_by, money_kind)
                values (?, 'OUT', 500, 'TND', current_date, ?, ?, ?, 'POSTED', ?, 'REAL') returning id
                """, org, partner, site, supplier, gerant);
        String board = ok(get(s, "/api/cash/insight/dashboard"));
        assertThat(number(board, "$.money.available")).isEqualByComparingTo("50000");
        assertThat(number(board, "$.money.weOwe")).isEqualByComparingTo("500");
        assertThat(number(board, "$.month.out")).isEqualByComparingTo("500");
        String home = ok(get(s, "/api/home"));
        assertThat(number(home, "$.money.banks")).isEqualByComparingTo("50000");
        String law = ok(get(s, "/api/cash/insight/summary"));
        assertThat(number(law, "$.law.accounts")).isEqualByComparingTo("50000");
        assertThat(number(law, "$.law.weOwe")).isEqualByComparingTo("500");
        assertThat(number(law, "$.law.difference")).isEqualByComparingTo("0");

        // Giving it back is a transfer: our cash goes down, the debt is gone, and the cost is not counted twice.
        ok(post(s, API, transfer(partner, "500")));
        String after = ok(get(s, "/api/cash/insight/dashboard"));
        assertThat(number(after, "$.money.available")).isEqualByComparingTo("49500");
        assertThat(number(after, "$.money.weOwe")).isEqualByComparingTo("0");
        assertThat(number(after, "$.month.out")).isEqualByComparingTo("500");

        // One more and he owes the company: said, not refused.
        String odd = check(s, "kind=TRANSFER&amount=10&fromPotId=" + bank + "&toPotId=" + partner);
        assertThat(texts(odd)).anyMatch(t -> t.contains("il doit à la société 10,000 TND") && t.contains("comptable"));
        assertThat(JsonPath.<Boolean>read(odd, "$.canSend")).isTrue();
    }

    @Test
    void aCurrentAccount_isNotABox() {
        String s = signIn(gerant);
        String body = "{\"name\":\"SOC-C\",\"of\":\"COMPANY\"}";
        UUID current = uuid(ok(post(s, "/api/cash/pots/current", body)));
        assertThat(post(s, "/api/cash/pots/current", body).body()).contains("CURRENT_EXISTS");
        assertThat(post(s, "/api/cash/pots/current", "{\"name\":\"X\",\"of\":\"OTHER\"}").statusCode()).isEqualTo(400);
        assertThat(get(s, "/api/cash/pots/" + current + "/box").body()).contains("CURRENT_NOT_COUNTED");
        // The bank still refuses to go below zero.
        assertThat(post(s, API, transfer(current, "60000")).body()).contains("CAISSE_INSUFFISANTE");
    }

    @Test
    void withoutTheRight_nothing() {
        String c = signIn(user("CONDUCTEUR", false));
        assertThat(post(c, "/api/cash/pots/current", "{\"name\":\"X\",\"of\":\"ASSOCIATE\"}").statusCode()).isEqualTo(403);
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private String transfer(UUID to, String amount) {
        return "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"TRANSFER\",\"send\":true,\"amount\":" + amount + ",\"date\":\"" + today
                + "\",\"fromPotId\":\"" + bank + "\",\"toPotId\":\"" + to + "\",\"label\":\"Remboursement\"}";
    }

    private static BigDecimal number(String body, String path) { return new BigDecimal(JsonPath.<Object>read(body, path).toString()); }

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
