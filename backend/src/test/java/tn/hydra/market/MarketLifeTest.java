package tn.hydra.market;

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

/** T88 (docs/modules/market/vie-du-decompte.md): dates, places, rights and company isolation of a client bill. Through the real server, fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class MarketLifeTest {

    private static final String API = "/api/markets";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();
    private final LocalDate today = LocalDate.now(MarketAccess.TUNIS);

    private UUID org;
    private UUID gerant;
    private UUID site;
    private UUID client;
    private UUID bank;
    private String owner;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        gerant = user(null, true);
        site = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        client = id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", org);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        bordereau(site);
        owner = signIn(gerant);
    }

    /** The whole life: filed, sent back, filed again, accepted, sent, paid. The delay counts from the last filing. */
    @Test
    void aBillFromFilingToPayment() {
        String id = billed(), n1 = bill(id, 0);
        assertThat(JsonPath.<Object>read(ok(get(owner, API + "/" + id)), "$.life.delay.days")).isNull();
        done(step(owner, n1, "FILED", today.minusDays(88), null));
        refused(step(owner, n1, "FILED", today.minusDays(80), null), 409, "MKT_STEP_ORDER");
        refused(step(owner, n1, "RETURNED", today.minusDays(85), null), 400, "MKT_STEP_REASON");
        done(step(owner, n1, "RETURNED", today.minusDays(85), "Attachement non signé"));
        done(step(owner, n1, "FILED", today.minusDays(80), null));
        done(step(owner, n1, "ACCEPTED", today.minusDays(70), null));
        String page = ok(get(owner, API + "/" + id));
        assertThat(JsonPath.<String>read(page, "$.life.bills[1].state.code")).isEqualTo("ACCEPTED");
        assertThat(num(page, "$.life.bills[1].state.lateDays")).isEqualByComparingTo("25");
        BigDecimal net = num(page, "$.life.bills[1].amount");
        receive("2500", today.minusDays(100));
        receive(net.toPlainString(), today.minusDays(30));
        page = ok(get(owner, API + "/" + id));
        assertThat(JsonPath.<List<String>>read(page, "$.life.bills[*].state.code")).containsExactly("PAID", "PAID", "TO_FILE");
        assertThat(num(page, "$.life.bills[1].daysToPay")).isEqualByComparingTo("50");
        assertThat(num(page, "$.life.delay.days")).isEqualByComparingTo("50");
        assertThat(num(page, "$.life.delay.toAccept")).isEqualByComparingTo("10");
        assertThat(num(page, "$.life.bills[2].left").subtract(num(page, "$.life.unplaced"))).isEqualByComparingTo(num(page, "$.account.left"));
    }

    @Test
    void aStepHasItsRealDate_andOnlyTheLastIsTakenBack() {
        String id = billed(), n1 = bill(id, 0);
        refused(step(owner, n1, "FILED", today.plusDays(1), null), 400, "MKT_STEP_FUTURE");
        refused(step(owner, n1, "FILED", today.minusDays(91), null), 400, "MKT_STEP_BEFORE");
        done(step(owner, n1, "FILED", today.minusDays(50), null));
        refused(step(owner, n1, "ACCEPTED", today.minusDays(51), null), 400, "MKT_STEP_BEFORE");
        done(step(owner, n1, "ACCEPTED", today.minusDays(40), null));
        List<String> steps = JsonPath.read(ok(get(owner, API + "/" + id)), "$.life.bills[1].steps[*].id");
        refused(delete(owner, API + "/steps/" + steps.get(0)), 409, "MKT_STEP_NOT_LAST");
        done(delete(owner, API + "/steps/" + steps.get(1)));
        refused(delete(owner, API + "/steps/" + steps.get(1)), 404, "MKT_STEP_NOT_FOUND");
        assertThat(JsonPath.<String>read(ok(get(owner, API + "/" + id)), "$.life.bills[1].state.code")).isEqualTo("FILED");
        assertThat(jdbc.queryForObject("select count(*) from mkt_bill_step where decompte_id = ?::uuid", Integer.class, n1)).isEqualTo(2);
        String draft = JsonPath.read(ok(post(owner, API + "/" + id + "/decomptes", dec(keys(id), today, "1", "0"))), "$.id");
        refused(step(owner, draft, "FILED", today, null), 409, "MKT_STEP_DRAFT");
    }

    /** CB5: the client paid n°2 by name. */
    @Test
    void aPersonPlacesAReceipt() {
        String id = billed(), n1 = bill(id, 0), n2 = bill(id, 1);
        receive("2500", today.minusDays(100));
        UUID money = receive("3000", today.minusDays(20));
        String places = API + "/" + id + "/receipts/" + money + "/places";
        assertThat(JsonPath.<List<Integer>>read(ok(get(owner, API + "/" + id)), "$.life.receipts[1].places[*].number")).containsExactly(1);
        done(put(owner, places, "[{\"billId\":\"" + n2 + "\",\"amount\":2000.5}]"));
        String page = ok(get(owner, API + "/" + id));
        assertThat(JsonPath.<List<Integer>>read(page, "$.life.receipts[1].places[*].number")).containsExactly(2, 1);
        assertThat(num(page, "$.life.receipts[1].places[1].amount")).isEqualByComparingTo("999.5");
        assertThat(JsonPath.<Boolean>read(page, "$.life.receipts[1].chosen")).isTrue();
        refused(put(owner, places, "[{\"billId\":\"" + n1 + "\",\"amount\":3000.001}]"), 409, "MKT_PLACE_OVER");
        refused(put(owner, places, "[{\"billId\":\"" + n2 + "\",\"amount\":999999}]"), 409, "MKT_PLACE_TOO_MUCH");
        refused(put(owner, places, "[{\"billId\":\"" + UUID.randomUUID() + "\",\"amount\":1}]"), 400, "MKT_PLACE_BILL_UNKNOWN");
        done(put(owner, places, "[]"));
        assertThat(JsonPath.<List<Integer>>read(ok(get(owner, API + "/" + id)), "$.life.receipts[1].places[*].number")).containsExactly(1);
    }

    /** CB9: the delays stay open after the first bill, when the rates do not. */
    @Test
    void theDelaysOfTheClientChangeAtAnyMoment() {
        String id = billed(), n1 = bill(id, 0);
        done(step(owner, n1, "FILED", today.minusDays(20), null));
        done(put(owner, API + "/" + id + "/delays", "{\"acceptDays\":30,\"payDays\":60}"));
        assertThat(num(ok(get(owner, API + "/" + id)), "$.life.bills[1].state.lateDays")).isEqualByComparingTo("0");
        refused(put(owner, API + "/" + id + "/delays", "{\"acceptDays\":-1,\"payDays\":60}"), 400, "MKT_DELAY_ACCEPT");
    }

    /** CB10: finance follows the payment, the outside accountant only reads, another company sees nothing. */
    @Test
    void rights() {
        String id = billed(), n1 = bill(id, 0);
        String finance = signIn(user("FINANCE", false)), accountant = signIn(user("COMPTABLE_EXT", false));
        done(step(finance, n1, "FILED", today.minusDays(5), null));
        assertThat(JsonPath.<Boolean>read(ok(get(finance, API + "/" + id)), "$.life.rights.steps")).isTrue();
        assertThat(JsonPath.<Boolean>read(ok(get(accountant, API + "/" + id)), "$.life.rights.steps")).isFalse();
        assertThat(step(accountant, n1, "ACCEPTED", today, null).statusCode()).isEqualTo(403);
        assertThat(put(accountant, API + "/" + id + "/delays", "{\"acceptDays\":1,\"payDays\":1}").statusCode()).isEqualTo(403);
        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        String other = signIn(user(null, true));
        assertThat(step(other, n1, "ACCEPTED", today, null).statusCode()).isEqualTo(404);
        assertThat(put(other, API + "/" + id + "/delays", "{\"acceptDays\":1,\"payDays\":1}").statusCode()).isEqualTo(404);
    }

    // ── data ──

    /** Two bills: 15 000 HT then 5 000 HT. */
    private String billed() {
        String id = market();
        decompte(id, keys(id), today.minusDays(90), "600", "6");
        decompte(id, keys(id), today.minusDays(60), "250", "0");
        return id;
    }

    private String bill(String id, int i) {
        return JsonPath.read(ok(get(owner, API + "/" + id)), "$.decomptes[" + i + "].id");
    }

    private HttpResponse<String> step(String session, String bill, String kind, LocalDate day, String note) {
        return post(session, API + "/decomptes/" + bill + "/steps", "{\"kind\":\"" + kind + "\",\"day\":\"" + day + "\",\"note\":" + (note == null ? null : "\"" + note + "\"") + "}");
    }

    private UUID receive(String amount, LocalDate day) {
        return id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, to_pot_id, project_id, party_id, money_kind, label, status, created_by)
                values (?, 'IN', ?::numeric, ?, ?, ?, ?, 'REAL', 'Virement', 'POSTED', ?) returning id
                """, org, amount, java.sql.Date.valueOf(day), bank, site, client, gerant);
    }

    private static void refused(HttpResponse<String> r, int status, String code) {
        assertThat(r.statusCode()).as(r.body()).isEqualTo(status);
        assertThat(r.body()).contains(code);
    }

    private static void done(HttpResponse<String> r) { assertThat(r.statusCode()).as(r.body()).isEqualTo(204); }

    private List<String> keys(String id) {
        return JsonPath.read(ok(get(owner, API + "/" + id)), "$.lines[*].key");
    }

    private void bordereau(UUID project) {
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'Initial', 'ACTIVE') returning id", org, project);
        jdbc.update("""
                insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price)
                values (?, ?, '1', 1, 'Pose PEHD DN110', 'ML', 1000, 20), (?, ?, '2', 2, 'Regard', 'U', 10, 500), (?, ?, null, 3, 'Titre sans prix', null, null, null)
                """, org, v, org, v, org, v);
    }

    private String market() {
        return JsonPath.read(ok(post(owner, API, create(site, client))), "$.id");
    }

    private static String create(UUID project, UUID party) {
        return "{\"projectId\":\"" + project + "\",\"partyId\":\"" + party + "\",\"reference\":\"M-1\",\"vatRate\":19,\"retentionRate\":10,"
                + "\"retentionBase\":\"TTC\",\"rsRate\":1.5,\"vatWithholdingRate\":25,\"advanceAmount\":2500,\"advanceRecoveryRate\":10}";
    }

    private String decompte(String market, List<String> keys, LocalDate end, String q1, String q2) {
        String did = JsonPath.read(ok(post(owner, API + "/" + market + "/decomptes", dec(keys, end, q1, q2))), "$.id");
        ok(post(owner, API + "/decomptes/" + did + "/issue", "{\"version\":0}"));
        return did;
    }

    private static String qty(List<String> keys, String q1, String q2) {
        return "[{\"key\":\"" + keys.get(0) + "\",\"quantity\":" + q1 + "},{\"key\":\"" + keys.get(1) + "\",\"quantity\":" + q2 + "}]";
    }

    private static String dec(List<String> keys, LocalDate end, String q1, String q2) {
        return "{\"periodEnd\":\"" + end + "\",\"lines\":" + qty(keys, q1, q2) + "}";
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

    private HttpResponse<String> put(String session, String path, String body) {
        return write(session, path, "PUT", body);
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
