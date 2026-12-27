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

/** T65 (docs/modules/market/argent-attendu.md): the client money still to come, on the market page and in « Prévision ». Through the real server, fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class MarketComingTest {

    private static final String API = "/api/markets";
    private static final String FORECAST = "/api/cash/insight/forecast";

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

    /** T236 (fin-de-chantier.md): what is missing to be paid to the end, and the dates only from a person. */
    @Test
    void theEndOfTheChantier_saysWhatHoldsTheMoney() {
        String id = threeBills(), url = API + "/" + id + "/closing";
        String page = ok(get(owner, url));
        assertThat(state(page, "PROVISIONAL")).as("the works are not finished").isEqualTo("WAIT");
        assertThat(state(page, "RETENTION")).as("before the last acceptance there is nothing to ask").isEqualTo("WAIT");
        assertThat(num(page, "$.held")).isPositive();
        jdbc.update("insert into ticket (org_id, title, status, priority, project_id, created_by, type, category, origin) values (?, 'Regard R7', 'OPEN', 'MEDIUM', ?, ?, 'RESERVE', 'MALFACON', 'CLIENT')", org, site, gerant);
        done(put(owner, url, "{\"provisionalOn\":\"" + today.minusMonths(13) + "\",\"warrantyMonths\":12}"));
        page = ok(get(owner, url));
        assertThat(state(page, "PROVISIONAL")).isEqualTo("DONE");
        assertThat(state(page, "PAPER")).as("the signed report is not in the documents").isEqualTo("TODO");
        assertThat(state(page, "RESERVES")).isEqualTo("TODO");
        assertThat(state(page, "FINAL")).as("the delay of the contract is over").isEqualTo("TODO");
        assertThat(JsonPath.<String>read(page, "$.finalDue")).isEqualTo(today.minusMonths(13).plusMonths(12).toString());
        done(put(owner, url, "{\"provisionalOn\":\"" + today.minusMonths(13) + "\",\"warrantyMonths\":12,\"finalOn\":\"" + today + "\"}"));
        assertThat(state(ok(get(owner, url)), "RETENTION")).isEqualTo("TODO");
        assertThat(JsonPath.<String>read(ok(get(owner, API + "/" + id + "/coming")), "$.retention.finalAcceptance")).as("one date, said once").isEqualTo(today.toString());
        assertThat(put(owner, url, "{\"provisionalOn\":\"" + today + "\",\"finalOn\":\"" + today.minusDays(1) + "\"}").body()).contains("MKT_ACCEPTANCE_ORDER");
        assertThat(get(signIn(user("CHEF_CHANTIER", false)), url).statusCode()).isIn(403, 404);
    }

    private static String state(String page, String code) { return JsonPath.<List<String>>read(page, "$.steps[?(@.code == '" + code + "')].state").getFirst(); }

    /** §3: a measured delay, a bill not filed, the retention and a caution. The weeks and the list without a date never mix. */
    @Test
    void theExampleOfTheSpec() {
        String id = threeBills();
        String page = ok(get(owner, API + "/" + id + "/coming"));
        assertThat(JsonPath.<List<String>>read(page, "$.bills[*].label")).containsExactly("Décompte n°2", "Décompte n°3");
        assertThat(JsonPath.<String>read(page, "$.bills[0].when.date")).isEqualTo(today.plusDays(40).toString());
        assertThat(JsonPath.<String>read(page, "$.bills[0].when.why")).contains("+ 60 j", "1 décompte payé");
        assertThat(JsonPath.<String>read(page, "$.bills[1].when.why")).contains("pas encore déposé");
        BigDecimal n2 = num(page, "$.bills[0].amount"), n3 = num(page, "$.bills[1].amount"), kept = num(page, "$.retention.kept");
        assertThat(kept).isEqualByComparingTo("2618");                                             // 10 % of 22 000 HT + 19 %

        String f = ok(get(owner, FORECAST));
        assertThat(JsonPath.<List<String>>read(f, "$.plan.lines[?(@.source == 'CLIENT')].label")).containsExactly("Décompte n°2");
        assertThat(sum(f, "$.plan.undated[*].amount")).isEqualByComparingTo(n3.add(kept));
        assertThat(JsonPath.<List<String>>read(f, "$.sentence")).anyMatch(w -> w.startsWith("2 sommes attendues n'ont pas de date"));

        done(put(owner, API + "/" + id + "/retention", "{\"finalAcceptance\":\"" + today.minusDays(100) + "\",\"expectedOn\":null}"));
        ok(post(owner, API + "/" + id + "/cautions", caution("6000", "1500", today.plusDays(30), null)));
        f = ok(get(owner, FORECAST));
        assertThat(sum(f, "$.plan.lines[?(@.source == 'GUARANTEE')].in")).isEqualByComparingTo(kept.add(new BigDecimal("1500")));
        assertThat(sum(f, "$.plan.weeks[*].in")).isEqualByComparingTo(n2.add(kept).add(new BigDecimal("1500")));
        assertThat(sum(f, "$.plan.undated[*].amount")).isEqualByComparingTo(n3);
        assertThat(JsonPath.<List<String>>read(f, "$.plan.lines[?(@.label == 'Retenue de garantie')].date")).containsExactly(today.minusDays(100).plusMonths(4).toString());
        assertThat(get(owner, FORECAST + "/export").statusCode()).isEqualTo(200);
    }

    /** AA2, AA5, AA6: what a person says wins; a date that went by is no date; a bill sent back loses its date. */
    @Test
    void aPersonGivesADate() {
        String id = threeBills(), n3 = bill(id, 2);
        String expected = API + "/" + id + "/expected";
        refused(put(owner, expected, day(n3, today.minusDays(1))), 400, "MKT_EXPECTED_PAST");
        refused(put(owner, expected, day(bill(id, 0), today.plusDays(9))), 409, "MKT_EXPECTED_PAID");
        done(put(owner, expected, day(n3, today.plusDays(9))));
        done(put(owner, expected, day(n3, today.plusDays(10))));
        assertThat(JsonPath.<String>read(ok(get(owner, API + "/" + id + "/coming")), "$.bills[1].when.date")).isEqualTo(today.plusDays(10).toString());
        assertThat(jdbc.queryForObject("select count(*) from mkt_expected_date where decompte_id = ?::uuid", Integer.class, n3)).isEqualTo(2);
        done(step(owner, n3, "FILED", today.minusDays(5), null));
        done(step(owner, n3, "RETURNED", today.minusDays(2), "Attachement non signé"));
        assertThat(JsonPath.<String>read(ok(get(owner, API + "/" + id + "/coming")), "$.bills[1].when.why")).contains("renvoyé");
        done(put(owner, expected, day(n3, today)));
        jdbc.update("update mkt_expected_date set expected_on = ? where decompte_id = ?::uuid and cancelled_at is null", java.sql.Date.valueOf(today.minusDays(3)), n3);
        String page = ok(get(owner, API + "/" + id + "/coming"));
        assertThat(JsonPath.<Object>read(page, "$.bills[1].when.date")).isNull();
        assertThat(JsonPath.<String>read(page, "$.bills[1].when.why")).contains("pas reçu");
        done(put(owner, expected, day(n3, null)));
        done(put(owner, expected, day(null, null)));
    }

    /** T149: « On nous doit » is the same money as « Argent attendu », of every market, with the late ones first. */
    @Test
    void owedToUs_oneListForAllTheMarkets() {
        String id = threeBills();
        String page = ok(get(owner, API + "/" + id + "/coming")), list = ok(get(owner, API + "/owed"));
        assertThat(num(list, "$.totalAmount")).isEqualByComparingTo(sum(page, "$.bills[*].amount").add(num(page, "$.retention.left")));
        assertThat(JsonPath.<List<String>>read(list, "$.items[*].label")).containsExactlyInAnyOrder("Décompte n°2", "Décompte n°3", "Retenue de garantie");
        done(put(owner, API + "/" + id + "/expected", day(bill(id, 2), today.plusDays(1))));
        jdbc.update("update mkt_expected_date set expected_on = ? where decompte_id = ?::uuid", java.sql.Date.valueOf(today.minusDays(3)), bill(id, 2));
        list = ok(get(owner, API + "/owed"));
        assertThat(JsonPath.<List<String>>read(list, "$.items[*].state")).containsExactly("LATE", "DATED", "UNDATED");
        assertThat(JsonPath.<String>read(list, "$.items[0].label")).isEqualTo("Décompte n°3");
        assertThat(JsonPath.<Integer>read(ok(get(owner, API + "/owed?kind=RETENTION&size=1")), "$.total")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(ok(get(owner, API + "/owed?q=rien")), "$.total")).isZero();
        assertThat(get(owner, API + "/owed/export").statusCode()).isEqualTo(200);
        assertThat(get(signIn(user("CHEF_CHANTIER", false)), API + "/owed").statusCode()).isEqualTo(403);
    }

    /** AA7: the same money is never twice in the weeks. */
    @Test
    void countedOnce() {
        String id = threeBills();
        BigDecimal n2 = num(ok(get(owner, API + "/" + id + "/coming")), "$.bills[0].amount");
        waiting("1000", today.plusDays(3));
        jdbc.update("insert into cash_forecast_item (org_id, direction, label, amount, due_date, project_id, created_by) values (?, 'IN', 'Client', 700, ?, ?, ?)", org,
                java.sql.Date.valueOf(today.plusDays(3)), site, gerant);
        String f = ok(get(owner, FORECAST));
        assertThat(sum(f, "$.plan.lines[?(@.source == 'CLIENT' || @.source == 'CIRCUIT')].in")).isEqualByComparingTo(n2);
        assertThat(JsonPath.<Integer>read(f, "$.plan.twice")).isEqualTo(1);
        receive("500", today.plusDays(2));                                                         // entered with a later date
        f = ok(get(owner, FORECAST));
        assertThat(sum(f, "$.plan.lines[?(@.source == 'CLIENT' || @.source == 'CIRCUIT' || @.source == 'DATED')].in")).isEqualByComparingTo(n2);
        String key = JsonPath.<List<String>>read(f, "$.plan.lines[?(@.source == 'CLIENT')].key").getFirst();
        assertThat(ok(post(owner, FORECAST + "/try", "[{\"key\":\"" + key + "\",\"week\":13}]"))).contains("movedFrom");
    }

    /** AA9: the retention that came back pays no bill, and the account of the client stays right. */
    @Test
    void theRetentionComesBack() {
        String id = threeBills();
        BigDecimal left = num(ok(get(owner, API + "/" + id)), "$.account.left");
        UUID money = receive("2000", today.minusDays(1));
        String mark = API + "/" + id + "/receipts/";
        done(put(owner, mark + money + "/retention", "{\"yes\":true}"));
        assertThat(num(ok(get(owner, API + "/" + id)), "$.account.left")).isEqualByComparingTo(left);
        assertThat(num(ok(get(owner, API + "/" + id + "/coming")), "$.retention.left")).isEqualByComparingTo("618");
        done(put(owner, mark + money + "/retention", "{\"yes\":false}"));
        assertThat(num(ok(get(owner, API + "/" + id)), "$.account.left")).isEqualByComparingTo(left.subtract(new BigDecimal("2000")));
        UUID big = receive("9999", today.minusDays(1));
        refused(put(owner, mark + big + "/retention", "{\"yes\":true}"), 409, "MKT_RETENTION_TOO_MUCH");
    }

    /** AA10. */
    @Test
    void cautions() {
        String id = market(), path = API + "/" + id + "/cautions";
        refused(post(owner, path, caution("100", "101", null, null)), 400, "MKT_CAUTION_BLOCKED");
        refused(post(owner, path, caution("100", "10", null, today.plusDays(1))), 400, "MKT_CAUTION_FUTURE");
        String c = JsonPath.read(ok(post(owner, path, caution("6000", "1500", null, null))), "$.id");
        assertThat(sum(ok(get(owner, FORECAST)), "$.plan.undated[?(@.label == 'Caution définitive : argent bloqué')].amount")).isEqualByComparingTo("1500");
        done(put(owner, API + "/cautions/" + c, caution("6000", "1500", null, today)));
        refused(put(owner, API + "/cautions/" + c, caution("6000", "1500", null, today)), 409, "MKT_CAUTION_CHANGED");
        assertThat(ok(get(owner, FORECAST))).doesNotContain("argent bloqué");
        done(delete(owner, API + "/cautions/" + c + "?version=1"));
        assertThat(JsonPath.<List<Object>>read(ok(get(owner, API + "/" + id + "/coming")), "$.cautions")).isEmpty();
    }

    /** AA11. */
    @Test
    void rights() {
        String id = threeBills(), n3 = bill(id, 2);
        String finance = signIn(user("FINANCE", false)), accountant = signIn(user("COMPTABLE_EXT", false));
        done(put(finance, API + "/" + id + "/expected", day(n3, today.plusDays(9))));
        assertThat(JsonPath.<List<String>>read(ok(get(finance, FORECAST)), "$.plan.lines[?(@.source == 'CLIENT')].label")).containsExactly("Décompte n°3", "Décompte n°2");
        assertThat(JsonPath.<Boolean>read(ok(get(accountant, API + "/" + id + "/coming")), "$.canSay")).isFalse();
        assertThat(put(accountant, API + "/" + id + "/expected", day(n3, today)).statusCode()).isEqualTo(403);
        String c = JsonPath.read(ok(post(owner, API + "/" + id + "/cautions", caution("10", "0", null, null))), "$.id");
        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        String other = signIn(user(null, true));
        assertThat(get(other, API + "/" + id + "/coming").statusCode()).isEqualTo(404);
        assertThat(put(other, API + "/" + id + "/expected", day(n3, today)).statusCode()).isEqualTo(404);
        assertThat(put(other, API + "/cautions/" + c, caution("10", "0", null, null)).statusCode()).isEqualTo(404);
        assertThat(JsonPath.<List<Object>>read(ok(get(other, FORECAST)), "$.plan.undated")).isEmpty();
    }

    // ── data ──

    /** n°1 (15 000 HT) paid in 60 days, n°2 (5 000 HT) filed 20 days ago, n°3 (2 000 HT) not filed. */
    private String threeBills() {
        String id = market();
        decompte(id, keys(id), today.minusDays(90), "600", "6");
        decompte(id, keys(id), today.minusDays(60), "250", "0");
        decompte(id, keys(id), today.minusDays(10), "100", "0");
        done(step(owner, bill(id, 0), "FILED", today.minusDays(80), null));
        done(step(owner, bill(id, 1), "FILED", today.minusDays(20), null));
        receive("2500", today.minusDays(100));
        receive(num(ok(get(owner, API + "/" + id)), "$.life.bills[1].amount").toPlainString(), today.minusDays(20));
        return id;
    }

    private static String day(String bill, LocalDate day) {
        return "{\"billId\":" + (bill == null ? null : "\"" + bill + "\"") + ",\"day\":" + (day == null ? null : "\"" + day + "\"") + ",\"note\":null}";
    }

    private static String caution(String amount, String blocked, LocalDate expected, LocalDate released) {
        return "{\"kind\":\"FINAL\",\"bank\":\"Banque X\",\"amount\":" + amount + ",\"blocked\":" + blocked + ",\"expectedOn\":" + (expected == null ? null : "\"" + expected + "\"")
                + ",\"releasedOn\":" + (released == null ? null : "\"" + released + "\"") + ",\"version\":0}";
    }

    /** A receipt of the client waiting for its visa. */
    private void waiting(String amount, LocalDate day) {
        UUID money = id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, to_pot_id, project_id, party_id, money_kind, label, status, created_by)
                values (?, 'IN', ?::numeric, ?, ?, ?, ?, 'REAL', 'Virement', 'DRAFT', ?) returning id
                """, org, amount, java.sql.Date.valueOf(day), bank, site, client, gerant);
        UUID template = id("insert into process_template (org_id, key, name) values (?, ?, 'Visa') returning id", org, "T-" + UUID.randomUUID());
        UUID instance = id("insert into process_instance (org_id, project_id, template_id, status, subject_type, subject_id, created_by) values (?, ?, ?, 'RUNNING', 'CASH_MOVEMENT', ?, ?) returning id",
                org, site, template, money, gerant);
        jdbc.update("update cash_movement set process_instance_id = ? where id = ?", instance, money);
    }

    private static BigDecimal sum(String json, String path) {
        return JsonPath.<List<Object>>read(json, path).stream().map(v -> new BigDecimal(v.toString())).reduce(BigDecimal.ZERO, BigDecimal::add);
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
