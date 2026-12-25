package tn.hydra.security;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import tn.hydra.tenant.TenantContext;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T16 / S0 (D151): the table of docs/core/ACCESS-MATRIX.md §3, checked through the real server: one account per default
 * role signs in and calls one page per module. A new module adds its column here. Fake data only.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class AccessMatrixTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;
    @Autowired private FolderAccessService folders;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String secret = UUID.randomUUID().toString();

    /** Long on purpose: a short price such as 777 is sometimes found in a time or an id of the answer. */
    private static final String PRICE = "48151623";

    private UUID org;
    private UUID gerant;
    private UUID mine;
    private UUID other;
    private UUID bank;
    private UUID box;
    private UUID toReceive;
    private UUID draft;
    private UUID companyMoney;
    private UUID siteMoney;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        gerant = user(null, true);
        mine = id("insert into project (org_id, name, created_by) values (?, 'PRJ-A', ?) returning id", org, gerant);
        other = id("insert into project (org_id, name, created_by) values (?, 'PRJ-B', ?) returning id", org, gerant);
        for (String code : List.of("01_ADMIN", "02_TECH", "03_EXEC", "04_QUAL", "05_ACHAT", "06_FIN", "07_HSE", "08_SST")) {
            jdbc.update("insert into doc_folder (project_id, code, name) values (?, ?, ?)", mine, code, code);
        }
        TenantContext.runAs(org, gerant, () -> folders.seedDefaults(mine));
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        box = id("insert into cash_pot (org_id, type, project_id, name) values (?, 'PROJECT', ?, 'Caisse PRJ-A') returning id", org, mine);
        UUID supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'ST-1') returning id", org);
        toReceive = order(supplier, "CONFIRMED");
        draft = order(supplier, "DRAFT");
        id("""
                insert into facture (org_id, project_id, supplier_party_id, reference, invoice_date, amount_ht, amount_ttc, status, created_by)
                values (?, ?, ?, 'FA-1', current_date, 100, 119, 'VALIDATED', ?) returning id
                """, org, mine, supplier, gerant);
        companyMoney = money(bank, null);
        siteMoney = money(bank, mine);
    }

    @Test
    void eachRole_opensItsPlaces_andNothingElse() {
        // Columns: orders, invoices, stock, cash boxes, bank account, company money, site money, other chantier, stops
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("OWNER",         "yes yes yes yes yes yes yes yes yes");
        expected.put("DIRECTION",     "yes yes yes yes yes yes yes yes yes");
        expected.put("FINANCE",       "yes yes no  yes yes yes yes yes yes");
        expected.put("COMPTABLE_EXT", "yes yes no  yes yes yes yes yes yes");
        expected.put("ACHAT",         "yes yes yes no  no  no  no  yes no ");
        expected.put("CHEF_PROJET",   "yes yes yes yes no  no  yes no  yes");
        expected.put("CONDUCTEUR",    "yes no  yes yes no  no  yes no  yes");
        expected.put("BUREAU",        "yes no  no  no  no  no  no  yes no ");
        expected.put("CHEF_CHANTIER", "no  no  yes no  no  no  no  no  yes");
        expected.put("TEAM_LEAD",     "no  no  no  no  no  no  no  no  no "); // T162: the sheet of the day, papers, problems
        expected.put("MECHANIC",      "no  no  no  no  no  no  no  yes no "); // T171: machines on every chantier, no amount
        expected.put("INGENIEUR",     "no  no  no  no  no  no  no  no  yes");
        expected.put("HSE",           "no  no  no  no  no  no  no  no  yes"); // V125: who guards the safety says that the site is stopped
        expected.put("QA",            "no  no  no  no  no  no  no  no  no ");
        expected.put("DOC_CTRL",      "no  no  no  no  no  no  no  no  no ");
        expected.put("SOUS_TRAITANT", "no  no  no  no  no  no  no  no  no ");
        expected.put("MAGASIN",       "no  no  yes no  no  no  no  no  no ");
        expected.put("METREUR",       "no  no  no  no  no  no  no  no  yes"); // reads the stops with the market

        Map<String, String> found = new LinkedHashMap<>();
        for (String role : expected.keySet()) {
            Session s = signIn(role);
            found.put(role, String.join(" ",
                    opens(s, "/api/purchase-orders/search"), opens(s, "/api/factures"), opens(s, "/api/stock/balances"),
                    opens(s, "/api/cash/pots"), opens(s, "/api/cash/pots/" + bank + "/balance"),
                    opens(s, "/api/cash/movements/" + companyMoney), opens(s, "/api/cash/movements/" + siteMoney),
                    opens(s, "/api/projects/" + other), opens(s, "/api/stops")));
        }
        assertThat(found).isEqualTo(expected);
    }

    @Test
    void eachRole_seesOnlyItsFolders() {
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("OWNER",         "01 02 03 04 05 06 07 08");
        expected.put("DIRECTION",     "01 06");
        expected.put("FINANCE",       "05 06");
        expected.put("COMPTABLE_EXT", "05 06");
        expected.put("ACHAT",         "05");
        expected.put("CHEF_PROJET",   "01 02 03 04 05 07 08");
        expected.put("CONDUCTEUR",    "02 03 07 08");
        expected.put("BUREAU",        "01 03");
        expected.put("CHEF_CHANTIER", "03 07");
        expected.put("TEAM_LEAD",     "");
        expected.put("MECHANIC",      "");
        expected.put("INGENIEUR",     "02 03");
        expected.put("HSE",           "07 08");
        expected.put("QA",            "02 04");
        expected.put("DOC_CTRL",      "01 02 04");
        expected.put("SOUS_TRAITANT", "");
        expected.put("MAGASIN",       "03");
        expected.put("METREUR",       "02 03");

        Map<String, String> found = new LinkedHashMap<>();
        for (String role : expected.keySet()) {
            HttpResponse<String> r = get(signIn(role), "/api/projects/" + mine + "/folders");
            assertThat(r.statusCode()).as(role).isEqualTo(200);
            List<String> codes = JsonPath.read(r.body(), "$[*].code");
            found.put(role, String.join(" ", new TreeSet<>(codes.stream().map(c -> c.substring(0, 2)).toList())));
        }
        assertThat(found).isEqualTo(expected);
    }

    @Test
    void aMemberOpensTheTeamOfTheChantier_andAnotherChantierIsUnknown() {
        Session chef = signIn("CHEF_CHANTIER");
        assertThat(get(chef, "/api/projects/" + mine + "/members").statusCode()).isEqualTo(200);
        assertThat(get(chef, "/api/projects/" + other + "/members").statusCode()).isBetween(400, 499);
    }

    @Test
    void whoReceivesGoods_seesTheOrderToReceive_withoutPrice_andNoDraft() {
        Session chef = signIn("CHEF_CHANTIER");
        HttpResponse<String> list = get(chef, "/api/purchase-orders");
        assertThat(JsonPath.<List<String>>read(list.body(), "$.items[*].id")).containsExactly(toReceive.toString());

        HttpResponse<String> one = get(chef, "/api/purchase-orders/" + toReceive);
        assertThat(one.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<Object>read(one.body(), "$.lines[0].qtyOrdered")).isNotNull();
        assertThat(one.body()).doesNotContain(PRICE);                          // the price, under any name
        assertThat(get(chef, "/api/purchase-orders/" + draft).statusCode()).isEqualTo(404);
        assertThat(get(chef, "/api/history/ORDER?id=" + toReceive).statusCode()).isEqualTo(403);

        assertThat(get(signIn("CHEF_PROJET"), "/api/purchase-orders/" + toReceive).body()).contains(PRICE);
    }

    @Test
    void whoPreparesAPayment_choosesTheBankByName_withoutItsDetails() {
        HttpResponse<String> r = get(signIn("CHEF_PROJET"), "/api/cash/pots");
        assertThat(r.body()).contains("BQ-1").contains("Caisse PRJ-A").doesNotContain("Banque X");
        assertThat(get(signIn("FINANCE"), "/api/cash/pots").body()).contains("Banque X");
        assertThat(get(signIn("CHEF_PROJET"), "/api/cash/pots/" + bank + "/statement").statusCode()).isEqualTo(404);
        assertThat(get(signIn("CHEF_PROJET"), "/api/cash/pots/" + box + "/balance").statusCode()).isEqualTo(200);
        assertThat(get(signIn("CHEF_PROJET"), "/api/cash/movements").body())
                .contains(siteMoney.toString()).doesNotContain(companyMoney.toString());
    }

    @Test
    void theHolderOfABox_seesIt_evenWithoutTheBankRight() {
        UUID central = id("insert into cash_pot (org_id, type, name) values (?, 'COMPANY', 'Caisse centrale') returning id", org);
        UUID who = user("CONDUCTEUR", false);
        assertThat(get(signIn(who), "/api/cash/pots/" + central + "/balance").statusCode()).isEqualTo(404);
        jdbc.update("update cash_pot set holder_id = ? where id = ?", who, central);
        assertThat(get(signIn(who), "/api/cash/pots/" + central + "/balance").statusCode()).isEqualTo(200);
    }

    @Test
    void anApproval_isReadByWhoTakesPart_notByEveryMemberOfTheChantier() {
        UUID template = id("insert into process_template (org_id, key, name) values (?, ?, 'Paiement') returning id",
                org, "T-" + UUID.randomUUID());
        UUID started = id("""
                insert into process_instance (org_id, project_id, template_id, status, subject_type, subject_id, created_by)
                values (?, ?, ?, 'RUNNING', 'CASH_MOVEMENT', ?, ?) returning id
                """, org, mine, template, siteMoney, gerant);
        String path = "/api/processes/" + started + "/timeline";
        UUID hse = user("HSE", false);
        assertThat(get(signIn("CHEF_PROJET"), path).statusCode()).isEqualTo(200);
        assertThat(get(signIn(hse), path).statusCode()).isEqualTo(404);
        jdbc.update("""
                insert into process_step_instance (instance_id, step_order, step_key, name, status, assignee_role, assignee_user_id)
                values (?, 1, 'S1', 'Visa', 'PENDING', 'FINANCE', ?)
                """, started, hse);
        assertThat(get(signIn(hse), path).statusCode()).isEqualTo(200);
    }

    @Test
    void theSessionNumberChangesAtLogin_andEndsSoonerForMoneyRights() {
        UUID finance = user("FINANCE", false);
        Session before = signIn(finance);
        Session after = signIn(finance, before);
        assertThat(after.number()).isNotBlank().isNotEqualTo(before.number());
        assertThat(get(before, "/api/auth/me").statusCode()).isEqualTo(401);
        assertThat(get(after, "/api/auth/me").statusCode()).isEqualTo(200);
        assertThat(idle(finance)).isEqualTo(3600);

        UUID hse = user("HSE", false);
        signIn(hse);
        assertThat(idle(hse)).isEqualTo(12 * 3600);
    }

    @Test
    void aWrongAddress_isA404() {
        assertThat(get(signIn("HSE"), "/api/does-not-exist").statusCode()).isEqualTo(404);
    }

    // ── helpers ─────────────────────────────────────────────────────────────────────────────────────────────────

    private record Session(String cookie) {
        String number() { return cookie.substring(cookie.indexOf('=') + 1); }
    }

    private int idle(UUID user) {
        return jdbc.queryForObject("select max(max_inactive_interval) from spring_session where principal_name = ?",
                Integer.class, email(user));
    }

    private String opens(Session s, String path) {
        int code = get(s, path).statusCode();
        // 403 = no right for the tool, 404 = not his; a refusal of the chantier rule answers 404 too. Anything else is a defect.
        return switch (code) { case 200 -> "yes"; case 403, 404 -> "no "; default -> "ERROR " + code + " " + path; };
    }

    private Session signIn(String role) {
        return signIn("OWNER".equals(role) ? gerant : user(role, false));
    }

    private Session signIn(UUID user) { return signIn(user, null); }

    private Session signIn(UUID user, Session already) {
        String csrf = UUID.randomUUID().toString();
        HttpRequest.Builder b = HttpRequest.newBuilder(uri("/api/auth/login")).header("Content-Type", "application/json")
                .header("X-XSRF-TOKEN", csrf)
                .header("Cookie", "XSRF-TOKEN=" + csrf + (already == null ? "" : "; " + already.cookie()))
                .POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"" + email(user) + "\",\"password\":\"" + secret + "\"}"));
        HttpResponse<String> r = send(b);
        assertThat(r.statusCode()).as("login " + r.body()).isEqualTo(200);
        String sid = r.headers().allValues("set-cookie").stream().filter(c -> !c.startsWith("XSRF-TOKEN="))
                .map(c -> c.substring(0, c.indexOf(';'))).findFirst().orElse("");
        return new Session(sid);
    }

    private HttpResponse<String> get(Session s, String path) {
        return send(HttpRequest.newBuilder(uri(path)).header("Cookie", s.cookie()).GET());
    }

    private HttpResponse<String> send(HttpRequest.Builder request) {
        try {
            return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private URI uri(String path) { return URI.create("http://127.0.0.1:" + port + path); }

    private static String email(UUID user) { return user + "@hydra.test"; }

    /** A person of the company, member of PRJ-A only. */
    private UUID user(String role, boolean owner) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into app_user (id, org_id, email, password_hash, full_name, is_owner, is_active, must_change_password)
                values (?, ?, ?, ?, 'MO-A', ?, true, false)
                """, id, org, email(id), encoder.encode(secret), owner);
        if (role != null) {
            jdbc.update("insert into user_role (user_id, role_id) select ?, id from role where org_id is null and code = ?", id, role);
            jdbc.update("insert into project_member (project_id, user_id, project_role) values (?, ?, 'VIEWER')", mine, id);
        }
        return id;
    }

    private UUID order(UUID supplier, String status) {
        UUID po = id("""
                insert into purchase_order (org_id, project_id, supplier_party_id, reference, status, created_by)
                values (?, ?, ?, 'DEV-1', 'DRAFT', ?) returning id
                """, org, mine, supplier, gerant);
        UUID item = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, ?, 'Tube', 'ML', ?) returning id",
                org, "T" + UUID.randomUUID().toString().substring(0, 8), gerant);
        jdbc.update("""
                insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, notes, created_by)
                values (?, ?, ?, 5, 'ML', ?::numeric, 'prix ' || ? || ' le ML', ?)
                """, org, po, item, PRICE, PRICE, gerant);
        if (!"DRAFT".equals(status)) jdbc.update("update purchase_order set status = ? where id = ?", status, po);
        return po;
    }

    private UUID money(UUID from, UUID project) {
        return id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, status, created_by)
                values (?, 'OUT', 10, 'TND', current_date, ?, ?, 'DRAFT', ?) returning id
                """, org, from, project, gerant);
    }

    private UUID id(String sql, Object... args) {
        return jdbc.queryForObject(sql, UUID.class, args);
    }
}
