package tn.hydra.market;

import com.jayway.jsonpath.JsonPath;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** T86 (docs/modules/market/spec.md, MK11): a new bordereau version never changes work already billed. Through the real server, fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class MarketVersionTest {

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

    /** The fault of 22/12/2026: one space more in the name and the net became −10 056,500. The old work stays, and it is said. */
    @Test
    void aRenamedArticle_keepsItsBilledWork() {
        String id = billed("600", "2");
        version(2, "Pose PEHD DN 110", 20, 1000);
        String page = ok(get(owner, API + "/" + id));
        assertThat(JsonPath.<List<String>>read(page, "$.lines[*].designation")).containsExactly("Pose PEHD DN 110", "Regard", "Pose PEHD DN110");
        assertThat(JsonPath.<List<Boolean>>read(page, "$.lines[*].gone")).containsExactly(false, false, true);
        assertThat(num(page, "$.lines[2].done")).isEqualByComparingTo("600");
        assertThat(num(page, "$.lines[2].doneAmount")).isEqualByComparingTo("12000");
        assertThat(num(page, "$.account.marketHt")).isEqualByComparingTo("25000");
        assertThat(JsonPath.<List<String>>read(page, "$.checks[*].code")).containsExactly("ARTICLE_GONE");
        assertThat(JsonPath.<Integer>read(ok(get(owner, API)), "$.rows[0].toCheck")).isEqualTo(1);

        String preview = ok(post(owner, API + "/" + id + "/decomptes/preview", lines(id, "100", "0")));
        assertThat(num(preview, "$.figures.periodHt")).isEqualByComparingTo("2000");
        assertThat(num(preview, "$.figures.net")).isEqualByComparingTo("1811.300");
        assertThat(JsonPath.<List<String>>read(preview, "$.warnings")).hasSize(1).first().asString()
                .contains("Pose PEHD DN110").contains("600 ML").contains("n'est plus dans le bordereau");
    }

    /** The new price counts for the work of the period; the 600 already billed keep theirs, and it is said. */
    @Test
    void aNewPrice_countsForWhatFollows() {
        String id = billed("600", "2");
        version(2, "Pose PEHD DN110", 25, 1000);
        String page = ok(get(owner, API + "/" + id));
        assertThat(num(page, "$.lines[0].doneAmount")).isEqualByComparingTo("12000");
        assertThat(JsonPath.<List<String>>read(page, "$.checks[*].code")).containsExactly("PRICE_CHANGED");
        assertThat(JsonPath.<Integer>read(ok(get(owner, API)), "$.rows[0].toCheck")).isZero();

        String preview = ok(post(owner, API + "/" + id + "/decomptes/preview", lines(id, "100", "0")));
        assertThat(num(preview, "$.figures.worksHt")).isEqualByComparingTo("15500");
        assertThat(num(preview, "$.figures.periodHt")).isEqualByComparingTo("2500");
        assertThat(num(preview, "$.lines[0].periodAmount")).isEqualByComparingTo("2500");
        assertThat(JsonPath.<List<String>>read(preview, "$.warnings")).hasSize(1).first().asString().contains("20,000").contains("25,000");

        // Issued, then a third one that takes back 150: the latest work first, 100 at 25 and 50 at 20.
        decompte(id, keys(id), today.minusDays(5), "100", "0");
        String back = ok(post(owner, API + "/" + id + "/decomptes/preview", lines(id, "-150", "0")));
        assertThat(num(back, "$.figures.periodHt")).isEqualByComparingTo("-3500");
        assertThat(num(back, "$.figures.worksHt")).isEqualByComparingTo("12000");
    }

    /** The Excel of an old décompte keeps its names, quantities and prices; one row per price, and the rows add up to line A. */
    @Test
    void theExcelOfEachDecompte_addsUpToItsLineA() throws Exception {
        String id = billed("600", "2");
        version(2, "Pose PEHD DN110", 25, 1200);
        decompte(id, keys(id), today.minusDays(5), "100", "0");
        version(3, "Pose tube DN110", 30, 1300);
        String page = ok(get(owner, API + "/" + id));
        assertThat(num(page, "$.account.worksHt")).isEqualByComparingTo("15500");
        assertThat(rows(JsonPath.read(page, "$.decomptes[0].id"))).containsExactly(
                "Pose PEHD DN110|1000.0|20.0|0.0|600.0|600.0|12000.0", "Regard|10.0|500.0|0.0|2.0|2.0|1000.0");
        assertThat(rows(JsonPath.read(page, "$.decomptes[1].id"))).containsExactly(
                "Pose PEHD DN110|1200.0|20.0|600.0|0.0|600.0|12000.0", "Pose PEHD DN110|1200.0|25.0|0.0|100.0|100.0|2500.0", "Regard|10.0|500.0|2.0|0.0|2.0|1000.0");
    }

    /** A bordereau activated while a draft is open: the draft is issued at the prices of the day it is issued, and keeps an article that left. */
    @Test
    void aDraftOpenDuringTheChange() {
        String id = billed("600", "2");
        String draft = JsonPath.read(ok(post(owner, API + "/" + id + "/decomptes", dec(keys(id), today, "100", "0"))), "$.id");
        version(2, "Pose PEHD DN110", 25, 1000);
        ok(post(owner, API + "/decomptes/" + draft + "/issue", "{\"version\":0}"));
        String page = ok(get(owner, API + "/" + id));
        assertThat(num(page, "$.decomptes[1].figures.periodHt")).isEqualByComparingTo("2500");
        assertThat(num(page, "$.lines[0].doneAmount")).isEqualByComparingTo("14500");

        String second = JsonPath.read(ok(post(owner, API + "/" + id + "/decomptes", dec(keys(id), today, "0", "1"))), "$.id");
        version(3, "Pose tube DN110", 25, 1000);
        ok(post(owner, API + "/decomptes/" + second + "/issue", "{\"version\":0}"));
        assertThat(num(ok(get(owner, API + "/" + id)), "$.account.worksHt")).isEqualByComparingTo("16000");
    }

    /** A starting position corrected after a new version: only what the person types changes, not the price of the old work. */
    @Test
    void theStartingPosition_keepsItsPrice() {
        String id = market();
        assertThat(put(owner, API + "/" + id + "/opening", opening(keys(id), "0", null)).statusCode()).isEqualTo(204);
        version(2, "Pose PEHD DN110", 25, 1000);
        String version = JsonPath.<Object>read(ok(get(owner, API + "/" + id)), "$.opening.version").toString();
        assertThat(put(owner, API + "/" + id + "/opening", opening(keys(id), "50", version)).statusCode()).isEqualTo(204);
        String page = ok(get(owner, API + "/" + id));
        assertThat(num(page, "$.account.worksHt")).isEqualByComparingTo("12000");
        assertThat(num(page, "$.lines[0].doneAmount")).isEqualByComparingTo("12000");
    }

    // ── data ──

    private String billed(String metres, String chambers) {
        String id = market();
        decompte(id, keys(id), today.minusDays(10), metres, chambers);
        return id;
    }

    private List<String> keys(String id) {
        return JsonPath.read(ok(get(owner, API + "/" + id)), "$.lines[*].key");
    }

    private String lines(String id, String metres, String chambers) {
        return qty(keys(id), metres, chambers);
    }

    private void version(int number, String name, int price, int quantity) {
        jdbc.update("update bordereau_version set status = 'ARCHIVED' where project_id = ?", site);
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, ?, 'Avenant', 'ACTIVE') returning id", org, site, number);
        jdbc.update("""
                insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price)
                values (?, ?, '1', 1, ?, 'ML', ?, ?), (?, ?, '2', 2, 'Regard', 'U', 10, 500)
                """, org, v, name, quantity, price, org, v);
    }

    private String opening(List<String> keys, String received, String version) {
        return "{\"asOf\":\"" + today.minusDays(20) + "\",\"number\":3,\"received\":" + received + ",\"reason\":\"Relevé du client\",\"version\":" + version
                + ",\"lines\":[{\"key\":\"" + keys.get(0) + "\",\"quantity\":600}]}";
    }

    /** Designation, market quantity, price, before, period, cumul, amount. */
    private List<String> rows(String decompteId) throws Exception {
        HttpResponse<byte[]> r = http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + API + "/decomptes/" + decompteId + "/excel"))
                .header("Cookie", owner).build(), HttpResponse.BodyHandlers.ofByteArray());
        List<String> out = new ArrayList<>();
        try (Workbook w = WorkbookFactory.create(new ByteArrayInputStream(r.body()))) {
            for (Row row : w.getSheetAt(0)) {
                if (row.getRowNum() == 0) continue;
                out.add(row.getCell(1).getStringCellValue() + "|" + IntStream.rangeClosed(3, 8).mapToObj(i -> String.valueOf(row.getCell(i).getNumericCellValue()))
                        .collect(Collectors.joining("|")));
            }
        }
        return out;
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
