package tn.hydra.subcontract;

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

/** T24b (docs/modules/subcontract/spec.md, rules ST13 to ST15): the avenant, the stock given to the subcontractor, the home page. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class SubcontractAmendmentTest {

    private static final String API = "/api/subcontracts";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();
    private final LocalDate today = LocalDate.now(SubcontractAccess.TUNIS);

    private UUID org;
    private UUID gerant;
    private UUID site;
    private UUID st1;
    private UUID depot;
    private UUID sand;
    private String owner;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        gerant = user(null, true);
        site = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        st1 = id("insert into party (org_id, type, name) values (?, 'SUB', 'ST-1') returning id", org);
        depot = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt PRJ-A', ?) returning id", org, site, gerant);
        sand = id("insert into stock_item (org_id, name, uom, created_by) values (?, 'Sable', 'voyage', ?) returning id", org, gerant);
        owner = signIn(gerant);
    }

    /** ST13: once an attachement is validated, the lines change only by an avenant, which moves quantities and adds lines and is final. */
    @Test
    void theAvenant_movesQuantities_addsLines_andIsFinal() {
        String id = JsonPath.read(ok(post(owner, API, contract(null, null))), "$.id");
        List<String> lines = JsonPath.read(ok(get(owner, API + "/" + id)), "$.lines[*].id");
        assertThat(post(owner, API + "/" + id + "/amendments", amendment(lines.get(0), "1000", 0)).statusCode()).isEqualTo(409);   // nothing validated yet
        String att = JsonPath.read(ok(post(owner, API + "/" + id + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\""
                + lines.get(0) + "\",\"quantity\":5000},{\"contractLineId\":\"" + lines.get(1) + "\",\"quantity\":1500}]}")), "$.id");
        ok(post(owner, API + "/attachments/" + att + "/validate?version=0", ""));
        int version = JsonPath.read(ok(get(owner, API + "/" + id)), "$.contract.version");
        // « Modifier le contrat » keeps its words but not its lines.
        assertThat(put(owner, API + "/" + id, contract(version, lines)).statusCode()).isEqualTo(409);
        assertThat(put(owner, API + "/" + id, contract(version, null)).statusCode()).isEqualTo(204);
        version++;

        // Avenant n°1: +1 000 m³ on line 1, a new line of 4 regards × 500.
        assertThat(post(owner, API + "/" + id + "/amendments", amendment(lines.get(0), "1000", version - 1)).statusCode()).isEqualTo(409);  // stale
        ok(post(owner, API + "/" + id + "/amendments", amendment(lines.get(0), "1000", version)));
        String d = ok(get(owner, API + "/" + id));
        assertThat(num(d, "$.account.contractAmount")).isEqualByComparingTo("110000");                    // 100 000 + 8 000 + 2 000
        assertThat(num(d, "$.lines[0].quantity")).isEqualByComparingTo("6000");
        assertThat(num(d, "$.lines[0].amended")).isEqualByComparingTo("1000");
        assertThat(JsonPath.<Integer>read(d, "$.lines[2].addedBy")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(d, "$.amendments[0].number")).isEqualTo(1);
        assertThat(num(d, "$.amendments[0].amount")).isEqualByComparingTo("10000");
        assertThat(JsonPath.<List<String>>read(d, "$.amendments[0].changes")).containsExactly(
                "Terrassement en tranchée : +1 000 m³", "Nouvelle ligne : Regard de vanne, 4 u");
        // The work measured beyond the first contract is now inside the contract: no warning.
        String preview = ok(post(owner, API + "/" + id + "/attachments/preview", "[{\"contractLineId\":\"" + lines.get(0) + "\",\"quantity\":1000}]"));
        assertThat(JsonPath.<List<String>>read(preview, "$.warnings")).isEmpty();

        // Never below what is validated (1 500 ml done on line 2); an avenant is final.
        int v2 = JsonPath.read(d, "$.contract.version");
        String below = "{\"signedOn\":\"" + today + "\",\"object\":\"Réduction\",\"deltas\":[{\"contractLineId\":\"" + lines.get(1) + "\",\"quantity\":-4000}],\"version\":" + v2 + "}";
        assertThat(post(owner, API + "/" + id + "/amendments", below).statusCode()).isEqualTo(409);
        assertThatThrownBy(() -> jdbc.update("update sub_amendment set object = 'x' where contract_id = ?::uuid", id)).hasMessageContaining("SUB_AMENDMENT_LOCKED");
        // Only who validates makes an avenant.
        String conducteur = signIn(member(user("CONDUCTEUR", false)));
        assertThat(post(conducteur, API + "/" + id + "/amendments", amendment(lines.get(0), "1", v2)).statusCode()).isEqualTo(403);
        HttpResponse<String> pdf = get(owner, API + "/" + id + "/statement.pdf");
        assertThat(pdf.body()).startsWith("%PDF");
    }

    /** ST14, ST15: a stock exit given to the subcontractor waits on his account and on the home page until it is linked. */
    @Test
    void stockGivenToHim_waitsOnTheAccount_andOnTheHomePage() {
        String id = JsonPath.read(ok(post(owner, API, contract(null, null))), "$.id");
        List<String> lines = JsonPath.read(ok(get(owner, API + "/" + id)), "$.lines[*].id");
        UUID exit = id("""
                insert into stock_move (org_id, move_type, qty, uom, move_date, from_location_id, item_id, project_id, party_id, created_by)
                values (?, 'OUT', 12, 'voyage', current_date, ?, ?, ?, ?, ?) returning id
                """, org, depot, sand, site, st1, gerant);
        // « Remis à » on the stock exit lists the subcontractors of the chantier.
        assertThat(JsonPath.<List<String>>read(ok(get(owner, API + "/on-site?projectId=" + site)), "$[*].label")).containsExactly("ST-1 — ST-A-1");
        String d = ok(get(owner, API + "/" + id));
        assertThat(JsonPath.<Integer>read(d, "$.account.handed")).isEqualTo(1);
        assertThat(JsonPath.<String>read(d, "$.account.state")).isEqualTo("TO_DECIDE");
        assertThat(JsonPath.<List<String>>read(d, "$.handed[*].refId")).containsExactly(exit.toString());
        assertThat(JsonPath.<List<String>>read(d, "$.sentence")).contains("1 sortie de stock remise à ST-1 n'est pas encore rattachée à son compte.");
        assertThat(JsonPath.<Integer>read(ok(get(owner, API)), "$.rows[0].toDecide")).isEqualTo(1);
        ok(post(owner, API + "/" + id + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\"" + lines.get(0) + "\",\"quantity\":10}]}"));

        String home = ok(get(owner, "/api/home"));
        assertThat(JsonPath.<List<String>>read(home, "$.lines[?(@.code == 'SUB_DECIDE')].target")).containsExactly(id);
        assertThat(JsonPath.<List<Integer>>read(home, "$.lines[?(@.code == 'SUB_ATTACHMENT')].count")).containsExactly(1);
        // Someone who may not validate does not get these lines.
        String conducteur = signIn(member(user("CONDUCTEUR", false)));
        assertThat(JsonPath.<List<Object>>read(ok(get(conducteur, "/api/home")), "$.lines[?(@.code =~ /SUB_.*/)]")).isEmpty();

        ok(post(owner, API + "/" + id + "/charges", "{\"source\":\"STOCK\",\"refId\":\"" + exit + "\",\"unitPrice\":250}"));
        String after = ok(get(owner, API + "/" + id));
        assertThat(JsonPath.<Integer>read(after, "$.account.handed")).isZero();
        assertThat(JsonPath.<List<Object>>read(after, "$.handed")).isEmpty();
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private String contract(Integer version, List<String> ids) {
        String lines = ids == null && version != null ? "null" : "[{" + (ids == null ? "" : "\"id\":\"" + ids.get(0) + "\",")
                + "\"code\":\"1.1\",\"designation\":\"Terrassement en tranchée\",\"unit\":\"m³\",\"quantity\":5000,\"unitPrice\":8},{"
                + (ids == null ? "" : "\"id\":\"" + ids.get(1) + "\",") + "\"code\":\"2.1\",\"designation\":\"Pose PEHD DN110\",\"unit\":\"ml\",\"quantity\":5000,\"unitPrice\":12}]";
        return "{\"reference\":\"ST-A-1\",\"title\":\"Pose du réseau\",\"projectId\":\"" + site + "\",\"partyId\":\"" + st1 + "\",\"signedOn\":null,"
                + "\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":5,\"advanceCapRate\":10,\"supplyRule\":\"ASK\",\"note\":null,"
                + "\"lines\":" + lines + ",\"version\":" + version + "}";
    }

    private String amendment(String line, String delta, int version) {
        return "{\"signedOn\":\"" + today + "\",\"object\":\"Extension du réseau\",\"deltas\":[{\"contractLineId\":\"" + line + "\",\"quantity\":" + delta + "}],"
                + "\"lines\":[{\"code\":\"3.1\",\"designation\":\"Regard de vanne\",\"unit\":\"u\",\"quantity\":4,\"unitPrice\":500}],\"version\":" + version + "}";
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
                .header("Cookie", "XSRF-TOKEN=" + csrf + "; " + session).method(method, HttpRequest.BodyPublishers.ofString(body)));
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
