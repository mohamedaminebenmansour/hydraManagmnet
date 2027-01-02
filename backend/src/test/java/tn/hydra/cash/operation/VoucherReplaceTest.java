package tn.hydra.cash.operation;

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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * T37 A6 (D178, docs/modules/cash/bon-remplace.md): a corrected bon names the one it replaces, with the reason already
 * written. Through the real server. Fake data only.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class VoucherReplaceTest {

    private static final String API = "/api/cash/operations";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();
    private final LocalDate today = LocalDate.now();

    private UUID org;
    private UUID gerant;
    private UUID finance;
    private UUID site;
    private UUID bank;
    private UUID box;
    private UUID supplier;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        gerant = user(null, true);
        site = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        finance = user("FINANCE", false);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        box = id("insert into cash_pot (org_id, type, project_id, name) values (?, 'PROJECT', ?, 'Caisse PRJ-A') returning id", org, site);
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'Fournisseur ST-1') returning id", org);
        id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, created_by)
                values (?, 'IN', 50000, 'TND', current_date, ?, 'POSTED', ?) returning id
                """, org, bank, gerant);
    }

    @Test
    void aRefusedRequest_sentAgain_namesTheOldBon_withTheWordsOfTheRefusal() {
        String s = signIn(finance);
        UUID first = uuid(ok(post(s, API, payment("300"))));
        String old = number(s, first);
        ok(post(signIn(gerant), visa(first) + "/reject", "{\"comment\":\"Le devis dit 250\"}"));
        // What was refused stays what was asked.
        assertThatThrownBy(() -> jdbc.update("update cash_movement set amount = 1 where id = ?", first)).hasMessageContaining("HYDRA:VOUCHER_AMOUNT");

        UUID second = uuid(ok(post(s, API, payment("250").replace("\"send\":true", "\"send\":true,\"replaces\":\"" + first + "\""))));
        String card = card(s, second);
        assertThat(JsonPath.<String>read(card, "$.links.replaces.number")).isEqualTo(old);
        assertThat(JsonPath.<Number>read(card, "$.links.replaces.amount").doubleValue()).isEqualTo(300);
        assertThat(JsonPath.<Number>read(card, "$.links.replaces.difference").doubleValue()).isEqualTo(-50);
        assertThat(JsonPath.<String>read(card, "$.links.replaces.reason")).isEqualTo("Le devis dit 250");
        assertThat(JsonPath.<String>read(card(s, first), "$.links.replacedBy.number")).isEqualTo(number(s, second));
        assertThat(JsonPath.<String>read(card(s, first), "$.links.cancelledFor")).isNull();
    }

    @Test
    void aReversedPayment_isDoneAgainOnce_andALivingOneNever() {
        String s = signIn(finance);
        UUID paid = uuid(ok(post(s, API, payment("300"))));
        assertThat(post(s, API, redo(paid, "350")).body()).contains("VOUCHER_ALIVE");
        String boss = signIn(gerant);
        for (int i = 0; i < 5 && !"POSTED".equals(status(paid)); i++) ok(post(boss, visa(paid) + "/complete", "{\"comment\":\"ok\"}"));
        assertThat(post(s, API, redo(paid, "350")).body()).contains("VOUCHER_ALIVE");

        ok(post(boss, "/api/cash/movements/" + paid + "/reverse", "{\"reason\":\"La banque a payé 350\"}"));
        assertThat(JsonPath.<String>read(card(s, paid), "$.links.cancelledFor")).isEqualTo("La banque a payé 350");
        UUID again = uuid(ok(post(s, API, redo(paid, "350"))));
        assertThat(JsonPath.<Number>read(card(s, again), "$.links.replaces.difference").doubleValue()).isEqualTo(50);
        assertThat(JsonPath.<String>read(card(s, again), "$.links.replaces.reason")).isEqualTo("La banque a payé 350");
        assertThat(JsonPath.<List<String>>read(ok(get(s, "/api/cash/vouchers?tab=ALL")), "$.items[*].replaces")).contains(number(s, paid));

        assertThat(post(s, API, redo(paid, "350")).body()).contains("VOUCHER_REPLACED");
        assertThatThrownBy(() -> jdbc.update("update payment_voucher set replace_reason = 'autre' where movement_id = ?", again))
                .hasMessageContaining("HYDRA:VOUCHER_LOCKED");
    }

    @Test
    void anotherCompany_cannotReplaceOurBon() {
        String s = signIn(finance);
        UUID ours = uuid(ok(post(s, API, payment("300"))));
        ok(post(signIn(gerant), visa(ours) + "/reject", "{\"comment\":\"non\"}"));
        company();
        assertThat(post(signIn(gerant), API, redo(ours, "300")).statusCode()).isEqualTo(404);
    }

    /** T459 BR9: a ticket of a relevé has no bon; reversed, it is done again once, and its photo follows. */
    @Test
    void aReversedTicket_isDoneAgainOnce_withItsPhoto() {
        String s = signIn(finance);
        UUID folder = id("insert into doc_folder (project_id, name) values (?, 'Tickets') returning id", site);
        UUID photo = id("insert into document (org_id, folder_id, title, doc_type, created_by) values (?, ?, 'ticket.jpg', 'PHOTO', ?) returning id", org, folder, finance);
        UUID ticket = id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, document_id, status, created_by, number)
                values (?, 'OUT', 48, 'TND', current_date, ?, ?, ?, 'POSTED', ?, 'CP-1') returning id
                """, org, bank, site, photo, finance);
        assertThat(post(s, API, redo(ticket, "84")).body()).contains("VOUCHER_ALIVE");
        assertThat(post(s, "/api/cash/movements/" + ticket + "/reverse", "{\"reason\":\"Le ticket dit 84\"}").statusCode()).isEqualTo(403);

        ok(post(signIn(gerant), "/api/cash/movements/" + ticket + "/reverse", "{\"reason\":\"Le ticket dit 84\"}"));
        UUID again = uuid(ok(post(s, API, redo(ticket, "84"))));
        assertThat(jdbc.queryForObject("select document_id from cash_movement where id = ?", UUID.class, again)).isEqualTo(photo);
        assertThat(JsonPath.<Number>read(card(s, again), "$.links.replaces.difference").doubleValue()).isEqualTo(36);
        assertThat(JsonPath.<String>read(card(s, again), "$.links.replaces.reason")).isEqualTo("Le ticket dit 84");
        assertThat(post(s, API, redo(ticket, "84")).body()).contains("VOUCHER_REPLACED");
    }

    private String redo(UUID old, String amount) { return payment(amount).replace("\"send\":true", "\"send\":true,\"redoes\":\"" + old + "\""); }

    private String payment(String amount) { return payment(UUID.randomUUID(), amount, null); }

    private String card(String session, UUID movement) { return ok(get(session, "/api/cash/vouchers/" + movement)); }

    private String number(String session, UUID movement) { return JsonPath.read(card(session, movement), "$.number"); }

    private String visa(UUID movement) {
        return jdbc.queryForObject("""
                select '/api/processes/' || i.id || '/steps/' || s.id from process_instance i
                  join process_step_instance s on s.instance_id = i.id and s.status = 'PENDING' where i.subject_id = ? order by s.step_order limit 1
                """, String.class, movement);
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private String payment(UUID key, String amount, UUID invoice) {
        return "{\"key\":\"" + key + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":" + amount + ",\"date\":\"" + today + "\",\"fromPotId\":\"" + bank
                + "\",\"projectId\":\"" + site + "\",\"partyId\":\"" + supplier + "\",\"factureId\":" + (invoice == null ? "null" : "\"" + invoice + "\"")
                + ",\"label\":null,\"paymentMode\":\"CHEQUE\",\"paymentRef\":\"0001\",\"noInvoiceReason\":\"Avance\"}";
    }

    private String status(UUID movement) {
        return jdbc.queryForObject("select status from cash_movement where id = ?", String.class, movement);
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

    // ── server ──────────────────────────────────────────────────────────────────────────────────────────────────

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
