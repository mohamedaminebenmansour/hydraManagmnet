package tn.hydra.purchase.delivery;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** T290, T294 (docs/product/SECOND-OPINION-2026-12-27.md): one truck enters once, and an order tells the truth about what arrived. Invented data only. */
class OneTruckOnceTest extends WebCompany {

    private static final int TOGETHER = 6;

    private UUID supplier, tube, store, order, tubes;

    @BeforeEach
    void order() {
        supplier = party("SUPPLIER", "FRN-A");
        tube = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'TPE-1', 'Tube PEHD DE 110', 'ML', ?) returning id", org, gerantId);
        store = place(site);
        order = order(site);
        tubes = id("select id from purchase_order_line where purchase_order_id = ?", order);
    }

    private UUID place(UUID project) {
        return id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt', ?) returning id", org, project, gerantId);
    }

    /** 100 metres ordered and confirmed. */
    private UUID order(UUID project) {
        UUID id = id("insert into purchase_order (org_id, project_id, supplier_party_id, reference, status, created_by) values (?, ?, ?, 'BC-1', 'DRAFT', ?) returning id", org, project, supplier, gerantId);
        id("insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by) values (?, ?, ?, 100, 'ML', 20, ?) returning id", org, id, tube, gerantId);
        jdbc.update("update purchase_order set status = 'CONFIRMED' where id = ?", id);
        return id;
    }

    private String line(UUID orderLine, int quantity) { return "{\"bcLineId\":\"" + orderLine + "\",\"itemId\":\"" + tube + "\",\"qtyReceived\":" + quantity + "}"; }

    private HttpResponse<String> note(UUID project, UUID bc, String reference, String... lines) {
        return post(gerant, "/api/bons-livraison", "{\"projectId\":\"" + project + "\",\"bcId\":" + (bc == null ? "null" : "\"" + bc + "\"") + ",\"locationId\":\"" + (project.equals(site) ? store : place(project))
                + "\",\"reference\":\"" + reference + "\",\"lines\":[" + String.join(",", lines) + "]}");
    }

    private int stock() { return jdbc.queryForObject("select coalesce(sum(balance_qty), 0)::int from stock_balance where org_id = ? and item_id = ?", Integer.class, org, tube); }

    /** Everyone presses at the same moment. Gives how many were accepted. */
    private long together(List<Supplier<HttpResponse<String>>> presses) {
        try (ExecutorService people = Executors.newFixedThreadPool(presses.size())) {
            List<CompletableFuture<HttpResponse<String>>> all = presses.stream().map(p -> CompletableFuture.supplyAsync(p, people)).toList();
            List<Integer> answers = all.stream().map(f -> f.join().statusCode()).toList();
            assertThat(answers).as("a refusal is said, never a crash").allMatch(s -> s < 500);
            return answers.stream().filter(s -> s < 300).count();
        }
    }

    private List<Supplier<HttpResponse<String>>> times(Supplier<HttpResponse<String>> press) { return IntStream.range(0, TOGETHER).<Supplier<HttpResponse<String>>>mapToObj(i -> press).toList(); }

    @Test
    void theButtonPressedManyTimes_entersTheTruckOnce() {
        String bl = at(note(site, order, "BL-1", line(tubes, 40)), "$.id");
        assertThat(together(times(() -> post(gerant, "/api/bons-livraison/" + bl + "/post", "{}")))).isEqualTo(1);
        assertThat(stock()).isEqualTo(40);
    }

    @Test
    void twoTrucksReceivedTogether_neverPassWhatWasOrdered() {
        List<Supplier<HttpResponse<String>>> trucks = IntStream.range(0, TOGETHER).<Supplier<HttpResponse<String>>>mapToObj(i -> {
            String bl = at(note(site, order, "BL-T" + i, line(tubes, 60)), "$.id");
            return () -> post(gerant, "/api/bons-livraison/" + bl + "/post", "{}");
        }).toList();
        assertThat(together(trucks)).isEqualTo(1);
        assertThat(stock()).isEqualTo(60);
    }

    @Test
    void theSameOrderLineTwiceOnOnePaper_countsTwice() {
        refused(note(site, order, "BL-2", line(tubes, 60), line(tubes, 60)), 409, "BL_OVER_RECEIVE");
        String bl = at(note(site, order, "BL-3", line(tubes, 60), line(tubes, 40)), "$.id");
        refused(post(gerant, "/api/bons-livraison/" + bl + "/lines", line(tubes, 1)), 409, "BL_OVER_RECEIVE");
        ok(post(gerant, "/api/bons-livraison/" + bl + "/post", "{}"));
        assertThat(stock()).isEqualTo(100);
    }

    @Test
    void aReceptionTakesOnlyTheLinesOfItsOwnOrder() {
        refused(note(otherSite, null, "BL-4", line(tubes, 10)), 409, "BL_LINE_BC_MISMATCH");
        refused(note(otherSite, order(otherSite), "BL-5", line(tubes, 10)), 409, "BL_LINE_BC_MISMATCH");
    }

    @Test
    void anOrderWithGoodsReceived_isNotCancelled_andTheHistorySaysWhatItWas() {
        String bl = at(note(site, order, "BL-6", line(tubes, 40)), "$.id");
        ok(post(gerant, "/api/bons-livraison/" + bl + "/post", "{}"));
        refused(post(gerant, "/api/purchase-orders/" + order + "/cancel", "{\"reason\":\"Erreur\"}"), 409, "BC_RECEIVED");
        ok(post(gerant, "/api/bons-livraison/" + bl + "/cancel", "{\"reason\":\"Mauvaise saisie\"}"));
        ok(post(gerant, "/api/purchase-orders/" + order + "/cancel", "{\"reason\":\"Erreur\"}"));
        assertThat(jdbc.queryForObject("select details::text from event_log where entity_id = ? and action = 'STOCK_BC_CANCELLED'", String.class, order)).contains("CONFIRMED").doesNotContain("DRAFT");
    }

    @Test
    void whatLeavesTogether_neverPassesWhatIsThere() {
        ok(post(gerant, "/api/stock/moves", move("IN", "to", 100)));
        assertThat(together(times(() -> post(gerant, "/api/stock/moves", move("OUT", "from", 60))))).isEqualTo(1);
        assertThat(stock()).isEqualTo(40);
        UUID out = id("select id from stock_move where org_id = ? and move_type::text = 'OUT'", org);
        assertThat(together(times(() -> post(gerant, "/api/stock/moves/" + out + "/reverse", "{\"reason\":\"Erreur\"}")))).as("a move is undone once").isEqualTo(1);
        assertThat(stock()).isEqualTo(100);
    }

    private String move(String type, String side, int quantity) {
        return "{\"moveType\":\"" + type + "\",\"qty\":" + quantity + ",\"" + side + "LocationId\":\"" + store + "\",\"itemId\":\"" + tube + "\",\"note\":\"Essai\"}";
    }

    @Test
    void theInvoiceOfAnOrder_keepsTheSupplierOfTheOrder() {
        String invoice = at(post(gerant, "/api/factures", "{\"projectId\":\"" + site + "\",\"bcId\":\"" + order + "\",\"supplierPartyId\":\"" + supplier + "\",\"reference\":\"F-1\"}"), "$.id");
        refused(patch(gerant, "/api/factures/" + invoice, "{\"supplierPartyId\":\"" + party("SUPPLIER", "FRN-B") + "\"}"), 409, "FACTURE_SUPPLIER_MISMATCH");
        ok(patch(gerant, "/api/factures/" + invoice, "{\"supplierPartyId\":\"" + supplier + "\"}"));
    }
}
