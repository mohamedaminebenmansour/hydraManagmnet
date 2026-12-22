package tn.hydra.check;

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
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T38 S1 (docs/modules/check/spec.md): « Deux preuves », ST_PAID and DOUBLE_PAY through the real server. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class CheckTest {

    private static final String API = "/api/checks";
    private static final String SUBS = "/api/subcontracts";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();
    private final LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis"));

    private UUID org;
    private UUID gerant;
    private UUID site;
    private UUID bank;
    private UUID st1;
    private UUID supplier;
    private String owner;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        gerant = user(null, true);
        site = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        st1 = id("insert into party (org_id, type, name) values (?, 'SUB', 'ST-1') returning id", org);
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'FRN-1') returning id", org);
        owner = signIn(gerant);
    }

    /** Contract 100 000, retention 5 %, cap 10 %: 34 000 of work gives 32 300 due, so 42 300 may be paid. */
    @Test
    void aSubcontractorPaidAboveHisWork_isOneRedLine_andGoesWithTheNextAttachment() {
        String id = contract(st1, "ST-C-1", "TTC", "ASK");
        List<String> lines = JsonPath.read(ok(get(owner, SUBS + "/" + id)), "$.lines[*].id");
        attachment(id, lines, today.minusDays(3), "2000", "1500");
        pay(st1, "42300", "Situation n°1");
        assertThat(num(summary("ST_PAID"), "$.gaps")).isEqualByComparingTo("0");                 // exactly at the limit: agreement
        assertThat(num(summary("ST_PAID"), "$.checked")).isEqualByComparingTo("1");

        circuit(st1, "1700.500");
        String page = ok(get(owner, API + "/ST_PAID?status=GAP"));
        assertThat(num(page, "$.total")).isEqualByComparingTo("1");
        assertThat(num(page, "$.items[0].amountA")).isEqualByComparingTo("42300");
        assertThat(num(page, "$.items[0].amountB")).isEqualByComparingTo("44000.500");
        assertThat(num(page, "$.gapTotal")).isEqualByComparingTo("1700.500");

        // Both papers of the line add up to its two amounts.
        String line = ok(get(owner, API + "/ST_PAID/line?key=" + JsonPath.read(page, "$.items[0].key")));
        assertThat(sum(line, "$.proofsA[*].amount")).isEqualByComparingTo("42300");
        assertThat(sum(line, "$.proofsB[*].amount")).isEqualByComparingTo("44000.500");

        attachment(id, lines, today, "3000", "1500");
        assertThat(num(summary("ST_PAID"), "$.gaps")).isEqualByComparingTo("0");
    }

    @Test
    void aDeliveryPaidTwice_isSeen_andGoesWhenOnePaymentIsReversed() {
        UUID invoice = invoice("BL-0045", "FA-45", "800");
        UUID first = pay(supplier, "800", "Facture FA-45");
        jdbc.update("insert into payment_allocation (org_id, facture_id, movement_id, amount, created_by) values (?, ?, ?, 800, ?)", org, invoice, first, gerant);
        assertThat(num(summary("DOUBLE_PAY"), "$.gaps")).isEqualByComparingTo("0");

        UUID second = named("350", "bl 45");
        String page = ok(get(owner, API + "/DOUBLE_PAY"));
        assertThat(JsonPath.<String>read(page, "$.items[0].state")).isEqualTo("GAP");
        assertThat(num(page, "$.items[0].amountA")).isEqualByComparingTo("800");
        assertThat(num(page, "$.items[0].amountB")).isEqualByComparingTo("1150");
        assertThat(num(page, "$.items[0].gap")).isEqualByComparingTo("350");
        String line = ok(get(owner, API + "/DOUBLE_PAY/line?key=" + JsonPath.read(page, "$.items[0].key")));
        assertThat(JsonPath.<List<Object>>read(line, "$.proofsA")).hasSize(1);
        assertThat(JsonPath.<List<Object>>read(line, "$.proofsB")).hasSize(2);
        assertThat(get(owner, API + "/DOUBLE_PAY/export").statusCode()).isEqualTo(200);

        id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, to_pot_id, project_id, party_id, money_kind, label, status, reverses_id, created_by)
                values (?, 'IN', 350, current_date, ?, ?, ?, 'REAL', 'Contre-passation', 'POSTED', ?, ?) returning id
                """, org, bank, site, supplier, second, gerant);
        assertThat(num(summary("DOUBLE_PAY"), "$.gaps")).isEqualByComparingTo("0");
    }

    @Test
    void aDeliveryWithoutInvoice_isNoProof_andAPaymentWithoutNumberIsSaid() {
        named("500", "BL 7");
        UUID silent = pay(supplier, "90", "Gravier");
        assertThat(silent).isNotNull();
        String s = summary("DOUBLE_PAY");
        assertThat(num(s, "$.gaps")).isEqualByComparingTo("0");
        assertThat(num(s, "$.noProof")).isEqualByComparingTo("1");
        id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, party_id, money_kind, nature, label, status, created_by)
                values (?, 'OUT', 60, current_date, ?, ?, ?, 'REAL', 'MATERIEL', 'Sable', 'POSTED', ?) returning id
                """, org, bank, site, supplier, gerant);
        assertThat(JsonPath.<String>read(summary("DOUBLE_PAY"), "$.leftOut")).startsWith("1 paiement");
    }

    @Test
    void anotherCompany_andAPersonOutsideTheChantier_seeNothing() {
        named("500", "BL 9");
        assertThat(get(signIn(user("QA", false)), API + "/DOUBLE_PAY").statusCode()).as("no right to read money (V78)").isEqualTo(403);
        UUID stranger = user("CONDUCTEUR", false);
        assertThat(num(ok(get(signIn(stranger), API + "/DOUBLE_PAY?period=ALL")), "$.total")).isEqualByComparingTo("0");

        String key = JsonPath.read(ok(get(owner, API + "/DOUBLE_PAY")), "$.items[0].key");
        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        String other = signIn(user(null, true));
        assertThat(num(ok(get(other, API + "/DOUBLE_PAY?period=ALL")), "$.total")).isEqualByComparingTo("0");
        assertThat(get(other, API + "/DOUBLE_PAY/line?key=" + key).statusCode()).isEqualTo(404);
        assertThat(get(other, API + "/NOTHING").statusCode()).isEqualTo(404);
    }

    // ── data ──────────────────────────────────────────────────────────────────

    /** The counts of one control. */
    private String summary(String code) {
        List<Object> found = JsonPath.read(ok(get(owner, API)), "$[?(@.code == '" + code + "')]");
        return JsonPath.parse(found.getFirst()).jsonString();
    }

    private static BigDecimal sum(String json, String path) {
        return JsonPath.<List<Object>>read(json, path).stream().map(v -> new BigDecimal(v.toString())).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private UUID invoice(String delivery, String reference, String amount) {
        UUID place = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt PRJ-A', ?) returning id", org, site, gerant);
        UUID bl = id("""
                insert into bon_livraison (org_id, project_id, supplier_party_id, status, reference, location_id, created_by)
                values (?, ?, ?, 'POSTED', ?, ?, ?) returning id
                """, org, site, supplier, delivery, place, gerant);
        return id("""
                insert into facture (org_id, project_id, supplier_party_id, reference, invoice_date, due_date, amount_ht, amount_ttc, status, created_by, bl_id)
                values (?, ?, ?, ?, current_date, current_date, ?::numeric, ?::numeric, 'VALIDATED', ?, ?) returning id
                """, org, site, supplier, reference, amount, amount, gerant, bl);
    }

    private UUID named(String amount, String delivery) {
        return id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, party_id, money_kind, label, status, created_by, delivery_refs)
                values (?, 'OUT', ?::numeric, current_date, ?, ?, ?, 'REAL', 'Matériel', 'POSTED', ?, array[?]) returning id
                """, org, amount, bank, site, supplier, gerant, delivery);
    }

    private String contract(UUID party, String reference, String basis, String rule) {
        return JsonPath.read(ok(post(owner, SUBS, body(party, reference, basis, rule, null, null))), "$.id");
    }

    private String body(UUID party, String reference, String basis, String rule, Integer version, List<String> ids) {
        String l1 = (ids == null ? "" : "\"id\":\"" + ids.get(0) + "\",") + "\"code\":\"1.1\",\"designation\":\"Terrassement en tranchée\",\"unit\":\"m³\",\"quantity\":5000,\"unitPrice\":8";
        String l2 = (ids == null ? "" : "\"id\":\"" + ids.get(1) + "\",") + "\"code\":\"2.1\",\"designation\":\"Pose PEHD DN110\",\"unit\":\"ml\",\"quantity\":5000,\"unitPrice\":12";
        return "{\"reference\":\"" + reference + "\",\"title\":\"Pose du réseau\",\"projectId\":\"" + site + "\",\"partyId\":\"" + party + "\",\"signedOn\":null,"
                + "\"priceBasis\":\"" + basis + "\",\"vatRate\":19,\"retentionRate\":5,\"advanceCapRate\":10,\"supplyRule\":\"" + rule + "\",\"note\":null,"
                + "\"lines\":[{" + l1 + "},{" + l2 + "}],\"version\":" + version + "}";
    }

    /** A validated attachement. */
    private String attachment(String contract, List<String> lines, LocalDate end, String q1, String q2) {
        String id = JsonPath.read(ok(post(owner, SUBS + "/" + contract + "/attachments", att(lines, end, q1, q2))), "$.id");
        ok(post(owner, SUBS + "/attachments/" + id + "/validate?version=0", ""));
        return id;
    }

    private static String qty(List<String> lines, String q1, String q2) {
        return "[{\"contractLineId\":\"" + lines.get(0) + "\",\"quantity\":" + q1 + "},{\"contractLineId\":\"" + lines.get(1) + "\",\"quantity\":" + q2 + "}]";
    }

    private static String att(List<String> lines, LocalDate end, String q1, String q2) {
        return att(lines, end, q1, q2, null);
    }

    private static String att(List<String> lines, LocalDate end, String q1, String q2, Integer version) {
        return "{\"periodEnd\":\"" + end + "\",\"note\":null,\"lines\":" + qty(lines, q1, q2) + ",\"version\":" + version + "}";
    }

    private UUID pay(UUID party, String amount, String label) {
        return id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, party_id, money_kind, label, status, created_by)
                values (?, 'OUT', ?::numeric, current_date, ?, ?, ?, 'REAL', ?, 'POSTED', ?) returning id
                """, org, amount, bank, site, party, label, gerant);
    }

    /** A payment waiting for its visa: a draft in a running circuit. */
    private void circuit(UUID party, String amount) {
        UUID payment = id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, party_id, money_kind, label, status, created_by)
                values (?, 'OUT', ?::numeric, current_date, ?, ?, ?, 'REAL', 'Paiement', 'DRAFT', ?) returning id
                """, org, amount, bank, site, party, gerant);
        UUID template = id("insert into process_template (org_id, key, name) values (?, ?, 'Visa') returning id", org, "T-" + UUID.randomUUID());
        UUID instance = id("""
                insert into process_instance (org_id, project_id, template_id, status, subject_type, subject_id, created_by)
                values (?, ?, ?, 'RUNNING', 'CASH_MOVEMENT', ?, ?) returning id
                """, org, site, template, payment, gerant);
        jdbc.update("update cash_movement set process_instance_id = ? where id = ?", instance, payment);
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
