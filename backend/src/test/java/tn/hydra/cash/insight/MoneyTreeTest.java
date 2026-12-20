package tn.hydra.cash.insight;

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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T28 (D158, rules MT1 to MT9): the tree, the lines and the accounts say the same thing. Through the real server, fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class MoneyTreeTest {

    private static final String API = "/api/cash/insight";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();

    private UUID org;
    private UUID gerant;
    private UUID siteA;
    private UUID siteB;
    private UUID bank;
    private UUID box;
    private UUID supplier;
    private UUID client;
    private String owner;

    /** 1 000 received, 300 sent to the box, 100 paid for two chantiers, 40 of diesel, a caution of 50. */
    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A') on conflict do nothing", org);
        gerant = user(null, true);
        siteA = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        siteB = id("insert into project (org_id, name, created_by) values (?, 'PRJ-B', ?) returning id", org, gerant);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        box = id("insert into cash_pot (org_id, type, project_id, name) values (?, 'PROJECT', ?, 'Caisse PRJ-A') returning id", org, siteA);
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'ST-1') returning id", org);
        client = id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", org);

        move("IN", "1000", null, bank, siteA, client, null, "REAL", "2026-01-05");
        move("TRANSFER", "300", bank, box, null, null, null, "INTERNAL", "2026-01-10");
        UUID paid = move("OUT", "100", bank, null, siteA, supplier, null, "REAL", "2026-02-01");
        allocate(paid, invoice(siteA, "60", "FA-1"), "60");
        allocate(paid, invoice(siteB, "40", "FA-2"), "40");
        move("OUT", "40", box, null, siteA, supplier, "CARBURANT", "REAL", "2026-02-03");
        move("OUT", "50", bank, null, siteA, client, null, "CAUTION", "2026-02-04");
        owner = signIn(gerant);
    }

    @Test
    void theLaw_fallsRight_andATransferIsNotAnExpense() {
        String s = ok(get(owner, API + "/summary"));
        assertThat(number(s, "$.in")).isEqualByComparingTo("1000");
        assertThat(number(s, "$.out")).isEqualByComparingTo("190");
        assertThat(number(s, "$.transfers")).isEqualByComparingTo("300");
        assertThat(number(s, "$.law.start")).isEqualByComparingTo("0");
        assertThat(number(s, "$.law.end")).isEqualByComparingTo("810");
        assertThat(number(s, "$.law.accounts")).isEqualByComparingTo("810");
        assertThat(number(s, "$.law.difference")).isEqualByComparingTo("0");
        assertThat(JsonPath.<List<String>>read(s, "$.roots[*].label")).containsExactly("Entrées", "Sorties", "Transferts entre nos comptes");
        assertThat(JsonPath.<List<String>>read(s, "$.roots[1].children[*].label")).containsExactly("Dépenses", "Argent qui doit revenir");

        String february = ok(get(owner, API + "/summary?from=2026-02-01&to=2026-02-28"));
        assertThat(number(february, "$.law.start")).isEqualByComparingTo("1000");
        assertThat(number(february, "$.law.difference")).isEqualByComparingTo("0");
        assertThat(JsonPath.<String>read(ok(get(owner, API + "/summary?projectId=" + siteA)), "$.law.why")).isEqualTo("FILTER");
    }

    @Test
    void aPaymentOfTwoInvoices_isCutByChantier_andTheFourReadingsHaveOneTotal() {
        String sites = tree("PROJECT", "OUT/REAL");
        assertThat(JsonPath.<List<String>>read(sites, "$.nodes[*].label")).containsExactly("PRJ-A", "PRJ-B");
        assertThat(number(sites, "$.nodes[0].amount")).isEqualByComparingTo("100");
        assertThat(number(sites, "$.nodes[1].amount")).isEqualByComparingTo("40");
        for (String view : List.of("PROJECT", "PARTY", "ACCOUNT", "PERIOD")) {
            assertThat(total(tree(view, "OUT/REAL"))).as(view).isEqualByComparingTo("140");
        }
        assertThat(JsonPath.<List<String>>read(tree("PERIOD", "IN/REAL"), "$.nodes[*].label")).containsExactly("Janvier 2026");
        assertThat(JsonPath.<String>read(tree("PROJECT", "TRANSFER/TRANSFER"), "$.nodes[0].label")).isEqualTo("BQ-1");

        String down = "OUT/REAL/" + siteA + "/CARBURANT/" + supplier;
        assertThat(JsonPath.<Boolean>read(tree("PROJECT", down), "$.lines")).isTrue();
        String lines = ok(get(owner, API + "/lines?view=PROJECT&path=" + down));
        assertThat(number(lines, "$.out")).isEqualByComparingTo("40");
        assertThat(JsonPath.<List<String>>read(lines, "$.items[0].todo")).containsExactly("PROOF");

        String all = ok(get(owner, API + "/lines"));
        assertThat(JsonPath.<Number>read(all, "$.total").intValue()).isEqualTo(6);          // five operations, one of them in two parts
        assertThat(number(all, "$.out")).isEqualByComparingTo("190");
        assertThat(get(owner, API + "/export").statusCode()).isEqualTo(200);
        assertThat(get(owner, API + "/tree?view=PROJECT&path=OUT/REAL/x").statusCode()).isEqualTo(400);
    }

    @Test
    void theCostKey_cutsTheNature_andTheRoundingStaysExact() {
        UUID paid = move("OUT", "100", bank, null, siteB, supplier, null, "REAL", "2026-03-01");
        for (String nature : List.of("TRANSPORT", "LOCATION", "LABO")) {
            jdbc.update("insert into cost_key (org_id, movement_id, project_id, place, nature, percent, created_by) values (?, ?, ?, 'OUT', ?, ?, ?)",
                    org, paid, siteB, nature, new BigDecimal("LABO".equals(nature) ? "33.333334" : "33.333333"), gerant);
        }
        String natures = ok(get(owner, API + "/tree?view=PROJECT&from=2026-03-01&path=OUT/REAL/" + siteB));
        assertThat(JsonPath.<List<String>>read(natures, "$.nodes[*].label")).containsExactlyInAnyOrder("Transport", "Location", "Laboratoire");
        assertThat(total(natures)).isEqualByComparingTo("100");
    }

    @Test
    void aReversal_takesTheExpenseAway_andIsNeverAnEntry() {
        UUID wrong = move("OUT", "70", bank, null, siteA, supplier, "DIVERS", "REAL", "2026-03-01");
        UUID mirror = id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, to_pot_id, project_id, party_id, nature, money_kind, label, reverses_id, status, created_by)
                values (?, 'IN', 70, '2026-03-02', ?, ?, ?, 'DIVERS', 'REAL', 'Contre-passation', ?, 'POSTED', ?) returning id
                """, org, bank, siteA, supplier, wrong, gerant);
        String s = ok(get(owner, API + "/summary"));
        assertThat(number(s, "$.in")).isEqualByComparingTo("1000");
        assertThat(number(s, "$.out")).isEqualByComparingTo("190");
        assertThat(number(s, "$.law.difference")).isEqualByComparingTo("0");
        assertThat(JsonPath.<List<String>>read(ok(get(owner, API + "/path/" + wrong)), "$.steps[*].kind")).contains("REVERSAL");
        assertThat(JsonPath.<List<String>>read(ok(get(owner, API + "/path/" + mirror)), "$.steps[*].id")).contains(wrong.toString());
    }

    @Test
    void moneyOnTheRoad_isNotLost_evenWhenItArrivesInPart() {
        UUID sent = id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, to_pot_id, money_kind, label, status, created_by)
                values (?, 'TRANSFER', 200, '2026-03-01', ?, ?, 'INTERNAL', 'Essai', 'IN_TRANSIT', ?) returning id
                """, org, bank, box, gerant);
        String onTheRoad = ok(get(owner, API + "/summary"));
        assertThat(number(onTheRoad, "$.law.road")).isEqualByComparingTo("200");
        assertThat(number(onTheRoad, "$.law.difference")).isEqualByComparingTo("0");
        assertThat(JsonPath.<String>read(ok(get(owner, API + "/path/" + sent)), "$.steps[1].state")).isEqualTo("WAIT");

        jdbc.update("update cash_movement set status = 'POSTED', received_amount = 150, received_at = now(), received_by = ? where id = ?", gerant, sent);
        assertThat(number(ok(get(owner, API + "/summary")), "$.law.road")).isEqualByComparingTo("50");

        // The company takes the gap: 50 arrive, then leave as a cost (CashGapService).
        UUID arrival = move("IN", "50", null, box, siteA, null, "ECART_CAISSE", "INTERNAL", "2026-03-02");
        UUID cost = move("OUT", "50", box, null, siteA, null, "ECART_CAISSE", "REAL", "2026-03-02");
        jdbc.update("""
                insert into cash_gap (org_id, pot_id, source, movement_id, amount, status, decision, arrival_movement_id, adjust_movement_id, decided_by, decided_at)
                values (?, ?, 'TRANSIT', ?, -50, 'DECIDED', 'COMPANY', ?, ?, ?, now())
                """, org, box, sent, arrival, cost, gerant);
        String decided = ok(get(owner, API + "/summary"));
        assertThat(number(decided, "$.in")).isEqualByComparingTo("1000");
        assertThat(number(decided, "$.out")).isEqualByComparingTo("240");
        assertThat(number(decided, "$.law.road")).isEqualByComparingTo("0");
        assertThat(number(decided, "$.law.difference")).isEqualByComparingTo("0");
    }

    @Test
    void eachPerson_seesTheirChantiers_andNobodyTheOtherCompany() {
        String lead = signIn(member("CHEF_PROJET", siteB));
        String s = ok(get(lead, API + "/summary"));
        assertThat(number(s, "$.out")).isEqualByComparingTo("40");                           // the share of PRJ-B, not the whole payment
        assertThat(JsonPath.<String>read(s, "$.law.why")).isEqualTo("PART");
        assertThat(JsonPath.<Object>read(s, "$.law.accounts")).isNull();
        UUID shared = jdbc.queryForObject("select movement_id from payment_allocation where org_id = ? limit 1", UUID.class, org);
        String path = ok(get(lead, API + "/path/" + shared));
        assertThat(JsonPath.<List<String>>read(path, "$.steps[?(@.kind == 'INVOICE')].title")).containsExactly("FA-2");
        UUID diesel = jdbc.queryForObject("select id from cash_movement where org_id = ? and nature = 'CARBURANT'", UUID.class, org);
        assertThat(get(lead, API + "/path/" + diesel).statusCode()).isEqualTo(404);
        assertThat(get(signIn(member("HSE", siteA)), API + "/summary").statusCode()).isEqualTo(403);

        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        String other = signIn(user(null, true));
        assertThat(JsonPath.<Number>read(ok(get(other, API + "/lines")), "$.total").intValue()).isZero();
        assertThat(get(other, API + "/path/" + shared).statusCode()).isEqualTo(404);
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private UUID move(String type, String amount, UUID from, UUID to, UUID project, UUID party, String nature, String kind, String date) {
        return id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, to_pot_id, project_id, party_id, nature, money_kind, label, status, created_by)
                values (?, ?, ?::numeric, ?::date, ?, ?, ?, ?, ?, ?, 'Essai', 'POSTED', ?) returning id
                """, org, type, amount, date, from, to, project, party, nature, kind, gerant);
    }

    private UUID invoice(UUID project, String amount, String reference) {
        return id("""
                insert into facture (org_id, project_id, supplier_party_id, reference, invoice_date, amount_ht, amount_ttc, status, created_by)
                values (?, ?, ?, ?, '2026-01-20', ?::numeric, ?::numeric, 'VALIDATED', ?) returning id
                """, org, project, supplier, reference, amount, amount, gerant);
    }

    private void allocate(UUID movement, UUID invoice, String amount) {
        jdbc.update("insert into payment_allocation (org_id, facture_id, movement_id, amount, created_by) values (?, ?, ?, ?::numeric, ?)", org, invoice, movement, amount, gerant);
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

    private String tree(String view, String path) { return ok(get(owner, API + "/tree?view=" + view + "&path=" + path)); }

    private static BigDecimal number(String json, String path) { return new BigDecimal(JsonPath.<Number>read(json, path).toString()); }

    private static BigDecimal total(String tree) {
        return JsonPath.<List<Number>>read(tree, "$.nodes[*].amount").stream().map(n -> new BigDecimal(n.toString())).reduce(BigDecimal.ZERO, BigDecimal::add);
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

    private URI uri(String path) { return URI.create("http://127.0.0.1:" + port + path); }

    private HttpResponse<String> send(HttpRequest.Builder request) {
        try {
            return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
