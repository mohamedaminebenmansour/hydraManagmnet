package tn.hydra.scenario;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

/** T200 (docs/product/INVENTED-MONTH.md): the faults found by playing one invented month, F1 to F6. One fault, one test. Invented data only. */
class MonthFaultsTest extends WebCompany {

    private final LocalDate day = LocalDate.now(java.time.ZoneId.of("Africa/Tunis"));
    private UUID supplier;
    private String pipe;

    @BeforeEach
    void people() { supplier = party("SUPPLIER", "Fournisseur A"); }

    /** F1: 480 paid on the wrong chantier, reversed, written again. The Excel has one payment; HYDRA counted 960 out and 480 in. */
    @Test
    void aReversedPayment_isNeitherMoneyInNorMoneyOut() {
        UUID wrong = out("480");
        ok(post(gerant, "/api/cash/movements/" + wrong + "/reverse", "{\"reason\":\"Mauvais chantier\"}"));
        out("480");
        String compare = ok(get(gerant, "/api/periods/compare?month=" + month())), review = ok(get(gerant, "/api/periods/review?month=" + month()));
        assertThat(pot(compare, "POT_OUT")).isEqualTo(480);
        assertThat(pot(compare, "POT_IN")).as("the money of the first day only").isEqualTo(500000);
        assertThat(pot(compare, "POT_END")).isEqualTo(499520);
        assertThat(num(review, "$.pots[0].out")).isEqualByComparingTo("480");
        assertThat(num(review, "$.pots[0].in")).isEqualByComparingTo("500000");
    }

    /** F1, the other side: the bank sent the transfer back. Both really moved, and the statement shows both. */
    @Test
    void aTransferTheBankSentBack_staysInTheMonth() {
        UUID sent = out("480");
        ok(post(gerant, "/api/cash/movements/" + sent + "/reverse", "{\"reason\":\"Virement rejeté\"}"));
        statement("VIR EMIS;480,000;;499520,000", "VIR REJETE;;480,000;500000,000");
        UUID back = id("select id from cash_movement where reverses_id = ?", sent);
        assertThat(jdbc.queryForObject("select movement_id from bank_line where id = ?", UUID.class, line("REJETE"))).as("both are at the bank: linked alone").isEqualTo(back);
        String compare = ok(get(gerant, "/api/periods/compare?month=" + month()));
        assertThat(pot(compare, "POT_OUT")).isEqualTo(480);
        assertThat(pot(compare, "POT_IN")).isEqualTo(500480);
    }

    /** F2: the bank paid 480 once. The line went to the operation that was reversed, and the good one stayed « non vue en banque ». */
    @Test
    void aBankLine_goesToTheOperationStillTrue() {
        UUID wrong = out("480");
        ok(post(gerant, "/api/cash/movements/" + wrong + "/reverse", "{\"reason\":\"Mauvais chantier\"}"));
        UUID good = out("480");
        statement("VIR LOCATION;480,000;;499520,000");
        assertThat(jdbc.queryForObject("select movement_id from bank_line where id = ?", UUID.class, line("LOCATION"))).isEqualTo(good);
        assertThat(this.<List<String>>read("/api/bank/unseen?potId=" + bank, "$.items[*].movementId")).doesNotContain(good.toString());
    }

