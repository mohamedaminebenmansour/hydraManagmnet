package tn.hydra.purchase.price;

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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T37 A9: the price a supplier already gave, through the real server. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class KnownPriceTest {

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
    void thePriceInForce_isTheLastOneBeforeTheDay() {
        order("40", "2026-01-10", "m3");
        order("45.500", "2026-02-10", "m3");
        order("60", "2026-03-10", "m3");
        order("7", "2026-02-12", "sac");                       // another unit is another price
        String on = ask(gerantSession, "&on=2026-02-20");
        assertThat(JsonPath.<List<Object>>read(on, "$")).hasSize(2);
        assertThat(JsonPath.<List<Number>>read(on, "$[?(@.uom == 'm3')].price").get(0).doubleValue()).isEqualTo(45.5);
        assertThat(JsonPath.<List<Boolean>>read(on, "$[?(@.uom == 'm3')].sameDay")).containsExactly(false);
        assertThat(number(ask(gerantSession, "&on=2026-03-10"), "$[0].price")).isEqualTo(60.0);
        assertThat(JsonPath.<Boolean>read(ask(gerantSession, "&on=2026-03-10"), "$[0].sameDay")).isTrue();
        assertThat(number(ask(gerantSession, "&on=2025-12-01"), "$[0].price")).isEqualTo(40.0);   // none before: the first after
    }

    @Test
    void anOrder_isNeverComparedWithItself_norADraft_norAnotherSupplier() {
        UUID mine = order("40", "2026-01-10", "m3");
        assertThat(JsonPath.<List<Object>>read(ask(gerantSession, "&except=" + mine), "$")).isEmpty();
        UUID other = order("99", "2026-01-11", "m3");
        assertThat(number(ask(gerantSession, "&on=2026-01-11&except=" + other), "$[0].price")).isEqualTo(40.0);
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'Fournisseur ST-2') returning id", org);
        assertThat(JsonPath.<List<Object>>read(ask(gerantSession, ""), "$")).isEmpty();
        UUID draft = id("insert into purchase_order (org_id, project_id, supplier_party_id, status, created_by) values (?, ?, ?, 'DRAFT', ?) returning id", org, site, supplier, gerant);
        jdbc.update("insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by) values (?, ?, ?, 1, 'm3', 12, ?)", org, draft, item, gerant);
        assertThat(JsonPath.<List<Object>>read(ask(gerantSession, ""), "$")).isEmpty();
    }

    @Test
    void theAnswer_followsTheRights_andTheCompany() {
        order("40", "2026-01-10", "m3");
        assertThat(get(signIn(user("HSE", false)), path("")).statusCode()).isEqualTo(403);
        UUID outside = user("CHEF_PROJET", false);
        jdbc.update("delete from project_member where user_id = ?", outside);
        assertThat(JsonPath.<List<Object>>read(ask(signIn(outside), ""), "$")).isEmpty();
        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        assertThat(JsonPath.<List<Object>>read(ask(signIn(user(null, true)), ""), "$")).isEmpty();
    }

    // ── data ──

    /** A confirmed order of one line. Returns the order. */
    private UUID order(String price, String day, String uom) {
        UUID order = id("insert into purchase_order (org_id, project_id, supplier_party_id, reference, ordered_at, status, created_by) values (?, ?, ?, 'DEV-1', ?::date, 'DRAFT', ?) returning id",
                org, site, supplier, day, gerant);
        jdbc.update("insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by) values (?, ?, ?, 20, ?, ?::numeric, ?)",
                org, order, item, uom, price, gerant);
        jdbc.update("update purchase_order set status = 'CONFIRMED' where id = ?", order);
        return order;
    }

    private String path(String more) { return "/api/purchase-orders/known-prices?supplierId=" + supplier + "&itemIds=" + item + more; }

    private String ask(String session, String more) { return ok(get(session, path(more))); }

    private static double number(String json, String path) { return JsonPath.<Number>read(json, path).doubleValue(); }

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
