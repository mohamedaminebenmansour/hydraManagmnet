package tn.hydra.purchase;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** D354: an order is approved for its real amount. Without a price it takes the longest circuit; a price that comes later or goes up is approved again. */
class OrderRealAmountTest extends WebCompany {

    private static final String ORDER = "PURCHASE_ORDER";

    private String buyer, finance, chef, direction;
    private UUID supplier, item, depot;

    @BeforeEach
    void people() {
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A')", org);
        jdbc.update("insert into control_rule (org_id, code, mode) values (?, 'ORDER_PRICE', 'WARN')", org);
        buyer = member("ACHAT", site);
        finance = member("FINANCE", site);
        chef = member("CHEF_PROJET", site);
        direction = member("DIRECTION", site);
        supplier = party("SUPPLIER", "F-1");
        item = item("Tuyau");
        depot = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt', ?) returning id", org, site, gerantId);
    }

    @Test
    void withoutAPrice_theOrderWaitsForTheLongestCircuit() {
        String order = draft(null, 10);
        assertThat(confirm(order)).isEqualTo("PENDING_APPROVAL");
        assertThat(ok(get(chef, "/api/my-actions/decisions"))).contains("sans prix").doesNotContain("\"amount\":0");
        approve(order, ORDER, chef, direction);
        assertThat(status(order)).isEqualTo("CONFIRMED");
    }

    @Test
    void oneLineWithoutPrice_isEnough_andFreeOfChargeIsAPrice() {
        String two = draft("10", 10);
        ok(post(buyer, "/api/purchase-orders/" + two + "/lines", "{\"itemId\":\"" + item("Coude") + "\",\"qtyOrdered\":4,\"uom\":\"u\"}"));
        assertThat(confirm(two)).isEqualTo("PENDING_APPROVAL");
        assertThat(confirm(draft("0", 10))).isEqualTo("CONFIRMED");
        assertThat(confirm(draft("10", 7))).isEqualTo("CONFIRMED");
    }

    /** The order went to the gérant's circuit without a price; the price written on the delivery is a new amount. */
    @Test
    void aPriceThatComesWithTheDelivery_isApprovedAgain_onTheRealAmount() {
        String order = confirmed(null, 10);
        price(deliver(order, 10), "900");
        assertThat(running(order)).isEqualByComparingTo("9000");
        assertThat(status(order)).isEqualTo("CONFIRMED");                           // the goods are there: the order stays, its price waits
        assertThat(ok(get(chef, "/api/my-actions?size=100&type=" + ORDER))).contains("nouveau prix");
        assertThat(ok(get(chef, "/api/my-actions/decisions"))).contains("nouveau prix");

        String invoice = invoice(order, 10, "900");
        refused(validate(invoice), 409, "ORDER_PRICE_TO_APPROVE");
        approve(order, ORDER, chef, direction);
        assertThat(running(order)).isNull();
        ok(validate(invoice));
    }

    @Test
    void aSmallPriceThatComesLater_needsNobody() {
        String order = confirmed(null, 10);
        price(deliver(order, 10), "20");
        assertThat(running(order)).isNull();
        ok(validate(invoice(order, 10, "20")));
    }

    @Test
    void aPriceThatGoesUpOnTheInvoice_isApprovedBeforeTheInvoiceIsValidated() {
        String order = confirmed("400", 10);                                        // 4 000: nobody was asked
        deliver(order, 10);
        String invoice = invoice(order, 10, "700");
        refused(validate(invoice), 409, "ORDER_PRICE_TO_APPROVE");
        assertThat(running(order)).isEqualByComparingTo("7000");                    // asked by HYDRA, nobody has to think of it
        refused(validate(invoice), 409, "ORDER_PRICE_TO_APPROVE");
        assertThat(asked(order)).isEqualTo(1);                                      // and asked once
        approve(order, ORDER, chef, direction);
        ok(validate(invoice));
        assertThat(status(order)).isEqualTo("CONFIRMED");
    }

    /** 1 000 pieces ordered, 10 rolls invoiced: the price of a roll is not the price of a piece. What the invoice says in money still counts. */
    @Test
    void anInvoiceInAnotherUnit_isComparedInMoney_notByItsPrice() {
        String order = confirmed("2", 1000);
        deliver(order, 1000);
        ok(validate(invoice(order, 10, "200", "rouleau")));
        assertThat(asked(order)).isZero();

        String dearer = confirmed("2", 900);
        deliver(dearer, 900);
        refused(validate(invoice(dearer, 9, "700", "rouleau")), 409, "ORDER_PRICE_TO_APPROVE");
        assertThat(running(dearer)).isEqualByComparingTo("6300");
    }

