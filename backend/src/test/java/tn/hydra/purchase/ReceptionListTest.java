package tn.hydra.purchase;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import tn.hydra.support.TestCompany;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;

/** T74 (docs/modules/purchase/receptions.md, RC1 to RC4): the list « Réceptions ». Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class ReceptionListTest {

    private static final String API = "/api/receptions";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany company;
    private UUID place;
    private UUID item;
    private UUID otherSite;

    @BeforeEach
    void deliveries() {
        company = new TestCompany(jdbc, encoder, port);
        otherSite = company.id("insert into project (org_id, name, created_by) values (?, 'PRJ-B', ?) returning id", company.org, company.gerant);
        place = company.id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt', ?) returning id", company.org, company.site, company.gerant);
        item = company.id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'T1', 'Tube', 'ML', ?) returning id", company.org, company.gerant);
        delivery(company.site, "BL-1", "DRAFT", 1);
        delivery(company.site, "BL-2", "POSTED", 5);
        delivery(otherSite, "BL-3", "POSTED", 40);
    }

    @Test
    void theNewestFirst_filteredByTheServer_withTheCounts() {
        String s = company.signIn(company.gerant);
        String all = ok(company.get(s, API));
        assertThat(names(all)).containsExactly("BL-1", "BL-2", "BL-3");
        assertThat(names(ok(company.get(s, API + "?q=bl-2")))).containsExactly("BL-2");
        assertThat(names(ok(company.get(s, API + "?projectId=" + otherSite)))).containsExactly("BL-3");
        assertThat(names(ok(company.get(s, API + "?from=" + LocalDate.now().minusDays(10))))).containsExactly("BL-1", "BL-2");
        String posted = ok(company.get(s, API + "?status=POSTED&size=1&page=1"));
        assertThat(names(posted)).containsExactly("BL-3");
        assertThat(JsonPath.<Integer>read(posted, "$.total")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(posted, "$.statuses.DRAFT")).as("the other state keeps its number").isEqualTo(1);
        assertThat(company.get(s, API + "?status=NOPE").statusCode()).isEqualTo(400);
        assertThat(company.get(s, API + "/export?status=POSTED").statusCode()).isEqualTo(200);
    }

    @Test
    void whatShouldHaveArrived_theOldestFirst_untilEverythingIsReceived() {
        UUID today = order(company.site, "DEV-1", 0);
        UUID late = order(company.site, "DEV-2", 4);
        order(company.site, "DEV-3", -3);                                               // planned later
        String s = company.signIn(company.gerant);
        String w = ok(company.get(s, API + "/expected"));
        assertThat(JsonPath.<List<String>>read(w, "$.items[*].order")).containsExactly("DEV-2", "DEV-1");
        assertThat(JsonPath.<List<Integer>>read(w, "$.items[*].late")).containsExactly(4, 0);
        assertThat(JsonPath.<List<String>>read(w, "$.items[*].id")).containsExactly(late.toString(), today.toString());

        UUID bl = delivery(company.site, "BL-9", "POSTED", 0);
        jdbc.update("insert into bon_livraison_line (org_id, bon_livraison_id, bc_line_id, item_id, qty_received, uom, created_by) select ?, ?, l.id, l.item_id, 10, 'ML', ? from purchase_order_line l where l.purchase_order_id = ?",
                company.org, bl, company.gerant, late);
        assertThat(JsonPath.<List<String>>read(ok(company.get(s, API + "/expected")), "$.items[*].order")).as("all received: gone").containsExactly("DEV-1");
    }

    @Test
    void eachOneSeesTheirChantiers_andNoPrice() {
        order(company.site, "DEV-1", 2);
        order(otherSite, "DEV-8", 2);
        String chief = company.signIn(company.member("CHEF_CHANTIER"));
        assertThat(names(ok(company.get(chief, API)))).containsExactly("BL-1", "BL-2");
        String expected = ok(company.get(chief, API + "/expected"));
        assertThat(JsonPath.<List<String>>read(expected, "$.items[*].order")).containsExactly("DEV-1");
        assertThat(expected).doesNotContainIgnoringCase("price");
        assertThat(company.get(company.signIn(company.member("DIRECTION")), API + "/expected").statusCode()).as("reads the stock, does not receive").isEqualTo(403);
        assertThat(company.get(company.signIn(company.stranger()), API).statusCode()).isEqualTo(403);
        TestCompany foreign = new TestCompany(jdbc, encoder, port);
        assertThat(names(ok(foreign.get(foreign.signIn(foreign.gerant), API)))).isEmpty();
    }

    /** T127: the second delivery of an order proposes what is left; a draft reception takes nothing. */
    @Test
    void whatIsLeftOfAnOrder_forWhoReceivesOnThisChantier() {
        UUID po = order(company.site, "DEV-7", 0), far = order(otherSite, "DEV-8", 0);
        UUID line = jdbc.queryForObject("select id from purchase_order_line where purchase_order_id = ?", UUID.class, po);
        String add = "insert into bon_livraison_line (org_id, bon_livraison_id, bc_line_id, item_id, qty_received, uom, created_by) values (?, ?, ?, ?, ?, 'ML', ?)";
        jdbc.update(add, company.org, delivery(company.site, "BL-7", "POSTED", 0), line, item, 4, company.gerant);
        jdbc.update(add, company.org, delivery(company.site, "BL-8", "DRAFT", 0), line, item, 5, company.gerant);
        String chief = company.signIn(company.member("CHEF_CHANTIER"));
        String left = ok(company.get(chief, API + "/left?orderId=" + po));
        assertThat(JsonPath.<Number>read(left, "$[0].ordered").doubleValue()).isEqualTo(10);
        assertThat(JsonPath.<Number>read(left, "$[0].left").doubleValue()).isEqualTo(6);
        assertThat(left).doesNotContainIgnoringCase("price");
        assertThat(ok(company.get(chief, API + "/left?orderId=" + far))).isEqualTo("[]");
        String orders = API + "/orders?projectId=";
        assertThat(JsonPath.<List<String>>read(ok(company.get(chief, orders + company.site)), "$[*].order")).containsExactly("DEV-7");
        assertThat(ok(company.get(chief, orders + otherSite))).isEqualTo("[]");
        jdbc.update(add, company.org, delivery(company.site, "BL-9", "POSTED", 0), line, item, 6, company.gerant);
        assertThat(ok(company.get(chief, orders + company.site))).as("fully received: not offered any more").isEqualTo("[]");
        assertThat(company.get(company.signIn(company.member("DIRECTION")), orders + company.site).statusCode()).isEqualTo(403);
        assertThat(company.get(company.signIn(company.member("DIRECTION")), API + "/left?orderId=" + po).statusCode()).isEqualTo(403);
        TestCompany foreign = new TestCompany(jdbc, encoder, port);
        assertThat(ok(foreign.get(foreign.signIn(foreign.gerant), API + "/left?orderId=" + po))).isEqualTo("[]");
    }

    private UUID delivery(UUID site, String reference, String status, int days) {
        return company.id("""
                insert into bon_livraison (org_id, project_id, supplier_party_id, status, reference, received_at, location_id, created_by)
                values (?, ?, ?, ?, ?, now() - make_interval(days => ?), ?, ?) returning id
                """, company.org, site, company.supplier, status, reference, days, place, company.gerant);
    }

    /** Ten metres ordered, planned some days ago (negative: later). */
    private UUID order(UUID site, String reference, int daysAgo) {
        UUID po = company.id("""
                insert into purchase_order (org_id, project_id, supplier_party_id, status, reference, expected_at, created_by) values (?, ?, ?, 'DRAFT', ?, current_date - ?::int, ?) returning id
                """, company.org, site, company.supplier, reference, daysAgo, company.gerant);
        jdbc.update("insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, created_by) values (?, ?, ?, 10, 'ML', ?)", company.org, po, item, company.gerant);
        jdbc.update("update purchase_order set status = 'CONFIRMED' where id = ?", po);
        return po;
    }

    private static List<String> names(String json) { return JsonPath.read(json, "$.items[*].reference"); }
}
