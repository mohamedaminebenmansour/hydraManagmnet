package tn.hydra.cash.dashboard;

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

/** T30 (docs/modules/cash/tableaux-de-bord.md, rules TB1 to TB9): the dashboards. Through the real server, fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class DashboardTest {

    private static final String API = "/api/cash/insight/dashboard";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();
    private final LocalDate today = LocalDate.now(CompanyDashboardQuery.TUNIS);
    private final DashboardWords.Period period = DashboardWords.Period.of(today);

    private UUID org;
    private UUID gerant;
    private UUID siteA;
    private UUID siteB;
    private UUID bank;
    private UUID supplier;
    private String owner;

    /** The example of the spec (§3): received 100 000 and 5 000 of an advance given back, paid 80 000 and a 12 000 advance; 60 000 last month. */
    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A') on conflict do nothing", org);
        gerant = user(null, true);
        siteA = id("insert into project (org_id, name, client_name, contract_value, created_by) values (?, 'PRJ-A', 'MO-A', 400000, ?) returning id", org, gerant);
        siteB = id("insert into project (org_id, name, created_by) values (?, 'PRJ-B', ?) returning id", org, gerant);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'ST-1') returning id", org);
        move("IN", "100000", "REAL", siteA, today);
        move("IN", "5000", "ADVANCE", siteA, today);
        move("OUT", "80000", "REAL", siteA, today);
        move("OUT", "12000", "ADVANCE", siteA, today);
        move("IN", "60000", "REAL", siteA, period.beforeFrom());
        owner = signIn(gerant);
    }

    @Test
    void theExampleOfTheSpec_toTheMillime() {
        String s = ok(get(owner, API + "/projects/" + siteA));
        assertThat(number(s, "$.in")).isEqualByComparingTo("160000");
        assertThat(number(s, "$.out")).isEqualByComparingTo("80000");
        assertThat(number(s, "$.advanced")).isEqualByComparingTo("7000");                   // 12 000 given − 5 000 back
        assertThat(number(s, "$.balance")).isEqualByComparingTo("80000");
        assertThat(number(s, "$.inMonth")).isEqualByComparingTo("100000");
        assertThat(number(s, "$.inBefore")).isEqualByComparingTo("60000");                  // the same days of last month (TB3)
        assertThat(number(s, "$.committed")).isEqualByComparingTo("80000");                 // a direct expense is engaged and spent (cost_part)
        assertThat(number(s, "$.committedPercent")).isEqualByComparingTo("20");             // of a market of 400 000
        assertThat(JsonPath.<List<String>>read(s, "$.sentence")).contains("Engagé : 20 % du marché.");
        assertThat(JsonPath.<List<String>>read(s, "$.sentence")).contains("Encaissé − payé : +80\u00a0000,000 TND : le chantier vit de son argent.");
        List<Number> running = JsonPath.read(s, "$.months[*].running");
        assertThat(new BigDecimal(running.getLast().toString())).isEqualByComparingTo("80000");

        String c = ok(get(owner, API));
        assertThat(number(c, "$.money.available")).isEqualByComparingTo("73000");          // 165 000 − 92 000 in BQ-1
        assertThat(number(c, "$.month.in")).isEqualByComparingTo("100000");
        assertThat(number(c, "$.month.inBefore")).isEqualByComparingTo("60000");
        assertThat(number(c, "$.month.out")).isEqualByComparingTo("80000");
        assertThat(JsonPath.<String>read(c, "$.sentence[0]")).startsWith("Argent disponible : 73\u00a0000,000 TND. BQ-1 n'a encore aucun relevé");
        assertThat(JsonPath.<List<String>>read(c, "$.sites[*].name")).containsExactly("PRJ-B", "PRJ-A");   // the worst first
        assertThat(JsonPath.<Boolean>read(c, "$.part")).isFalse();
        assertThat(get(owner, API + "/sites/export").statusCode()).isEqualTo(200);
    }

    /** T43 (TB10, TB11), the example of the spec: works 9 000 HT up to the décompte, costs 3 500 HT up to that day, 700 after it. */
    @Test
    void theClientOwes_andTheMargin_onTheSameDays() {
        assertThat(JsonPath.<Object>read(ok(get(owner, API)), "$.owed")).isNull();                                   // no market: not followed, never 0
        assertThat(JsonPath.<Object>read(ok(get(owner, API + "/projects/" + siteB)), "$.account")).isNull();
        LocalDate end = today.minusDays(10);
        market(siteB, end);
        expense("3500", end);
        expense("700", end.plusDays(1));

        String s = ok(get(owner, API + "/projects/" + siteB));
        assertThat(number(s, "$.account.margin.amount")).isEqualByComparingTo("5500");
        assertThat(number(s, "$.account.margin.percent")).isEqualByComparingTo("61");
        assertThat(number(s, "$.account.margin.cost")).isEqualByComparingTo("3500");
        assertThat(number(s, "$.account.margin.costAfter")).isEqualByComparingTo("700");
        assertThat(number(s, "$.account.position.left")).isEqualByComparingTo("8150.850");
        assertThat(JsonPath.<List<String>>read(s, "$.sentence")).contains("Le client doit encore 8\u00a0150,850 TND.",
                "Marge au " + DashboardWords.day(end) + " : +5\u00a0500,000 TND HT, 61 % des travaux décomptés.");

        String c = ok(get(owner, API));
        assertThat(number(c, "$.owed.amount")).isEqualByComparingTo("8150.850");
        assertThat(JsonPath.<List<Number>>read(c, "$.sites[?(@.name == 'PRJ-B')].margin").getFirst().doubleValue()).isEqualTo(5500.0);
        assertThat(JsonPath.<List<Object>>read(c, "$.sites[?(@.name == 'PRJ-A')].margin")).containsOnlyNulls();
        assertThat(JsonPath.<List<String>>read(c, "$.sentence")).contains("On nous doit : 8\u00a0150,850 TND sur 1 marché client.");

        // A role with neither right sees neither the client's debt nor the margin.
        String hse = signIn(member("HSE", siteB));
        assertThat(JsonPath.<Object>read(ok(get(hse, API + "/projects/" + siteB)), "$.account")).isNull();
    }

    @Test
    void months_areComparedOnTheSameDays() {
        assertThat(DashboardWords.Period.of(LocalDate.of(2026, 3, 31)).beforeTo()).isEqualTo(LocalDate.of(2026, 2, 28));
        assertThat(DashboardWords.Period.of(LocalDate.of(2026, 12, 20)).beforeFrom()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(DashboardWords.Period.of(LocalDate.of(2026, 1, 15)).beforeTo()).isEqualTo(LocalDate.of(2025, 12, 15));
        // A movement after the same day of last month is not compared.
        if (period.beforeTo().isBefore(period.beforeFrom().withDayOfMonth(period.beforeFrom().lengthOfMonth()))) {
            move("IN", "999", "REAL", siteA, period.beforeTo().plusDays(1));
            assertThat(number(ok(get(owner, API)), "$.month.inBefore")).isEqualByComparingTo("60000");
        }
    }

    @Test
    void aChantierThatPaysMoreThanItReceives_isAnAlert_untilItReceives() {
        move("OUT", "30000", "REAL", siteB, today);
        String c = ok(get(owner, API));
        assertThat(JsonPath.<List<Boolean>>read(c, "$.sites[?(@.name == 'PRJ-B')].alert")).containsExactly(true);
        assertThat(JsonPath.<List<String>>read(c, "$.sentence")).anyMatch(w -> w.contains("au-delà de la limite : PRJ-B"));
        String state = ok(get(owner, "/api/cash/insight/accounts"));
        assertThat(JsonPath.<List<Number>>read(state, "$.alerts[?(@.code == 'SITE_CASH')].amount").getFirst().intValue()).isEqualTo(30000);
        assertThat(JsonPath.<List<String>>read(state, "$.alerts[?(@.code == 'SITE_CASH')].who")).containsExactly("Le gérant");
        assertThat(JsonPath.<List<String>>read(ok(get(owner, "/api/home")), "$.alerts[*].code")).contains("SITE_CASH");
        assertThat(JsonPath.<Boolean>read(ok(get(owner, API + "/projects/" + siteB)), "$.alert")).isTrue();

        assertThat(rule("SITE_CASH", "0").statusCode()).isEqualTo(400);
        ok(rule("SITE_CASH", "40000"));                                                        // the company's limit
        assertThat(JsonPath.<List<Boolean>>read(ok(get(owner, API)), "$.sites[?(@.name == 'PRJ-B')].alert")).containsExactly(false);
        ok(rule("SITE_CASH", "20000"));
        move("IN", "15000", "REAL", siteB, today);                                              // repaired = gone (AL1)
        assertThat(JsonPath.<List<Boolean>>read(ok(get(owner, API)), "$.sites[?(@.name == 'PRJ-B')].alert")).containsExactly(false);
    }

    @Test
    void decisions_largestFirst_fiveAtMost() {
        UUID author = user("FINANCE", false);
        UUID template = id("insert into process_template (org_id, key, name) values (?, ?, 'Visa') returning id", org, "T-" + UUID.randomUUID());
        for (String amount : List.of("100", "900", "300", "700", "500", "200")) {
            UUID payment = id("""
                    insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, money_kind, label, status, created_by)
                    values (?, 'OUT', ?::numeric, ?, ?, ?, 'REAL', 'Paiement', 'DRAFT', ?) returning id
                    """, org, amount, Date.valueOf(today), bank, siteA, author);
            UUID instance = id("""
                    insert into process_instance (org_id, project_id, template_id, status, subject_type, subject_id, created_by)
                    values (?, ?, ?, 'RUNNING', 'CASH_MOVEMENT', ?, ?) returning id
                    """, org, siteA, template, payment, author);
            jdbc.update("insert into process_step_instance (instance_id, step_order, step_key, name, status, assignee_role, assignee_user_id, started_at) values (?, 1, 'S1', 'Visa', 'PENDING', 'DIRECTION', ?, now())",
                    instance, gerant);
        }
        String c = ok(get(owner, API));
        assertThat(JsonPath.<List<Number>>read(c, "$.decisions[*].amount").stream().map(Number::intValue).toList()).containsExactly(900, 700, 500, 300, 200);
        assertThat(JsonPath.<List<String>>read(c, "$.sentence")).contains("6 décisions vous attendent, la plus grosse : 900,000 TND.");
        assertThat(JsonPath.<Integer>read(c, "$.decisionCount")).isEqualTo(6);
        byte[] pdf = bytes(get(owner, API + "/monday.pdf"));
        assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");
        assertThat(new String(pdf, java.nio.charset.StandardCharsets.ISO_8859_1)).contains("/Count 1");      // one page (TB9)
    }

    @Test
    void eachPerson_readsOnlyWhatTheirRightsAllow() {
        UUID chef = member("CHEF_PROJET", siteA);
        String lead = signIn(chef);
        assertThat(get(lead, API).statusCode()).isEqualTo(403);
        assertThat(get(lead, API + "/monday.pdf").statusCode()).isEqualTo(403);
        assertThat(get(lead, API + "/projects/" + siteB).statusCode()).isEqualTo(404);           // not his chantier
        String mine = ok(get(lead, API + "/projects/" + siteA));
        assertThat(JsonPath.<Boolean>read(mine, "$.seesCost")).isTrue();
        if (!JsonPath.<Boolean>read(mine, "$.seesMoney")) assertThat(JsonPath.<Object>read(mine, "$.in")).isNull();   // absent, never 0

        String hse = signIn(member("HSE", siteA));
        String other = ok(get(hse, API + "/projects/" + siteA));
        assertThat(JsonPath.<Boolean>read(other, "$.seesCost")).isFalse();
        assertThat(JsonPath.<Object>read(other, "$.committed")).isNull();

        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        String stranger = signIn(user(null, true));
        assertThat(JsonPath.<List<Object>>read(ok(get(stranger, API)), "$.sites")).isEmpty();
        assertThat(get(stranger, API + "/projects/" + siteA).statusCode()).isEqualTo(404);
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private void move(String type, String amount, String kind, UUID project, LocalDate day) {
        boolean out = "OUT".equals(type);
        id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, to_pot_id, project_id, party_id, money_kind, label, status, created_by)
                values (?, ?, ?::numeric, ?, ?, ?, ?, ?, ?, 'Essai', 'POSTED', ?) returning id
                """, org, type, amount, Date.valueOf(day), out ? bank : null, out ? null : bank, project, "REAL".equals(kind) ? null : supplier, kind, gerant);
    }

    /** A client market with one issued décompte of 9 000 HT (n°1 of the market spec: net 8 150,850), without the advance. */
    private void market(UUID project, LocalDate end) {
        UUID version = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'Initial', 'ACTIVE') returning id", org, project);
        jdbc.update("insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values (?, ?, '1', 1, 'Pose', 'ML', 1000, 20)",
                org, version);
        UUID client = id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", org);
        UUID market = id("insert into mkt_market (org_id, project_id, party_id, reference, created_by) values (?, ?, ?, 'M-1', ?) returning id", org, project, client, gerant);
        id("""
                insert into mkt_decompte (org_id, market_id, number, period_end, status, works_ht, previous_ht, period_ht, vat, retention, advance_repaid, rs,
                                          vat_withheld, net, issued_by, issued_at, created_by)
                values (?, ?, 1, ?, 'ISSUED', 9000, 0, 9000, 1710, 1071, 900, 160.650, 427.500, 8150.850, ?, now(), ?) returning id
                """, org, market, Date.valueOf(end), gerant, gerant);
    }

    /** A direct expense of the chantier B: engaged and spent at once (cost_part). */
    private void expense(String amount, LocalDate day) { move("OUT", amount, "REAL", siteB, day); }

    private HttpResponse<String> rule(String code, String threshold) {
        return put(owner, "/api/cash/insight/alert-rules", "{\"rules\":[{\"code\":\"" + code + "\",\"active\":true,\"threshold\":" + threshold
                + ",\"userId\":null}],\"minimums\":[]}");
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

    private byte[] bytes(HttpResponse<String> r) {
        assertThat(r.statusCode()).isEqualTo(200);
        return r.body().getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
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
