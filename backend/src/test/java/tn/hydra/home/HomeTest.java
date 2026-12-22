package tn.hydra.home;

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
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T19 (D155): the home page through the real server. The rule under test: a line is there for who may do the work, its number is
 * the total of the list it opens, and it leaves when the work is done. Fake data only.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class HomeTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();
    private final LocalDate today = LocalDate.now();

    private UUID org;
    private UUID gerant;
    private UUID site;
    private UUID otherSite;
    private UUID bank;
    private UUID box;
    private UUID supplier;
    private UUID depot;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        gerant = user(null, true);
        site = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        otherSite = id("insert into project (org_id, name, created_by) values (?, 'PRJ-B', ?) returning id", org, gerant);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        box = id("insert into cash_pot (org_id, type, project_id, name) values (?, 'PROJECT', ?, 'Caisse PRJ-A') returning id", org, site);
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'ST-1') returning id", org);
        depot = id("insert into stock_location (org_id, type, name, created_by) values (?, 'CENTRAL', 'Dépôt', ?) returning id", org, gerant);
    }

    @Test
    void signedOut_isRefused() {
        assertThat(send(HttpRequest.newBuilder(uri("/api/home")).GET()).statusCode()).isEqualTo(401);
    }

    @Test
    void eachNumber_isTheTotalOfTheListTheLineOpens() {
        invoice("VALIDATED", today.minusDays(10));
        invoice("VALIDATED", today.minusDays(2));
        invoice("VALIDATED", today.plusDays(3));
        invoice("VALIDATED", today.plusDays(40));
        invoice("DRAFT", null);
        bankLine(today.minusDays(120), 1);
        bankLine(today.minusDays(4), 2);
        UUID finance = user("FINANCE", false);
        ticket(finance, "OPEN", today.minusDays(1));
        ticket(finance, "CLOSED", today.minusDays(1));
        String s = signIn(finance);
        Map<String, List<Integer>> lines = lines(s);

        assertThat(lines.get("INVOICE_LATE")).containsExactly(2, 2);
        assertThat(lines.get("INVOICE_WEEK")).containsExactly(1, 0);
        assertThat(lines.get("BANK")).containsExactly(2, 1);
        assertThat(lines).doesNotContainKey("BANK_LINE");       // one line for the bank, not two
        assertThat(lines.get("INVOICE_DRAFT")).containsExactly(1, 0);
        assertThat(lines.get("MY_TICKETS")).containsExactly(1, 1);

        assertThat(total(s, "/api/payables?due=LATE")).isEqualTo(2);
        assertThat(total(s, "/api/payables?due=WEEK")).isEqualTo(1);
        assertThat(total(s, "/api/bank/lines")).isEqualTo(2);
        assertThat(total(s, "/api/factures?status=DRAFT")).isEqualTo(1);
        assertThat(total(s, "/api/tickets/search?mine=true&status=ACTIVE")).isEqualTo(1);

        // Late work first, whatever its kind.
        List<Integer> late = JsonPath.read(get(s, "/api/home").body(), "$.lines[*].late");
        assertThat(late.stream().map(n -> n == 0).toList()).isSorted();
        // To pay within 7 days, the late ones included: 3 invoices of 119.
        assertThat(JsonPath.<Number>read(get(s, "/api/home").body(), "$.money.toPay").doubleValue()).isEqualTo(357.0);
    }

    @Test
    void whoHasNoRight_getsNoLine_noMoney_butTheirChantiers() {
        invoice("VALIDATED", today.minusDays(10));
        bankLine(today.minusDays(120), 1);
        String body = get(signIn("HSE"), "/api/home").body();
        assertThat(JsonPath.<List<Object>>read(body, "$.lines")).isEmpty();
        assertThat(JsonPath.<Object>read(body, "$.money")).isNull();
        assertThat(JsonPath.<List<String>>read(body, "$.sites[*].name")).containsExactly("PRJ-A");
        // Reading invoices and the bank is not paying and explaining them.
        assertThat(lines(signIn("COMPTABLE_EXT"))).isEmpty();
    }

    @Test
    void aDelivery_isExpectedUntilEverythingIsReceived_onMyChantierOnly() {
        UUID order = order(site, today.minusDays(1));
        order(site, today.plusDays(5));
        order(otherSite, today.minusDays(1));
        String chef = signIn("CHEF_CHANTIER");
        assertThat(lines(chef).get("DELIVERY")).containsExactly(1, 1);
        assertThat(target(chef, "DELIVERY")).isEqualTo(order.toString());
        String buyer = signIn("ACHAT");
        assertThat(lines(buyer).get("DELIVERY")).containsExactly(2, 2);
        assertThat(total(buyer, "/api/purchase-orders/search?toReceive=true")).isEqualTo(2);

        receive(order, 3);
        assertThat(lines(chef)).containsKey("DELIVERY");        // 3 of 5: still waiting
        receive(order, 2);
        assertThat(lines(chef)).doesNotContainKey("DELIVERY");  // all there, although the order is not closed
        assertThat(total(buyer, "/api/purchase-orders/search?toReceive=true")).isEqualTo(1);
    }

    /** T37 A8: the number of the line is the number of rows of « À valoriser », for who may write a price. */
    @Test
    void aDeliveryWithoutPrice_isSaidToTheBuyer_untilItHasOne() {
        UUID order = order(site, today);
        receive(order, 2);
        String buyer = signIn("ACHAT");
        assertThat(lines(buyer)).doesNotContainKey("TO_PRICE");        // the order has a price
        jdbc.update("update bon_livraison_line set bc_line_id = null where org_id = ?", org);
        assertThat(lines(buyer).get("TO_PRICE")).containsExactly(1, 0);
        assertThat(total(buyer, "/api/purchase-orders/to-price?status=NO_PRICE")).isEqualTo(1);
        assertThat(lines(signIn("FINANCE"))).doesNotContainKey("TO_PRICE");   // reads the list, may not write a price
        jdbc.update("update bon_livraison_line set unit_price = 12 where org_id = ?", org);
        assertThat(lines(buyer)).doesNotContainKey("TO_PRICE");
    }

    @Test
    void aRefusedRequest_comesBackToItsAuthorOnly_andLeavesWhenItIsRedone() {
        UUID finance = user("FINANCE", false);
        UUID buyer = user("ACHAT", false);
        UUID payment = payment(finance);
        refused("CASH_MOVEMENT", payment, finance);
        UUID order = id("""
                insert into purchase_order (org_id, project_id, supplier_party_id, reference, status, created_by)
                values (?, ?, ?, 'DEV-9', 'DRAFT', ?) returning id
                """, org, site, supplier, buyer);
        refused("PURCHASE_ORDER", order, buyer);

        String author = signIn(finance);
        assertThat(target(author, "CASH_TO_FIX")).isEqualTo(payment.toString());
        assertThat(lines(author)).doesNotContainKey("ORDER_TO_FIX");
        assertThat(JsonPath.<Number>read(get(author, "/api/my-actions/count").body(), "$.todo").intValue()).isEqualTo(1); // the bell agrees
        assertThat(total(author, "/api/my-actions?type=CASH_TO_FIX")).isEqualTo(1);
        assertThat(target(signIn(buyer), "ORDER_TO_FIX")).isEqualTo(order.toString());
        assertThat(lines(signIn(user("FINANCE", false)))).doesNotContainKey("CASH_TO_FIX");
        assertThat(lines(signIn(gerant))).doesNotContainKeys("CASH_TO_FIX", "ORDER_TO_FIX");

        payment(finance);                                       // « Soumettre à nouveau » makes a new payment
        assertThat(lines(author)).doesNotContainKey("CASH_TO_FIX");
        jdbc.update("update purchase_order set status = 'CANCELLED' where id = ?", order);
        assertThat(lines(signIn(buyer))).doesNotContainKey("ORDER_TO_FIX");
    }

    @Test
    void aBoxToCountFirst_hidesTheTotal_fromItsHolderOnly() {
        posted(box, 500, today);
        posted(bank, 900, today);
        UUID holder = user("CHEF_PROJET", false);
        String s = signIn(holder);
        assertThat(JsonPath.<Number>read(get(s, "/api/home").body(), "$.money.boxes").doubleValue()).isEqualTo(500.0);
        assertThat(JsonPath.<Object>read(get(s, "/api/home").body(), "$.money.banks")).isNull();       // no BANK_READ

        jdbc.update("update cash_pot set holder_id = ?, count_every_days = 7, count_since = now() - interval '30 days' where id = ?", holder, box);
        String body = get(s, "/api/home").body();
        assertThat(JsonPath.<Object>read(body, "$.money.boxes")).isNull();
        assertThat(JsonPath.<Boolean>read(body, "$.money.countFirst")).isTrue();
        assertThat(lines(s)).containsKey("CASH_COUNT");

        String owner = get(signIn(gerant), "/api/home").body();
        assertThat(JsonPath.<Number>read(owner, "$.money.boxes").doubleValue()).isEqualTo(500.0);
        assertThat(JsonPath.<Number>read(owner, "$.money.banks").doubleValue()).isEqualTo(900.0);
    }

    @Test
    void lastMonth_isToClose_whenMoneyMoved_untilItIsClosed() {
        String direction = signIn("DIRECTION");
        assertThat(lines(direction)).doesNotContainKey("MONTH");
        YearMonth last = YearMonth.now().minusMonths(1);
        posted(bank, 100, last.atDay(10));
        assertThat(target(direction, "MONTH")).isEqualTo(last.toString());
        jdbc.update("insert into period_close (org_id, month, closed_by) values (?, ?, ?)", org, last.atDay(1), gerant);
        assertThat(lines(direction)).doesNotContainKey("MONTH");
    }

    @Test
    void anotherCompany_seesNothingOfThis() {
        invoice("VALIDATED", today.minusDays(10));
        order(site, today.minusDays(1));
        posted(bank, 900, today);
        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        String body = get(signIn(user(null, true)), "/api/home").body();
        assertThat(JsonPath.<List<Object>>read(body, "$.lines")).isEmpty();
        assertThat(JsonPath.<Object>read(body, "$.money.banks")).isNull();
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private void invoice(String status, LocalDate due) {
        id("""
                insert into facture (org_id, project_id, supplier_party_id, reference, invoice_date, due_date, amount_ht, amount_ttc, status, created_by)
                values (?, ?, ?, ?, current_date - 30, ?, 100, 119, ?, ?) returning id
                """, org, site, supplier, "FA-" + UUID.randomUUID(), due, status, gerant);
    }

    private void bankLine(LocalDate day, int no) {
        UUID statement = id("""
                insert into bank_statement (org_id, pot_id, file_name, file_sha256, imported_by)
                values (?, ?, 'releve.xlsx', ?, ?) returning id
                """, org, bank, (UUID.randomUUID() + "" + UUID.randomUUID()).replace("-", ""), gerant);
        id("""
                insert into bank_line (org_id, pot_id, statement_id, line_no, op_date, label, amount, line_key)
                values (?, ?, ?, ?, ?, 'FRAIS', -5, ?) returning id
                """, org, bank, statement, no, day, UUID.randomUUID().toString());
    }

    private void ticket(UUID assignee, String status, LocalDate due) {
        id("""
                insert into ticket (org_id, title, status, priority, project_id, assigned_to, due_at, created_by, type)
                values (?, 'Fuite', ?, 'MEDIUM', ?, ?, ?, ?, 'PROBLEME') returning id
                """, org, status, site, assignee, due, gerant);
    }

    private UUID order(UUID project, LocalDate expected) {
        UUID po = id("""
                insert into purchase_order (org_id, project_id, supplier_party_id, reference, status, expected_at, created_by)
                values (?, ?, ?, 'DEV-1', 'DRAFT', ?, ?) returning id
                """, org, project, supplier, expected, gerant);
        UUID item = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, ?, 'Tube', 'ML', ?) returning id",
                org, "T" + UUID.randomUUID().toString().substring(0, 8), gerant);
        jdbc.update("""
                insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by)
                values (?, ?, ?, 5, 'ML', 10, ?)
                """, org, po, item, gerant);
        jdbc.update("update purchase_order set status = 'CONFIRMED' where id = ?", po);
        return po;
    }

    private void receive(UUID order, int quantity) {
        UUID bl = id("""
                insert into bon_livraison (org_id, project_id, bc_id, supplier_party_id, status, received_at, location_id, created_by)
                values (?, ?, ?, ?, 'POSTED', now(), ?, ?) returning id
                """, org, site, order, supplier, depot, gerant);
        jdbc.update("""
                insert into bon_livraison_line (org_id, bon_livraison_id, bc_line_id, item_id, qty_received, uom, created_by)
                select org_id, ?, id, item_id, ?, uom, created_by from purchase_order_line where purchase_order_id = ?
                """, bl, quantity, order);
    }

    private UUID payment(UUID author) {
        return id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, party_id, status, created_by)
                values (?, 'OUT', 10, 'TND', current_date, ?, ?, ?, 'DRAFT', ?) returning id
                """, org, bank, site, supplier, author);
    }

    private void posted(UUID pot, int amount, LocalDate day) {
        id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, created_by)
                values (?, 'IN', ?, 'TND', ?, ?, 'POSTED', ?) returning id
                """, org, amount, day, pot, gerant);
    }

    private void refused(String type, UUID subject, UUID author) {
        UUID template = id("insert into process_template (org_id, key, name) values (?, ?, 'Visa') returning id", org, "T-" + UUID.randomUUID());
        id("""
                insert into process_instance (org_id, project_id, template_id, status, subject_type, subject_id, created_by)
                values (?, ?, ?, 'REJECTED', ?, ?, ?) returning id
                """, org, site, template, type, subject, author);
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

    private UUID id(String sql, Object... args) {
        return jdbc.queryForObject(sql, UUID.class, args);
    }

    // ── server ──────────────────────────────────────────────────────────────────────────────────────────────────

    /** code → [count, late], in the order of the page. */
    private Map<String, List<Integer>> lines(String session) {
        HttpResponse<String> r = get(session, "/api/home");
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        List<Map<String, Object>> rows = JsonPath.read(r.body(), "$.lines");
        Map<String, List<Integer>> out = new LinkedHashMap<>();
        for (Map<String, Object> l : rows) {
            out.put((String) l.get("code"), new ArrayList<>(List.of(((Number) l.get("count")).intValue(), ((Number) l.get("late")).intValue())));
        }
        return out;
    }

    private String target(String session, String code) {
        List<String> found = JsonPath.read(get(session, "/api/home").body(), "$.lines[?(@.code == '" + code + "')].target");
        assertThat(found).as(code).hasSize(1);
        return found.getFirst();
    }

    private int total(String session, String path) {
        HttpResponse<String> r = get(session, path);
        assertThat(r.statusCode()).as(path + " " + r.body()).isEqualTo(200);
        return JsonPath.<Number>read(r.body(), "$.total").intValue();
    }

    private String signIn(String role) { return signIn(user(role, false)); }

    /** Signs in and gives the session cookie. */
    private String signIn(UUID user) {
        String csrf = UUID.randomUUID().toString();
        HttpResponse<String> r = send(HttpRequest.newBuilder(uri("/api/auth/login")).header("Content-Type", "application/json")
                .header("X-XSRF-TOKEN", csrf).header("Cookie", "XSRF-TOKEN=" + csrf)
                .POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"" + email(user) + "\",\"password\":\"" + secret + "\"}")));
        assertThat(r.statusCode()).as("login " + r.body()).isEqualTo(200);
        return r.headers().allValues("set-cookie").stream().filter(c -> !c.startsWith("XSRF-TOKEN="))
                .map(c -> c.substring(0, c.indexOf(';'))).findFirst().orElseThrow();
    }

    private HttpResponse<String> get(String session, String path) {
        return send(HttpRequest.newBuilder(uri(path)).header("Cookie", session).GET());
    }

    private HttpResponse<String> send(HttpRequest.Builder request) {
        try {
            return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private URI uri(String path) { return URI.create("http://127.0.0.1:" + port + path); }

    private static String email(UUID user) { return user + "@hydra.test"; }
}
