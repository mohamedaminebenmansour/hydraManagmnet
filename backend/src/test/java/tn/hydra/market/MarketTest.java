package tn.hydra.market;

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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T27 (docs/modules/market/spec.md, rules MK1 to MK6): the client market and its décomptes. Through the real server, fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class MarketTest {

    private static final String API = "/api/markets";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();
    private final LocalDate today = LocalDate.now(MarketAccess.TUNIS);

    private UUID org;
    private UUID gerant;
    private UUID site;
    private UUID bank;
    private UUID client;
    private String owner;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        gerant = user(null, true);
        site = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        client = id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", org);
        bordereau(site);
        owner = signIn(gerant);
    }

    /** MK2 and MK3: the example of the spec, to the millime, through the screens' addresses. */
    @Test
    void theExampleOfTheSpec_toTheMillime() {
        String id = market();
        String page = ok(get(owner, API + "/" + id));
        assertThat(num(page, "$.account.marketHt")).isEqualByComparingTo("25000");
        List<String> keys = JsonPath.read(page, "$.lines[*].key");

        // MK4: the preview says the cumul and the net before saving.
        String preview = ok(post(owner, API + "/" + id + "/decomptes/preview", qty(keys, "400", "2")));
        assertThat(num(preview, "$.figures.net")).isEqualByComparingTo("8150.850");
        decompte(id, keys, today.minusDays(40), "400", "2");
        decompte(id, keys, today.minusDays(10), "600", "8");

        // Money in from the client on this chantier; money from him elsewhere does not count, nor a cancelled one.
        receive("10000", site);
        UUID elsewhere = id("insert into project (org_id, name, created_by) values (?, 'PRJ-B', ?) returning id", org, gerant);
        receive("999", elsewhere);

        String d = ok(get(owner, API + "/" + id));
        assertThat(JsonPath.<List<String>>read(d, "$.decomptes[*].status")).containsExactly("ISSUED", "ISSUED");
        assertThat(num(d, "$.decomptes[1].figures.net")).isEqualByComparingTo("14490.400");
        assertThat(num(d, "$.account.due")).isEqualByComparingTo("25141.250");
        assertThat(num(d, "$.account.received")).isEqualByComparingTo("10000");
        assertThat(num(d, "$.account.left")).isEqualByComparingTo("15141.250");
        assertThat(num(d, "$.account.retentionKept")).isEqualByComparingTo("2975");
        assertThat(JsonPath.<String>read(d, "$.account.state")).isEqualTo("TO_COLLECT");
        assertThat(num(d, "$.lines[0].done")).isEqualByComparingTo("1000");

        String list = ok(get(owner, API));
        assertThat(num(list, "$.rows[0].left")).isEqualByComparingTo("15141.250");
        String excelId = JsonPath.read(d, "$.decomptes[1].id");
        HttpResponse<String> excel = get(owner, API + "/decomptes/" + excelId + "/excel");
        assertThat(excel.statusCode()).isEqualTo(200);
        assertThat(excel.headers().firstValue("content-disposition").orElse("")).contains("decompte-m-1-n2.xlsx");
    }

    /** MK5, MK6: an issued décompte is frozen by the database; the rates of the market no longer change. */
    @Test
    void anIssuedDecompteIsFrozen() {
        String id = market();
        List<String> keys = JsonPath.read(ok(get(owner, API + "/" + id)), "$.lines[*].key");
        String did = decompte(id, keys, today.minusDays(5), "100", "0");
        assertThatThrownBy(() -> jdbc.update("update mkt_decompte set net = 1 where id = ?::uuid", did)).hasMessageContaining("MKT_DECOMPTE_LOCKED");
        assertThatThrownBy(() -> jdbc.update("delete from mkt_decompte_line where decompte_id = ?::uuid", did)).hasMessageContaining("MKT_DECOMPTE_LOCKED");
        HttpResponse<String> rates = put(owner, API + "/" + id, body(client, "40", 0));
        assertThat(rates.statusCode()).isGreaterThanOrEqualTo(400);
        assertThat(rates.body()).contains("MKT_MARKET_LOCKED");
        // A valid rate is refused too, by the service and by the database itself.
        assertThat(put(owner, API + "/" + id, body(client, "7", 0)).body()).contains("MKT_MARKET_LOCKED");
        assertThatThrownBy(() -> jdbc.update("update mkt_market set vat_rate = 7 where id = ?::uuid", id)).hasMessageContaining("MKT_MARKET_LOCKED");
        // A second issue of the same décompte is refused.
        assertThat(post(owner, API + "/decomptes/" + did + "/issue", "{\"version\":1}").statusCode()).isGreaterThanOrEqualTo(400);
    }

    /** MK4: above the market is said, not blocked; a cumul below 0 is refused. One draft at a time. */
    @Test
    void overrunSaid_negativeRefused() {
        String id = market();
        List<String> keys = JsonPath.read(ok(get(owner, API + "/" + id)), "$.lines[*].key");
        String preview = ok(post(owner, API + "/" + id + "/decomptes/preview", qty(keys, "1050", "0")));
        assertThat(JsonPath.<List<String>>read(preview, "$.warnings").getFirst()).contains("dépasse le marché de 50").contains("avenant à prévoir");
        String neg = ok(post(owner, API + "/" + id + "/decomptes/preview", qty(keys, "-1", "0")));
        assertThat(JsonPath.<List<String>>read(neg, "$.errors").getFirst()).contains("deviendrait négatif");
        ok(post(owner, API + "/" + id + "/decomptes", dec(keys, today, "1", "0")));
        assertThat(post(owner, API + "/" + id + "/decomptes", dec(keys, today, "2", "0")).body()).contains("MKT_DRAFT_EXISTS");
    }

    /** T40 (MK8, MK9): more billed than laid, and beyond the market: said on the page, in the list and on the home page of who may write. */
    @Test
    void theSiteAndTheMarket_areCompared() {
        String id = market();
        List<String> keys = JsonPath.read(ok(get(owner, API + "/" + id)), "$.lines[*].key");
        decompte(id, keys, today.minusDays(5), "400", "12");
        String page = ok(get(owner, API + "/" + id));
        assertThat(JsonPath.<List<String>>read(page, "$.checks[*].code")).containsExactly("MARKET_ARTICLE");       // 12 of 10: more than 10 %
        assertThat(JsonPath.<List<String>>read(page, "$.checks[*].level")).containsExactly("URGENT");

        laid("Pose PEHD DN110", "300", "ACCEPTED");
        laid("Pose PEHD DN110", "100", "PENDING");                                                                // not checked yet: does not count
        page = ok(get(owner, API + "/" + id));
        assertThat(JsonPath.<List<String>>read(page, "$.checks[*].code")).containsExactly("MARKET_ARTICLE", "SITE", "SITE_NONE");
        assertThat(num(page, "$.site['" + keys.get(0) + "']")).isEqualByComparingTo("300");
        String preview = ok(post(owner, API + "/" + id + "/decomptes/preview", qty(keys, "50", "0")));
        assertThat(JsonPath.<List<String>>read(preview, "$.points[?(@.code == 'BILL_ABOVE_SITE')].text")).singleElement().asString().contains("450 ML au client, 300 acceptés");   // T200: a reason is asked, and it is said once
        assertThat(JsonPath.<List<String>>read(preview, "$.warnings")).isEmpty();
        assertThat(JsonPath.<Integer>read(ok(get(owner, API)), "$.rows[0].toCheck")).isEqualTo(2);
        assertThat(JsonPath.<List<String>>read(ok(get(owner, "/api/home")), "$.lines[?(@.code == 'MARKET_CHECK')].target")).containsExactly(id);
        String finance = signIn(user("FINANCE", false));
        assertThat(JsonPath.<List<String>>read(ok(get(finance, "/api/home")), "$.lines[?(@.code == 'MARKET_CHECK')].target")).isEmpty();

        laid("Pose PEHD DN110", "90", "ACCEPTED");                                                                // 390: inside the 5 %
        assertThat(JsonPath.<List<String>>read(ok(get(owner, API + "/" + id)), "$.checks[*].code")).containsExactly("MARKET_ARTICLE", "SITE_NONE");
    }

    /** T349: works added after the acceptance ask a reason; a bill that ends that day, or that adds nothing, does not. */
    @Test
    void worksAfterTheAcceptance_askWhy() {
        String id = market();
        List<String> keys = JsonPath.read(ok(get(owner, API + "/" + id)), "$.lines[*].key");
        decompte(id, keys, today.minusDays(20), "400", "4");
        String point = "$.points[?(@.code == 'BILL_AFTER_ACCEPTANCE')]", asked = "{\"provisionalOn\":\"" + today.minusDays(10) + "\"}";
        assertThat(JsonPath.<List<Object>>read(ok(post(owner, API + "/" + id + "/decomptes/preview", qty(keys, "50", "0"))), point)).isEmpty();
        assertThat(put(owner, API + "/" + id + "/closing", asked).statusCode()).isLessThan(300);
        String preview = ok(post(owner, API + "/" + id + "/decomptes/preview", qty(keys, "50", "0")));
        assertThat(JsonPath.<List<String>>read(preview, point + ".text")).singleElement().asString().contains("a encore des travaux");
        assertThat(JsonPath.<List<Object>>read(ok(post(owner, API + "/" + id + "/decomptes/preview", qty(keys, "-5", "0"))), point)).as("works taken back").isEmpty();
        String did = JsonPath.read(ok(post(owner, API + "/" + id + "/decomptes", dec(keys, today, "50", "0"))), "$.id");
        HttpResponse<String> refused = post(owner, API + "/decomptes/" + did + "/issue", "{\"version\":0}");
        assertThat(refused.statusCode()).isEqualTo(409);
        assertThat(refused.body()).contains("réception provisoire");
        assertThat(post(owner, API + "/decomptes/" + did + "/issue", "{\"version\":0,\"reason\":\"Travaux de janvier oubliés\"}").statusCode()).isLessThan(300);
        assertThat(jdbc.queryForObject("select provisional_acceptance_on from mkt_market where id = ?::uuid", LocalDate.class, id)).isEqualTo(today.minusDays(10));
    }

    /** §3: the conducteur prepares but does not issue; another company and a role without the right see nothing. */
    @Test
    void rights() {
        String id = market();
        List<String> keys = JsonPath.read(ok(get(owner, API + "/" + id)), "$.lines[*].key");
        UUID cond = member(user("CONDUCTEUR", false));
        String conducteur = signIn(cond);
        String did = JsonPath.read(ok(post(conducteur, API + "/" + id + "/decomptes", dec(keys, today, "10", "0"))), "$.id");
        assertThat(post(conducteur, API + "/decomptes/" + did + "/issue", "{\"version\":0}").statusCode()).isEqualTo(403);
        assertThat(JsonPath.<Boolean>read(ok(get(conducteur, API + "/" + id)), "$.rights.issue")).isFalse();

        String hse = signIn(member(user("HSE", false)));
        assertThat(get(hse, API).statusCode()).isEqualTo(403);

        UUID other = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        UUID boss = UUID.randomUUID();
        jdbc.update("""
                insert into app_user (id, org_id, email, password_hash, full_name, is_owner, is_active, must_change_password)
                values (?, ?, ?, ?, 'MO-B', true, true, false)
                """, boss, other, boss + "@hydra.test", encoder.encode(secret));
        String stranger = signIn(boss);
        assertThat(get(stranger, API + "/" + id).statusCode()).isEqualTo(404);
        assertThat(JsonPath.<List<Object>>read(ok(get(stranger, API)), "$.rows")).isEmpty();
    }

    /** MK6: no market without a priced active bordereau, one market per chantier, a subcontractor is never the client. */
    @Test
    void oneMarketPerChantier_withABordereau() {
        market();
        assertThat(post(owner, API, create(site, client)).body()).contains("MARKET_EXISTS");
        UUID bare = id("insert into project (org_id, name, created_by) values (?, 'PRJ-C', ?) returning id", org, gerant);
        assertThat(post(owner, API, create(bare, client)).body()).contains("MARKET_NO_BORDEREAU");
        UUID sub = id("insert into party (org_id, type, name) values (?, 'SUB', 'ST-1') returning id", org);
        UUID third = id("insert into project (org_id, name, created_by) values (?, 'PRJ-D', ?) returning id", org, gerant);
        bordereau(third);
        assertThat(post(owner, API, create(third, sub)).body()).contains("MARKET_CLIENT_IS_SUB");
    }

    /** T35 S1 (IF7): the page says what an invoice would still need; the client's page completes it; another company sees and changes nothing. */
    @Test
    void whatAnInvoiceNeeds_isSaidEarly() {
        String id = market();
        String page = ok(get(owner, API + "/" + id));
        assertThat(JsonPath.<List<String>>read(page, "$.missing[?(@.where == 'CLIENT')].label")).containsExactly("adresse", "ville", "matricule fiscal");
        assertThat(JsonPath.<List<String>>read(page, "$.missing[?(@.where == 'COMPANY')].label")).contains("RIB", "adresse");

        String address = "/api/parties/" + client + "/address";
        String saved = ok(put(owner, address, "{\"address\":\"  2 rue   B \",\"city\":\"Ville B\",\"rne\":\"\",\"taxId\":null}"));
        assertThat(JsonPath.<String>read(saved, "$.address")).isEqualTo("2 rue B");
        assertThat(JsonPath.<String>read(saved, "$.rne")).isNull();
        page = ok(get(owner, API + "/" + id));
        assertThat(JsonPath.<List<String>>read(page, "$.missing[?(@.where == 'CLIENT')].label")).containsExactly("matricule fiscal");

        assertThat(put(owner, address, "{\"city\":\"" + "x".repeat(81) + "\"}").body()).contains("PARTY_ADDRESS_TOO_LONG");
        assertThat(put(signIn(user("CONDUCTEUR", false)), address, "{\"address\":\"x\"}").statusCode()).isEqualTo(403);
        UUID other = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        UUID theirs = id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-B') returning id", other);
        assertThat(get(owner, "/api/parties/" + theirs + "/address").statusCode()).isEqualTo(404);
        assertThat(put(owner, "/api/parties/" + theirs + "/address", "{\"address\":\"x\"}").statusCode()).isEqualTo(404);
        assertThat(jdbc.queryForObject("select address from party where id = ?", String.class, theirs)).isNull();
    }

    // ── data ───────────────────────────────────────────────────────────────────────────────────────────────────────

    private void bordereau(UUID project) {
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'Initial', 'ACTIVE') returning id", org, project);
        jdbc.update("""
                insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price)
                values (?, ?, '1', 1, 'Pose PEHD DN110', 'ML', 1000, 20), (?, ?, '2', 2, 'Regard', 'U', 10, 500), (?, ?, null, 3, 'Titre sans prix', null, null, null)
                """, org, v, org, v, org, v);
    }

    /** A quantity from the site, by the article key of the site module. */
    private void laid(String designation, String quantity, String status) {
        boolean accepted = "ACCEPTED".equals(status);
        jdbc.update("""
                insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, quantity, uom, status, decided_by, decided_at,
                                        done_quantity, done_uom, article_key, article_label)
                select gen_random_uuid(), ?, ?, 'WORK', 'web', ?, now(), ?::numeric, 'ML', ?, ?::uuid, case when ? then now() end, case when ? then ?::numeric end,
                       case when ? then 'ML' end, case when ? then a.article_key end, case when ? then a.article_label end
                  from bordereau_article a where a.org_id = ? and a.project_id = ? and a.article_label like '%' || ?
                """, org, site, gerant, quantity, status, accepted ? gerant : null, accepted, accepted, quantity, accepted, accepted, accepted,
                org, site, designation);
    }

    private String market() {
        return JsonPath.read(ok(post(owner, API, create(site, client))), "$.id");
    }

    private static String create(UUID project, UUID party) {
        return "{\"projectId\":\"" + project + "\",\"partyId\":\"" + party + "\",\"reference\":\"M-1\",\"vatRate\":19,\"retentionRate\":10,"
                + "\"retentionBase\":\"TTC\",\"rsRate\":1.5,\"vatWithholdingRate\":25,\"advanceAmount\":2500,\"advanceRecoveryRate\":10}";
    }

    private static String body(UUID party, String vat, Integer version) {
        return "{\"partyId\":\"" + party + "\",\"reference\":\"M-1\",\"vatRate\":" + vat + ",\"retentionRate\":10,\"retentionBase\":\"TTC\","
                + "\"rsRate\":1.5,\"vatWithholdingRate\":25,\"advanceAmount\":2500,\"advanceRecoveryRate\":10,\"version\":" + version + "}";
    }

    private String decompte(String market, List<String> keys, LocalDate end, String q1, String q2) {
        String did = JsonPath.read(ok(post(owner, API + "/" + market + "/decomptes", dec(keys, end, q1, q2))), "$.id");
        ok(post(owner, API + "/decomptes/" + did + "/issue", "{\"version\":0}"));
        return did;
    }

    private static String qty(List<String> keys, String q1, String q2) {
        return "[{\"key\":\"" + keys.get(0) + "\",\"quantity\":" + q1 + "},{\"key\":\"" + keys.get(1) + "\",\"quantity\":" + q2 + "}]";
    }

    private static String dec(List<String> keys, LocalDate end, String q1, String q2) {
        return "{\"periodEnd\":\"" + end + "\",\"lines\":" + qty(keys, q1, q2) + "}";
    }

    private void receive(String amount, UUID project) {
        jdbc.update("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, to_pot_id, project_id, party_id, money_kind, label, status, created_by)
                values (?, 'IN', ?::numeric, current_date, ?, ?, ?, 'REAL', 'Décompte', 'POSTED', ?)
                """, org, amount, bank, project, client, gerant);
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

    private UUID member(UUID user) {
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, user);
        return user;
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

    private HttpResponse<String> put(String session, String path, String body) {
        return write(session, path, "PUT", body);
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
