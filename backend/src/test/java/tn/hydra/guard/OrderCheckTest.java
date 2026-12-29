package tn.hydra.guard;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T103 (docs/modules/purchase/controles-commande.md OC1 to OC4). */
class OrderCheckTest extends ServerTest {

    private static final String API = "/api/purchase-orders/";
    private final LocalDate today = LocalDate.now();
    private UUID supplier;
    private UUID pipe;

    @BeforeEach
    void items() {
        company("SOC-A");
        bordereau();
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'F-1') returning id", org);
        pipe = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, ?, 'Tuyau PEHD DN110', 'ml', ?) returning id", org, "T" + UUID.randomUUID().toString().substring(0, 8), gerant);
    }

    /** OC1: the look changes, the counter does not. */
    @Test
    void theNumber_followsTheModelOfTheCompany() {
        int y = today.getYear();
        assertThat(JsonPath.<String>read(ok(confirm(owner, order(owner, "10", "5", today), null)), "$.number")).isEqualTo("BC-" + y + "-0001");
        refused(put(owner, "/api/controls/order-number", "{\"pattern\":\"BC-{NUMERO}\"}"), 400, "NUMBER_PATTERN_INVALID");
        refused(put(owner, "/api/controls/order-number", "{\"pattern\":\"{ANNEE}-{NUMERO}-{AUTRE}\"}"), 400, "NUMBER_PATTERN_INVALID");
        ok(put(owner, "/api/controls/order-number", "{\"pattern\":\"{ANNEE}/{CHANTIER}/BC/{NUMERO}\"}"));
        assertThat(JsonPath.<String>read(ok(confirm(owner, order(owner, "11", "5", today), null)), "$.number")).isEqualTo(y + "/PA/BC/0002");
        // A refused order gives its number back.
        rule(Control.ORDER_DUPLICATE, "BLOCK", "0", "30");
        refused(confirm(owner, order(owner, "11", "5", today), null), 409, "CONTROL_BLOCKED");
        assertThat(JsonPath.<String>read(ok(confirm(owner, order(owner, "12", "5", today), null)), "$.number")).isEqualTo(y + "/PA/BC/0003");
    }

    /** OC2, OC3: supplier, price, visa, and the same quantity ordered twice. */
    @Test
    void whatIsMissing_orRepeated_isSaidBeforeTheOrderGoes() {
        String bare = JsonPath.read(ok(post(owner, "/api/purchase-orders", "{\"projectId\":\"" + site + "\",\"orderedAt\":\"" + today + "\",\"lines\":[{\"itemId\":\"" + pipe
                + "\",\"qtyOrdered\":10,\"uom\":\"ml\"}]}")), "$.id");
        assertThat(codes(bare)).contains("ORDER_SUPPLIER", "ORDER_PRICE").doesNotContain("ORDER_APPROVER");
        assertThat(codes(order(owner, "199", "5", today))).as("995 TND").doesNotContain("ORDER_APPROVER");
        assertThat(codes(order(owner, "200", "5", today))).as("1 000 TND").containsExactly("ORDER_APPROVER");

        ok(confirm(owner, order(owner, "50", "5", today.minusDays(20)), null));
        String again = order(owner, "50", "5.5", today);
        assertThat(JsonPath.<List<String>>read(ok(get(owner, API + again + "/points")), "$.points[*].text").getFirst()).contains("Déjà commandé, même quantité, dans BC-").contains("Tuyau PEHD DN110");
        rule(Control.ORDER_DUPLICATE, "REASON", "0", "10");
        assertThat(codes(again)).as("20 days apart, 10 looked at").isEmpty();
        rule(Control.ORDER_DUPLICATE, "REASON", "0", "30");
        refused(confirm(owner, again, null), 409, "CONTROL_REASON_NEEDED");
        ok(confirm(owner, again, "Deuxième tranche"));
        assertThat(JsonPath.<String>read(ok(get(owner, "/api/controls/passes")), "$.items[0].reason")).isEqualTo("Deuxième tranche");
    }

    /** T318: an order that leaves with a delivery day already gone is late on its first day. */
    @Test
    void aDeliveryDayAlreadyGone_isAsked() {
        String o = order(owner, "7", "5", today);
        jdbc.update("update purchase_order set expected_at = ? where id = ?::uuid", today, o);
        assertThat(codes(o)).as("today is not past").isEmpty();
        jdbc.update("update purchase_order set expected_at = ? where id = ?::uuid", today.minusDays(12), o);
        assertThat(codes(o)).containsExactly("ORDER_PAST_DATE");
        rule(Control.ORDER_PAST_DATE, "BLOCK", "0", null);
        refused(confirm(owner, o, null), 409, "CONTROL_BLOCKED");
    }

    /** T237 (agrements.md): shown to the client and not accepted = said before the order; never shown = nothing said. */
    @Test
    void aMaterialNotAcceptedByTheClient_isSaid() {
        String url = "/api/material-approvals", achats = signIn(user("ACHAT")), chef = signIn(user("CHEF_CHANTIER"));
        String order = order(owner, "10", "5", today), body = "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"itemId\":\"" + pipe + "\",\"brand\":\"Marque X\"";
        assertThat(codes(order)).isEmpty();
        assertThat(post(chef, url, body + "}").statusCode()).isEqualTo(403);
        assertThat(post(achats, url, body + "}").statusCode()).isEqualTo(204);
        assertThat(post(achats, url, body + "}").statusCode()).as("pressed twice").isEqualTo(204);
        assertThat(codes(order)).containsExactly("ORDER_NOT_AGREED");
        String page = ok(get(achats, url + "?state=TO_SEND"));
        assertThat(JsonPath.<Integer>read(page, "$.total")).isEqualTo(1);
        String id = JsonPath.read(page, "$.items[0].id");
        refused(put(achats, url + "/" + id, "{\"answer\":\"REFUSED\",\"sentOn\":\"" + today + "\",\"answeredOn\":\"" + today + "\",\"version\":0}"), 400, "APPROVAL_NOTE");
        assertThat(put(achats, url + "/" + id, "{\"sentOn\":\"" + today.minusDays(12) + "\",\"version\":0}").statusCode()).isEqualTo(204);
        assertThat(JsonPath.<Integer>read(ok(get(owner, url)), "$.items[0].days")).isEqualTo(12);
        refused(put(achats, url + "/" + id, "{\"sentOn\":\"" + today + "\",\"version\":0}"), 409, "APPROVAL_CHANGED");
        assertThat(put(achats, url + "/" + id, "{\"sentOn\":\"" + today.minusDays(12) + "\",\"answer\":\"ACCEPTED\",\"answeredOn\":\"" + today + "\",\"version\":1}").statusCode()).isEqualTo(204);
        assertThat(codes(order)).isEmpty();
        refused(write(achats, url + "/" + id + "?version=2", "DELETE", ""), 409, "APPROVAL_ANSWERED");
        assertThat(get(owner, url + "/export").statusCode()).isEqualTo(200);
        UUID ours = site;
        company("SOC-B");
        assertThat(JsonPath.<Integer>read(ok(get(owner, url)), "$.total")).isZero();
        assertThat(post(owner, url, body.replace(site.toString(), ours.toString()).replaceFirst("\"id\":\"[^\"]+", "\"id\":\"" + UUID.randomUUID()) + "}").statusCode()).isIn(400, 404);
    }

    /** OC4: 1 000 ml of the marché × 1,05 = 1 050 ml needed. */
    @Test
    void moreThanTheNeed_isSaid_andNothingIsComparedWithoutANeed() {
        assertThat(codes(order(owner, "100", "1", today))).isEmpty();
        String article = jdbc.queryForObject("select article_key from bordereau_article where org_id = ? and article_label like '%PEHD%'", String.class, org);
        String need = "{\"projectId\":\"" + site + "\",\"itemId\":\"" + pipe + "\",\"articleId\":\"" + article + "\",\"perUnit\":1.05}";
        String id = JsonPath.read(ok(post(owner, "/api/item-needs", need)), "$.id");
        refused(post(owner, "/api/item-needs", need), 409, "ITEM_NEED_EXISTS");
        ok(confirm(owner, order(owner, "1000", "0.5", today), null));
        assertThat(codes(order(owner, "50", "0.5", today))).isEmpty();
        String more = order(owner, "51", "0.5", today);
        assertThat(codes(more)).containsExactly("ORDER_OVER_MARKET");
        assertThat(num(ok(get(owner, API + more + "/points")), "$.needs[0].need")).isEqualByComparingTo("1050");
        rule(Control.ORDER_OVER_MARKET, "WARN", "0", "1");
        assertThat(codes(more)).isEmpty();
        String page = ok(get(owner, "/api/item-needs?projectId=" + site));
        assertThat(num(page, "$.rows[0].ordered")).isEqualByComparingTo("1000");
        ok(write(owner, "/api/item-needs/" + id, "DELETE", ""));
        assertThat(JsonPath.<List<Object>>read(ok(get(owner, "/api/item-needs?projectId=" + site)), "$.rows")).isEmpty();
    }

    @Test
    void rights_andTheOtherCompany() {
        String achats = signIn(user("ACHAT")), hse = signIn(user("HSE"));
        String id = order(achats, "10", "5", today);
        ok(get(achats, API + id + "/points"));
        ok(get(achats, "/api/item-needs?projectId=" + site));
        assertThat(get(hse, API + id + "/points").statusCode()).isEqualTo(403);
        assertThat(get(hse, "/api/item-needs?projectId=" + site).statusCode()).isEqualTo(403);
        assertThat(put(achats, "/api/controls/order-number", "{\"pattern\":\"X-{ANNEE}-{NUMERO}\"}").statusCode()).isEqualTo(403);
        UUID ours = site;
        company("SOC-B");
        assertThat(get(owner, API + id + "/points").statusCode()).isEqualTo(404);
        assertThat(get(owner, "/api/item-needs?projectId=" + ours).statusCode()).isEqualTo(404);
        assertThat(post(owner, "/api/item-needs", "{\"projectId\":\"" + ours + "\",\"itemId\":\"" + pipe + "\",\"quantity\":5}").statusCode()).isEqualTo(404);
    }

    private String order(String session, String quantity, String price, LocalDate day) {
        return JsonPath.read(ok(post(session, "/api/purchase-orders", "{\"projectId\":\"" + site + "\",\"supplierPartyId\":\"" + supplier + "\",\"orderedAt\":\"" + day + "\",\"lines\":[{\"itemId\":\"" + pipe
                + "\",\"qtyOrdered\":" + quantity + ",\"uom\":\"ml\",\"unitPrice\":" + price + "}]}")), "$.id");
    }

    private List<String> codes(String order) { return JsonPath.read(ok(get(owner, API + order + "/points")), "$.points[*].code"); }

    private HttpResponse<String> confirm(String session, String order, String reason) {
        return post(session, API + order + "/confirm", "{\"reason\":" + (reason == null ? null : "\"" + reason + "\"") + "}");
    }
}