    @Test
    void aRefusedPrice_keepsTheInvoiceInDraft() {
        String order = confirmed("400", 10);
        deliver(order, 10);
        String invoice = invoice(order, 10, "700");
        refused(validate(invoice), 409, "ORDER_PRICE_TO_APPROVE");
        UUID instance = jdbc.queryForObject("select id from process_instance where subject_id = ?::uuid and status = 'RUNNING'", UUID.class, order);
        UUID step = jdbc.queryForObject("select id from process_step_instance where instance_id = ? and status = 'PENDING'", UUID.class, instance);
        ok(post(chef, "/api/processes/" + instance + "/steps/" + step + "/reject", "{\"comment\":\"Trop cher\"}"));
        assertThat(status(order)).isEqualTo("CONFIRMED");
        refused(validate(invoice), 409, "ORDER_PRICE_TO_APPROVE");
        assertThat(jdbc.queryForObject("select status from facture where id = ?::uuid", String.class, invoice)).isEqualTo("DRAFT");
    }

    /** T350: a refused price is not asked again until it changes. The gérant may ask it once more. */
    @Test
    void aRefusedPrice_isNotAskedAgain_untilItChanges() {
        String order = confirmed("400", 10);
        deliver(order, 10);
        String invoice = invoice(order, 10, "700");
        refused(validate(invoice), 409, "ORDER_PRICE_TO_APPROVE");
        refuse(order, "Trop cher");
        java.net.http.HttpResponse<String> again = validate(invoice);
        refused(again, 409, "ORDER_PRICE_TO_APPROVE");
        assertThat(again.body()).contains("a été refusé").contains("Trop cher");
        assertThat(running(order)).isNull();

        refused(validate(invoice(order, 10, "690")), 409, "ORDER_PRICE_TO_APPROVE");
        assertThat(running(order)).as("another price is another question").isEqualByComparingTo("6900");
        refuse(order, "Encore trop cher");
        assertThat(post(gerant, "/api/factures/" + invoice + "/validate", "{\"reason\":\"Le fournisseur a changé son prix\"}").statusCode()).isEqualTo(409);
        assertThat(running(order)).as("asked by the gérant").isEqualByComparingTo("7000");
    }

    /** T350: who made the order does not approve its new price, whoever entered the invoice. */
    @Test
    void whoMadeTheOrder_neverApprovesItsNewPrice() {
        String maker = chef;
        buyer = maker;
        String order = confirmed("400", 10);
        deliver(order, 10);
        refused(validate(invoice(order, 10, "700")), 409, "ORDER_PRICE_TO_APPROVE");
        assertThat(ok(get(maker, "/api/my-actions?size=100&type=" + ORDER))).doesNotContain("nouveau prix");
        assertThat(ok(get(maker, "/api/my-actions/decisions"))).doesNotContain("nouveau prix");
        UUID[] at = waiting(order);
        refused(post(maker, "/api/processes/" + at[0] + "/steps/" + at[1] + "/complete", "{}"), 409, "OWN_REQUEST");
        assertThat(jdbc.queryForObject("select assignee_user_id from process_step_instance where id = ?", UUID.class, at[1])).as("nobody else holds the role").isEqualTo(gerantId);

        chef = member("CHEF_PROJET", site);                                          // a colleague of the same role
        String second = confirmed("400", 20);
        refused(validate(invoice(second, 20, "700")), 409, "ORDER_PRICE_TO_APPROVE");
        approve(second, ORDER, chef, direction);
        assertThat(running(second)).isNull();
    }

    private UUID[] waiting(String order) {
        UUID instance = jdbc.queryForObject("select id from process_instance where subject_id = ?::uuid and status = 'RUNNING'", UUID.class, order);
        return new UUID[] {instance, jdbc.queryForObject("select id from process_step_instance where instance_id = ? and status = 'PENDING'", UUID.class, instance)};
    }

    private void refuse(String order, String why) {
        UUID[] at = waiting(order);
        ok(post(chef, "/api/processes/" + at[0] + "/steps/" + at[1] + "/reject", "{\"comment\":\"" + why + "\"}"));
    }

    /** The approved price, and the small difference that the company accepts on an invoice, ask nobody again. */
    @Test
    void theApprovedAmount_isNotAskedAgain() {
        String order = draft("900", 10);
        assertThat(confirm(order)).isEqualTo("PENDING_APPROVAL");
        approve(order, ORDER, chef, direction);
        deliver(order, 10);
        ok(validate(invoice(order, 10, "904")));
        assertThat(asked(order)).isEqualTo(1);
    }

    /** The 30 days count what the orders really cost. */
    @Test
    void theOrdersOfTheMonth_countTheirRealPrice() {
        String first = confirmed(null, 10);
        price(deliver(first, 10), "450");
        assertThat(running(first)).isNull();
        assertThat(confirm(draft("100", 9))).isEqualTo("PENDING_APPROVAL");          // 4 500 + 900
        UUID mine = supplier;
        supplier = party("SUPPLIER", "F-2");
        assertThat(confirm(draft("100", 8))).isEqualTo("CONFIRMED");
        supplier = mine;
    }

