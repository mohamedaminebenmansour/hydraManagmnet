package tn.hydra.guard;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T120 (D248, D249): the mistakes played on 24/12/2026 that HYDRA did not stop or could not repair. Invented data only. */
class RealMistakesTest extends ServerTest {

    private static final String BL = "/api/bons-livraison/", PAY = "/api/cash/operations", ENTRY = "/api/field-entries/";
    private final LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis"));
    private UUID supplier, other, pipe, valve, store, bank;

    @BeforeEach
    void data() {
        company("SOC-A");
        bordereau();
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'F-1') returning id", org);
        other = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'F-2') returning id", org);
        pipe = item("Tuyau PEHD DN110", "ml");
        valve = item("Vanne DN100", "u");
        store = id("insert into stock_location (org_id, project_id, name, type, created_by) values (?, ?, 'Dépôt PRJ-A', 'SITE', ?) returning id", org, site, gerant);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, created_by) values (?, 'IN', 90000, 'TND', current_date, ?, 'POSTED', ?) returning id", org, bank, gerant);
    }

    // ── D248: a delivery typed wrong ──────────────────────────────────────────────────────────────────────────

    @Test
    void aReceivedDelivery_isCancelledWhole_withAReason_andTypedAgain() {
        String[] order = order("100");
        String bl = delivery(order, pipe, "100", "ml", "BL-1");
        ok(post(owner, BL + bl + "/post", ""));
        assertThat(inStock()).isEqualByComparingTo("100");

        UUID move = id("select id from stock_move where org_id = ? and reverses_id is null", org);
        refused(post(owner, "/api/stock/moves/" + move + "/reverse", "{\"reason\":\"Erreur\"}"), 409, "MOVE_OF_DELIVERY");
        refused(post(owner, BL + bl + "/cancel", "{}"), 400, "REASON_REQUIRED");
        assertThat(JsonPath.<String>read(ok(post(owner, BL + bl + "/cancel", "{\"reason\":\"Reçu 10 et non 100\"}")), "$.status")).isEqualTo("CANCELLED");
        assertThat(inStock()).isEqualByComparingTo("0");
        assertThat(jdbc.queryForObject("select cancel_reason from bon_livraison where id = ?::uuid", String.class, bl)).isEqualTo("Reçu 10 et non 100");
        refused(post(owner, BL + bl + "/cancel", "{\"reason\":\"Encore\"}"), 409, "BL_CANCELLED");

        // The order waits for all of it again, and the same paper may be typed again.
        String right = delivery(order, pipe, "100", "ml", "BL-1");
        ok(post(owner, BL + right + "/post", ""));
        assertThat(inStock()).isEqualByComparingTo("100");
    }

    @Test
    void whatIsAlreadyOut_orClosed_keepsTheDelivery() {
        String[] order = order("100");
        String bl = delivery(order, pipe, "100", "ml", "BL-2");
        ok(post(owner, BL + bl + "/post", ""));
        jdbc.update("insert into stock_move (org_id, project_id, item_id, from_location_id, qty, uom, move_type, created_by) values (?, ?, ?, ?, 30, 'ml', 'OUT', ?)", org, site, pipe, store, gerant);
        refused(post(owner, BL + bl + "/cancel", "{\"reason\":\"Mauvais chantier\"}"), 409, "BL_ALREADY_USED");
        assertThat(inStock()).as("nothing is half done").isEqualByComparingTo("70");
        jdbc.update("update purchase_order set status = 'CLOSED' where id = ?::uuid", order[0]);
        refused(post(owner, BL + bl + "/cancel", "{\"reason\":\"Mauvais chantier\"}"), 409, "BL_ORDER_CLOSED");
    }

    @Test
    void theLineOfTheOrder_saysTheArticleAndTheUnit() {
        String[] order = order("100");
        refused(receive(order, valve, "4", "u", "BL-3"), 409, "BL_OTHER_ARTICLE");
        refused(receive(order, pipe, "100", "kg", "BL-3"), 409, "BL_OTHER_UNIT");
        ok(receive(order, pipe, "100", "ML", "BL-3"));
    }

    // ── D249: payments ────────────────────────────────────────────────────────────────────────────────────────

    @Test
    void aChequeNumberUsedTwice_needsAReason_andTheApproverReadsIt() {
        String finance = signIn(user("FINANCE"));
        ok(post(finance, PAY, payment(supplier, "500", "0000 123", null)));
        String again = "&paymentRef=0000123&amount=700&partyId=" + other;
        assertThat(points(finance, again)).singleElement().asString().contains("0000 123").contains("déjà utilisé").contains("F-1");
        assertThat(points(finance, "&paymentRef=0000123&amount=700&partyId=" + supplier)).as("one cheque, two invoices, the same day").isEmpty();
        assertThat(points(finance, "&paymentRef=0000124&amount=700&partyId=" + other)).isEmpty();
        refused(post(finance, PAY, payment(other, "700", "0000123", null)), 409, "CONTROL_REASON_NEEDED");
        assertThat(jdbc.queryForObject("select count(*) from cash_movement where org_id = ? and movement_type = 'OUT'", Integer.class, org)).isEqualTo(1);

        String sent = JsonPath.read(ok(post(finance, PAY, payment(other, "700", "0000123", "Premier chèque déchiré"))), "$.id");
        UUID step = id("select s.id from process_step_instance s join process_instance i on i.id = s.instance_id where i.subject_id = ?::uuid and s.status = 'PENDING' order by s.step_order limit 1", sent);
        assertThat(ok(get(owner, "/api/process/steps/" + step + "/approval-desk"))).contains("déjà utilisé").contains("Motif : « Premier chèque déchiré »");
        rule(Control.PAY_CHEQUE, "BLOCK", "0", null);
        refused(post(finance, PAY, payment(other, "701", "0000123", "Encore")), 409, "CONTROL_BLOCKED");
        rule(Control.PAY_CHEQUE, "OFF", "0", null);
        ok(post(finance, PAY, payment(other, "702", "0000123", null)));
    }

    @Test
    void theSamePayment_isSearchedOnTheDaysOfTheCompany() {
        String finance = signIn(user("FINANCE"));
        ok(post(finance, PAY, payment(supplier, "500", "1", null)));
        String later = "&partyId=" + supplier + "&amount=500&paymentRef=2&date=" + today.plusDays(9);
        assertThat(lines(finance, later)).noneMatch(t -> t.startsWith("Même bénéficiaire"));
        rule(Control.PAY_SAME, "WARN", "0", "15");
        assertThat(lines(finance, later)).anyMatch(t -> t.startsWith("Même bénéficiaire et même montant"));
        rule(Control.PAY_SAME, "WARN", "1000", "15");
        assertThat(lines(finance, later)).noneMatch(t -> t.startsWith("Même bénéficiaire"));
    }

    // ── D249: the site ────────────────────────────────────────────────────────────────────────────────────────

    @Test
    void aZeroTooMany_andTheSameWorkTwice_areSaidBeforeAccepting() {
        String article = jdbc.queryForObject("select article_key from bordereau_article where org_id = ? and article_label like '%PEHD%'", String.class, org);
        UUID chef = user("CHEF_CHANTIER");
        String conducteur = signIn(user("CONDUCTEUR"));
        UUID first = work(chef);
        String wrong = decision(article, "3000", null), right = decision(article, "300", null);
        assertThat(JsonPath.<List<String>>read(ok(post(conducteur, ENTRY + first + "/check", wrong)), "$[*].code")).containsExactly("SITE_OVER");
        refused(post(conducteur, ENTRY + first + "/accept", wrong), 409, "CONTROL_REASON_NEEDED");
        assertThat(ok(post(conducteur, ENTRY + first + "/check", right))).isEqualTo("[]");
        ok(post(conducteur, ENTRY + first + "/accept", right));

        UUID second = work(chef);
        assertThat(JsonPath.<List<String>>read(ok(post(conducteur, ENTRY + second + "/check", right)), "$[*].code")).containsExactly("SITE_TWICE");
        rule(Control.SITE_TWICE, "BLOCK", "0", null);
        refused(post(conducteur, ENTRY + second + "/accept", right), 409, "CONTROL_BLOCKED");
        ok(post(conducteur, ENTRY + second + "/accept", decision(article, "901", "Sur-largeur demandée par le client")));   // 1 201 for 1 000
        assertThat(jdbc.queryForObject("select reason from control_pass where org_id = ? and code = 'SITE_OVER'", String.class, org)).startsWith("Sur-largeur");

        assertThat(post(signIn(chef), ENTRY + work(chef) + "/check", right).statusCode()).isEqualTo(403);
        UUID ours = work(chef);
        company("SOC-B");
        assertThat(post(owner, ENTRY + ours + "/check", right).statusCode()).isEqualTo(404);
    }

    // ── D253: the invoice of a closed month ───────────────────────────────────────────────────────────────────

    @Test
    void anInvoiceOfAClosedMonth_isSaidWhileTyped_andTheCompanyDecides() {
        LocalDate late = today.minusMonths(1).withDayOfMonth(15);
        String finance = signIn(user("FINANCE"));
        String check = "/api/factures/month-check?projectId=" + site + "&date=", code = "$[*].code", points = "$.points[*].code";
        assertThat(ok(get(finance, check + late))).as("the month is open").isEqualTo("[]");
        jdbc.update("insert into period_close (org_id, project_id, month, closed_by) values (?, null, ?, ?)", org, late.withDayOfMonth(1), gerant);
        assertThat(JsonPath.<List<String>>read(ok(get(finance, check + late)), code)).containsExactly("INVOICE_CLOSED_MONTH");
        assertThat(ok(get(finance, check + today))).isEqualTo("[]");

        String warned = invoice(finance, "FA-1", late, "100");
        assertThat(JsonPath.<List<String>>read(ok(get(finance, "/api/factures/" + warned + "/match")), points)).containsExactly("INVOICE_CLOSED_MONTH");
        ok(post(finance, "/api/factures/" + warned + "/validate", "{\"reason\":\"Sans commande\"}"));
        assertThat(JsonPath.<List<String>>read(ok(get(finance, "/api/factures/" + warned + "/match")), points)).as("said once, before").isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from control_pass where org_id = ? and code = 'INVOICE_CLOSED_MONTH' and subject_id = ?::uuid", Integer.class, org, warned)).isEqualTo(1);

        rule(Control.INVOICE_CLOSED_MONTH, "BLOCK", "0", null);
        String stopped = invoice(finance, "FA-2", late, "100");
        refused(post(finance, "/api/factures/" + stopped + "/validate", "{\"reason\":\"Reçue en retard\"}"), 409, "CONTROL_BLOCKED");
        rule(Control.INVOICE_CLOSED_MONTH, "REASON", "0", null);
        refused(post(finance, "/api/factures/" + stopped + "/validate", "{}"), 409, "CONTROL_REASON_NEEDED");
        ok(post(finance, "/api/factures/" + stopped + "/validate", "{\"reason\":\"Reçue en retard\"}"));
        rule(Control.INVOICE_CLOSED_MONTH, "WARN", "1000", null);
        assertThat(ok(get(finance, check + late + "&ttc=119"))).isEqualTo("[]");
        assertThat(JsonPath.<List<String>>read(ok(get(finance, check + late + "&ttc=1190")), code)).hasSize(1);

        assertThat(get(signIn(user("MAGASINIER")), check + late).statusCode()).isEqualTo(403);
        UUID ours = site;
        company("SOC-B");
        assertThat(get(owner, "/api/factures/month-check?projectId=" + ours + "&date=" + late).statusCode()).isEqualTo(404);
    }

    // ── D249: the client bill ─────────────────────────────────────────────────────────────────────────────────

    @Test
    void aBillFarAboveTheMarket_needsAReason_andABillIssuedByMistake_goesBackToDraft() {
        UUID client = id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", org);
        String market = JsonPath.read(ok(post(owner, "/api/markets", "{\"projectId\":\"" + site + "\",\"partyId\":\"" + client + "\",\"reference\":\"M-1\",\"vatRate\":19,\"retentionRate\":10,"
                + "\"retentionBase\":\"TTC\",\"rsRate\":1.5,\"vatWithholdingRate\":25,\"advanceAmount\":0,\"advanceRecoveryRate\":0}")), "$.id");
        String key = JsonPath.<List<String>>read(ok(get(owner, "/api/markets/" + market)), "$.lines[*].key").getFirst();
        String bill = bill(market, key, "3000");
        refused(issue(bill, "0", null), 409, "CONTROL_REASON_NEEDED");
        ok(issue(bill, "0", "Avenant en cours"));

        String page = ok(get(owner, "/api/markets/" + market));
        int version = JsonPath.read(page, "$.decomptes[0].version");
        String back = "/api/markets/decomptes/" + bill + "/take-back";
        assertThat(post(signIn(user("CONDUCTEUR")), back, body(version, "Erreur")).statusCode()).isEqualTo(403);
        refused(post(owner, back, body(version, "")), 400, "REASON_REQUIRED");
        refused(post(owner, back, body(version - 1, "Un zéro de trop")), 409, "MKT_DECOMPTE_CHANGED");
        String draft = JsonPath.read(ok(post(owner, back, body(version, "Un zéro de trop"))), "$.id");
        page = ok(get(owner, "/api/markets/" + market));
        assertThat(JsonPath.<List<String>>read(page, "$.decomptes[*].id")).containsExactly(draft);
        assertThat(JsonPath.<Integer>read(page, "$.decomptes[0].number")).isEqualTo(1);
        assertThat(num(page, "$.account.due")).isEqualByComparingTo("0");
        assertThat(num(page, "$.draft[0].quantity")).isEqualByComparingTo("3000");
        assertThatThrownBy(() -> jdbc.update("update mkt_decompte_line set quantity = 1 where decompte_id = ?::uuid", bill)).as("the cancelled bill keeps what it said").isInstanceOf(Exception.class);

        // Once the client has it, only the next bill corrects.
        ok(put(owner, "/api/markets/decomptes/" + draft, "{\"periodEnd\":\"" + today + "\",\"version\":0,\"lines\":[{\"key\":\"" + key + "\",\"quantity\":300}]}"));
        ok(issue(draft, "1", null));
        ok(post(owner, "/api/markets/decomptes/" + draft + "/steps", "{\"kind\":\"FILED\",\"day\":\"" + today + "\",\"note\":null}"));
        refused(post(owner, "/api/markets/decomptes/" + draft + "/take-back", body(JsonPath.read(ok(get(owner, "/api/markets/" + market)), "$.decomptes[0].version"), "Erreur")), 409, "MKT_BILL_FILED");
        company("SOC-B");
        assertThat(post(owner, back, body(1, "Erreur")).statusCode()).isEqualTo(404);
    }

    // ── helpers ───────────────────────────────────────────────────────────────────────────────────────────────

    private UUID item(String name, String unit) {
        return id("insert into stock_item (org_id, code, name, uom, created_by) values (?, ?, ?, ?, ?) returning id", org, "T" + UUID.randomUUID().toString().substring(0, 8), name, unit, gerant);
    }

    private BigDecimal inStock() {
        return jdbc.queryForObject("select coalesce(sum(case when to_location_id = ? then qty else 0 end - case when from_location_id = ? then qty else 0 end), 0) from stock_move where org_id = ? and item_id = ?",
                BigDecimal.class, store, store, org, pipe);
    }

    /** The order and its line of pipes. */
    private String[] order(String quantity) {
        String o = JsonPath.read(ok(post(owner, "/api/purchase-orders", "{\"projectId\":\"" + site + "\",\"supplierPartyId\":\"" + supplier + "\",\"orderedAt\":\"" + today + "\",\"lines\":[{\"itemId\":\"" + pipe
                + "\",\"qtyOrdered\":" + quantity + ",\"uom\":\"ml\",\"unitPrice\":5}]}")), "$.id");
        ok(post(owner, "/api/purchase-orders/" + o + "/confirm", "{\"reason\":null}"));
        return new String[]{o, id("select id from purchase_order_line where purchase_order_id = ?::uuid", o).toString()};
    }

    private HttpResponse<String> receive(String[] order, UUID item, String quantity, String unit, String number) {
        return post(owner, "/api/bons-livraison", "{\"projectId\":\"" + site + "\",\"bcId\":\"" + order[0] + "\",\"supplierPartyId\":\"" + supplier + "\",\"reference\":\"" + number + "\",\"locationId\":\"" + store
                + "\",\"lines\":[{\"bcLineId\":\"" + order[1] + "\",\"itemId\":\"" + item + "\",\"qtyReceived\":" + quantity + ",\"uom\":\"" + unit + "\"}]}");
    }

    private String delivery(String[] order, UUID item, String quantity, String unit, String number) { return JsonPath.read(ok(receive(order, item, quantity, unit, number)), "$.id"); }

    private String payment(UUID to, String amount, String cheque, String reason) {
        return "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":" + amount + ",\"date\":\"" + today + "\",\"fromPotId\":\"" + bank + "\",\"projectId\":\"" + site
                + "\",\"partyId\":\"" + to + "\",\"paymentMode\":\"CHEQUE\",\"paymentRef\":\"" + cheque + "\",\"noInvoiceReason\":\"Avance\",\"controlReason\":" + (reason == null ? null : "\"" + reason + "\"") + "}";
    }

    private String check(String session, String more) { return ok(get(session, PAY + "/check?kind=OUT&fromPotId=" + bank + "&projectId=" + site + "&paymentMode=CHEQUE" + more)); }

    private List<String> points(String session, String more) { return JsonPath.read(check(session, more), "$.points[*].text"); }

    private List<String> lines(String session, String more) { return JsonPath.read(check(session, more), "$.lines[*].text"); }

    private UUID work(UUID author) {
        return id("insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, quantity, uom) values (gen_random_uuid(), ?, ?, 'WORK', 'web', ?, now(), 300, 'ML') returning id", org, site, author);
    }

    private static String decision(String article, String quantity, String reason) {
        return "{\"work\":{\"articleKey\":\"" + article + "\",\"quantity\":" + quantity + ",\"uom\":null},\"reason\":" + (reason == null ? null : "\"" + reason + "\"") + "}";
    }

    private String invoice(String session, String number, LocalDate day, String ht) {
        return JsonPath.read(ok(post(session, "/api/factures", "{\"projectId\":\"" + site + "\",\"supplierPartyId\":\"" + supplier + "\",\"reference\":\"" + number + "\",\"invoiceDate\":\"" + day
                + "\",\"amountHt\":" + ht + ",\"amountTva\":0,\"amountTtc\":" + ht + ",\"lines\":[{\"description\":\"Sable\",\"qty\":1,\"uom\":\"u\",\"unitPrice\":" + ht + "}]}")), "$.id");
    }

    private String bill(String market, String key, String quantity) {
        return JsonPath.read(ok(post(owner, "/api/markets/" + market + "/decomptes", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"key\":\"" + key + "\",\"quantity\":" + quantity + "}]}")), "$.id");
    }

    private HttpResponse<String> issue(String bill, String version, String reason) { return post(owner, "/api/markets/decomptes/" + bill + "/issue", body(Integer.parseInt(version), reason)); }

    private static String body(int version, String reason) { return "{\"version\":" + version + ",\"reason\":" + (reason == null ? null : "\"" + reason + "\"") + "}"; }
}