    /** F2: reversed before anything else was written: the line waits for a person, and the live operation is proposed first. */
    @Test
    void aReversedOperation_isNeverLinkedAlone() {
        UUID wrong = out("480");
        ok(post(gerant, "/api/cash/movements/" + wrong + "/reverse", "{\"reason\":\"Mauvais chantier\"}"));
        statement("VIR LOCATION;480,000;;499520,000");
        assertThat(jdbc.queryForObject("select status from bank_line where id = ?", String.class, line("LOCATION"))).isEqualTo("UNMATCHED");
        UUID good = id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, party_id, money_kind, label, status, posted_at, created_by)
                values (?, 'OUT', 480, ?, ?, ?, ?, 'REAL', 'Essai', 'POSTED', now(), ?) returning id
                """, org, day.minusDays(3), bank, site, supplier, gerantId);
        assertThat(this.<List<String>>read("/api/bank/lines/" + line("LOCATION") + "/proposals", "$[*].movementId")).startsWith(good.toString()).contains(wrong.toString());
    }

    /** F3: 11 331,562 typed for the 11 313,562 of the client. */
    @Test
    void moreThanTheClientOwes_isSaidBefore() {
        bordereau();
        UUID client = party("OTHER", "MO-A");
        String market = market(client);
        bill(market, 100, "");
        String left = text(ok(get(gerant, "/api/markets/" + market)), "$.account.left");
        assertThat(receipt(client, new java.math.BigDecimal(left).add(new java.math.BigDecimal("18")).toString())).anySatisfy(l -> assertThat(l).startsWith("WARN Ce client doit").contains("18,000 TND de plus"));
        assertThat(receipt(client, left)).anySatisfy(l -> assertThat(l).startsWith("INFO C'est tout ce que ce client doit")).noneMatch(l -> l.startsWith("WARN"));
        assertThat(receipt(client, "1000")).anySatisfy(l -> assertThat(l).startsWith("INFO Ce client doit")).noneMatch(l -> l.startsWith("WARN"));
        assertThat(receipt(party("OTHER", "MO-B"), "1000")).as("no market with this one").noneMatch(l -> l.contains("client"));
    }

    /** F4: 1 000 ml for a subcontractor: his contract has 500, the site accepted 100. */
    @Test
    void farAboveHisContract_orAboveTheSite_asksAReason() {
        bordereau();
        laid(100);
        String contract = JsonPath.read(ok(post(gerant, "/api/subcontracts", json("{'reference':'CT-1','title':'Pose','projectId':'%s','partyId':'%s','signedOn':'%s','priceBasis':'HT','vatRate':19,'retentionRate':10,'advanceCapRate':0,'supplyRule':'DEDUCT',"
                + "'lines':[{'code':'1','designation':'Pose DN 200','unit':'ML','quantity':500,'unitPrice':25,'articleId':'%s'}]}", site, party("SUB", "ST-1"), day.minusDays(40), pipe))), "$.id");
        String line = text(ok(get(gerant, "/api/subcontracts/" + contract)), "$.lines[0].id");
        String big = attachment(contract, line, 1000);
        HttpResponse<String> asked = post(gerant, "/api/subcontracts/attachments/" + big + "/validate?version=0", "{}");
        refused(asked, 409, "CONTROL_REASON_NEEDED");
        assertThat(asked.body()).contains("cumul de 1 000 ML pour 500 au contrat").contains("1 000 ML pour lui, 100 acceptés sur le chantier");
        ok(delete(gerant, "/api/subcontracts/attachments/" + big + "?version=0"));

        String high = attachment(contract, line, 200);
        assertThat(post(gerant, "/api/subcontracts/attachments/" + high + "/validate?version=0", "{}").body()).contains("200 ML pour lui, 100 acceptés").doesNotContain("au contrat");
        ok(post(gerant, "/api/subcontracts/attachments/" + high + "/validate?version=0", "{\"reason\":\"Mesuré avec le client\"}"));
        assertThat(jdbc.queryForList("select reason from control_pass where org_id = ? and code = 'SUB_ABOVE_SITE'", String.class, org)).containsExactly("Mesuré avec le client");
    }

    /** F4: near the contract and the site, nobody is asked anything more. */
    @Test
    void theRightQuantity_asksNothing() {
        bordereau();
        laid(100);
        String contract = JsonPath.read(ok(post(gerant, "/api/subcontracts", json("{'reference':'CT-1','title':'Pose','projectId':'%s','partyId':'%s','signedOn':'%s','priceBasis':'HT','vatRate':19,'retentionRate':10,'advanceCapRate':0,'supplyRule':'DEDUCT',"
                + "'lines':[{'code':'1','designation':'Pose DN 200','unit':'ML','quantity':500,'unitPrice':25,'articleId':'%s'}]}", site, party("SUB", "ST-1"), day.minusDays(40), pipe))), "$.id");
        ok(post(gerant, "/api/subcontracts/attachments/" + attachment(contract, text(ok(get(gerant, "/api/subcontracts/" + contract)), "$.lines[0].id"), 110) + "/validate?version=0", "{}"));
        ok(bill(market(party("OTHER", "MO-A")), 105, ""));
    }

    /** F5: a décompte of 1 000 ml when the site accepted 100. */
    @Test
    void farAboveTheSite_theBillAsksAReason() {
        bordereau();
        laid(100);
        String market = market(party("OTHER", "MO-A"));
        HttpResponse<String> asked = bill(market, 1000, "");
        refused(asked, 409, "CONTROL_REASON_NEEDED");
        assertThat(asked.body()).contains("1 000 ML au client, 100 acceptés sur le chantier");
        String draft = text(ok(get(gerant, "/api/markets/" + market)), "$.decomptes[0].id");
        ok(post(gerant, "/api/markets/decomptes/" + draft + "/issue", "{\"version\":0,\"reason\":\"Fiches en retard\"}"));
    }

    /** F6: nobody made the store of a new chantier. Two first deliveries at the same second: both enter, in one store. */
    @Test
    void theFirstDelivery_makesTheStoreOfTheChantier() {
        String chief = member("CHEF_CHANTIER", site);
        String item = JsonPath.read(ok(post(gerant, "/api/stock/items", "{\"code\":\"T200\",\"name\":\"Tube DN 200\",\"uom\":\"ML\"}")), "$.id");
        String start = ok(get(chief, "/api/receptions/start?projectId=" + site));
        assertThat(this.<List<String>>of(start, "$.places[*].name")).first().asString().startsWith("Dépôt du chantier");
        List<Integer> codes = Stream.of(1, 2).map(i -> CompletableFuture.supplyAsync(() -> delivery(chief, item, "BL-" + i).statusCode())).toList().stream().map(CompletableFuture::join).toList();
        assertThat(codes).containsOnly(200);
        assertThat(jdbc.queryForList("select name from stock_location where org_id = ? and project_id = ? and type = 'SITE'", String.class, org, site)).containsExactly("Dépôt PRJ-A");
        assertThat(jdbc.queryForObject("select sum(balance_qty)::int from stock_balance where org_id = ?", Integer.class, org)).isEqualTo(20);

        // With two stores a person says which; another chantier and another company get nothing.
        id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt nord', ?) returning id", org, site, gerantId);
        refused(delivery(chief, item, "BL-3"), 400, "LOCATION_REQUIRED");
        refused(delivery(member("CHEF_CHANTIER", otherSite), item, "BL-4"), 404, "PROJECT_NOT_FOUND");
        refused(delivery(stranger(), item, "BL-5"), 404, "PROJECT_NOT_FOUND");
    }

    // ── helpers ─────────────────────────────────────────────────────────────────────────────────────────────────

    private String month() { return day.toString().substring(0, 7); }

    private UUID out(String amount) {
        return id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, party_id, money_kind, label, status, posted_at, created_by)
                values (?, 'OUT', ?::numeric, ?, ?, ?, ?, 'REAL', 'Essai', 'POSTED', now(), ?) returning id
                """, org, amount, day, bank, site, supplier, gerantId);
    }

    private double pot(String page, String kind) { return this.<List<Number>>of(page, "$.lines[?(@.kind == '" + kind + "' && @.refId == '" + bank + "')].hydra").getFirst().doubleValue(); }

    private void statement(String... lines) {
        String when = day.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        StringBuilder b = new StringBuilder("Date;Libellé;Débit;Crédit;Solde\n");
        for (String l : lines) b.append(when).append(';').append(l).append('\n');
        ok(form(gerant, "/api/bank/accounts/" + bank + "/import", null, null, "file", List.of(new Sent("releve.csv", "text/csv", b.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)))));
    }

    private UUID line(String like) { return id("select id from bank_line where org_id = ? and label like ?", org, "%" + like + "%"); }

    private void bordereau() {
        String version = JsonPath.read(ok(post(gerant, "/api/projects/" + site + "/bordereau/hand/add", json("{'versionId':null,'section':['Lot 1'],'reason':'FORGOTTEN','provisional':false,'lines':["
                + "{'articleNo':'101','designation':'Conduite DN 200','unit':'ML','quantity':1000,'unitPrice':100}]}"))), "$.versionId");
        ok(post(gerant, "/api/projects/" + site + "/bordereau/versions/" + version + "/activate", "{}"));
        pipe = this.<List<String>>of(ok(get(gerant, "/api/site-days/start?projectId=" + site + "&day=" + day)), "$.articles[*].key").getFirst();
    }

    private void laid(int quantity) {
        id("insert into site_entry (id, org_id, project_id, kind, source, status, captured_at, author_id, decided_by, decided_at, quantity, uom, article_key, article_label, done_quantity, done_uom) "
                + "values (gen_random_uuid(), ?, ?, 'WORK', 'web', 'ACCEPTED', now(), ?, ?, now(), ?, 'ML', ?, 'Pose', ?, 'ML') returning id", org, site, gerantId, gerantId, quantity, pipe, quantity);
    }

    private String market(UUID client) {
        return JsonPath.read(ok(post(gerant, "/api/markets", json("{'projectId':'%s','partyId':'%s','reference':'M-1','signedOn':'%s','vatRate':19,'retentionRate':10,'retentionBase':'TTC','rsRate':1.5,'vatWithholdingRate':25,'advanceAmount':0,'advanceRecoveryRate':0}",
                site, client, day.minusDays(60)))), "$.id");
    }

    private HttpResponse<String> bill(String market, int quantity, String reason) {
        String draft = JsonPath.read(ok(post(gerant, "/api/markets/" + market + "/decomptes", json("{'periodEnd':'%s','lines':[{'key':'%s','quantity':%s}]}", day, pipe, quantity))), "$.id");
        return post(gerant, "/api/markets/decomptes/" + draft + "/issue", "{\"version\":0,\"reason\":\"" + reason + "\"}");
    }

    private String attachment(String contract, String line, int quantity) {
        return JsonPath.read(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments", json("{'periodEnd':'%s','lines':[{'contractLineId':'%s','quantity':%s}]}", day, line, quantity))), "$.id");
    }

    private List<String> receipt(UUID client, String amount) {
        String said = ok(get(gerant, "/api/cash/operations/check?kind=IN&amount=" + amount + "&toPotId=" + bank + "&partyId=" + client + "&projectId=" + site + "&date=" + day));
        List<java.util.Map<String, String>> lines = JsonPath.read(said, "$.lines");
        return lines.stream().map(l -> l.get("level") + " " + l.get("text")).toList();
    }

    private HttpResponse<String> delivery(String who, String item, String paper) {
        return form(who, "/api/receptions", "delivery", json("{'id':'%s','projectId':'%s','day':'%s','reference':'%s','signer':'US','lines':[{'itemId':'%s','uom':'ML','onPaper':10,'counted':10}]}",
                UUID.randomUUID(), site, day, paper, item), "paper", "image/png", 0);
    }

    private <T> T read(String path, String at) { return JsonPath.read(ok(get(gerant, path)), at); }

    private <T> T of(String body, String at) { return JsonPath.read(body, at); }

    private static String json(String body, Object... args) { return String.format(body, args).replace('\'', '"'); }
}
