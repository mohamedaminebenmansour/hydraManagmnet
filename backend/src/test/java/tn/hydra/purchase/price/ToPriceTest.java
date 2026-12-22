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

/** T37 A8: deliveries without a price, through the real server. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class ToPriceTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private static final String LIST = "/api/purchase-orders/to-price";

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();

    private UUID org;
    private UUID gerant;
    private UUID site;
    private UUID supplier;
    private UUID item;
    private UUID depot;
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
        depot = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt', ?) returning id", org, site, gerant);
        gerantSession = signIn(gerant);
    }

    @Test
    void aDeliveryWithoutPrice_isListed_thenPriced_andSaysHowMuchIsToCome() {
        UUID line = deliver(null, 8);
        String list = ok(get(gerantSession, LIST));
        assertThat(JsonPath.<Number>read(list, "$.noPrice").intValue()).isEqualTo(1);
        assertThat(JsonPath.<String>read(list, "$.items[0].state")).isEqualTo("NO_PRICE");
        assertThat(number(list, "$.items[0].quantity")).isEqualTo(8.0);

        assertThat(put(gerantSession, line, "-1").statusCode()).isEqualTo(400);
        assertThat(put(gerantSession, line, "1.2345").statusCode()).isEqualTo(400);
        assertThat(put(gerantSession, line, "45.500").statusCode()).isEqualTo(204);
        list = ok(get(gerantSession, LIST + "?status=PRICED"));
        assertThat(number(list, "$.pricedValue")).isEqualTo(364.0);
        assertThat(number(list, "$.items[0].value")).isEqualTo(364.0);
        assertThat(jdbc.queryForObject("select count(*) from event_log where entity_id = ? and action = 'PURCHASE_DELIVERY_PRICED'", Integer.class, line)).isEqualTo(1);

        assertThat(put(gerantSession, line, "null").statusCode()).isEqualTo(204);
        assertThat(JsonPath.<Number>read(ok(get(gerantSession, LIST)), "$.noPrice").intValue()).isEqualTo(1);
        assertThat(put(gerantSession, line, "0").statusCode()).isEqualTo(204);
        assertThat(JsonPath.<Number>read(ok(get(gerantSession, LIST)), "$.total").intValue()).isZero();   // free of charge
    }

    @Test
    void anOrderedPrice_isNotHere_butIsShownAsTheLastKnownPrice() {
        UUID priced = order("40");
        UUID covered = deliver(priced, 5);
        UUID line = deliver(null, 3);
        String list = ok(get(gerantSession, LIST));
        assertThat(JsonPath.<List<String>>read(list, "$.items[*].lineId")).containsExactly(line.toString());
        assertThat(number(list, "$.items[0].knownPrice")).isEqualTo(40.0);
        assertThat(put(gerantSession, covered, "10").statusCode()).isEqualTo(404);
    }

    /** D183: the same rule as the order form. A delivery of last month is not worth the price of today. */
    @Test
    void theKnownPrice_isTheOneInForceOnTheDayOfTheDelivery_asOnTheOrderForm() {
        order("40", 40);
        order("55", 0);
        UUID old = deliver(null, 3);
        jdbc.update("update bon_livraison set received_at = now() - interval '20 days' where id = (select bon_livraison_id from bon_livraison_line where id = ?)", old);
        UUID recent = deliver(null, 2);
        String list = ok(get(gerantSession, LIST));
        assertThat(price(list, old)).isEqualTo(40.0);
        assertThat(price(list, recent)).isEqualTo(55.0);
        String form = "/api/purchase-orders/known-prices?supplierId=" + supplier + "&itemIds=" + item + "&on=";
        assertThat(number(ok(get(gerantSession, form + java.time.LocalDate.now().minusDays(20))), "$[0].price")).isEqualTo(40.0);
        assertThat(number(ok(get(gerantSession, form + java.time.LocalDate.now())), "$[0].price")).isEqualTo(55.0);
    }

    private static double price(String list, UUID line) {
        return JsonPath.<List<Number>>read(list, "$.items[?(@.lineId == '" + line + "')].knownPrice").getFirst().doubleValue();
    }

    @Test
    void anInvoice_coversTheOldestDeliveriesFirst() {
        UUID orderLine = order(null);
        UUID first = deliver(orderLine, 5);
        jdbc.update("update bon_livraison set received_at = now() - interval '2 days' where id = (select bon_livraison_id from bon_livraison_line where id = ?)", first);
        UUID second = deliver(orderLine, 5);
        invoice(orderLine, null, 7);
        String list = ok(get(gerantSession, LIST));
        assertThat(JsonPath.<List<String>>read(list, "$.items[*].lineId")).containsExactly(second.toString());
        assertThat(number(list, "$.items[0].quantity")).isEqualTo(3.0);

        UUID direct = deliver(null, 4);
        invoice(null, direct, 4);
        assertThat(JsonPath.<Number>read(ok(get(gerantSession, LIST)), "$.total").intValue()).isEqualTo(1);
    }

    @Test
    void theList_followsTheRights_andTheCompany() {
        UUID line = deliver(null, 8);
        assertThat(get(signIn(user("HSE", false)), LIST).statusCode()).isEqualTo(403);
        assertThat(get(gerantSession, LIST + "?status=X").statusCode()).isEqualTo(400);
        assertThat(get(gerantSession, LIST + "/export").statusCode()).isEqualTo(200);

        // Someone who may read orders, but is not a member of this chantier.
        UUID outside = user("CHEF_PROJET", false);
        jdbc.update("delete from project_member where user_id = ?", outside);
        String out = signIn(outside);
        assertThat(JsonPath.<Number>read(ok(get(out, LIST)), "$.total").intValue()).isZero();
        assertThat(put(out, line, "5").statusCode()).isIn(403, 404);

        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        String other = signIn(user(null, true));
        assertThat(JsonPath.<Number>read(ok(get(other, LIST)), "$.total").intValue()).isZero();
        assertThat(put(other, line, "5").statusCode()).isEqualTo(404);
    }

    // ── data ──

    /** An order of 20 m3, confirmed; null = without price. Returns its line. */
    private UUID order(String price) { return order(price, 0); }

    private UUID order(String price, int daysAgo) {
        UUID order = id("insert into purchase_order (org_id, project_id, supplier_party_id, reference, ordered_at, status, created_by) values (?, ?, ?, 'DEV-1', current_date - ?, 'DRAFT', ?) returning id",
                org, site, supplier, daysAgo, gerant);
        UUID line = id("""
                insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by)
                values (?, ?, ?, 20, 'm3', ?::numeric, ?) returning id
                """, org, order, item, price, gerant);
        jdbc.update("update purchase_order set status = 'CONFIRMED' where id = ?", order);
        return line;
    }

    private UUID deliver(UUID orderLine, int quantity) {
        UUID bl = id("""
                insert into bon_livraison (org_id, project_id, bc_id, supplier_party_id, status, reference, received_at, location_id, created_by)
                values (?, ?, (select purchase_order_id from purchase_order_line where id = ?), ?, 'POSTED', 'BL-1', now(), ?, ?) returning id
                """, org, site, orderLine, supplier, depot, gerant);
        return id("""
                insert into bon_livraison_line (org_id, bon_livraison_id, bc_line_id, item_id, qty_received, uom, created_by)
                values (?, ?, ?, ?, ?, 'm3', ?) returning id
                """, org, bl, orderLine, item, quantity, gerant);
    }

    private void invoice(UUID orderLine, UUID deliveryLine, int quantity) {
        UUID f = id("""
                insert into facture (org_id, project_id, supplier_party_id, reference, status, amount_ht, amount_tva, amount_ttc, created_by)
                values (?, ?, ?, ?, 'DRAFT', 100, 0, 100, ?) returning id
                """, org, site, supplier, "FA-" + UUID.randomUUID(), gerant);
        jdbc.update("insert into facture_line (org_id, facture_id, bc_line_id, bl_line_id, item_id, description, qty, uom, created_by) values (?, ?, ?, ?, ?, 'Sable', ?, 'm3', ?)",
                org, f, orderLine, deliveryLine, item, quantity, gerant);
        jdbc.update("update facture set status = 'VALIDATED' where id = ?", f);
    }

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

    private HttpResponse<String> put(String session, UUID line, String price) {
        String csrf = UUID.randomUUID().toString();
        return send(HttpRequest.newBuilder(uri(LIST + "/" + line)).header("Content-Type", "application/json").header("X-XSRF-TOKEN", csrf)
                .header("Cookie", "XSRF-TOKEN=" + csrf + "; " + session).PUT(HttpRequest.BodyPublishers.ofString("{\"unitPrice\":" + price + "}")));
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
