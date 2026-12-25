package tn.hydra.cash.forecast;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T31 (docs/modules/cash/prevision-13-semaines.md, rules PV1 to PV10): the 13-week forecast. Through the real server, fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class ForecastTest {

    private static final String API = "/api/cash/insight/forecast";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;
    @Autowired private ForecastQuery forecast;
    @Autowired private AppUserRepository users;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();
    private final LocalDate today = LocalDate.now(ForecastQuery.TUNIS);

    private UUID org;
    private UUID gerant;
    private UUID site;
    private UUID bank;
    private UUID box;
    private UUID supplier;
    private String owner;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        gerant = user(null, true);
        site = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        box = id("insert into cash_pot (org_id, type, name) values (?, 'COMPANY', 'CS-1') returning id", org);
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'ST-1') returning id", org);
        owner = signIn(gerant);
    }

    /** The example of the spec (§3), on Monday 05/01/2026, to the millime. */
    @Test
    void theExampleOfTheSpec_weekByWeek() {
        LocalDate monday = LocalDate.of(2026, 1, 5);
        move("IN", "100000", null, bank, LocalDate.of(2026, 1, 1));
        invoice("FA-1", "30000", LocalDate.of(2025, 12, 20), LocalDate.of(2026, 1, 8));
        circuit("10000", LocalDate.of(2026, 1, 2));
        typed("OUT", "Salaires", "25000", LocalDate.of(2026, 1, 30), LocalDate.of(2026, 12, 31));
        typed("IN", "Décompte n°2", "60000", LocalDate.of(2026, 1, 20), null);

        ForecastQuery.Plan p = forecast.plan(users.findById(gerant).orElseThrow(), false, monday);
        assertThat(p.start()).isEqualByComparingTo("100000");
        assertThat(p.weeks().stream().map(w -> w.end().intValue()).toList())
                .containsExactly(60000, 60000, 120000, 95000, 95000, 95000, 95000, 70000, 70000, 70000, 70000, 70000, 45000);
        assertThat(p.weeks().get(12).from()).isEqualTo(LocalDate.of(2026, 3, 30));
        assertThat(p.low().amount()).isEqualByComparingTo("45000");
        assertThat(p.low().week()).isEqualTo(13);
        assertThat(p.low().weekOut()).isEqualByComparingTo("8846.154");
        assertThat(p.low().state()).isEqualTo("OK");                                              // no minimum: 45 000 above 0
        assertThat(p.lines().stream().filter(l -> "CIRCUIT".equals(l.source())).findFirst().orElseThrow().late()).isTrue();   // PV4
        assertThat(p.lines().stream().filter(l -> "CIRCUIT".equals(l.source())).findFirst().orElseThrow().week()).isEqualTo(1);
        // Default calendar (PV5): 15/01, 28/01, 28/02, 25/03, 28/03, each without amount, counted 0.
        assertThat(p.lines().stream().filter(l -> "TAX".equals(l.source())).map(ForecastQuery.Line::date).toList()).containsExactly(
                LocalDate.of(2026, 1, 15), LocalDate.of(2026, 1, 28), LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 25), LocalDate.of(2026, 3, 28));
        assertThat(p.taxesWithoutAmount()).isEqualTo(5);
        assertThat(ForecastWords.sentence(p)).contains("5 échéances fiscales sans montant, comptées 0 : à saisir.");

        minimum("30000");
        assertThat(state(monday)).isEqualTo("OK");                                                // 15 000 above, more than a week of exits
        minimum("40000");
        assertThat(state(monday)).isEqualTo("NEAR");                                              // 5 000 above
        minimum("50000");
        assertThat(state(monday)).isEqualTo("BELOW");
        assertThat(ForecastWords.low(forecast.plan(users.findById(gerant).orElseThrow(), false, monday).low()))
                .isEqualTo("Point bas prévu : 45\u00a0000,000 TND la semaine du 30/03/2026, sous le minimum des comptes (50\u00a0000,000 TND).");
        assertThat(forecast.plan(users.findById(gerant).orElseThrow(), true, monday).low()).isNull();   // a box to count first: no start (PV2)
    }

    /** PV11: the example of §3, with the invoice of 30 000 tried in week 3. The real forecast stays as it was. */
    @Test
    void anotherDate_isTried_andNothingIsKept() {
        LocalDate monday = LocalDate.of(2026, 1, 5);
        move("IN", "100000", null, bank, LocalDate.of(2026, 1, 1));
        invoice("FA-1", "30000", LocalDate.of(2025, 12, 20), LocalDate.of(2026, 1, 8));
        circuit("10000", LocalDate.of(2026, 1, 2));
        typed("OUT", "Salaires", "25000", LocalDate.of(2026, 1, 30), LocalDate.of(2026, 12, 31));
        typed("IN", "Décompte n°2", "60000", LocalDate.of(2026, 1, 20), null);
        ForecastQuery.Plan real = forecast.plan(users.findById(gerant).orElseThrow(), false, monday);

        ForecastQuery.Plan p = ForecastTrial.apply(real, List.of(new ForecastTrial.Move(key(real, "Facture FA-1"), 3), new ForecastTrial.Move(key(real, "Paiement"), 2)));
        assertThat(p.weeks().stream().map(w -> w.end().intValue()).toList())
                .containsExactly(100000, 90000, 120000, 95000, 95000, 95000, 95000, 70000, 70000, 70000, 70000, 70000, 45000);   // the end does not change
        ForecastQuery.Line invoice = p.lines().stream().filter(l -> "Facture FA-1".equals(l.label())).findFirst().orElseThrow();
        assertThat(invoice.date()).isEqualTo(LocalDate.of(2026, 1, 19));
        assertThat(invoice.movedFrom()).isEqualTo(LocalDate.of(2026, 1, 8));
        assertThat(real.late()).isEqualTo(1);
        assertThat(p.late()).isZero();                                                            // the late payment is tried in week 2
        assertThat(ForecastTrial.apply(real, List.of(new ForecastTrial.Move(key(real, "Paiement"), 1)))).isEqualTo(real);      // its own week: nothing moves
        assertThat(ForecastTrial.apply(real, List.of(new ForecastTrial.Move(key(real, "Décompte n°2"), 13))).low().amount()).isEqualByComparingTo("10000");
        assertThat(real.lines().stream().filter(l -> "Salaires".equals(l.label()) || "TAX".equals(l.source()))).noneMatch(ForecastQuery.Line::movable);
        assertThatThrownBy(() -> ForecastTrial.apply(real, List.of(new ForecastTrial.Move(key(real, "Salaires"), 9)))).hasMessageContaining("fixe");

        // Through the server: a read right is enough, nothing is written, the real forecast does not move.
        invoice("FA-2", "8000", today.minusDays(3), today);
        String before = ok(get(owner, API));
        String mine = JsonPath.<List<String>>read(before, "$.plan.lines[?(@.label == 'Facture FA-2')].key").getFirst();
        String tried = ok(post(owner, API + "/try", "[{\"key\":\"" + mine + "\",\"week\":5}]"));
        assertThat(JsonPath.<List<Integer>>read(tried, "$.plan.lines[?(@.label == 'Facture FA-2')].week")).containsExactly(5);
        assertThat(ok(get(owner, API))).isEqualTo(before);
        assertThat(post(owner, API + "/try", "[{\"key\":\"" + mine + "\",\"week\":14}]").statusCode()).isEqualTo(409);
        assertThat(post(owner, API + "/try", "[{\"key\":\"FACTURE:x\",\"week\":2}]").statusCode()).isEqualTo(409);
        assertThat(post(signIn(user("CHEF_PROJET", false)), API + "/try", "[]").statusCode()).isEqualTo(403);
        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        assertThat(post(signIn(user(null, true)), API + "/try", "[{\"key\":\"" + mine + "\",\"week\":5}]").statusCode()).isEqualTo(409);   // another company
    }

    private static String key(ForecastQuery.Plan p, String label) {
        return p.lines().stream().filter(l -> label.equals(l.label())).findFirst().orElseThrow().key();
    }

    @Test
    void taxDates_lastDayOfShortMonths_andTheCompanyCalendar() {
        List<TaxCalendar.Tax> one = List.of(new TaxCalendar.Tax("T", List.of(2, 4), 31, new BigDecimal("1200"), true));
        assertThat(TaxCalendar.dates(one, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 30)).stream().map(TaxCalendar.Due::date).toList())
                .containsExactly(LocalDate.of(2026, 2, 28), LocalDate.of(2026, 4, 30));
        assertThat(ForecastQuery.week(LocalDate.of(2026, 1, 11), LocalDate.of(2026, 1, 7), LocalDate.of(2026, 1, 5))).isEqualTo(1);   // Sunday: still week 1
        assertThat(ForecastQuery.week(LocalDate.of(2026, 1, 12), LocalDate.of(2026, 1, 7), LocalDate.of(2026, 1, 5))).isEqualTo(2);

        assertThat(JsonPath.<Boolean>read(ok(get(owner, API + "/taxes")), "$.defaults")).isTrue();
        assertThat(put(owner, API + "/taxes", "[{\"label\":\"TVA\",\"months\":[1],\"day\":32,\"amount\":null,\"active\":true}]").statusCode()).isEqualTo(400);
        LocalDate soon = today.plusDays(3), later = today.plusDays(10);
        String saved = ok(put(owner, API + "/taxes", "[" + tax("Déclaration mensuelle", soon, "4500") + "," + tax("CNSS", later, null) + "]"));
        assertThat(JsonPath.<Boolean>read(saved, "$.defaults")).isFalse();
        String f = ok(get(owner, API));
        assertThat(JsonPath.<List<Number>>read(f, "$.plan.lines[?(@.source == 'TAX' && @.label == 'Déclaration mensuelle')].out").getFirst().intValue()).isEqualTo(4500);
        // A13 (PV9): within 7 days only, with its amount.
        String state = ok(get(owner, "/api/cash/insight/accounts"));
        assertThat(JsonPath.<List<String>>read(state, "$.alerts[?(@.code == 'TAX_DUE')].name")).containsExactly("Déclaration mensuelle");
        assertThat(JsonPath.<List<Number>>read(state, "$.alerts[?(@.code == 'TAX_DUE')].amount").getFirst().intValue()).isEqualTo(4500);
        ok(put(owner, API + "/taxes", "[]"));                                                    // back to the defaults
        assertThat(JsonPath.<Boolean>read(ok(get(owner, API + "/taxes")), "$.defaults")).isTrue();
    }

    @Test
    void theRealReplacesThePlanned_andTransfersCountNothing() {
        move("IN", "50000", null, bank, today.minusDays(5));
        invoice("FA-SANS", "8000", today.minusDays(40), null);                                    // no due date: +30 days, passed → week 1
        UUID cancelled = invoice("FA-ANNULEE", "9999", today, today.plusDays(3));
        jdbc.update("update facture set status = 'CANCELLED' where id = ?", cancelled);
        move("OUT", "7000", bank, null, today.plusDays(9));                                       // a post-dated cheque: a line, not the start
        move("TRANSFER", "2000", bank, box, today.plusDays(4));                                   // between two accounts: nothing

        String f = ok(get(owner, API));
        assertThat(new BigDecimal(JsonPath.<Number>read(f, "$.plan.start").toString())).isEqualByComparingTo("50000");
        assertThat(JsonPath.<List<String>>read(f, "$.plan.lines[*].label")).doesNotContain("Facture FA-ANNULEE");
        List<Boolean> assumed = JsonPath.read(f, "$.plan.lines[?(@.label == 'Facture FA-SANS')].assumed");
        assertThat(assumed).containsExactly(true);
        assertThat(JsonPath.<List<Integer>>read(f, "$.plan.lines[?(@.label == 'Facture FA-SANS')].week")).containsExactly(1);
        assertThat(JsonPath.<List<Number>>read(f, "$.plan.lines[?(@.source == 'DATED')].out").stream().map(Number::intValue).toList()).containsExactly(7000);
        assertThat(JsonPath.<List<String>>read(f, "$.sentence")).contains("1 montant à payer sans échéance : date supposée à 30 jours.",
                "Aucune entrée d'argent prévue : ajoutez l'argent attendu des clients.");
        assertThat(get(owner, API + "/export").statusCode()).isEqualTo(200);
    }

    @Test
    void aForecastUnderTheMinimum_isARedAlert_untilMoneyIsExpected() {
        move("IN", "20000", null, bank, today.minusDays(1));
        invoice("FA-1", "15000", today.minusDays(5), today.plusDays(8));
        minimum("10000");                                                                         // point bas 5 000 < 10 000
        String state = ok(get(owner, "/api/cash/insight/accounts"));
        assertThat(JsonPath.<List<Number>>read(state, "$.alerts[?(@.code == 'FORECAST_LOW')].amount").getFirst().intValue()).isEqualTo(-5000);
        assertThat(JsonPath.<List<String>>read(ok(get(owner, "/api/home")), "$.alerts[*].code")).contains("FORECAST_LOW");
        String board = ok(get(owner, "/api/cash/insight/dashboard"));
        assertThat(JsonPath.<String>read(board, "$.low.state")).isEqualTo("BELOW");
        assertThat(JsonPath.<List<Object>>read(board, "$.weeks")).hasSize(13);
        byte[] pdf = get(owner, "/api/cash/insight/dashboard/monday.pdf").body().getBytes(StandardCharsets.ISO_8859_1);
        assertThat(new String(pdf, StandardCharsets.ISO_8859_1)).contains("/Count 1");               // still one page

        assertThat(post(owner, API + "/items", item("IN", "Décompte", "30000", today.minusDays(1), null)).statusCode()).isEqualTo(400);   // past
        String added = ok(post(owner, API + "/items", item("IN", "Décompte", "30000", today, null)));
        assertThat(JsonPath.<List<String>>read(ok(get(owner, "/api/cash/insight/accounts")), "$.alerts[*].code")).doesNotContain("FORECAST_LOW");
        String id = JsonPath.read(added, "$.id");
        assertThat(put(owner, API + "/items/" + id, item("IN", "Décompte", "1000", today, 5)).statusCode()).isEqualTo(409);       // stale version
        ok(put(owner, API + "/items/" + id, item("IN", "Décompte n°2", "30000", today, 0)));
        assertThat(delete(owner, API + "/items/" + id + "?version=1").statusCode()).isEqualTo(204);
        assertThat(JsonPath.<List<String>>read(ok(get(owner, "/api/cash/insight/accounts")), "$.alerts[*].code")).contains("FORECAST_LOW");
    }

    @Test
    void eachPerson_readsOnlyWhatTheirRightsAllow() {
        String lead = signIn(user("CHEF_PROJET", false));
        assertThat(get(lead, API).statusCode()).isEqualTo(403);
        assertThat(post(lead, API + "/items", item("IN", "X", "10", today, null)).statusCode()).isEqualTo(403);
        assertThat(put(lead, API + "/taxes", "[]").statusCode()).isEqualTo(403);

        typed("IN", "Décompte", "60000", today.plusDays(2), null);
        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        String stranger = signIn(user(null, true));
        assertThat(JsonPath.<List<Object>>read(ok(get(stranger, API)), "$.plan.lines[?(@.source == 'TYPED')]")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(ok(get(stranger, API)), "$.items")).isEmpty();
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private String state(LocalDate monday) {
        return forecast.plan(users.findById(gerant).orElseThrow(), false, monday).low().state();
    }

    private void minimum(String amount) {
        jdbc.update("delete from money_alert_setting where org_id = ? and code = 'LOW'", org);
        jdbc.update("insert into money_alert_setting (org_id, code, pot_id, threshold, created_by) values (?, 'LOW', ?, ?::numeric, ?)", org, bank, amount, gerant);
    }

    private void move(String type, String amount, UUID from, UUID to, LocalDate day) {
        id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, to_pot_id, project_id, money_kind, label, status, created_by)
                values (?, ?, ?::numeric, ?, ?, ?, ?, ?, 'Essai', 'POSTED', ?) returning id
                """, org, type, amount, Date.valueOf(day), from, to, site, "TRANSFER".equals(type) ? "INTERNAL" : "REAL", gerant);
    }

    private UUID invoice(String reference, String total, LocalDate date, LocalDate due) {
        return id("""
                insert into facture (org_id, project_id, supplier_party_id, reference, invoice_date, due_date, amount_ht, amount_ttc, status, created_by)
                values (?, ?, ?, ?, ?, ?, ?::numeric, ?::numeric, 'VALIDATED', ?) returning id
                """, org, site, supplier, reference, Date.valueOf(date), due == null ? null : Date.valueOf(due), total, total, gerant);
    }

    /** A payment waiting for its visa: a draft in a running circuit. */
    private void circuit(String amount, LocalDate day) {
        UUID payment = id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, money_kind, label, status, created_by)
                values (?, 'OUT', ?::numeric, ?, ?, ?, 'REAL', 'Paiement', 'DRAFT', ?) returning id
                """, org, amount, Date.valueOf(day), bank, site, gerant);
        UUID template = id("insert into process_template (org_id, key, name) values (?, ?, 'Visa') returning id", org, "T-" + UUID.randomUUID());
        UUID instance = id("""
                insert into process_instance (org_id, project_id, template_id, status, subject_type, subject_id, created_by)
                values (?, ?, ?, 'RUNNING', 'CASH_MOVEMENT', ?, ?) returning id
                """, org, site, template, payment, gerant);
        jdbc.update("update cash_movement set process_instance_id = ? where id = ?", instance, payment);
    }

    private void typed(String direction, String label, String amount, LocalDate due, LocalDate until) {
        jdbc.update("""
                insert into cash_forecast_item (org_id, direction, label, amount, due_date, repeat_until, created_by) values (?, ?, ?, ?::numeric, ?, ?, ?)
                """, org, direction, label, amount, Date.valueOf(due), until == null ? null : Date.valueOf(until), gerant);
    }

    private static String item(String direction, String label, String amount, LocalDate due, Integer version) {
        return "{\"direction\":\"" + direction + "\",\"label\":\"" + label + "\",\"amount\":" + amount + ",\"dueDate\":\"" + due
                + "\",\"repeatUntil\":null,\"projectId\":null,\"note\":null,\"version\":" + version + "}";
    }

    private static String tax(String label, LocalDate d, String amount) {
        return "{\"label\":\"" + label + "\",\"months\":[" + d.getMonthValue() + "],\"day\":" + d.getDayOfMonth() + ",\"amount\":" + amount + ",\"active\":true}";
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
