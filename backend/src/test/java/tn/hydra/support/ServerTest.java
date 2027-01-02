package tn.hydra.support;

import com.jayway.jsonpath.JsonPath;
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

/** For a test through the real server: a company, its people, and the calls of a browser. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
public abstract class ServerTest {

    /** The smallest PNG: one pixel. */
    protected static final byte[] PHOTO = java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==");

    @Value("${local.server.port}") private int port;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    protected final String secret = UUID.randomUUID().toString();

    /** The company the next records and people belong to. */
    protected UUID org;

    protected UUID company(String name) {
        org = id("insert into organization (name) values (?) returning id", name + " " + UUID.randomUUID());
        return user(null, true);
    }

    protected UUID user(String role, boolean isOwner) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into app_user (id, org_id, email, password_hash, full_name, is_owner, is_active, must_change_password) values (?, ?, ?, ?, ?, ?, true, false)
                """, id, org, id + "@hydra.test", encoder.encode(secret), role == null ? "MO-A" : role, isOwner);
        if (role != null) jdbc.update("insert into user_role (user_id, role_id) select ?, id from role where org_id is null and code = ?", id, role);
        return id;
    }

    /** A person with this role, on this chantier, signed in. */
    protected String member(String role, UUID project) {
        UUID who = user(role, false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", project, who);
        return signIn(who);
    }

    protected UUID project(String name, UUID by) {
        return id("insert into project (org_id, name, created_by) values (?, ?, ?) returning id", org, name, by);
    }

    protected UUID id(String sql, Object... args) { return jdbc.queryForObject(sql, UUID.class, args); }

    protected static String ok(HttpResponse<String> r) {
        assertThat(r.statusCode()).as(r.body()).isBetween(200, 204);
        return r.body();
    }

    protected static void refused(HttpResponse<String> r, int status, String code) {
        assertThat(r.statusCode()).as(r.body()).isEqualTo(status);
        assertThat(r.body()).contains(code);
    }

    protected static <T> T at(HttpResponse<String> r, String path) { return JsonPath.read(ok(r), path); }

    protected String signIn(UUID user) {
        String csrf = UUID.randomUUID().toString();
        HttpResponse<String> r = send(HttpRequest.newBuilder(uri("/api/auth/login")).header("Content-Type", "application/json").header("X-XSRF-TOKEN", csrf)
                .header("Cookie", "XSRF-TOKEN=" + csrf).POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"" + user + "@hydra.test\",\"password\":\"" + secret + "\"}")));
        assertThat(r.statusCode()).as("login " + r.body()).isEqualTo(200);
        return r.headers().allValues("set-cookie").stream().filter(c -> !c.startsWith("XSRF-TOKEN=")).map(c -> c.substring(0, c.indexOf(';'))).findFirst().orElseThrow();
    }

    /** A file as it is served: a PDF read as text would be broken. */
    protected byte[] bytes(String session, String path) {
        try {
            HttpResponse<byte[]> r = HttpClient.newHttpClient().send(HttpRequest.newBuilder(uri(path)).header("Cookie", session).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
            assertThat(r.statusCode()).isEqualTo(200);
            return r.body();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    protected HttpResponse<String> get(String session, String path) {
        return send(HttpRequest.newBuilder(uri(path)).header("Cookie", session).GET());
    }

    /** The same address, asked as another kind of file. */
    protected HttpResponse<String> getAs(String session, String path, String accept) { return send(HttpRequest.newBuilder(uri(path)).header("Cookie", session).header("Accept", accept).GET()); }

    protected HttpResponse<String> put(String session, String path, String body) { return write(session, path, "PUT", body); }

    protected HttpResponse<String> post(String session, String path, String body) { return write(session, path, "POST", body); }

    protected HttpResponse<String> patch(String session, String path, String body) { return write(session, path, "PATCH", body); }

    protected HttpResponse<String> delete(String session, String path) { return write(session, path, "DELETE", null); }

    private HttpResponse<String> write(String session, String path, String method, String body) {
        // As every page does (T439): each writing says the number of its press. One press may make many things.
        return send(request(session, path, "application/json").header("X-Press", UUID.randomUUID().toString()).method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)));
    }

    /** A form with one JSON part and photos. type: the content type said for the files. */
    protected HttpResponse<String> form(String session, String path, String name, String json, String fileName, String type, int files) {
        return form(session, path, name, json, fileName, java.util.Collections.nCopies(files, new Sent("p.png", type, PHOTO)));
    }

    /** A file as a browser sends it: its name and its type are only what the sender says. */
    public record Sent(String name, String type, byte[] content) {}

    protected HttpResponse<String> form(String session, String path, String name, String json, String fileName, List<Sent> files) {
        String b = "b" + UUID.randomUUID();
        List<byte[]> parts = new java.util.ArrayList<>();
        if (json != null) parts.add(("--" + b + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\nContent-Type: application/json\r\n\r\n" + json + "\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        for (Sent f : files) {
            parts.add(("--" + b + "\r\nContent-Disposition: form-data; name=\"" + fileName + "\"; filename=\"" + f.name() + "\"\r\nContent-Type: " + f.type() + "\r\n\r\n").getBytes());
            parts.add(f.content());
            parts.add("\r\n".getBytes());
        }
        parts.add(("--" + b + "--\r\n").getBytes());
        return send(request(session, path, "multipart/form-data; boundary=" + b).POST(HttpRequest.BodyPublishers.ofByteArrays(parts)));
    }

    /** Signs in as the phone app does: its token. */
    protected String phoneOf(UUID who) { return JsonPath.read(ok(app(null, "POST", "/api/mobile/sign-in", "{\"email\":\"" + who + "@hydra.test\",\"password\":\"" + secret + "\"}")), "$.token"); }

    /** A call of the phone app: a token, no cookie. */
    protected HttpResponse<String> app(String token, String method, String path, String body) {
        HttpRequest.Builder r = HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json");
        if (token != null) r.header("Authorization", "Bearer " + token);
        return send(r.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)));
    }

    /** One call of {@link Addresses}. session null: nobody is signed in. */
    protected HttpResponse<String> call(String session, Addresses.Call c) {
        String who = session == null ? "nobody=1" : session;
        if (c.form()) return form(who, c.path(), c.part() == null ? "nothing" : c.part(), c.json(), c.file() == null ? "nothing" : c.file(), List.of(new Sent("p.png", "image/png", PHOTO)));
        return c.method().equals("GET") ? get(who, c.path()) : write(who, c.path(), c.method(), c.json());
    }

    private HttpRequest.Builder request(String session, String path, String type) {
        String csrf = UUID.randomUUID().toString();
        return HttpRequest.newBuilder(uri(path)).header("Content-Type", type).header("X-XSRF-TOKEN", csrf).header("Cookie", "XSRF-TOKEN=" + csrf + "; " + session);
    }

    protected URI uri(String path) { return URI.create("http://127.0.0.1:" + port + path); }

    /** An address that does not answer is a failure with its name, not a run that hangs until GitHub stops it. */
    protected HttpResponse<String> send(HttpRequest.Builder request) {
        HttpRequest asked = request.timeout(java.time.Duration.ofMinutes(2)).build();
        try {
            return http.send(asked, HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            throw new IllegalStateException(asked.method() + " " + asked.uri(), e);
        }
    }
}
