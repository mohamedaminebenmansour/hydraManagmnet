package tn.hydra.guard;

import com.jayway.jsonpath.JsonPath;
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
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** What the tests of the controls share: a company, its people, and the real server. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
public abstract class ServerTest {

    @Value("${local.server.port}") private int port;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();

    protected UUID org;
    protected UUID gerant;
    protected UUID site;
    protected String owner;

    protected void company(String name) {
        org = id("insert into organization (name) values (?) returning id", name + " " + UUID.randomUUID());
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, ?) on conflict do nothing", org, name);
        gerant = user(null);
        site = id("insert into project (org_id, name, code, created_by) values (?, 'PRJ-A', 'PA', ?) returning id", org, gerant);
        owner = signIn(gerant);
    }

    /** Two articles: 1 000 ml of pipe at 20, 10 regards at 500. */
    protected void bordereau() {
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'Initial', 'ACTIVE') returning id", org, site);
        jdbc.update("""
                insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price)
                values (?, ?, '1', 1, 'Pose conduite PEHD DN110', 'ML', 1000, 20), (?, ?, '2', 2, 'Regard', 'U', 10, 500)
                """, org, v, org, v);
    }

    protected void rule(Control c, String mode, String from, String limit) {
        assertThat(put(owner, "/api/controls/" + c, "{\"mode\":\"" + mode + "\",\"fromAmount\":" + from + ",\"limit\":" + limit + "}").statusCode()).isEqualTo(204);
    }

    /** role null: the gérant. Anybody else is a member of the chantier. */
    protected UUID user(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into app_user (id, org_id, email, password_hash, full_name, is_owner, is_active, must_change_password) values (?, ?, ?, ?, ?, ?, true, false)
                """, id, org, id + "@hydra.test", encoder.encode(secret), role == null ? "GERANT" : role, role == null);
        if (role != null) {
            jdbc.update("insert into user_role (user_id, role_id) select ?, id from role where org_id is null and code = ?", id, role);
            jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, id);
        }
        return id;
    }

    protected UUID id(String sql, Object... args) { return jdbc.queryForObject(sql, UUID.class, args); }

    protected static BigDecimal num(String json, String path) { return new BigDecimal(JsonPath.<Object>read(json, path).toString()); }

    protected static String ok(HttpResponse<String> r) {
        assertThat(r.statusCode()).as(r.body()).isBetween(200, 204);
        return r.body();
    }

    protected static void refused(HttpResponse<String> r, int status, String code) {
        assertThat(r.statusCode()).as(r.body()).isEqualTo(status);
        assertThat(r.body()).contains(code);
    }

    protected String signIn(UUID user) {
        String csrf = UUID.randomUUID().toString();
        HttpResponse<String> r = send(request("/api/auth/login", csrf, "").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"" + user + "@hydra.test\",\"password\":\"" + secret + "\"}")));
        assertThat(r.statusCode()).as("login " + r.body()).isEqualTo(200);
        return r.headers().allValues("set-cookie").stream().filter(c -> !c.startsWith("XSRF-TOKEN=")).map(c -> c.substring(0, c.indexOf(';'))).findFirst().orElseThrow();
    }

    protected HttpResponse<String> get(String session, String path) { return send(HttpRequest.newBuilder(uri(path)).header("Cookie", session).GET()); }

    protected HttpResponse<String> put(String session, String path, String body) { return write(session, path, "PUT", body); }

    protected HttpResponse<String> post(String session, String path, String body) { return write(session, path, "POST", body); }

    protected HttpResponse<String> write(String session, String path, String method, String body) {
        return send(request(path, UUID.randomUUID().toString(), session).header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(body)));
    }

    /** A small PDF, sent like the file field of a screen. */
    protected HttpResponse<String> file(String session, String path, String name) {
        String edge = "edge" + UUID.randomUUID();
        String body = "--" + edge + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + name + "\"\r\nContent-Type: application/pdf\r\n\r\n%PDF-1.4 test\r\n--" + edge + "--\r\n";
        return send(request(path, UUID.randomUUID().toString(), session).header("Content-Type", "multipart/form-data; boundary=" + edge)
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)));
    }

    private HttpRequest.Builder request(String path, String csrf, String session) {
        return HttpRequest.newBuilder(uri(path)).header("X-XSRF-TOKEN", csrf).header("Cookie", "XSRF-TOKEN=" + csrf + (session.isEmpty() ? "" : "; " + session));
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
