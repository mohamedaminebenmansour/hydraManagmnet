package tn.hydra.cash.alert;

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
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T29 (D159, rules AL1 to AL7): the state of the accounts and the alerts. Through the real server, fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class MoneyAlertTest {

    private static final String API = "/api/cash/insight";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();
    private final LocalDate today = LocalDate.now(AlertQuery.TUNIS);

    private UUID org;
    private UUID gerant;
    private UUID siteA;
    private UUID bank;
    private UUID box;
    private UUID supplier;
    private String owner;

    /** The example of the spec: 12 000 in HYDRA, 11 500 at the bank, a cheque of 800 not seen, a bank line of -300 not explained. */
    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A') on conflict do nothing", org);
        gerant = user(null, true);
        siteA = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        box = id("insert into cash_pot (org_id, type, project_id, name) values (?, 'PROJECT', ?, 'Caisse PRJ-A') returning id", org, siteA);
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'ST-1') returning id", org);

        UUID seen = move("IN", "12800", null, bank, 20);
        move("OUT", "800", bank, null, 12);
        UUID statement = id("""
                insert into bank_statement (org_id, pot_id, file_name, file_sha256, first_date, last_date, closing_balance, imported_by)
                values (?, ?, 'releve.xlsx', ?, ?, ?, 11500, ?) returning id
                """, org, bank, (UUID.randomUUID() + "" + UUID.randomUUID()).replace("-", ""), day(30), day(10), gerant);
        line(statement, 1, "12800", 20, seen);
        line(statement, 2, "-300", 15, null);
        owner = signIn(gerant);
    }

    @Test
    void theGapWithTheBank_isCutInThree_andOnlyTheRestIsAnAlert() {
        String s = state(owner);
        assertThat(number(s, "$.accounts[0].gap.total")).isEqualByComparingTo("500");
        assertThat(number(s, "$.accounts[0].gap.unseen")).isEqualByComparingTo("-800");
        assertThat(number(s, "$.accounts[0].gap.lines")).isEqualByComparingTo("300");
        assertThat(number(s, "$.accounts[0].gap.rest")).isEqualByComparingTo("1000");
        assertThat(JsonPath.<List<String>>read(s, "$.alerts[*].code")).containsExactly("GAP", "UNSEEN");
        assertThat(number(s, "$.alerts[0].amount")).isEqualByComparingTo("1000");
        assertThat(number(s, "$.alerts[1].amount")).isEqualByComparingTo("-800");
        assertThat(JsonPath.<String>read(s, "$.alerts[0].who")).isEqualTo("Le gérant");      // nobody else reconciles the bank

        // The action opens the list that shows the same operations.
        String upTo = JsonPath.read(s, "$.alerts[1].upTo");
        assertThat(JsonPath.<Number>read(ok(get(owner, "/api/bank/unseen?potId=" + bank + "&to=" + upTo)), "$.total").intValue()).isEqualTo(1);

        // Repaired = gone: the payment of 1 000 that was missing is entered.
        UUID found = move("OUT", "1000", bank, null, 11);
        line(jdbc.queryForObject("select id from bank_statement where org_id = ?", UUID.class, org), 3, "-1000", 11, found);
        assertThat(codes(owner)).containsExactly("UNSEEN");
        assertThat(get(owner, API + "/accounts/export").statusCode()).isEqualTo(200);
    }

    @Test
    void aBox_belowZero_notCounted_andWithoutPaper() {
        move("IN", "50", null, box, 9);
        move("OUT", "60", box, null, 9);
        String s = state(owner);
        assertThat(JsonPath.<List<String>>read(s, "$.alerts[?(@.name == 'Caisse PRJ-A')].code")).containsExactly("NEGATIVE", "NOT_COUNTED", "NO_PAPER");
        assertThat(JsonPath.<List<Number>>read(s, "$.alerts[?(@.code == 'NO_PAPER')].operations").getFirst().intValue()).isEqualTo(2);
        String upTo = JsonPath.<List<String>>read(s, "$.alerts[?(@.code == 'NO_PAPER')].upTo").getFirst();
        assertThat(JsonPath.<Number>read(ok(get(owner, API + "/lines?todo=paper&potId=" + box + "&to=" + upTo)), "$.total").intValue()).isEqualTo(2);
        assertThat(get(owner, API + "/lines?todo=other").statusCode()).isEqualTo(400);
    }

    @Test
    void anAdvanceThatDoesNotComeBack() {
        advance("OUT", "500", 60);
        advance("OUT", "200", 10);
        advance("IN", "500", 5);                                                             // pays the oldest one
        assertThat(codes(owner)).doesNotContain("ADVANCE");
        advance("OUT", "100", 45);
        String s = state(owner);
        assertThat(JsonPath.<List<Number>>read(s, "$.alerts[?(@.code == 'ADVANCE')].amount").getFirst().intValue()).isEqualTo(300);
        assertThat(JsonPath.<List<String>>read(s, "$.alerts[?(@.code == 'ADVANCE')].since")).containsExactly(today.minusDays(45).toString());
    }

    @Test
    void theCompanyChangesItsLimits_andAPersonWhoCannotSeeIsRefused() {
        UUID finance = user("FINANCE", false);
        UUID chef = member("CHEF_PROJET", siteA);
        assertThat(JsonPath.<String>read(state(owner), "$.alerts[0].who")).isEqualTo("MO-A");
        assertThat(rules(owner, "GAP", true, null, chef, null).statusCode()).isEqualTo(400);
        assertThat(rules(owner, "UNSEEN", true, "0", null, null).statusCode()).isEqualTo(400);
        assertThat(rules(signIn(finance), "UNSEEN", true, "5", null, null).statusCode()).isEqualTo(403);

        ok(rules(owner, "UNSEEN", true, "60", finance, "20000"));
        String s = state(owner);
        assertThat(JsonPath.<List<String>>read(s, "$.alerts[*].code")).containsExactly("GAP", "LOW");
        assertThat(number(s, "$.alerts[1].amount")).isEqualByComparingTo("-8000");
        ok(rules(owner, "GAP", false, null, null, null));
        assertThat(codes(owner)).containsExactly("UNSEEN");                                  // the minimum left with the other values
    }

    @Test
    void postponed_itLeavesTheHomePage_andComesBackWhenItGetsWorse() {
        assertThat(home(owner)).containsExactly("GAP", "UNSEEN");
        assertThat(snooze(owner, "UNSEEN", bank, today.plusDays(7), "").statusCode()).isEqualTo(400);
        assertThat(snooze(owner, "UNSEEN", bank, today.plusDays(90), "Chèque gardé").statusCode()).isEqualTo(400);
        assertThat(snooze(owner, "LOW", bank, today.plusDays(7), "Chèque gardé").statusCode()).isEqualTo(404);
        String s = ok(snooze(owner, "UNSEEN", bank, today.plusDays(7), "Chèque gardé"));
        assertThat(JsonPath.<String>read(s, "$.alerts[1].snooze.reason")).isEqualTo("Chèque gardé");
        assertThat(home(owner)).containsExactly("GAP");

        move("OUT", "5", bank, null, 12);
        assertThat(home(owner)).containsExactly("GAP", "UNSEEN");
        ok(snooze(owner, "GAP", bank, today.plusDays(7), "En cours"));
        ok(snooze(owner, "GAP", bank, null, null));
        assertThat(home(owner)).contains("GAP");
    }

    @Test
    void eachPerson_getsTheirOwn_andNobodyTheOtherCompany() {
        UUID chef = member("CHEF_PROJET", siteA);
        jdbc.update("update cash_pot set holder_id = ? where id = ?", chef, box);
        move("IN", "50", null, box, 9);
        String finance = signIn(user("FINANCE", false)), lead = signIn(chef);
        assertThat(home(finance)).containsExactly("GAP", "UNSEEN");
        assertThat(home(lead)).containsExactly("NOT_COUNTED", "NO_PAPER");                   // the holder repairs their box
        assertThat(home(owner)).containsExactly("GAP");                                      // the red ones only
        assertThat(JsonPath.<Integer>read(ok(get(owner, "/api/home")), "$.othersWatch")).isPositive();   // never « tout est à jour »
        assertThat(JsonPath.<Integer>read(ok(get(finance, "/api/home")), "$.othersWatch")).isZero();
        String s = state(lead);
        assertThat(JsonPath.<List<String>>read(s, "$.accounts[*].name")).containsExactly("Caisse PRJ-A");
        assertThat(snooze(lead, "GAP", bank, today.plusDays(7), "Essai").statusCode()).isEqualTo(404);

        // D154: asked to count, this person reads neither the balance nor an alert that would tell it.
        move("OUT", "60", box, null, 9);
        jdbc.update("update cash_pot set count_every_days = 7, count_since = now() - interval '20 days' where id = ?", box);
        String hidden = state(lead);
        assertThat(JsonPath.<Boolean>read(hidden, "$.accounts[0].countFirst")).isTrue();
        assertThat(JsonPath.<Object>read(hidden, "$.accounts[0].balance")).isNull();
        assertThat(JsonPath.<List<String>>read(hidden, "$.alerts[*].code")).containsExactly("NOT_COUNTED", "NO_PAPER");
        assertThat(JsonPath.<List<Object>>read(hidden, "$.alerts[*].amount")).containsOnlyNulls();

        assertThat(get(signIn(member("HSE", siteA)), API + "/accounts").statusCode()).isEqualTo(403);
        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        String other = state(signIn(user(null, true)));
        assertThat(JsonPath.<List<Object>>read(other, "$.accounts")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(other, "$.alerts")).isEmpty();
    }

    @Test
    void cashOnOneInvoice_warnsBeforeThePayment() {
        String ask = "/api/cash/operations/check?kind=OUT&fromPotId=" + box + "&projectId=" + siteA + "&date=" + today;
        assertThat(ok(get(owner, ask + "&amount=5000&paymentMode=ESPECE"))).contains("Espèces : ");
        assertThat(ok(get(owner, ask + "&amount=4999&paymentMode=ESPECE"))).doesNotContain("Espèces : ");
        assertThat(ok(get(owner, ask + "&amount=9000&paymentMode=CHEQUE"))).doesNotContain("Espèces : ");
    }

    @Test
    void workingDays_skipTheWeekend() {
        assertThat(AlertQuery.workingDaysBefore(LocalDate.of(2026, 12, 21), 5)).isEqualTo(LocalDate.of(2026, 12, 14));
        assertThat(AlertQuery.workingDaysBefore(LocalDate.of(2026, 12, 20), 1)).isEqualTo(LocalDate.of(2026, 12, 18));
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private Date day(int ago) { return Date.valueOf(today.minusDays(ago)); }

    private UUID move(String type, String amount, UUID from, UUID to, int ago) {
        return id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, to_pot_id, project_id, money_kind, label, status, created_by)
                values (?, ?, ?::numeric, ?, ?, ?, ?, 'REAL', 'Essai', 'POSTED', ?) returning id
                """, org, type, amount, day(ago), from, to, siteA, gerant);
    }

    private void advance(String type, String amount, int ago) {
        boolean out = "OUT".equals(type);
        id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, to_pot_id, project_id, party_id, money_kind, label, status, created_by)
                values (?, ?, ?::numeric, ?, ?, ?, ?, ?, 'ADVANCE', 'Avance', 'POSTED', ?) returning id
                """, org, type, amount, day(ago), out ? bank : null, out ? null : bank, siteA, supplier, gerant);
    }

    private void line(UUID statement, int no, String amount, int ago, UUID movement) {
        jdbc.update("""
                insert into bank_line (org_id, pot_id, statement_id, line_no, op_date, label, amount, line_key, status, movement_id)
                values (?, ?, ?, ?, ?, 'LIGNE', ?::numeric, ?, ?, ?)
                """, org, bank, statement, no, day(ago), amount, UUID.randomUUID().toString(), movement == null ? "UNMATCHED" : "MATCHED", movement);
    }

    private UUID member(String role, UUID project) {
        UUID id = user(role, false);
        jdbc.update("insert into project_member (project_id, user_id, project_role) values (?, ?, 'VIEWER')", project, id);
        return id;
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

    private static BigDecimal number(String json, String path) { return new BigDecimal(JsonPath.<Number>read(json, path).toString()); }

    private String state(String session) { return ok(get(session, API + "/accounts")); }

    private List<String> codes(String session) { return JsonPath.read(state(session), "$.alerts[*].code"); }

    private List<String> home(String session) { return JsonPath.read(ok(get(session, "/api/home")), "$.alerts[*].code"); }

    private HttpResponse<String> snooze(String session, String code, UUID subject, LocalDate until, String reason) {
        return put(session, API + "/alerts/snooze", "{\"code\":\"" + code + "\",\"subject\":\"" + subject + "\",\"until\":" + text(until) + ",\"reason\":" + text(reason) + "}");
    }

    private HttpResponse<String> rules(String session, String code, boolean active, String threshold, UUID person, String minimum) {
        return put(session, API + "/alert-rules", "{\"rules\":[{\"code\":\"" + code + "\",\"active\":" + active + ",\"threshold\":" + threshold + ",\"userId\":" + text(person)
                + "}],\"minimums\":[{\"potId\":\"" + bank + "\",\"amount\":" + minimum + "}]}");
    }

    private static String text(Object o) { return o == null ? "null" : "\"" + o + "\""; }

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
        String csrf = UUID.randomUUID().toString();
        return send(HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json").header("X-XSRF-TOKEN", csrf)
                .header("Cookie", "XSRF-TOKEN=" + csrf + "; " + session).PUT(HttpRequest.BodyPublishers.ofString(body)));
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