    @Test
    void anotherChantier_andAnotherCompany_haveNothingToDoWithIt() {
        String order = confirmed(null, 10);
        UUID line = deliver(order, 10);
        String outside = member("CHEF_PROJET", otherSite);
        assertThat(put(outside, "/api/purchase-orders/to-price/" + line, "{\"unitPrice\":900}").statusCode()).isEqualTo(404);
        assertThat(put(stranger(), "/api/purchase-orders/to-price/" + line, "{\"unitPrice\":900}").statusCode()).isEqualTo(404);
        assertThat(asked(order)).isEqualTo(1);
        price(line, "900");
        assertThat(ok(get(outside, "/api/my-actions?size=100&type=" + ORDER))).doesNotContain(order);
    }

    @Test
    void anOrderCancelled_takesItsPriceRequestBack() {
        String order = confirmed("400", 10);
        String invoice = invoice(order, 10, "700");
        assertThat(validateWith(invoice, "Facture avant la livraison").statusCode()).isEqualTo(409);
        assertThat(running(order)).isEqualByComparingTo("7000");
        ok(post(buyer, "/api/purchase-orders/" + order + "/cancel", "{\"reason\":\"Trop cher\"}"));
        assertThat(running(order)).isNull();
    }

    // ── data

    private UUID item(String name) {
        return id("insert into stock_item (org_id, code, name, uom, created_by) values (?, ?, ?, 'u', ?) returning id", org, "A" + UUID.randomUUID().toString().substring(0, 8), name, gerantId);
    }

    private String draft(String price, int quantity) {
        return text(ok(post(buyer, "/api/purchase-orders", "{\"projectId\":\"" + site + "\",\"supplierPartyId\":\"" + supplier + "\",\"reference\":\"DEV-" + UUID.randomUUID() + "\",\"orderedAt\":\"" + LocalDate.now()
                + "\",\"lines\":[{\"itemId\":\"" + item + "\",\"qtyOrdered\":" + quantity + ",\"uom\":\"u\",\"unitPrice\":" + price + "}]}")), "$.id");
    }

    private String confirm(String order) { return text(ok(post(buyer, "/api/purchase-orders/" + order + "/confirm", "{\"reason\":\"Prix à venir\"}")), "$.status"); }

    /** Confirmed, with the approvals it needs. */
    private String confirmed(String price, int quantity) {
        String order = draft(price, quantity);
        if ("PENDING_APPROVAL".equals(confirm(order))) approve(order, ORDER, chef, direction);
        assertThat(status(order)).isEqualTo("CONFIRMED");
        return order;
    }

    private UUID deliver(String order, int quantity) {
        UUID bl = id("insert into bon_livraison (org_id, project_id, bc_id, supplier_party_id, status, reference, received_at, location_id, created_by) values (?, ?, ?::uuid, ?, 'POSTED', 'BL-1', now(), ?, ?) returning id",
                org, site, order, supplier, depot, gerantId);
        return id("insert into bon_livraison_line (org_id, bon_livraison_id, bc_line_id, item_id, qty_received, uom, created_by) values (?, ?, ?, ?, ?, 'u', ?) returning id", org, bl, line(order), item, quantity, gerantId);
    }

    private UUID line(String order) { return jdbc.queryForObject("select id from purchase_order_line where purchase_order_id = ?::uuid limit 1", UUID.class, order); }

    private void price(UUID deliveryLine, String price) {
        assertThat(put(buyer, "/api/purchase-orders/to-price/" + deliveryLine, "{\"unitPrice\":" + price + "}").statusCode()).isEqualTo(204);
    }

    private String invoice(String order, int quantity, String price) { return invoice(order, quantity, price, "u"); }

    private String invoice(String order, int quantity, String price, String unit) {
        BigDecimal ht = new BigDecimal(price).multiply(BigDecimal.valueOf(quantity));
        return text(ok(post(finance, "/api/factures", "{\"projectId\":\"" + site + "\",\"supplierPartyId\":\"" + supplier + "\",\"bcId\":\"" + order + "\",\"reference\":\"FA-" + UUID.randomUUID() + "\",\"amountHt\":" + ht
                + ",\"amountTva\":0,\"amountTtc\":" + ht + ",\"lines\":[{\"bcLineId\":\"" + line(order) + "\",\"description\":\"Tuyau\",\"qty\":" + quantity + ",\"uom\":\"" + unit + "\",\"unitPrice\":" + price + "}]}")), "$.id");
    }

    private java.net.http.HttpResponse<String> validate(String invoice) { return validateWith(invoice, "Le fournisseur a changé son prix"); }

    private java.net.http.HttpResponse<String> validateWith(String invoice, String reason) { return post(finance, "/api/factures/" + invoice + "/validate", "{\"reason\":\"" + reason + "\"}"); }

    private String status(String order) { return jdbc.queryForObject("select status from purchase_order where id = ?::uuid", String.class, order); }

    private int asked(String order) { return jdbc.queryForObject("select count(*) from process_instance where subject_id = ?::uuid", Integer.class, order); }

    /** The amount that waits for an approval, or null. */
    private BigDecimal running(String order) {
        return jdbc.queryForList("select asked_amount from process_instance where subject_id = ?::uuid and status = 'RUNNING'", BigDecimal.class, order).stream().findFirst().orElse(null);
    }
}
