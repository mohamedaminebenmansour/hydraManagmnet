package tn.hydra.support;

import com.jayway.jsonpath.JsonPath;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T46: one invented company (a gérant, one chantier, a bank with 50 000 TND, a supplier) and a small client that signs in and
 * calls the page addresses. Tests that use only the addresses stay valid when the classes behind them are split.
 */
public final class TestCompany {

    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final int port;
    private final String secret = UUID.randomUUID().toString();

    public final UUID org;
    public final UUID gerant;
    public final UUID site;
    public final UUID bank;
    public final UUID supplier;

    public TestCompany(JdbcTemplate jdbc, PasswordEncoder encoder, int port) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.port = port;
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        gerant = person(true);
        site = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'Fournisseur ST-1') returning id", org);
        id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, created_by)
                values (?, 'IN', 50000, 'TND', current_date, ?, 'POSTED', ?) returning id
                """, org, bank, gerant);
    }

    // ── people ──────────────────────────────────────────────────────────────────────────────────────────────────

    /** Someone with this job, member of the chantier. */
    public UUID member(String role) {
        UUID id = person(false);
        jdbc.update("insert into user_role (user_id, role_id) select ?, id from role where org_id is null and code = ?", id, role);
        jdbc.update("insert into project_member (project_id, user_id, project_role) values (?, ?, 'VIEWER')", site, id);
        return id;
    }

    /** An active account of the company without a job and outside the chantier. */
    public UUID stranger() { return person(false); }

    private UUID person(boolean owner) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into app_user (id, org_id, email, password_hash, full_name, is_owner, is_active, must_change_password)
                values (?, ?, ?, ?, 'MO-A', ?, true, false)
                """, id, org, id + "@hydra.test", encoder.encode(secret), owner);
        return id;
    }

    // ── money ───────────────────────────────────────────────────────────────────────────────────────────────────

    /** The body of a payment from the bank to the supplier. */
    public String payment(String amount) {
        return "{\"movementType\":\"OUT\",\"fromPotId\":\"" + bank + "\",\"amount\":" + amount + ",\"movementDate\":\"" + LocalDate.now()
                + "\",\"projectId\":\"" + site + "\",\"partyId\":\"" + supplier
                + "\",\"label\":\"Travaux\",\"paymentMode\":\"CHEQUE\",\"paymentRef\":\"0001\",\"noInvoiceReason\":\"Avance\"}";
    }

    /** The body of the same payment sent for its approval, to /api/cash/operations. */
    public String sending(String amount) {
        return "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"fromPotId\":\"" + bank + "\",\"amount\":" + amount + ",\"date\":\"" + LocalDate.now()
                + "\",\"projectId\":\"" + site + "\",\"partyId\":\"" + supplier
                + "\",\"label\":\"Travaux\",\"paymentMode\":\"CHEQUE\",\"paymentRef\":\"0001\",\"noInvoiceReason\":\"Avance\"}";
    }

    /** A payment sent for approval; the id of the movement. */
    public UUID sendPayment(String session, String amount) {
        return UUID.fromString(JsonPath.read(ok(post(session, "/api/cash/operations", sending(amount))), "$.id"));
    }

    public BigDecimal bankBalance() {
        String body = ok(get(signIn(gerant), "/api/cash/pots/" + bank + "/balance"));
        return new BigDecimal(JsonPath.read(body, "$.balance").toString());
    }

    // ── approval ────────────────────────────────────────────────────────────────────────────────────────────────

    public UUID instanceOf(UUID subject) {
        return id("select id from process_instance where subject_id = ? order by created_at desc limit 1", subject);
    }

    public UUID openStep(UUID instance) {
        return id("select id from process_step_instance where instance_id = ? and status = 'PENDING' order by step_order limit 1", instance);
    }

    public static String step(UUID instance, UUID step, String action) {
        return "/api/processes/" + instance + "/steps/" + step + "/" + action;
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    public UUID id(String sql, Object... args) { return jdbc.queryForObject(sql, UUID.class, args); }

    public String text(String sql, Object... args) { return jdbc.queryForObject(sql, String.class, args); }

    public List<String> events(UUID entity) {
        return jdbc.queryForList("select action from event_log where entity_id = ?", String.class, entity);
    }

    // ── server ──────────────────────────────────────────────────────────────────────────────────────────────────

    public String signIn(UUID user) {
        HttpResponse<String> r = post("", "/api/auth/login", "{\"email\":\"" + user + "@hydra.test\",\"password\":\"" + secret + "\"}");
        assertThat(r.statusCode()).as("login " + r.body()).isEqualTo(200);
        return r.headers().allValues("set-cookie").stream().filter(c -> !c.startsWith("XSRF-TOKEN="))
                .map(c -> c.substring(0, c.indexOf(';'))).findFirst().orElseThrow();
    }

    /** The password step alone (T121), with the cookies already known by the device. */
    public HttpResponse<String> password(UUID user, String cookies) {
        return post(cookies, "/api/auth/login", "{\"email\":\"" + user + "@hydra.test\",\"password\":\"" + secret + "\"}");
    }

    public String secret() { return secret; }

    public static String cookie(HttpResponse<String> r, String name) {
        return r.headers().allValues("set-cookie").stream().filter(c -> c.startsWith(name + "=")).map(c -> c.substring(0, c.indexOf(';'))).findFirst().orElseThrow();
    }

    public HttpResponse<String> get(String session, String path) { return call(session, "GET", path, null); }

    public HttpResponse<String> post(String session, String path, String body) { return call(session, "POST", path, body); }

    /** One small PNG sent as « file », with its title. */
    public HttpResponse<String> postFile(String session, String path, String title, String docType) {
        String edge = "edge" + UUID.randomUUID();
        String body = part(edge, "title", title) + part(edge, "docType", docType)
                + "--" + edge + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"bon.png\"\r\nContent-Type: image/png\r\n\r\n";
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.writeBytes(body.getBytes(StandardCharsets.UTF_8));
        bytes.writeBytes(Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="));
        bytes.writeBytes(("\r\n--" + edge + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return send(session, "POST", path, "multipart/form-data; boundary=" + edge, HttpRequest.BodyPublishers.ofByteArray(bytes.toByteArray()));
    }

    /** T148: an entry of the site with one photo, as the page « Saisies de terrain » sends it. */
    public HttpResponse<String> postEntry(String session, String entry, byte[] photo) { return postPart(session, "/api/field-entries", "entry", entry, "files", photo); }

    /** A page that sends its answers in one part and, when there is one, a photo in another. */
    public HttpResponse<String> postPart(String session, String path, String part, String json, String filePart, byte[] photo) {
        String edge = "edge" + UUID.randomUUID();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.writeBytes(("--" + edge + "\r\nContent-Disposition: form-data; name=\"" + part + "\"; filename=\"entry.json\"\r\nContent-Type: application/json\r\n\r\n" + json).getBytes(StandardCharsets.UTF_8));
        if (photo != null) {
            bytes.writeBytes(("\r\n--" + edge + "\r\nContent-Disposition: form-data; name=\"" + filePart + "\"; filename=\"papier.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            bytes.writeBytes(photo);
        }
        bytes.writeBytes(("\r\n--" + edge + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return send(session, "POST", path, "multipart/form-data; boundary=" + edge, HttpRequest.BodyPublishers.ofByteArray(bytes.toByteArray()));
    }

    /** Any file sent as « file ». */
    public HttpResponse<String> postBytes(String session, String path, byte[] file, String name) {
        String edge = "edge" + UUID.randomUUID();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.writeBytes(("--" + edge + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + name + "\"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        bytes.writeBytes(file);
        bytes.writeBytes(("\r\n--" + edge + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return send(session, "POST", path, "multipart/form-data; boundary=" + edge, HttpRequest.BodyPublishers.ofByteArray(bytes.toByteArray()));
    }

    private static String part(String edge, String name, String value) {
        return "--" + edge + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n";
    }

    // ── phone app (T128) ────────────────────────────────────────────────────────────────────────────────────────

    /** Signs in as the site app does; the token of the phone. */
    public String phone(UUID user) {
        return JsonPath.read(ok(phoneSignIn(user, "")), "$.token");
    }

    /** more: other fields of the body, « ,"code":"…" ». */
    public HttpResponse<String> phoneSignIn(UUID user, String more) {
        return phone(null, "POST", "/api/mobile/sign-in", "{\"email\":\"" + user + "@hydra.test\",\"password\":\"" + secret + "\"" + more + "}");
    }

    /** A call of the app: a token, no cookie. */
    public HttpResponse<String> phone(String token, String method, String path, String body) {
        return phone(token, method, path, body, null);
    }

    /** The same address again, with the mark of the answer already kept: 304 when nothing changed. */
    public HttpResponse<String> phoneIfChanged(String token, String path, String etag) { return phone(token, "GET", path, null, etag); }

    private HttpResponse<String> phone(String token, String method, String path, String body, String etag) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (etag != null) request.header("If-None-Match", etag);
        if (token != null) request.header("Authorization", "Bearer " + token);
        try {
            return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** One file of the app: its raw bytes and its print. */
    public HttpResponse<String> phoneFile(String token, UUID id, UUID entry, String kind, String sha256, byte[] content) {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/mobile/media/" + id + "?entryId=" + entry + "&kind=" + kind + "&sha256=" + sha256))
                .header("Content-Type", "application/octet-stream").header("Authorization", "Bearer " + token).PUT(HttpRequest.BodyPublishers.ofByteArray(content)).build();
        try {
            return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public HttpResponse<String> put(String session, String path, String body) { return call(session, "PUT", path, body); }

    public HttpResponse<String> delete(String session, String path) { return call(session, "DELETE", path, null); }

    private HttpResponse<String> call(String session, String method, String path, String body) {
        return send(session, method, path, "application/json",
                body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
    }

    /** T439: a writing with the number of its press, sent without waiting for its answer. */
    public java.util.concurrent.CompletableFuture<HttpResponse<String>> pressed(String session, String path, String body, String press) {
        String csrf = UUID.randomUUID().toString();
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).header("Content-Type", "application/json").header("X-XSRF-TOKEN", csrf)
                .header("Cookie", "XSRF-TOKEN=" + csrf + "; " + session).POST(HttpRequest.BodyPublishers.ofString(body));
        return HTTP.sendAsync((press == null ? request : request.header("X-Press", press)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> send(String session, String method, String path, String type, HttpRequest.BodyPublisher body) {
        String csrf = UUID.randomUUID().toString();
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Content-Type", type).header("X-XSRF-TOKEN", csrf)
                .header("Cookie", "XSRF-TOKEN=" + csrf + (session.isEmpty() ? "" : "; " + session))
                .method(method, body).build();
        try {
            return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static String ok(HttpResponse<String> r) {
        assertThat(r.statusCode()).as(r.body()).isBetween(200, 204);
        return r.body();
    }

    /** An answer without its identifiers and its hours: their digits can look like the amount that must not be there (06:12:44.635782 holds « 357 »). */
    public static String withoutMarks(String body) {
        return body.replaceAll("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}", "id").replaceAll("\\d{4}-\\d{2}-\\d{2}T[0-9:.]+(Z|[+-]\\d{2}:\\d{2})?", "hour");
    }

    /** Refused with this status and this code, which the screens read. */
    public static void refused(HttpResponse<String> r, int status, String code) {
        assertThat(r.statusCode()).as(r.body()).isEqualTo(status);
        assertThat(r.body()).contains("\"" + code + "\"");
    }
}
