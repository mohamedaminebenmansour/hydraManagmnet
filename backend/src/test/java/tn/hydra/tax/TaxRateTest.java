package tn.hydra.tax;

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

/** T85 (docs/modules/platform/taux-dates.md): a new legal rate touches only what follows, and only what a person ticked. Through the real server, fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class TaxRateTest {

    private static final String API = "/api/markets";
    private static final String RATES = "/api/tax-rates";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();
    private final LocalDate today = LocalDate.now(java.time.ZoneId.of("Africa/Tunis"));

    private UUID org;
    private UUID gerant;
    private UUID site;
    private UUID client;
    private String owner;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        gerant = user(null, true);
        site = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        client = id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", org);
        bordereau(site);
        owner = signIn(gerant);
    }

    /** §3 of the spec: the old bill keeps 19 %, the next one takes 20 %, and the rest of the contract stays locked. */
    @Test
    void aNewRateTouchesOnlyWhatFollows() {
        String id = market();
        decompte(id, keys(id), today.minusDays(40), "50", "0");
        ok(post(owner, RATES, body("VAT", "20", today.minusDays(39), true, id)));
        decompte(id, keys(id), today.minusDays(9), "50", "0");
        String page = ok(get(owner, API + "/" + id));
        assertThat(num(page, "$.decomptes[0].figures.vat")).isEqualByComparingTo("190");
        assertThat(num(page, "$.decomptes[1].figures.vat")).isEqualByComparingTo("200");
        assertThat(num(page, "$.market.vatRate")).isEqualByComparingTo("19");
        assertThat(num(page, "$.rates[0].rate")).isEqualByComparingTo("20");
    }

    /** TX2: a bill already issued after the first day keeps its rate; the market takes the new one the day after. */
    @Test
    void aLateLawStartsAfterTheLastPaper() {
        String id = market();
        decompte(id, keys(id), today.minusDays(10), "50", "0");
        String targets = ok(get(owner, RATES + "/targets?kind=VAT&from=" + today.minusDays(30) + "&rate=20"));
        assertThat(JsonPath.<String>read(targets, "$[0].after")).isEqualTo(today.minusDays(10).toString());
        assertThat(JsonPath.<String>read(targets, "$[0].from")).isEqualTo(today.minusDays(9).toString());
        ok(post(owner, RATES, body("VAT", "20", today.minusDays(30), true, id)));
        String page = ok(get(owner, API + "/" + id));
        assertThat(JsonPath.<String>read(page, "$.rates[0].from")).isEqualTo(today.minusDays(9).toString());
        assertThat(num(page, "$.decomptes[0].figures.vat")).isEqualByComparingTo("190");
    }

    /** TX5: the change is inside the period: it is said, and the last day decides. */
    @Test
    void aChangeInsideThePeriodIsSaid() {
        String id = market();
        decompte(id, keys(id), today.minusDays(40), "50", "0");
        ok(post(owner, RATES, body("CLIENT_RS", "1", today.minusDays(20), false, id)));
        String before = ok(post(owner, API + "/" + id + "/decomptes/preview?end=" + today.minusDays(21), qty(keys(id), "50", "0")));
        assertThat(num(before, "$.figures.rs")).isEqualByComparingTo("17.85");
        assertThat(JsonPath.<List<String>>read(before, "$.warnings")).noneMatch(w -> w.contains("taux"));
        String after = ok(post(owner, API + "/" + id + "/decomptes/preview?end=" + today, qty(keys(id), "50", "0")));
        assertThat(num(after, "$.figures.rs")).isEqualByComparingTo("11.9");
        assertThat(JsonPath.<List<String>>read(after, "$.warnings")).anyMatch(w -> w.contains("Un taux change le"));
        decompte(id, keys(id), today.minusDays(21), "10", "0");
        String back = ok(post(owner, API + "/" + id + "/decomptes/preview?end=" + today, qty(keys(id), "-5", "0")));
        assertThat(JsonPath.<List<String>>read(back, "$.warnings")).anyMatch(w -> w.contains("reprend des travaux"));
    }

    /** TX6: 1 000 validated before, 1 000 after: 190 + 200. The list and the page say the same. */
    @Test
    void aSubcontractKeepsTheRateOfEachAttachement() {
        UUID c = contract(new BigDecimal("19"));
        validated(c, 1, today.minusDays(40), 100);
        ok(post(owner, RATES, body("VAT", "20", today.minusDays(30), true, c)));
        assertThat(num(ok(get(owner, "/api/subcontracts/" + c)), "$.account.vat")).isEqualByComparingTo("190");
        validated(c, 2, today.minusDays(5), 100);
        String page = ok(get(owner, "/api/subcontracts/" + c));
        assertThat(num(page, "$.account.vat")).isEqualByComparingTo("390");
        assertThat(num(ok(get(owner, "/api/subcontracts")), "$.rows[0].works")).isEqualByComparingTo("2390");
        assertThat(get(owner, "/api/subcontracts/" + c + "/statement.pdf").statusCode()).isEqualTo(200);
    }

    /** TX3, TX4: a suspended TVA is shown and not ticked; a special rate changes nothing for the next market. */
    @Test
    void generalAndSpecial() {
        String id = market();
        UUID normal = contract(new BigDecimal("19")), suspended = contract(BigDecimal.ZERO);
        String targets = ok(get(owner, RATES + "/targets?kind=VAT&from=" + today + "&rate=20"));
        assertThat(JsonPath.<List<Boolean>>read(targets, "$[?(@.id == '" + suspended + "')].usual")).containsExactly(false);
        assertThat(JsonPath.<List<Boolean>>read(targets, "$[?(@.id == '" + normal + "')].usual")).containsExactly(true);
        ok(post(owner, RATES, body("VAT", "0", today, false, id)));
        assertThat(num(ok(get(owner, RATES + "/current")), "$[0].rate")).isEqualByComparingTo("19");
        ok(post(owner, RATES, body("VAT", "20", today, true)));
        assertThat(num(ok(get(owner, RATES + "/current")), "$[0].rate")).isEqualByComparingTo("20");
        refused(post(owner, RATES, body("VAT", "21", today, true)), 409, "TAX_RATE_EXISTS");
        refused(post(owner, RATES, body("VAT", "7", today, false)), 400, "TAX_RATE_NOWHERE");
        refused(post(owner, RATES, body("CLIENT_RS", "16", today, true)), 400, "TAX_RATE_INVALID");
    }

    /** TX7: cancelled while no paper used it, refused after, by the database too. */
    @Test
    void aMistakeIsCancelledBeforeItIsUsed() {
        String id = market();
        String wrong = JsonPath.read(ok(post(owner, RATES, body("VAT", "2", today.minusDays(20), true, id))), "$.id");
        assertThat(delete(owner, RATES + "/" + wrong).statusCode()).isEqualTo(204);
        assertThat(JsonPath.<List<Object>>read(ok(get(owner, API + "/" + id)), "$.rates")).isEmpty();
        String right = JsonPath.read(ok(post(owner, RATES, body("VAT", "20", today.minusDays(20), true, id))), "$.id");
        decompte(id, keys(id), today, "50", "0");
        refused(delete(owner, RATES + "/" + right), 409, "TAX_RATE_USED");
        assertThat(JsonPath.<Boolean>read(ok(get(owner, RATES)), "$.rows[0].used")).isTrue();
    }

    /** TX8 and company isolation. */
    @Test
    void rights() {
        String id = market();
        String chief = signIn(user("CHEF_PROJET", false));
        assertThat(post(chief, RATES, body("VAT", "20", today, true)).statusCode()).isEqualTo(403);
        assertThat(get(chief, RATES + "/current").statusCode()).isEqualTo(200);
        String mine = JsonPath.read(ok(post(owner, RATES, body("VAT", "20", today, true, id))), "$.id");
        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        String other = signIn(user(null, true));
        assertThat(delete(other, RATES + "/" + mine).statusCode()).isEqualTo(404);
        refused(post(other, RATES, body("VAT", "20", today, true, id)), 400, "TAX_RATE_UNKNOWN");
        assertThat(num(ok(get(other, RATES + "/current")), "$[0].rate")).isEqualByComparingTo("19");
    }

    // ── data ──

    /** A subcontract at prices HT, one article at 10. */
    private UUID contract(BigDecimal vat) {
        UUID sub = id("insert into party (org_id, type, name) values (?, 'SUB', ?) returning id", org, "ST-" + UUID.randomUUID());
        UUID c = id("""
                insert into sub_contract (org_id, reference, title, project_id, party_id, price_basis, vat_rate, retention_rate, created_by)
                values (?, ?, 'Pose', ?, ?, 'HT', ?, 0, ?) returning id
                """, org, "ST-C-" + UUID.randomUUID().toString().substring(0, 8), site, sub, vat, gerant);
        jdbc.update("insert into sub_contract_line (org_id, contract_id, position, designation, unit, quantity, unit_price, created_by) values (?, ?, 1, 'Pose', 'ML', 1000, 10, ?)", org, c, gerant);
        return c;
    }

    private void validated(UUID contract, int number, LocalDate end, int metres) {
        UUID a = id("insert into sub_attachment (org_id, contract_id, number, period_end, created_by) values (?, ?, ?, ?, ?) returning id", org, contract, number, end, gerant);
        jdbc.update("insert into sub_attachment_line (org_id, attachment_id, contract_line_id, quantity) select org_id, ?, id, ? from sub_contract_line where contract_id = ?", a, metres, contract);
        jdbc.update("update sub_attachment set status = 'VALIDATED', validated_by = ?, validated_at = now() where id = ?", gerant, a);
    }

    private static String body(String kind, String rate, LocalDate from, boolean general, Object... records) {
        return "{\"kind\":\"" + kind + "\",\"rate\":" + rate + ",\"from\":\"" + from + "\",\"general\":" + general + ",\"reason\":\"LF, art. 1\",\"records\":["
                + java.util.Arrays.stream(records).map(r -> "\"" + r + "\"").collect(java.util.stream.Collectors.joining(",")) + "]}";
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
