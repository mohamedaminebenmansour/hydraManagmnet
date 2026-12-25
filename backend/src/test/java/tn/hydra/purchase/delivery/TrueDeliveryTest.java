package tn.hydra.purchase.delivery;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

/** T143 (docs/modules/stock/suivi-materiel.md MV5 to MV9, MV29, D285): what really arrived. Invented data only. */
class TrueDeliveryTest extends WebCompany {

    private UUID st, supplier, tube, bolt, store, order, tubes, bolts;
    private String keeper, chef;

    @BeforeEach
    void order() {
        st = party("SUB", "ST-A");
        supplier = party("SUPPLIER", "FRN-A");
        id("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, 'CT-1', 'Pose', ?, ?, ?) returning id", org, site, st, gerantId);
        UUID family = id("insert into item_family (org_id, prefix, name, unit, to_count) values (?, 'TPE', 'Tube PEHD', 'mL', true) returning id", org);
        tube = id("insert into stock_item (org_id, code, name, uom, family_id, identity_key, created_by) values (?, 'TPE-1', 'Tube PEHD DE 110', 'ML', ?, 'k1', ?) returning id", org, family, gerantId);
        bolt = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'BOU-1', 'Boulon M16', 'U', ?) returning id", org, gerantId);
        store = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt PRJ-A', ?) returning id", org, site, gerantId);
        order = id("insert into purchase_order (org_id, project_id, supplier_party_id, reference, status, created_by) values (?, ?, ?, 'BC-1', 'DRAFT', ?) returning id", org, site, supplier, gerantId);
        tubes = line(tube, 600, "ML", 20);
        bolts = line(bolt, 200, "U", 1);
        jdbc.update("update purchase_order set status = 'CONFIRMED' where id = ?", order);
        keeper = member("MAGASIN", site);
        chef = member("CHEF_CHANTIER", site);
    }

    private UUID line(UUID item, int quantity, String unit, int price) {
        return id("insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by) values (?, ?, ?, ?, ?, ?, ?) returning id", org, order, item, quantity, unit, price, gerantId);
    }

    private static String q(Object v) { return v == null ? "null" : "\"" + v + "\""; }

    private String said(UUID orderLine, UUID item, Object paper, Object counted, Object refused, String reason, String shares) {
        return "{\"bcLineId\":" + q(orderLine) + ",\"itemId\":\"" + item + "\",\"onPaper\":" + paper + ",\"counted\":" + counted + ",\"refused\":" + refused + ",\"reason\":" + q(reason) + ",\"shares\":[" + shares + "]}";
    }

    private String share(UUID party, int quantity) { return "{\"partyId\":\"" + party + "\",\"quantity\":" + quantity + "}"; }

    private String body(UUID id, String where, String signer, String more, String... lines) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"bcId\":\"" + order + "\"," + where + ",\"day\":\"" + today.minusDays(1) + "\",\"reference\":\"BL-7\"," + signer + more
                + ",\"lines\":[" + String.join(",", lines) + "]}";
    }

    private String atStore() { return "\"locationId\":\"" + store + "\""; }

    private String his() { return "\"signer\":\"SUB\",\"signerPartyId\":\"" + st + "\""; }

    private HttpResponse<String> send(String who, String json, int papers) { return form(who, "/api/receptions", "delivery", json, "paper", "application/pdf", papers); }

    private String read(String who, String bl) { return ok(get(who, "/api/receptions/" + bl)); }

    private List<String> stock() {
        return jdbc.queryForList("select l.name || ' ' || i.name || ' ' || trim(to_char(b.balance_qty, 'FM9990')) from stock_balance b join stock_location l on l.id = b.location_id join stock_item i on i.id = b.item_id where b.org_id = ? and b.balance_qty <> 0 order by 1",
                String.class, org);
    }

    private int home(String who, String code) {
        return JsonPath.<List<Integer>>read(ok(get(who, "/api/home")), "$.lines[?(@.code == '" + code + "')].count").stream().findFirst().orElse(0);
    }

    /** The paper says 600, 596 are there, 6 are broken: 590 enter, the order waits for 10, the buyer asks for 10, and an invoice of 600 says it. */
    @Test
    void paperCountedRefused_onlyTheAcceptedEnters_andTheBuyerSeesTheGap() {
        String bl = text(ok(send(keeper, body(UUID.randomUUID(), atStore(), "\"signer\":\"US\"", "", said(tubes, tube, 600, 596, 6, "Cassés", ""), said(bolts, bolt, 200, null, null, null, "")), 1)), "$.id");
        assertThat(stock()).containsExactly("Dépôt PRJ-A Boulon M16 200", "Dépôt PRJ-A Tube PEHD DE 110 590");
        String page = read(keeper, bl);
                assertThat(JsonPath.<List<Object>>read(page, "$.lines[?(@.reason == 'Cassés')].counted")).extracting(Object::toString).containsExactly("596.0");
        assertThat(JsonPath.<List<Object>>read(page, "$.lines[*].missing")).extracting(x -> Double.valueOf(x.toString())).containsExactlyInAnyOrder(10d, 0d);
        assertThat(text(page, "$.deliveredOn")).isEqualTo(today.minusDays(1).toString());
        assertThat(jdbc.queryForObject("select count(distinct move_date) from stock_move where org_id = ? and move_date = ?", Integer.class, org, today.minusDays(1))).isEqualTo(1);
        assertThat(jdbc.queryForObject("select document_id is not null and supplier_party_id = ? from bon_livraison where id = ?::uuid", Boolean.class, supplier, bl)).isTrue();
        assertThat(JsonPath.<List<Object>>read(ok(get(keeper, "/api/receptions/left?orderId=" + order)), "$[?(@.toCount == true)].left").toString()).as("the order still waits").isEqualTo("[10.0]");
        assertThat(JsonPath.<List<Boolean>>read(ok(get(keeper, "/api/receptions/left?orderId=" + order)), "$[*].toCount")).containsExactlyInAnyOrder(true, false);

        String buyer = member("ACHAT", site);
        assertThat(home(buyer, "DELIVERY_GAP")).isEqualTo(1);
        assertThat(home(keeper, "DELIVERY_GAP")).isZero();
        assertThat(JsonPath.<Integer>read(ok(get(buyer, "/api/receptions?todo=GAP")), "$.total")).isEqualTo(1);
        assertThat(JsonPath.<Boolean>read(read(buyer, bl), "$.canClaim")).isTrue();
        refused(post(keeper, "/api/receptions/" + bl + "/claimed", "{}"), 403, "");
        ok(post(buyer, "/api/receptions/" + bl + "/claimed", "{\"note\":\"Avoir demandé\"}"));
        refused(post(buyer, "/api/receptions/" + bl + "/claimed", "{}"), 409, "DELIVERY_NOTHING_TO_CLAIM");
        assertThat(home(buyer, "DELIVERY_GAP")).isZero();
        assertThat(ok(get(gerant, "/api/history/RECEIPT?id=" + bl))).contains("Avoir demandé").contains("Écrit sur le bon");
    }

    /** One truck, two places: 400 to the store, 200 straight to him. Cancelled, everything goes back. */
    @Test
    void oneTruckDivided_andCancelledWhole() {
        String bl = text(ok(send(keeper, body(UUID.randomUUID(), atStore(), "\"signer\":\"US\"", "", said(tubes, tube, 600, 600, 0, null, share(st, 200))), 0)), "$.id");
        assertThat(stock()).containsExactly("Chez ST-A Tube PEHD DE 110 200", "Dépôt PRJ-A Tube PEHD DE 110 400");
        assertThat(text(read(keeper, bl), "$.lines[0].shares[0].place")).isEqualTo("Chez ST-A");
        assertThat(ok(get(gerant, "/api/stock/locations"))).as("he is not a store").doesNotContain("Chez ST-A");
        assertThat(ok(get(keeper, "/api/stock/exits/places"))).doesNotContain("Chez ST-A");
        assertThat(ok(get(keeper, "/api/stock/balances"))).contains("Chez ST-A");
        ok(post(keeper, "/api/bons-livraison/" + bl + "/cancel", "{\"reason\":\"Mauvais bon\"}"));
        assertThat(stock()).isEmpty();
    }

    /** He signed alone: the material is at his place, the invoice needs a reason until one of ours, who did not type it, confirms. */
    @Test
    void signedByTheSubcontractorAlone_waitsForOneOfOurs() {
        String bl = text(ok(send(chef, body(UUID.randomUUID(), "\"partyId\":\"" + st + "\"", his(), "", said(tubes, tube, 600, 600, 0, null, "")), 0)), "$.id");
        assertThat(stock()).containsExactly("Chez ST-A Tube PEHD DE 110 600");
        assertThat(JsonPath.<Boolean>read(read(chef, bl), "$.waitsForOther")).isTrue();
        refused(post(chef, "/api/receptions/" + bl + "/confirm", "{}"), 409, "DELIVERY_CONFIRM_SELF");
        refused(post(keeper, "/api/receptions/" + bl + "/confirm", "{}"), 403, "");
        refused(post(member("CHEF_CHANTIER", otherSite), "/api/receptions/" + bl + "/confirm", "{}"), 404, "BL_NOT_FOUND");
        refused(post(stranger(), "/api/receptions/" + bl + "/confirm", "{}"), 404, "BL_NOT_FOUND");

        UUID invoice = id("insert into facture (org_id, project_id, supplier_party_id, bc_id, reference, status, invoice_date, amount_ht, amount_tva, amount_ttc, created_by) values (?, ?, ?, ?, 'F-1', 'DRAFT', ?, 12000, 0, 12000, ?) returning id",
                org, site, supplier, order, java.sql.Date.valueOf(today), gerantId);
        jdbc.update("insert into facture_line (org_id, facture_id, bc_line_id, item_id, description, qty, uom, unit_price, line_ht, created_by) values (?, ?, ?, ?, 'Tube', 600, 'ML', 20, 12000, ?)", org, invoice, tubes, tube, gerantId);
        String validate = "/api/factures/" + invoice + "/validate";
        refused(post(gerant, validate, "{}"), 409, "CONTROL_REASON_NEEDED");
        String site2 = member("CONDUCTEUR", site);
        assertThat(home(site2, "DELIVERY_CONFIRM")).isEqualTo(1);
        ok(post(site2, "/api/receptions/" + bl + "/confirm", "{}"));
        refused(post(site2, "/api/receptions/" + bl + "/confirm", "{}"), 409, "DELIVERY_CONFIRMED");
        assertThat(home(site2, "DELIVERY_CONFIRM")).isZero();
        ok(post(gerant, validate, "{}"));
    }

    /** What is false is refused with its reason, and nothing is written; the same press twice is one delivery. */
    @Test
    void theWrongCases_andTheSameDeliverySentTwice() {
        refused(send(keeper, body(UUID.randomUUID(), atStore(), "\"signer\":\"US\"", "", said(tubes, tube, 600, null, null, null, "")), 0), 400, "DELIVERY_COUNT");
        refused(send(keeper, body(UUID.randomUUID(), atStore(), "\"signer\":\"US\"", "", said(tubes, tube, 600, 600, 5, null, "")), 0), 400, "DELIVERY_REASON");
        refused(send(keeper, body(UUID.randomUUID(), atStore(), "\"signer\":\"US\"", "", said(tubes, tube, 600, 5, 6, "Cassés", "")), 0), 400, "DELIVERY_REFUSED");
        refused(send(keeper, body(UUID.randomUUID(), atStore(), "\"signer\":\"US\"", "", said(tubes, tube, 600, 600, 0, null, share(st, 601))), 0), 409, "BL_SHARED_TOO_MUCH");
        refused(send(keeper, body(UUID.randomUUID(), atStore(), "\"signer\":\"US\"", "", said(tubes, tube, 700, 700, 0, null, "")), 0), 409, "BL_OVER_RECEIVE");
        refused(send(keeper, body(UUID.randomUUID(), "\"partyId\":\"" + supplier + "\"", "\"signer\":\"US\"", "", said(tubes, tube, 1, 1, 0, null, "")), 0), 400, "HOLDER_UNKNOWN");
        refused(send(keeper, body(UUID.randomUUID(), atStore(), "\"signer\":\"SUB\"", "", said(tubes, tube, 1, 1, 0, null, "")), 0), 400, "HOLDER_UNKNOWN");
        refused(send(member("CHEF_CHANTIER", otherSite), body(UUID.randomUUID(), atStore(), "\"signer\":\"US\"", "", said(tubes, tube, 1, 1, 0, null, "")), 0), 404, "PROJECT_NOT_FOUND");
        refused(send(member("FINANCE", site), body(UUID.randomUUID(), atStore(), "\"signer\":\"US\"", "", said(tubes, tube, 1, 1, 0, null, "")), 0), 403, "");
        assertThat(stock()).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from bon_livraison where org_id = ?", Integer.class, org)).isZero();

        String once = body(UUID.randomUUID(), atStore(), "\"signer\":\"US\"", "", said(tubes, tube, 100, 100, 0, null, ""));
        assertThat(text(ok(send(keeper, once, 0)), "$.id")).isEqualTo(text(ok(send(keeper, once, 0)), "$.id"));
        assertThat(stock()).containsExactly("Dépôt PRJ-A Tube PEHD DE 110 100");
    }

    /** Nothing accepted: the line stays, or the claim has no proof. A draft enters nothing until « Recevoir ». */
    @Test
    void aLineAllRefusedIsKept_andADraftWaits() {
        String bl = text(ok(send(keeper, body(UUID.randomUUID(), atStore(), "\"signer\":\"US\"", "", said(tubes, tube, 600, 600, 600, "Mauvais diamètre", ""), said(bolts, bolt, 200, 0, 0, null, "")), 0)), "$.id");
        assertThat(stock()).isEmpty();
        assertThat(num(read(keeper, bl), "$.lines.length()")).isEqualByComparingTo("2");
        assertThat(JsonPath.<Boolean>read(read(keeper, bl), "$.missing")).isTrue();
        String draft = text(ok(send(keeper, body(UUID.randomUUID(), atStore(), "\"signer\":\"US\"", ",\"draft\":true", said(tubes, tube, 50, 50, 0, null, share(st, 20))).replace("BL-7", "BL-8"), 0)), "$.id");
        assertThat(stock()).isEmpty();
        ok(post(keeper, "/api/bons-livraison/" + draft + "/post", "{}"));
        assertThat(stock()).containsExactly("Chez ST-A Tube PEHD DE 110 20", "Dépôt PRJ-A Tube PEHD DE 110 30");
    }
}
