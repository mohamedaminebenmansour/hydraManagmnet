package tn.hydra.purchase;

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

/** « Modifier » a draft order: all or nothing, through the real server. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class DraftOrderTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();

    private UUID org;
    private UUID gerant;
    private UUID site;
    private UUID supplier;
    private UUID item;
    private String gerantSession;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A') on conflict do nothing", org);
        gerant = user(null, true);
        site = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'Fournisseur ST-1') returning id", org);
        item = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, ?, 'Sable', 'm3', ?) returning id",
                org, "S" + UUID.randomUUID().toString().substring(0, 8), gerant);
        gerantSession = signIn(gerant);
    }

    @Test
    void theWholeDraft_isSavedAtOnce() {
        String o = create();
        String id = JsonPath.read(o, "$.id"), first = JsonPath.read(o, "$.lines[0].id");
        UUID gravel = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'G1', 'Gravier', 'm3', ?) returning id", org, gerant);
        String saved = ok(save(gerantSession, id, version(id), "DEV-2", line(first, item, "25", "41.500") + "," + line(null, gravel, "4", null)));
        assertThat(JsonPath.<String>read(saved, "$.reference")).isEqualTo("DEV-2");
        assertThat(JsonPath.<String>read(saved, "$.status")).isEqualTo("DRAFT");
        assertThat(JsonPath.<List<Object>>read(saved, "$.lines")).hasSize(2);
        assertThat(qty(id, item)).isEqualByComparingTo("25");
        assertThat(jdbc.queryForObject("select unit_price from purchase_order_line where purchase_order_id = ?::uuid and item_id = ?", BigDecimal.class, id, item)).isEqualByComparingTo("41.5");
        assertThat(count(id, second)).as("the line that is no longer in the list").isZero();

        // A price taken away is really taken away.
        String line = jdbc.queryForObject("select id::text from purchase_order_line where purchase_order_id = ?::uuid and item_id = ?", String.class, id, item);
        ok(save(gerantSession, id, version(id), "DEV-2", line(line, item, "25", null)));
        assertThat(jdbc.queryForObject("select unit_price from purchase_order_line where purchase_order_id = ?::uuid", BigDecimal.class, id)).isNull();
    }

    @Test
    void oneWrongLine_changesNothing_andAnOldReadingIsRefused() {
        String id = JsonPath.read(create(), "$.id"), seen = version(id);
        assertThat(save(gerantSession, id, seen, "DEV-9", line(null, item, "5", "1") + "," + line(null, UUID.randomUUID(), "5", "1")).statusCode()).isEqualTo(404);
        assertThat(jdbc.queryForObject("select reference from purchase_order where id = ?::uuid", String.class, id)).isEqualTo("DEV-1");
        assertThat(qty(id, item)).isEqualByComparingTo("20");
        assertThat(save(gerantSession, id, seen, "DEV-9", "").statusCode()).isEqualTo(400);

        ok(save(gerantSession, id, seen, "DEV-2", line(null, item, "5", "1")));
        HttpResponse<String> late = save(gerantSession, id, seen, "DEV-3", line(null, item, "6", "1"));
        assertThat(late.statusCode()).isEqualTo(409);
        assertThat(late.body()).contains("BC_CHANGED");
        assertThat(qty(id, item)).isEqualByComparingTo("5");
    }

    @Test
    void aConfirmedOrder_aReader_andAnotherCompany_areRefused() {
        String id = JsonPath.read(create(), "$.id"), seen = version(id), lines = line(null, item, "5", "1");
        assertThat(save(signIn(user("HSE", false)), id, seen, "X", lines).statusCode()).isEqualTo(403);
        ok(post(gerantSession, "/api/purchase-orders/" + id + "/confirm", "{}"));
        assertThat(save(gerantSession, id, version(id), "X", lines).body()).contains("BC_NOT_DRAFT");
        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        assertThat(save(signIn(user(null, true)), id, seen, "X", lines).statusCode()).isEqualTo(404);
    }

    // ── data ──

    private UUID second;

    /** A draft of two lines: 20 m3 of sand at 40, 3 bags without a price. */
    private String create() {
        second = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'C1', 'Ciment', 'sac', ?) returning id", org, gerant);
        return ok(post(gerantSession, "/api/purchase-orders", "{\"projectId\":\"" + site + "\",\"supplierPartyId\":\"" + supplier + "\",\"reference\":\"DEV-1\",\"orderedAt\":\"" + LocalDate.now()
                + "\",\"lines\":[{\"itemId\":\"" + item + "\",\"qtyOrdered\":20,\"uom\":\"m3\",\"unitPrice\":40},{\"itemId\":\"" + second + "\",\"qtyOrdered\":3,\"uom\":\"sac\"}]}"));
    }

    private static String line(String id, UUID item, String qty, String price) {
        return "{\"id\":" + (id == null ? "null" : "\"" + id + "\"") + ",\"itemId\":\"" + item + "\",\"qtyOrdered\":" + qty + ",\"uom\":\"m3\",\"unitPrice\":" + price + "}";
    }

    private String version(String id) { return JsonPath.read(ok(get(gerantSession, "/api/purchase-orders/" + id)), "$.updatedAt"); }

    private HttpResponse<String> save(String session, String id, String seen, String reference, String lines) {
        String csrf = UUID.randomUUID().toString();
        return send(HttpRequest.newBuilder(uri("/api/purchase-orders/" + id + "/draft")).header("Content-Type", "application/json").header("X-XSRF-TOKEN", csrf)
                .header("Cookie", "XSRF-TOKEN=" + csrf + "; " + session).PUT(HttpRequest.BodyPublishers.ofString("{\"updatedAt\":\"" + seen + "\",\"reference\":\"" + reference
                        + "\",\"supplierPartyId\":\"" + supplier + "\",\"orderedAt\":\"" + LocalDate.now() + "\",\"lines\":[" + lines + "]}")));
    }

    private BigDecimal qty(String order, UUID of) {
        return jdbc.queryForObject("select sum(qty_ordered) from purchase_order_line where purchase_order_id = ?::uuid and item_id = ?", BigDecimal.class, order, of);
    }

    private int count(String order, UUID of) {
        return jdbc.queryForObject("select count(*) from purchase_order_line where purchase_order_id = ?::uuid and item_id = ?", Integer.class, order, of);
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

    // ── server ──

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
