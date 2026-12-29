package tn.hydra.purchase.delivery;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

/** T316 (docs/modules/purchase/livre-en-trop.md SU1 to SU7, D358): 630 arrive for an order of 600. Nobody is stopped at the truck, the buyer decides. Invented data only. */
class AboveOrderTest extends WebCompany {

    private UUID st, supplier, tube, store, order, tubes;
    private String keeper, buyer;

    @BeforeEach
    void order() {
        st = party("SUB", "ST-A");
        supplier = party("SUPPLIER", "FRN-A");
        id("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, 'CT-1', 'Pose', ?, ?, ?) returning id", org, site, st, gerantId);
        tube = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'TPE-1', 'Tube PEHD DE 110', 'ML', ?) returning id", org, gerantId);
        store = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt PRJ-A', ?) returning id", org, site, gerantId);
        order = id("insert into purchase_order (org_id, project_id, supplier_party_id, reference, status, ordered_at, created_by) values (?, ?, ?, 'BC-1', 'DRAFT', ?, ?) returning id",
                org, site, supplier, java.sql.Date.valueOf(today), gerantId);
        tubes = id("insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by) values (?, ?, ?, 600, 'ML', 20, ?) returning id", org, order, tube, gerantId);
        jdbc.update("update purchase_order set status = 'CONFIRMED' where id = ?", order);
        keeper = member("MAGASIN", site);
        buyer = member("ACHAT", site);
    }

    private HttpResponse<String> send(String ref, int quantity, String more, String shares) {
        return form(keeper, "/api/receptions", "delivery", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"bcId\":\"" + order + "\",\"locationId\":\"" + store + "\",\"day\":\"" + today
                + "\",\"reference\":\"" + ref + "\",\"signer\":\"US\"" + more + ",\"lines\":[{\"bcLineId\":\"" + tubes + "\",\"itemId\":\"" + tube + "\",\"onPaper\":" + quantity + ",\"counted\":" + quantity
                + ",\"refused\":0,\"shares\":[" + shares + "]}]}", "paper", "application/pdf", 0);
    }

    private String received(String ref, int quantity) { return text(ok(send(ref, quantity, ",\"above\":true", "")), "$.id"); }

    private String read(String who, String bl) { return ok(get(who, "/api/receptions/" + bl)); }

    private String line(String bl) { return text(read(keeper, bl), "$.lines[0].id"); }

    private HttpResponse<String> decide(String who, String line, String decision) { return post(who, "/api/receptions/lines/" + line + "/surplus", "{\"decision\":\"" + decision + "\"}"); }

    private HttpResponse<String> gone(String who, String line) { return post(who, "/api/receptions/lines/" + line + "/gone", "{}"); }

    private BigDecimal stock(String place) {
        return jdbc.queryForObject("select coalesce(sum(b.balance_qty), 0) from stock_balance b join stock_location l on l.id = b.location_id where b.org_id = ? and l.name = ?", BigDecimal.class, org, place);
    }

    private BigDecimal amount() { return jdbc.queryForObject("select hydra_order_amount(?)", BigDecimal.class, order); }

    private BigDecimal committed() { return jdbc.queryForObject("select coalesce(sum(committed), 0) from cost_document where org_id = ? and kind = 'BC'", BigDecimal.class, org); }

    private String state(String column) { return jdbc.queryForObject("select " + column + "::text from purchase_line_state where bc_line_id = ?", String.class, tubes); }

    private int home(String who, String code) {
        return JsonPath.<List<Integer>>read(ok(get(who, "/api/home")), "$.lines[?(@.code == '" + code + "')].count").stream().findFirst().orElse(0);
    }

    private UUID invoice(int quantity) {
        int ht = quantity * 20;
        UUID f = id("insert into facture (org_id, project_id, supplier_party_id, bc_id, reference, status, invoice_date, amount_ht, amount_tva, amount_ttc, created_by) values (?, ?, ?, ?, ?, 'DRAFT', ?, ?, 0, ?, ?) returning id",
                org, site, supplier, order, "F-" + quantity, java.sql.Date.valueOf(today), ht, ht, gerantId);
        jdbc.update("insert into facture_line (org_id, facture_id, bc_line_id, item_id, description, qty, uom, unit_price, line_ht, created_by) values (?, ?, ?, ?, 'Tube', ?, 'ML', 20, ?, ?)", org, f, tubes, tube, quantity, ht, gerantId);
        return f;
    }

    /** A wrong key is still stopped. Once counted, the 630 enter the same day, the order stays at 600 and the buyer sees 30 to decide. */
    @Test
    void countedAboveTheOrder_isWrittenTheSameDay_andTheBuyerIsAsked() {
        refused(send("BL-1", 630, "", ""), 409, "BL_OVER_RECEIVE");
        String bl = received("BL-1", 630);
        assertThat(stock("Dépôt PRJ-A")).isEqualByComparingTo("630");
        assertThat(num(read(buyer, bl), "$.lines[0].surplus.quantity")).isEqualByComparingTo("30");
        assertThat(JsonPath.<Boolean>read(read(buyer, bl), "$.canDecide")).isTrue();
        assertThat(JsonPath.<Boolean>read(read(keeper, bl), "$.canDecide")).as("who receives does not decide a purchase").isFalse();
        assertThat(List.of(home(buyer, "DELIVERY_SURPLUS"), home(keeper, "DELIVERY_SURPLUS"), home(keeper, "DELIVERY_BACK"))).containsExactly(1, 0, 0);
        assertThat(JsonPath.<Integer>read(ok(get(buyer, "/api/receptions?todo=SURPLUS")), "$.total")).isEqualTo(1);
        assertThat(amount()).as("nothing more is bought yet").isEqualByComparingTo("12000");
        assertThat(state("state")).isEqualTo("SURPLUS");
        assertThat(new BigDecimal(state("to_invoice"))).isEqualByComparingTo("600");
        assertThat(ok(get(gerant, "/api/history/RECEIPT?id=" + bl))).contains("Livré en trop");
    }

    /** « Garder »: the order costs 630 tubes, everywhere the same; the invoice of 630 passes, and nothing more is expected. */
    @Test
    void kept_theOrderFollows_toTheMillime() {
        String bl = received("BL-1", 630), line = line(bl);
        UUID invoice = invoice(630);
        HttpResponse<String> early = post(gerant, "/api/factures/" + invoice + "/validate", "{}");
        refused(early, 409, "MATCH_REASON_REQUIRED");
        assertThat(early.body()).contains("30 livrés en trop");

        refused(decide(keeper, line, "KEEP"), 403, "");
        refused(decide(member("CHEF_PROJET", otherSite), line, "KEEP"), 404, "SURPLUS_NOT_FOUND");
        refused(decide(stranger(), line, "KEEP"), 404, "SURPLUS_NOT_FOUND");
        refused(decide(buyer, line, "MAYBE"), 400, "SURPLUS_DECISION");
        ok(decide(buyer, line, "KEEP"));
        refused(decide(buyer, line, "KEEP"), 409, "SURPLUS_DECIDED");
        assertThat(amount()).isEqualByComparingTo("12600");
        assertThat(committed()).isEqualByComparingTo("12600");
        assertThat(home(buyer, "DELIVERY_SURPLUS")).isZero();
        assertThat(new BigDecimal(state("to_invoice"))).isEqualByComparingTo("630");
        assertThat(jdbc.queryForObject("select asked_amount from process_instance where org_id = ? and subject_id = ? and status = 'RUNNING'", BigDecimal.class, org, order))
                .as("the company wants an approval for this amount: HYDRA asks it").isEqualByComparingTo("12600");
        refused(post(gerant, "/api/factures/" + invoice + "/validate", "{}"), 409, "ORDER_PRICE_TO_APPROVE");
        approve(order.toString(), "PURCHASE_ORDER", member("CHEF_PROJET", site), member("DIRECTION", site));
        ok(post(gerant, "/api/factures/" + invoice + "/validate", "{}"));
        assertThat(state("state")).isEqualTo("MATCHED");
        assertThat(ok(get(keeper, "/api/receptions/orders?projectId=" + site))).doesNotContain(order.toString());
    }

    /** « Rendre »: the stock goes down when the goods leave, not before; the order is complete at 600 and an invoice of 630 is said. */
    @Test
    void givenBack_leavesTheStockWhenItLeaves_andIsNotPaid() {
        String bl = received("BL-1", 630), line = line(bl);
        refused(gone(keeper, line), 409, "SURPLUS_NOT_RETURNED");
        ok(decide(buyer, line, "RETURN"));
        assertThat(stock("Dépôt PRJ-A")).isEqualByComparingTo("630");
        assertThat(List.of(home(buyer, "DELIVERY_SURPLUS"), home(keeper, "DELIVERY_BACK"))).containsExactly(0, 1);
        refused(gone(member("MAGASIN", otherSite), line), 404, "SURPLUS_NOT_FOUND");
        ok(gone(keeper, line));
        refused(gone(keeper, line), 409, "SURPLUS_GONE");
        refused(decide(buyer, line, "KEEP"), 409, "SURPLUS_GONE");
        assertThat(stock("Dépôt PRJ-A")).isEqualByComparingTo("600");
        assertThat(home(keeper, "DELIVERY_BACK")).isZero();
        assertThat(amount()).isEqualByComparingTo("12000");
        assertThat(new BigDecimal(state("received"))).isEqualByComparingTo("600");
        refused(post(gerant, "/api/factures/" + invoice(630) + "/validate", "{}"), 409, "MATCH_REASON_REQUIRED");
        ok(post(gerant, "/api/factures/" + invoice(600) + "/validate", "{}"));
        assertThat(state("state")).isEqualTo("MATCHED");
        assertThat(JsonPath.<Integer>read(ok(get(buyer, "/api/receptions?todo=INVOICE")), "$.total")).as("nothing left to invoice").isZero();

        ok(post(keeper, "/api/bons-livraison/" + bl + "/cancel", "{\"reason\":\"Mauvais chantier\"}"));
        assertThat(stock("Dépôt PRJ-A")).isZero();
    }

    /** The store holds the 600 of the first truck; the 30 went straight to the subcontractor. They leave his place, so nothing stays on his account. */
    @Test
    void aSurplusHeldByTheSubcontractor_leavesHisPlace() {
        ok(send("BL-1", 600, "", ""));
        String bl = text(ok(send("BL-2", 30, ",\"above\":true", "{\"partyId\":\"" + st + "\",\"quantity\":30}")), "$.id"), line = line(bl);
        ok(decide(buyer, line, "RETURN"));
        ok(gone(keeper, line));
        assertThat(stock("Chez ST-A")).isZero();
        assertThat(stock("Dépôt PRJ-A")).isEqualByComparingTo("600");
        assertThat(jdbc.queryForObject("select coalesce(sum(case kind when 'GIVEN' then 1 when 'RETURNED' then -1 else 5 end), 0) from sub_handed where org_id = ?", Integer.class, org)).isZero();
    }

    /** The first delivery was typed wrong and is cancelled: the order needs the 30 after all, nothing is to decide. */
    @Test
    void anotherDeliveryCancelled_theSurplusDisappears() {
        String first = text(ok(send("BL-1", 400, "", "")), "$.id"), second = received("BL-2", 230);
        assertThat(home(buyer, "DELIVERY_SURPLUS")).isEqualTo(1);
        ok(post(keeper, "/api/bons-livraison/" + first + "/cancel", "{\"reason\":\"Mauvais bon\"}"));
        assertThat(home(buyer, "DELIVERY_SURPLUS")).isZero();
        refused(decide(buyer, line(second), "KEEP"), 409, "SURPLUS_NOTHING");
        assertThat(num(ok(get(keeper, "/api/receptions/left?orderId=" + order)), "$[0].left")).isEqualByComparingTo("370");
    }
}
