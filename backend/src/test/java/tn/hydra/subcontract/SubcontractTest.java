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
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T24 (docs/modules/subcontract/spec.md, rules ST1 to ST12): the account of a subcontractor. Through the real server, fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class SubcontractTest {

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
    private UUID bank;
    private UUID st1;
    private UUID st2;
    private UUID renter;
    private UUID depot;
    private UUID sand;
    private String owner;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        gerant = user(null, true);
        site = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        st1 = id("insert into party (org_id, type, name) values (?, 'SUB', 'ST-1') returning id", org);
        st2 = id("insert into party (org_id, type, name) values (?, 'SUB', 'ST-2') returning id", org);
        renter = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'LOUEUR-1') returning id", org);
        depot = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt PRJ-A', ?) returning id", org, site, gerant);
        sand = id("insert into stock_item (org_id, name, uom, created_by) values (?, 'Sable', 'voyage', ?) returning id", org, gerant);
        owner = signIn(gerant);
    }

    /** ST2: the example of doc 49 §2, to the millime, through the screens' addresses. */
    @Test
    void theExampleOf49_toTheMillime() {
        String id = contract(st1, "ST-C-1", "TTC", "ASK");
        List<String> lines = JsonPath.read(ok(get(owner, API + "/" + id)), "$.lines[*].id");

        // ST4: the preview says the cumul and its amount before saving.
        String preview = ok(post(owner, API + "/" + id + "/attachments/preview", qty(lines, "2000", "1500")));
        assertThat(num(preview, "$.periodAmount")).isEqualByComparingTo("34000");
        attachment(id, lines, today.minusDays(40), "2000", "1500");
        String att2 = attachment(id, lines, today.minusDays(10), "3000", "3500");
        assertThat(JsonPath.<List<String>>read(ok(get(owner, API + "/" + id)), "$.attachments[*].status")).containsExactly("VALIDATED", "VALIDATED");
        assertThat(num(ok(get(owner, API + "/" + id)), "$.attachments[1].periodAmount")).isEqualByComparingTo("66000");

        // ST6, ST7: sand given (30 × 300, price typed) and machines paid to a renter, « à décider » until decided.
        UUID exit = stockExit(sand, "30", st1);
        UUID bc = order("BC-7");
        id("insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by) values (?, ?, ?, 10, 'voyage', 280, ?) returning id",
                org, bc, sand, gerant);
        jdbc.update("update purchase_order set status = 'CONFIRMED', number = 'BC-7' where id = ?", bc);
        UUID machines = pay(renter, "10000", "Location pelle pour ST-1");
        String candidates = ok(get(owner, API + "/" + id + "/candidates"));
        assertThat(JsonPath.<List<Number>>read(candidates, "$[?(@.source == 'STOCK')].price").getFirst().intValue()).isEqualTo(280);     // last order price
        assertThat(JsonPath.<List<String>>read(candidates, "$[?(@.source == 'STOCK')].priceRule").getFirst()).isEqualTo("Dernier prix de commande BC-7");
        String sandLink = JsonPath.read(ok(post(owner, API + "/" + id + "/charges", "{\"source\":\"STOCK\",\"refId\":\"" + exit + "\",\"unitPrice\":300}")), "$.id");
        String machineLink = JsonPath.read(ok(post(owner, API + "/" + id + "/charges", "{\"source\":\"PAYMENT\",\"refId\":\"" + machines + "\"}")), "$.id");
        String before = ok(get(owner, API + "/" + id));
        assertThat(num(before, "$.account.supplied")).isEqualByComparingTo("0");                                          // CS-3: never alone
        assertThat(num(before, "$.account.toDecide")).isEqualByComparingTo("19000");
        assertThat(JsonPath.<String>read(before, "$.account.state")).isEqualTo("TO_DECIDE");
        ok204(put(owner, API + "/charges/" + sandLink, "{\"decision\":\"DEDUCT\",\"version\":0}"));
        ok204(put(owner, API + "/charges/" + machineLink, "{\"decision\":\"DEDUCT\",\"version\":0}"));

        // Advance 30 000 and situation n°1 25 000 paid to ST-1; a payment to ST-1 on another chantier does not count.
        pay(st1, "30000", "Avance");
        pay(st1, "25000", "Situation n°1");
        UUID elsewhere = id("insert into project (org_id, name, created_by) values (?, 'PRJ-B', ?) returning id", org, gerant);
        jdbc.update("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, party_id, money_kind, label, status, created_by)
                values (?, 'OUT', 999, current_date, ?, ?, ?, 'REAL', 'Ailleurs', 'POSTED', ?)
                """, org, bank, elsewhere, st1, gerant);

        String d = ok(get(owner, API + "/" + id));
        assertThat(num(d, "$.account.worksTtc")).isEqualByComparingTo("100000");
        assertThat(num(d, "$.account.retention")).isEqualByComparingTo("5000");
        assertThat(num(d, "$.account.supplied")).isEqualByComparingTo("9000");
        assertThat(num(d, "$.account.paidForHim")).isEqualByComparingTo("10000");
        assertThat(num(d, "$.account.due")).isEqualByComparingTo("76000");
        assertThat(num(d, "$.account.paid")).isEqualByComparingTo("55000");
        assertThat(num(d, "$.account.left")).isEqualByComparingTo("21000.000");
        assertThat(JsonPath.<String>read(d, "$.account.state")).isEqualTo("TO_PAY");
        // ST8: the bon is opened with the amount left and the number of the situation.
        assertThat(num(d, "$.bon.amount")).isEqualByComparingTo("21000");
        assertThat(JsonPath.<String>read(d, "$.bon.label")).isEqualTo("Situation n°2 — ST-C-1 — ST-1");
        assertThat(JsonPath.<List<String>>read(d, "$.sentence").getFirst().replace('\u00a0', ' ')).isEqualTo("Il reste 21 000,000 TND à payer à ST-1.");

        // A payment in its approval circuit is counted, so that nobody makes a second bon.
        circuit(st1, "1000");
        assertThat(num(ok(get(owner, API + "/" + id)), "$.account.left")).isEqualByComparingTo("20000");

        // The list, its Excel and the statement say the same.
        String list = ok(get(owner, API));
        assertThat(num(list, "$.rows[0].left")).isEqualByComparingTo("20000");
        assertThat(get(owner, API + "/export").statusCode()).isEqualTo(200);
        HttpResponse<String> pdf = get(owner, API + "/" + id + "/statement.pdf");
        assertThat(pdf.statusCode()).isEqualTo(200);
        assertThat(pdf.body()).startsWith("%PDF");

        // ST5: a validated attachement is frozen by the database, and its contract lines keep their price.
        assertThatThrownBy(() -> jdbc.update("update sub_attachment_line set quantity = 1 where attachment_id = ?::uuid", att2)).hasMessageContaining("SUB_ATTACHMENT_LOCKED");
        assertThatThrownBy(() -> jdbc.update("update sub_contract_line set unit_price = 9 where id = ?::uuid", lines.get(0))).hasMessageContaining("SUB_LINE_LOCKED");
        // ST11, RR1 (T443): the bank guarantee, by its number, frees the retention.
        int version = JsonPath.read(ok(get(owner, API + "/" + id)), "$.contract.version");
        ok204(put(owner, API + "/" + id + "/reception", "{\"receivedOn\":\"" + today + "\",\"version\":" + version + ",\"basis\":\"CAUTION\",\"reference\":\"CB-7\"}"));
        assertThat(num(ok(get(owner, API + "/" + id)), "$.account.left")).isEqualByComparingTo("25000");
    }

    /** ST4, ST5: cumul calculated, negative refused, over the contract said; one draft at a time; dates in order. */
    @Test
    void attachements_cumulCalculated_negativeRefused_overSaid() {
        String id = contract(st1, "ST-C-2", "HT", "DEDUCT");
        List<String> lines = JsonPath.read(ok(get(owner, API + "/" + id)), "$.lines[*].id");
        attachment(id, lines, today.minusDays(20), "1000", "0");
        assertThat(post(owner, API + "/" + id + "/attachments", att(lines, today, "-1001", "0")).statusCode()).isEqualTo(400);       // cumul < 0
        String over = ok(post(owner, API + "/" + id + "/attachments/preview", qty(lines, "4500", "0")));
        assertThat(JsonPath.<List<String>>read(over, "$.warnings").getFirst()).contains("dépasse le contrat de 500 m³");
        String draft = JsonPath.read(ok(post(owner, API + "/" + id + "/attachments", att(lines, today, "4500", "0"))), "$.id");
        assertThat(post(owner, API + "/" + id + "/attachments", att(lines, today, "1", "0")).statusCode()).isEqualTo(409);           // one draft
        assertThat(put(owner, API + "/attachments/" + draft, att(lines, today.minusDays(30), "1", "0", 0)).statusCode()).isEqualTo(400); // before n°1
        String warn = ok(post(owner, API + "/attachments/" + draft + "/validate?version=0", ""));
        assertThat(JsonPath.<List<String>>read(warn, "$.warnings")).hasSize(1);
        // HT: works 5 500 × 8 = 44 000, TVA 19 % 8 360, retention 5 % of 52 360 = 2 618.
        String d = ok(get(owner, API + "/" + id));
        assertThat(num(d, "$.account.works")).isEqualByComparingTo("44000");
        assertThat(num(d, "$.account.vat")).isEqualByComparingTo("8360");
        assertThat(num(d, "$.account.retention")).isEqualByComparingTo("2618");
        assertThat(num(d, "$.account.left")).isEqualByComparingTo("49742");
        // ST12: HT/TTC and the retention are locked once an attachement is validated.
        int version = JsonPath.read(d, "$.contract.version");
        assertThat(put(owner, API + "/" + id, body(st1, "ST-C-2", "TTC", "DEDUCT", version, lines)).statusCode()).isEqualTo(409);
        // A deduction with the contract rule « Déduire » is deducted at once.
        UUID exit = stockExit(sand, "2", st1);
        ok(post(owner, API + "/" + id + "/charges", "{\"source\":\"STOCK\",\"refId\":\"" + exit + "\",\"unitPrice\":100.5}"));
        assertThat(num(ok(get(owner, API + "/" + id)), "$.account.supplied")).isEqualByComparingTo("201");
        assertThat(post(owner, API + "/" + id + "/charges", "{\"source\":\"STOCK\",\"refId\":\"" + exit + "\",\"unitPrice\":1}").statusCode()).isEqualTo(409);
    }

    /** ST3, ST9, ST10: two subcontractors do not mix; paid too much is red, the advance above the cap is said, no new bon. */
    @Test
    void twoSubcontractors_negativeLeft_andTheAdvanceCap() {
        String a = contract(st1, "ST-C-3", "TTC", "ASK");
        String b = contract(st2, "ST-C-4", "TTC", "ASK");
        assertThat(post(owner, API, body(st1, "ST-C-5", "TTC", "ASK", null, null)).statusCode()).isEqualTo(409);                     // ST3
        assertThat(post(owner, API, body(st2, "st-c-3", "TTC", "ASK", null, null)).statusCode()).isEqualTo(409);                     // same reference
        pay(st2, "30000", "Avance");
        UUID p = pay(st1, "5000", "Avance annulée");
        jdbc.update("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, to_pot_id, project_id, party_id, money_kind, label, status, reverses_id, created_by)
                values (?, 'IN', 5000, current_date, ?, ?, ?, 'REAL', 'Contre-passation', 'POSTED', ?, ?)
                """, org, bank, site, st1, p, gerant);
        String da = ok(get(owner, API + "/" + a)), db = ok(get(owner, API + "/" + b));
        assertThat(num(da, "$.account.paid")).isEqualByComparingTo("0");                                                       // cancelled
        assertThat(num(db, "$.account.left")).isEqualByComparingTo("-30000");
        assertThat(JsonPath.<String>read(db, "$.account.state")).isEqualTo("TOO_MUCH_CAP");
        assertThat(num(db, "$.account.advanceCap")).isEqualByComparingTo("10000");                                              // 10 % of 100 000
        assertThat(JsonPath.<Object>read(db, "$.bon")).isNull();
        assertThat(JsonPath.<Object>read(db, "$.advance")).isNull();
        assertThat(num(da, "$.advance.amount")).isEqualByComparingTo("10000");
        assertThat(JsonPath.<List<String>>read(db, "$.sentence").stream().map(t -> t.replace('\u00a0', ' ')).toList()).contains("Avance de 30 000,000 TND au-dessus du plafond de 10 % (10 000,000 TND).");
        // A contract with nothing validated may be removed; then the pair is free again.
        ok204(delete(owner, API + "/" + a + "?version=0"));
        assertThat(get(owner, API + "/" + a).statusCode()).isEqualTo(404);
        contract(st1, "ST-C-6", "TTC", "ASK");
    }

    /** spec §4: rights per job and per chantier, 403 without the right, 404 for another company (AC-05). */
    @Test
    void eachPerson_readsAndWritesOnlyWhatTheirRightsAllow() {
        String id = contract(st1, "ST-C-7", "TTC", "ASK");
        List<String> lines = JsonPath.read(ok(get(owner, API + "/" + id)), "$.lines[*].id");
        String finance = signIn(user("FINANCE", false));
        ok(get(finance, API + "/" + id));
        assertThat(post(finance, API, body(st2, "X-1", "TTC", "ASK", null, null)).statusCode()).isEqualTo(403);
        String conducteur = signIn(member(user("CONDUCTEUR", false)));
        String draft = JsonPath.read(ok(post(conducteur, API + "/" + id + "/attachments", att(lines, today, "10", "0"))), "$.id");
        assertThat(post(conducteur, API + "/attachments/" + draft + "/validate?version=0", "").statusCode()).isEqualTo(403);
        String lead = signIn(user("CHEF_PROJET", false));                                                                       // not a member
        assertThat(get(lead, API + "/" + id).statusCode()).isEqualTo(404);
        assertThat(JsonPath.<List<Object>>read(ok(get(lead, API)), "$.rows")).isEmpty();
        assertThat(get(signIn(user("CHEF_CHANTIER", false)), API).statusCode()).isEqualTo(403);

        org = id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID());
        String stranger = signIn(user(null, true));
        assertThat(get(stranger, API + "/" + id).statusCode()).isEqualTo(404);
        assertThat(JsonPath.<List<Object>>read(ok(get(stranger, API)), "$.rows")).isEmpty();
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private String contract(UUID party, String reference, String basis, String rule) {
        return JsonPath.read(ok(post(owner, API, body(party, reference, basis, rule, null, null))), "$.id");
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
        String id = JsonPath.read(ok(post(owner, API + "/" + contract + "/attachments", att(lines, end, q1, q2))), "$.id");
        ok(post(owner, API + "/attachments/" + id + "/validate?version=0", ""));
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

    private UUID stockExit(UUID item, String qty, UUID party) {
        return id("""
                insert into stock_move (org_id, move_type, qty, uom, move_date, from_location_id, item_id, project_id, party_id, created_by)
                values (?, 'OUT', ?::numeric, 'voyage', current_date, ?, ?, ?, ?, ?) returning id
                """, org, qty, depot, item, site, party, gerant);
    }

    private UUID order(String number) {
        return id("""
                insert into purchase_order (org_id, project_id, supplier_party_id, status, reference, ordered_at, created_by)
                values (?, ?, ?, 'DRAFT', ?, current_date, ?) returning id
                """, org, site, renter, number, gerant);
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

    private static void ok204(HttpResponse<String> r) {
        assertThat(r.statusCode()).as(r.body()).isEqualTo(204);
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

    private HttpResponse<String> delete(String session, String path) {
        return write(session, path, "DELETE", null);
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

    @SuppressWarnings("unused")
    private static Date day(LocalDate d) { return Date.valueOf(d); }
}
