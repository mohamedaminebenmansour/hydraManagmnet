package tn.hydra.check;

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
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T38 S3 (docs/modules/check/spec.md DC7): the picture of « Deux preuves » when a month is closed, through the real server. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class CheckMonthTest {

    private static final String CHECK = "/api/checks/TWO_PERSONS";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();
    private final YearMonth last = YearMonth.now(ZoneId.of("Africa/Tunis")).minusMonths(1);

    private UUID org;
    private UUID gerant;
    private String owner;
    private String finance;

    /** 6 000 paid last month by one person: 1 000 above the limit, one open gap. */
    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        gerant = user(null, true);
        UUID site = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        UUID bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        UUID supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'FRN-1') returning id", org);
        pay(bank, site, supplier, last.atDay(5));
        pay(bank, site, supplier, LocalDate.now(ZoneId.of("Africa/Tunis")));                       // another month: never in this picture
        owner = signIn(gerant);
        finance = signIn(user("FINANCE", false));
    }

    @Test
    void anOpenGap_isAWarning_andThePictureNeverMoves() {
        String before = review();
        assertThat(JsonPath.<List<String>>read(before, "$.warnings[?(@.code == 'PROOFS_OPEN')].message")).singleElement().asString()
                .contains("1 écart(s) ouvert(s)").contains("1\u202f000,000 TND");
        assertThat(JsonPath.<List<Object>>read(before, "$.proofs")).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from check_month where org_id = ?", Integer.class, org)).isZero();

        ok(close(null));
        assertPicture(1, 0, "1000");
        accept();                                                                                  // settled after the close
        assertPicture(1, 0, "1000");
        assertThatThrownBy(() -> jdbc.update("update check_month set open = 0 where org_id = ?", org)).hasMessageContaining("CHECK_MONTH_LOCKED");
        assertThatThrownBy(() -> jdbc.update("delete from check_month where org_id = ?", org)).hasMessageContaining("CHECK_MONTH_LOCKED");
        assertThat(get(owner, "/api/periods/review/export?month=" + last).statusCode()).isEqualTo(200);

        // Opened again and closed again: a second picture, the first one stays.
        ok(post(owner, "/api/periods/reopen", "{\"month\":\"" + last + "\",\"reason\":\"Facture oubliée\"}"));
        ok(close(null));
        assertPicture(0, 1, "0");
        assertThat(jdbc.queryForObject("select count(*) from check_month where org_id = ? and code = 'TWO_PERSONS'", Integer.class, org)).isEqualTo(2);
    }

    @Test
    void aCompanyMayMakeAControlBlocking_andTheGerantGoesOnWithAReason() {
        String rule = "[{\"code\":\"TWO_PERSONS\",\"active\":true,\"limit\":5000,\"userId\":null";
        ok(write(owner, "/api/checks/settings", "PUT", rule + ",\"blocksMonth\":true}]"));
        ok(write(owner, "/api/checks/settings", "PUT", rule + "}]"));                                // an older screen does not say it: unchanged
        assertThat(JsonPath.<List<String>>read(review(), "$.blocks[*].code")).containsExactly("PROOFS_BLOCK");
        assertThat(JsonPath.<List<String>>read(review(), "$.warnings[*].code")).doesNotContain("PROOFS_OPEN");
        HttpResponse<String> refused = close(null);
        assertThat(refused.statusCode()).isEqualTo(409);
        assertThat(refused.body()).contains("PROOFS_BLOCK");
        ok(close("Vu avec le comptable"));
        assertPicture(1, 0, "1000");
    }

    @Test
    void anAcceptedGap_neitherWarnsNorBlocks() {
        accept();
        assertThat(JsonPath.<List<String>>read(review(), "$.warnings[*].code")).doesNotContain("PROOFS_OPEN");
        ok(close(null));
        assertPicture(0, 1, "0");
    }

    // ── data ──────────────────────────────────────────────────────────────────

    private void assertPicture(int open, int accepted, String gap) {
        List<Object> rows = JsonPath.read(review(), "$.proofs[?(@.code == 'TWO_PERSONS')]");
        String row = JsonPath.parse(rows.getFirst()).jsonString();
        assertThat(num(row, "$.lines")).isEqualByComparingTo("1");
        assertThat(num(row, "$.open")).isEqualByComparingTo(BigDecimal.valueOf(open));
        assertThat(num(row, "$.accepted")).isEqualByComparingTo(BigDecimal.valueOf(accepted));
        assertThat(num(row, "$.gap")).isEqualByComparingTo(gap);
    }

    private String review() { return ok(get(owner, "/api/periods/review?month=" + last)); }

    private HttpResponse<String> close(String force) {
        return post(owner, "/api/periods/close", "{\"month\":\"" + last + "\"" + (force == null ? "" : ",\"forceReason\":\"" + force + "\"") + "}");
    }

    /** By finance: the gérant made the payment. */
    private void accept() {
        String page = ok(get(finance, CHECK + "?period=ALL&status=GAP"));
        String key = JsonPath.<List<String>>read(page, "$.items[?(@.since == '" + last.atDay(5) + "')].key").getFirst();
        assertThat(post(finance, CHECK + "/decisions", "{\"key\":\"" + key + "\",\"gap\":1000,\"reason\":\"Vu sur la facture\"}").statusCode()).isEqualTo(204);
    }

    private void pay(UUID bank, UUID site, UUID party, LocalDate day) {
        id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, party_id, money_kind, label, status, created_by)
                values (?, 'OUT', 6000, ?, ?, ?, ?, 'REAL', 'Une seule personne', 'POSTED', ?) returning id
                """, org, day, bank, site, party, gerant);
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
