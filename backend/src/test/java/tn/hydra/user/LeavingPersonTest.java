package tn.hydra.user;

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

/** T37 A11 (D179): a person who holds company money does not leave in silence. Through the real server, fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class LeavingPersonTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();

    private UUID org;
    private UUID gerant;
    private UUID holder;
    private UUID site;
    private UUID box;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        gerant = user("MO-A Gerant", null, true);
        site = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        holder = user("Alpha Beta", "CONDUCTEUR", false);
        box = id("insert into cash_pot (org_id, type, project_id, name, holder_id) values (?, 'PROJECT', ?, 'Caisse PRJ-A', ?) returning id", org, site, holder);
        id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, project_id, status, created_by)
                values (?, 'IN', 400, 'TND', current_date, ?, ?, 'POSTED', ?) returning id
                """, org, box, site, gerant);
    }

    @Test
    void aHolder_isNotClosedInSilence_butTheAccessCanBeCutNow() {
        String s = signIn(gerant);
        assertThat(JsonPath.<List<String>>read(ok(get(s, "/api/users/" + holder + "/held")), "$[*].text"))
                .singleElement().asString().contains("Caisse PRJ-A").contains("400,000 TND");

        HttpResponse<String> silent = post(s, "/api/users/" + holder + "/deactivate", "{}");
        assertThat(silent.statusCode()).isEqualTo(409);
        assertThat(silent.body()).contains("STILL_HOLDS");
        assertThat(active()).isTrue();
        assertThat(homeCodes(s)).doesNotContain("BOX_LEFT");

        ok(post(s, "/api/users/" + holder + "/deactivate", "{\"cutNow\":true}"));
        assertThat(active()).isFalse();
        assertThat(homeCodes(s)).contains("BOX_LEFT");                       // the box is not forgotten
    }

    @Test
    void whoHoldsNothing_leavesInOneClick() {
        jdbc.update("update cash_pot set holder_id = null where id = ?", box);
        String s = signIn(gerant);
        assertThat(JsonPath.<List<Object>>read(ok(get(s, "/api/users/" + holder + "/held")), "$")).isEmpty();
        ok(post(s, "/api/users/" + holder + "/deactivate", "{}"));
        assertThat(active()).isFalse();
    }

    @Test
    void payingTheHolder_saysHisBox_whateverTheOrderOfTheName() {
        UUID same = id("insert into party (org_id, type, name) values (?, 'OTHER', 'Beta ALPHA') returning id", org);
        UUID another = id("insert into party (org_id, type, name) values (?, 'OTHER', 'Beta Gamma') returning id", org);
        String s = signIn(gerant);
        assertThat(texts(s, same)).anyMatch(t -> t.contains("tient encore «") && t.contains("400,000 TND"));
        assertThat(texts(s, another)).noneMatch(t -> t.contains("tient encore «"));
    }

    @Test
    void withoutTheRight_orFromAnotherCompany_nothing() {
        assertThat(get(signIn(holder), "/api/users/" + holder + "/held").statusCode()).isEqualTo(403);
        UUID mine = org;
        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        String other = signIn(user("MO-B", null, true));
        org = mine;
        assertThat(JsonPath.<List<Object>>read(ok(get(other, "/api/users/" + holder + "/held")), "$")).isEmpty();
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private boolean active() { return Boolean.TRUE.equals(jdbc.queryForObject("select is_active from app_user where id = ?", Boolean.class, holder)); }

    private List<String> homeCodes(String session) { return JsonPath.read(ok(get(session, "/api/home")), "$.lines[*].code"); }

    private List<String> texts(String session, UUID party) {
        return JsonPath.read(ok(get(session, "/api/cash/operations/check?kind=OUT&amount=10&fromPotId=" + box + "&projectId=" + site + "&partyId=" + party)), "$.lines[*].text");
    }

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

    // ── server ──────────────────────────────────────────────────────────────────────────────────────────────────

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
