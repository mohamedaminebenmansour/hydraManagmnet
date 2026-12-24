package tn.hydra.security;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.ServerTest;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T108, T110 to T113 (V125): each default role does the daily work of its job, and gets no more. Fake data only. */
class JobRightsTest extends ServerTest {

    /** Long on purpose, so it is never found by chance in an id or a time. */
    private static final String PRICE = "4815162", MARKET = "90210775";

    private UUID gerant, site, active, article;

    @BeforeEach
    void data() {
        gerant = company("SOC-A");
        site = project("PRJ-A", gerant);
        jdbc.update("update project set contract_value = ?::numeric where id = ?", MARKET, site);
        article = id("insert into project_article (org_id, project_id) values (?, ?) returning id", org, site);
        UUID first = version(1, "ARCHIVED", "100", "10");
        active = version(2, "ACTIVE", "120", PRICE);
        assertThat(first).isNotNull();
    }

    private UUID version(int no, String status, String quantity, String price) {
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, ?, ?, ?) returning id", org, site, no, "V" + no, status);
        jdbc.update("""
                insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit_raw, unit, quantity, unit_price, article_id)
                values (?, ?, array['Lot 1'], '101', 1, 'Pose PEHD', 'ml', 'ML', ?::numeric, ?::numeric, ?)
                """, org, v, quantity, price, article);
        return v;
    }

    private String bordereau() { return "/api/projects/" + site + "/bordereau"; }

    @Test
    void thePricesOfTheClient_areForWhoHoldsTheRight_theQuantitiesForEverybody() {
        UUID old = jdbc.queryForObject("select id from bordereau_version where project_id = ? and version_no = 1", UUID.class, site);
        List<String> pages = List.of(bordereau() + "/versions/" + active + "/lines", bordereau() + "/versions/" + active + "/hand", bordereau() + "/versions/" + active + "/articles",
                bordereau() + "/compare?old=" + old + "&neu=" + active, "/api/projects/" + site, "/api/projects", "/api/cash/insight/dashboard/projects/" + site);
        for (String role : List.of("CHEF_CHANTIER", "INGENIEUR", "HSE", "QA", "DOC_CTRL", "ACHAT", "MAGASIN", "SOUS_TRAITANT")) {
            String who = member(role, site);
            for (String page : pages) {
                assertThat(ok(get(who, page))).as(role + " " + page).doesNotContain(PRICE).doesNotContain(MARKET);
            }
            assertThat(JsonPath.<Number>read(ok(get(who, pages.getFirst())), "$[0].quantity").doubleValue()).as(role).isEqualTo(120);
            assertThat(JsonPath.<List<String>>read(ok(get(who, pages.get(3))), "$[*].change")).as(role).containsExactly("QUANTITY_CHANGED");
        }
        for (String role : List.of("DIRECTION", "FINANCE", "COMPTABLE_EXT", "CHEF_PROJET", "CONDUCTEUR", "BUREAU", "METREUR")) {
            String who = member(role, site);
            assertThat(ok(get(who, pages.getFirst()))).as(role).contains(PRICE);
            assertThat(ok(get(who, "/api/projects/" + site))).as(role).contains(MARKET);
        }
    }

    /** A company may take the right from who writes the chantier: the amount already written stays. */
    @Test
    void whoDoesNotSeeTheAmount_doesNotEraseIt() {
        UUID role = id("insert into role (org_id, code, label, scope_type) values (?, 'SAISIE', 'Saisie', 'ALL') returning id", org);
        for (String p : List.of("PROJECT_READ", "PROJECT_WRITE")) jdbc.update("insert into role_permission (role_id, permission_id) values (?, ?)", role, p);
        UUID who = user(null, false);
        jdbc.update("insert into user_role (user_id, role_id) values (?, ?)", who, role);
        ok(put(signIn(who), "/api/projects/" + site, "{\"name\":\"PRJ-A bis\",\"status\":\"ACTIF\"}"));
        assertThat(jdbc.queryForObject("select contract_value from project where id = ?", BigDecimal.class, site)).isEqualByComparingTo(MARKET);
        assertThat(jdbc.queryForObject("select name from project where id = ?", String.class, site)).isEqualTo("PRJ-A bis");
    }

    @Test
    void aProblemReportedOnTheSite_goesToWhoCanGiveItToSomebody() {
        for (String role : List.of("CHEF_CHANTIER", "HSE", "QA", "MAGASIN")) ok(report(member(role, site)));
        String manager = member("CHEF_PROJET", site);
        assertThat(JsonPath.<List<Integer>>read(ok(get(manager, "/api/home")), "$.lines[?(@.code == 'TICKET_FREE')].count")).containsExactly(4);
        assertThat(JsonPath.<Integer>read(ok(get(manager, "/api/tickets/search?status=FREE")), "$.total")).isEqualTo(4);
        assertThat(JsonPath.<List<Integer>>read(ok(get(member("CHEF_CHANTIER", site), "/api/home")), "$.lines[?(@.code == 'TICKET_FREE')].count")).isEmpty();

        jdbc.update("update ticket set assigned_to = ? where org_id = ? and id = (select id from ticket where org_id = ? limit 1)", gerant, org, org);
        assertThat(JsonPath.<List<Integer>>read(ok(get(manager, "/api/home")), "$.lines[?(@.code == 'TICKET_FREE')].count")).containsExactly(3);
        refused(report(member("SOUS_TRAITANT", site)), 403, "");
    }

    private HttpResponse<String> report(String who) {
        String category = JsonPath.<List<String>>read(ok(get(signIn(gerant), "/api/tickets/catalog")), "$[?(@.code == 'PROBLEME')].categories[0].code").getFirst();
        return post(who, "/api/tickets", "{\"title\":\"Tuyau perce\",\"projectId\":\"" + site + "\",\"type\":\"PROBLEME\",\"category\":\"" + category + "\"}");
    }

    @Test
    void quality_recordsATest_withoutTheMarket() {
        String qa = member("QA", site);
        String page = ok(get(qa, "/api/quality/tests?projectId=" + site));
        assertThat(JsonPath.<Boolean>read(page, "$.canWrite")).isTrue();
        String test = JsonPath.read(page, "$.tests[0].id");
        String body = "{\"projectId\":\"" + site + "\",\"articleId\":\"" + article + "\",\"testId\":\"" + test + "\",\"testedOn\":\"" + LocalDate.now().minusDays(1) + "\",\"conform\":true}";
        ok(post(qa, "/api/quality/tests", body));
        refused(get(qa, "/api/markets"), 403, "");
        refused(post(member("INGENIEUR", site), "/api/quality/tests", body), 403, "");
    }

    @Test
    void finance_opensTheOldCashFile_andDoesNotChangeIt() {
        String finance = member("FINANCE", site);
        assertThat(get(finance, "/api/controle/imports").statusCode()).isNotEqualTo(403);
        assertThat(jdbc.queryForList("select permission_id from role_permission rp join role r on r.id = rp.role_id where r.org_id is null and r.code = 'FINANCE' and permission_id like 'CTL%'", String.class))
                .containsExactly("CTL_READ");
    }

    /** T108: what was paid to a third party: a reversed payment does not count, the tax kept for the State is said apart. */
    @Test
    void theTotalPaid_leavesOutAReversedPayment() {
        UUID party = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'ST-1') returning id", org);
        UUID bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        UUID kept = paid(party, bank, "3000", null, "DRAFT");
        jdbc.update("insert into payment_withholding (org_id, movement_id, name, rate, settled, base, amount, expected, created_by) values (?, ?, 'RS', 1, 3030, 3000, 30, 30, ?)", org, kept, gerant);
        jdbc.update("update cash_movement set status = 'POSTED' where id = ?", kept);
        UUID wrong = paid(party, bank, "2712", null, "POSTED");
        String finance = member("FINANCE", site), path = "/api/parties/" + party + "/cash-summary";
        assertThat(JsonPath.<Number>read(ok(get(finance, path)), "$.totalPaid").doubleValue()).isEqualTo(5712);
        paid(party, bank, "2712", wrong, "POSTED");
        String after = ok(get(finance, path));
        assertThat(JsonPath.<Number>read(after, "$.totalPaid").doubleValue()).isEqualTo(3000);
        assertThat(JsonPath.<Integer>read(after, "$.movementCount")).isEqualTo(1);
        assertThat(JsonPath.<Number>read(after, "$.withheld").doubleValue()).isEqualTo(30);
        assertThat(JsonPath.<List<String>>read(after, "$.recent[*].id")).containsExactly(kept.toString());
        assertThat(JsonPath.<Number>read(ok(get(finance, path + "?projectId=" + project("PRJ-B", gerant))), "$.totalPaid").doubleValue()).isZero();
    }

    private UUID paid(UUID party, UUID bank, String amount, UUID reverses, String status) {
        boolean back = reverses != null;
        return id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, " + (back ? "to_pot_id" : "from_pot_id")
                + ", project_id, party_id, status, reverses_id, created_by) values (?, ?, ?::numeric, 'TND', current_date, ?, ?, ?, ?, ?, ?) returning id",
                org, back ? "IN" : "OUT", amount, bank, site, party, status, reverses, gerant);
    }
}
