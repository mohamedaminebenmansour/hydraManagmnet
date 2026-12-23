package tn.hydra.history;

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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T79 (docs/core/CHANGED-BY-OTHER.md): two people on the same record, through the real server. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class EditionsTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();

    private UUID org;
    private UUID site;
    private UUID supplier;
    private UUID item;
    private UUID ownerId;
    private UUID colleagueId;
    private String owner;
    private String colleague;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A') on conflict do nothing", org);
        ownerId = user("Personne A", null, true);
        site = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, ownerId);
        colleagueId = user("Personne B", null, true);
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'Fournisseur ST-1') returning id", org);
        item = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, ?, 'Sable', 'm3', ?) returning id", org, "S" + UUID.randomUUID().toString().substring(0, 8), ownerId);
        owner = signIn(ownerId);
        colleague = signIn(colleagueId);
    }

    @Test
    void aSite_savedOverAnotherSave_isRefused_andSaysWhoAndWhat() {
        String path = "/api/projects/" + site, seen = read(owner, path);
        HttpResponse<String> first = put(colleague, path, read(colleague, path), "{\"name\":\"PRJ-A\",\"location\":\"Lieu 2\",\"status\":\"ACTIF\"}");
        ok(first);
        assertThat(refused(put(owner, path, seen, "{\"name\":\"PRJ-A bis\",\"location\":\"Lieu 1\",\"status\":\"ACTIF\"}")))
                .startsWith("Personne B a changé ce chantier aujourd'hui à ").contains("lieu").endsWith("Votre saisie n'est pas enregistrée.");
        assertThat(jdbc.queryForObject("select location from project where id = ?", String.class, site)).isEqualTo("Lieu 2");

        // The answer of a save is the new edition: the same person goes on without reading again. And after reading again, the other one can save.
        ok(put(colleague, path, edition(first), "{\"name\":\"PRJ-A\",\"location\":\"Lieu 3\",\"status\":\"ACTIF\"}"));
        ok(put(owner, path, read(owner, path), "{\"name\":\"PRJ-A bis\",\"location\":\"Lieu 3\",\"status\":\"ACTIF\"}"));
    }

    @Test
    void yourOwnSecondWindow_isSaidAsYours_andACallWithoutEditionIsNotCompared() {
        String path = "/api/parties/" + supplier + "/address", seen = read(owner, path);
        ok(put(owner, path, seen, "{\"address\":\"Rue 1\",\"city\":\"Ville 1\"}"));
        assertThat(refused(put(owner, path, seen, "{\"address\":\"Rue 2\",\"city\":\"Ville 1\"}"))).startsWith("Vous avez changé cette fiche dans une autre fenêtre aujourd'hui").contains("adresse", "ville");
        ok(put(owner, path, null, "{\"address\":\"Rue 3\",\"city\":\"Ville 1\"}"));
        assertThat(refused(put(owner, "/api/parties/" + supplier, seen, "{\"phone\":\"00 000 000\"}"))).as("the two forms of one supplier are one record").contains("adresse");
    }

    @Test
    void anOrder_changedMeanwhile_isNotConfirmed() {
        String id = JsonPath.read(ok(post(owner, "/api/purchase-orders", "{\"projectId\":\"" + site + "\",\"supplierPartyId\":\"" + supplier + "\",\"reference\":\"DEV-1\",\"orderedAt\":\""
                + LocalDate.now() + "\",\"lines\":[{\"itemId\":\"" + item + "\",\"qtyOrdered\":20,\"uom\":\"m3\",\"unitPrice\":40}]}")), "$.id");
        String path = "/api/purchase-orders/" + id, seen = read(owner, path);
        ok(post(colleague, path + "/lines", "{\"itemId\":\"" + item + "\",\"qtyOrdered\":500,\"uom\":\"m3\",\"unitPrice\":40}"));
        assertThat(refused(post(owner, path + "/confirm", seen, "{}"))).startsWith("Personne B a changé cette commande").contains("lignes");
        assertThat(jdbc.queryForObject("select status from purchase_order where id = ?::uuid", String.class, id)).isEqualTo("DRAFT");
        ok(post(owner, path + "/confirm", read(owner, path), "{}"));
    }

    @Test
    void anInvoice_changedMeanwhile_isNotValidated() {
        String id = JsonPath.read(ok(post(owner, "/api/factures", "{\"projectId\":\"" + site + "\",\"supplierPartyId\":\"" + supplier + "\",\"reference\":\"F-1\",\"invoiceDate\":\""
                + LocalDate.now() + "\",\"amountHt\":100,\"amountTva\":19,\"amountTtc\":119,\"lines\":[]}")), "$.id");
        String path = "/api/factures/" + id, seen = read(owner, path);
        jdbc.update("update facture set amount_ht = 900, amount_tva = 171, amount_ttc = 1071 where id = ?::uuid", id);
        assertThat(refused(post(owner, path + "/validate", seen, "{}"))).startsWith("Une autre personne a changé cette facture").contains("montant TTC");
        assertThat(jdbc.queryForObject("select status from facture where id = ?::uuid", String.class, id)).isEqualTo("DRAFT");
    }

    @Test
    void anAccount_twoPeopleGivingRoles_andAPasswordIsNobodysSurprise() {
        UUID third = user("Personne C", "BUREAU", false);
        String path = "/api/users/" + third, seen = read(owner, path);
        jdbc.update("update app_user set password_hash = 'x', must_change_password = true, last_login_at = now() where id = ?", third);
        assertThat(read(owner, path)).as("a new password does not change what the form shows").isEqualTo(seen);
        ok(put(colleague, path + "/roles", seen, "{\"roleCodes\":[\"BUREAU\",\"INGENIEUR\"]}"));
        assertThat(refused(put(owner, path + "/roles", seen, "{\"roleCodes\":[\"BUREAU\"]}"))).startsWith("Personne B a changé ce compte").contains("rôles");
        assertThat(jdbc.queryForObject("select count(*) from user_role where user_id = ?", Integer.class, third)).isEqualTo(2);
        assertThat(get(signIn(user("Personne D", "HSE", false)), path).statusCode()).isEqualTo(403);
    }

    @Test
    void anotherCompany_readsNothingAndSavesNothing() {
        String seen = read(owner, "/api/projects/" + site);
        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        String stranger = signIn(user("Personne E", null, true));
        assertThat(get(stranger, "/api/projects/" + site).statusCode()).isEqualTo(404);
        assertThat(put(stranger, "/api/projects/" + site, seen, "{\"name\":\"X\",\"status\":\"ACTIF\"}").statusCode()).isBetween(403, 409);
        assertThat(jdbc.queryForObject("select name from project where id = ?", String.class, site)).isEqualTo("PRJ-A");
    }

    // ── data ──

    private UUID user(String name, String role, boolean owner) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into app_user (id, org_id, email, password_hash, full_name, is_owner, is_active, must_change_password)
                values (?, ?, ?, ?, ?, ?, true, false)
                """, id, org, email(id), encoder.encode(secret), name, owner);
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

    private HttpResponse<String> put(String session, String path, String seen, String body) {
        String csrf = UUID.randomUUID().toString();
        HttpRequest.Builder r = HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json").header("X-XSRF-TOKEN", csrf).header("Cookie", "XSRF-TOKEN=" + csrf + "; " + session);
        if (seen != null) r.header(Editions.HEADER, seen);
        return send(r.PUT(HttpRequest.BodyPublishers.ofString(body)));
    }

    private HttpResponse<String> post(String session, String path, String seen, String body) {
        String csrf = UUID.randomUUID().toString();
        return send(HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json").header("X-XSRF-TOKEN", csrf).header("Cookie", "XSRF-TOKEN=" + csrf + "; " + session)
                .header(Editions.HEADER, seen).POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    /** The edition of what this person reads now. */
    private String read(String session, String path) {
        HttpResponse<String> r = get(session, path);
        ok(r);
        return edition(r);
    }

    private static String edition(HttpResponse<String> r) { return r.headers().firstValue(Editions.HEADER).orElseThrow(); }

    private static String refused(HttpResponse<String> r) {
        assertThat(r.statusCode()).as(r.body()).isEqualTo(409);
        assertThat(JsonPath.<String>read(r.body(), "$.code")).isEqualTo("RECORD_CHANGED");
        return JsonPath.read(r.body(), "$.message");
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
