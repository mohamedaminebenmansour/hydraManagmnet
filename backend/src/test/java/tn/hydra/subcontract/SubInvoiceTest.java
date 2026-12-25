package tn.hydra.subcontract;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** T155 (docs/modules/subcontract/facture-du-sous-traitant.md): the invoice of a subcontractor joins his attachement, one debt and not two. Invented data only. */
class SubInvoiceTest extends WebCompany {

    private UUID st;
    private String contract;
    private String line;

    @BeforeEach
    void contract() {
        st = party("SUB", "ST-1");
        contract = open("ST-A-1", site, 0);
        line = text(ok(get(gerant, "/api/subcontracts/" + contract)), "$.lines[0].id");
    }

    /** The fault that opened the task, then its correction: 34 000 in his account and 34 000 in « À payer » were the same money. */
    @Test
    void theSameDebt_wasSaidTwice_andIsNowSaidOnce_untilItIsPaid() {
        String situation = work(3400);                                              // 3 400 m3 at 10 = 34 000
        String invoice = invoice("F-1", 34000);
        jdbc.update("update facture set status = 'VALIDATED' where id = ?::uuid", invoice);    // an invoice from before T155: nobody said what it is for
        assertThat(left()).isEqualByComparingTo("34000");
        assertThat(toPay()).isEqualByComparingTo("34000");                          // the double debt
        String board = ok(get(gerant, "/api/subcontracts/" + contract + "/invoices"));
        assertThat(JsonPath.<List<String>>read(board, "$.unsaid[*].id")).containsExactly(invoice);
        assertThat(JsonPath.<Integer>read(board, "$.toReceive")).isEqualTo(1);
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, "/api/home")), "$.lines[?(@.code == 'SUB_INVOICE')].target")).containsExactly(contract);

        String q = ok(get(gerant, "/api/subcontracts/invoices/" + invoice));        // HYDRA proposes, one press answers
        assertThat(JsonPath.<List<String>>read(q, "$.situations[?(@.proposed == true)].id")).containsExactly(situation);
        ok(join(gerant, invoice, situation));
        assertThat(JsonPath.<List<Object>>read(ok(get(gerant, "/api/home")), "$.lines[?(@.code == 'SUB_INVOICE')]")).isEmpty();

        everyPageSays("34000");
        pay(null, 14000);                                                           // from his account, no invoice chosen
        everyPageSays("20000");
        assertThat(num(ok(get(gerant, "/api/factures/" + invoice)), "$.balance.paid")).isEqualByComparingTo("14000");
        pay(invoice, 20000);                                                        // from the invoice
        everyPageSays("0");
        assertThat(costOfSite()).isEqualByComparingTo("28571.429");                 // his work is a cost once, without TVA
    }

    /** ST1 in SQL and in Java: the same account to the millime, with TVA, retention, a deduction refused, a payment waiting and an avenant of time. */
    @Test
    void theAccountInTheDatabase_isTheAccountOfThePage() {
        UUID other = party("SUB", "ST-2");
        String c = ok(post(gerant, "/api/subcontracts", contractBody("ST-B", otherSite, other, 7.5, "HT", "33.333")));
        String id = text(c, "$.id"), l = text(ok(get(gerant, "/api/subcontracts/" + id)), "$.lines[0].id");
        for (String qty : List.of("17.777", "3.333", "101.019")) {
            validate(id, l, qty);
            same(id);
        }
        String m = text(ok(post(gerant, "/api/cash/operations", payment(otherSite, other, null, 1234.567, true))), "$.id");
        same(id);                                                                   // in approval
        approve(m, "CASH_MOVEMENT", gerant);
        same(id);                                                                   // paid
        same(contract);
        for (String s : JsonPath.<List<String>>read(ok(get(gerant, "/api/subcontracts/" + id + "/invoices")), "$.situations[*].id")) {
            String f = invoice(otherSite, other, "F-" + s.substring(0, 4), 1);
            BigDecimal ttc = new BigDecimal(JsonPath.<List<Object>>read(ok(get(gerant, "/api/subcontracts/" + id + "/invoices")), "$.situations[?(@.id == '" + s + "')].amount").get(0).toString());
            jdbc.update("update facture set amount_ttc = ? where id = ?::uuid", ttc, f);
            ok(join(gerant, f, s));
            jdbc.update("update facture set status = 'VALIDATED' where id = ?::uuid", f);
        }
        // Three invoices: together exactly what the account owes, the oldest settled first.
        BigDecimal owed = num(ok(get(gerant, "/api/subcontracts/" + id)), "$.account.left");
        assertThat(num(ok(get(gerant, "/api/payables?projectId=" + otherSite)), "$.totalLeft")).isEqualByComparingTo(owed);
    }

    /** FS6: the retention stays on the account, it is never a late invoice; released, it is due again. FS3: more than the attachement asks a reason. */
    @Test
    void theRetention_staysOnTheAccount_andADifferenceAsksAReason() {
        jdbc.update("update sub_contract set retention_rate = 5 where id = ?::uuid", contract);
        String s1 = work(1000), s2 = work(2000);                                    // 10 000 and 20 000, the retention 500 and 1 000
        String two = invoice("F-2", 31000);                                         // one invoice for the two, 1 000 too much
        String q = ok(join(gerant, two, s1, s2));
        assertThat(num(q, "$.gap")).isEqualByComparingTo("1000");
        assertThat(text(q, "$.points[0].code")).isEqualTo("SUB_INVOICE_GAP");
        HttpResponse<String> no = post(gerant, "/api/factures/" + two + "/validate", "{}");
        assertThat(no.statusCode()).isEqualTo(409);
        assertThat(no.body()).contains("CONTROL_REASON_NEEDED").contains("de plus");
        ok(post(gerant, "/api/factures/" + two + "/validate", "{\"reason\":\"Transport compris\"}"));
        everyPageSays("28500");                                                     // never the 31 000 of the paper: the account decides
        assertThat(pay(two, 28501, 409)).contains("FACTURE_OVERPAID");
        pay(two, 28500);
        everyPageSays("0");
        jdbc.update("update sub_contract set received_on = current_date, retention_release_basis = 'RECEPTION_DEFINITIVE', retention_release_ref = 'PV' where id = ?::uuid", contract);
        everyPageSays("1500");
    }

    /** Less than the attachement: the rest is still to be invoiced. One attachement has one living invoice; cancelled, it is free again. */
    @Test
    void anAttachement_hasOneLivingInvoice_andACancelledOneFreesIt() {
        String s = work(1000);
        String small = validated("F-3", 9950, s);                                   // 50 less, under 1 %: nothing is asked
        assertThat(toPay("INVOICE")).isEqualByComparingTo("9950");
        assertThat(toPay("SUBCONTRACT")).isEqualByComparingTo("50");                // T149: owed, and no paper says it yet
        everyPageSays("10000");
        String again = invoice("F-4", 10000);
        assertThat(join(gerant, again, s).body()).contains("SITUATION_INVOICED").contains("F-3");
        ok(post(gerant, "/api/factures/" + small + "/cancel", "{\"reason\":\"Erreur\"}"));
        assertThat(toPay("INVOICE")).isEqualByComparingTo("0");
        everyPageSays("10000");                                                     // the debt never was on the paper
        ok(join(gerant, again, s));
        ok(post(gerant, "/api/factures/" + again + "/validate", "{}"));
        everyPageSays("10000");
    }

    /** The invoice came first: it owes nothing before the work is validated. */
    @Test
    void anInvoiceBeforeTheAttachement_waits() {
        String f = validated("F-5", 10000);
        assertThat(text(ok(get(gerant, "/api/subcontracts/invoices/" + f)), "$.answer")).isEqualTo("WAITING");
        assertThat(toPay()).isEqualByComparingTo("0");
        String s = work(1000);
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, "/api/home")), "$.lines[?(@.code == 'SUB_INVOICE')].target")).containsExactly(contract);
        ok(join(gerant, f, s));
        everyPageSays("10000");
    }

    /** T55: what was done before HYDRA waits for no invoice; an old invoice may still be joined to it. */
    @Test
    void theStartingPosition_isNotAnInvoiceToReceive() {
        ok(put(gerant, "/api/subcontracts/" + contract + "/opening", "{\"asOf\":\"" + today.minusDays(5) + "\",\"number\":4,\"lines\":[{\"contractLineId\":\"" + line
                + "\",\"quantity\":3000}],\"paid\":20000,\"supplied\":0,\"paidFor\":0,\"note\":null,\"reason\":null,\"version\":null}"));
        assertThat(JsonPath.<Integer>read(ok(get(gerant, "/api/subcontracts/" + contract + "/invoices")), "$.toReceive")).isZero();
        String s = work(1000);
        assertThat(JsonPath.<Integer>read(ok(get(gerant, "/api/subcontracts/" + contract + "/invoices")), "$.toReceive")).isEqualTo(1);
        assertThat(left()).isEqualByComparingTo("20000");
        validated("F-8", 10000, s);
        assertThat(toPay("INVOICE")).isEqualByComparingTo("10000");
        everyPageSays("20000");                                                     // T149: the rest of the starting position is owed too
        String start = JsonPath.<List<String>>read(ok(get(gerant, "/api/subcontracts/" + contract + "/invoices")), "$.situations[?(@.opening == true)].id").get(0);
        validated("F-OLD", 30000, start);
        everyPageSays("20000");                                                     // 40 000 of paper, 20 000 due
    }

    /** FS5: the rent of a machine he sold us is an ordinary invoice; its payment does not pay his work. */
    @Test
    void somethingElse_isAnOrdinaryInvoice_andItsPaymentIsNotHisWork() {
        validated("F-6", 10000, work(1000));
        String rent = invoice("F-7", 700);
        assertThat(post(gerant, "/api/factures/" + rent + "/validate", "{\"reason\":\"Location\"}").body()).contains("SUB_INVOICE_QUESTION");
        ok(put(gerant, "/api/subcontracts/invoices/" + rent, "{\"other\":true}"));
        ok(post(gerant, "/api/factures/" + rent + "/validate", "{\"reason\":\"Location pelle\"}"));
        assertThat(left()).isEqualByComparingTo("10000");
        assertThat(toPay()).isEqualByComparingTo("10700");
        pay(rent, 700);
        everyPageSays("10000");
        assertThat(costOfSite()).isEqualByComparingTo("9103.361");                  // 8 403,361 of work without TVA, and the 700
        assertThat(put(gerant, "/api/subcontracts/invoices/" + rent, "{\"situations\":[]}").body()).contains("SUB_INVOICE_PAID");
    }

    /** FS4, FS7: paid without an invoice: said by default, a reason or a refusal when the company wants it. */
    @Test
    void workWithoutInvoice_isSaidBeforePaying_andTheCompanyChooses() {
        work(1000);
        String check = "/api/cash/operations/check?kind=OUT&amount=4000&fromPotId=" + bank + "&projectId=" + site + "&partyId=" + st;
        assertThat(ok(get(gerant, check))).contains("4 000,000 TND de ce paiement n'ont pas de facture");
        jdbc.update("""
                insert into control_rule (org_id, code, mode, updated_by) values (?, 'SUB_NO_INVOICE', 'REASON', ?)
                on conflict (org_id, code) do update set mode = 'REASON'
                """, org, gerantId);
        assertThat(post(gerant, "/api/cash/operations", payment(site, st, null, 4000, true)).body()).contains("CONTROL_REASON_NEEDED");
        ok(post(gerant, "/api/cash/operations", payment(site, st, null, 4000, true).replace("\"kind\"", "\"controlReason\":\"Tâcheron sans facture\",\"kind\"")));
    }

    /** Money: the same invoice joined and paid by two people at the same moment. */
    @Test
    void twoPeopleAtTheSameMoment_joinOnce_andPayOnce() {
        String s = work(1000), a = invoice("F-8", 10000), b = invoice("F-9", 10000);
        List<Integer> joined = both(() -> join(gerant, a, s), () -> join(gerant, b, s));
        assertThat(joined).containsExactlyInAnyOrder(200, 409);
        String won = jdbc.queryForObject("select facture_id::text from facture_situation where attachment_id = ?::uuid", String.class, s);
        ok(post(gerant, "/api/factures/" + won + "/validate", "{}"));
        List<Integer> paid = both(() -> post(gerant, "/api/cash/operations", payment(site, st, won, 10000, true)),
                () -> post(gerant, "/api/cash/operations", payment(site, st, won, 10000, true)));
        assertThat(paid.stream().filter(x -> x < 300)).hasSize(1);
        everyPageSays("0");
    }

    @Test
    void rights_otherChantier_otherCompany_andTheSubcontractor() {
        String s = work(1000), f = invoice("F-10", 10000);
        String achats = member("ACHAT", site), elsewhere = member("CONDUCTEUR", otherSite), him = member("SOUS_TRAITANT", site);
        ok(join(achats, f, s));
        assertThat(join(elsewhere, f, s).statusCode()).isIn(403, 404);
        assertThat(get(elsewhere, "/api/subcontracts/" + contract + "/invoices").statusCode()).isEqualTo(404);
        assertThat(join(him, f, s).statusCode()).isEqualTo(403);
        assertThat(get(him, "/api/subcontracts/" + contract + "/invoices").statusCode()).isEqualTo(403);
        assertThat(get(him, "/api/subcontracts/invoice-question?projectId=" + site + "&partyId=" + st).statusCode()).isEqualTo(403);
        String stranger = stranger();
        assertThat(get(stranger, "/api/subcontracts/invoices/" + f).statusCode()).isEqualTo(404);
        assertThat(join(stranger, f, s).statusCode()).isEqualTo(404);
        assertThat(get(stranger, "/api/subcontracts/" + contract + "/invoices").statusCode()).isEqualTo(404);
        assertThat(text(ok(get(stranger, "/api/subcontracts/invoice-question?projectId=" + site + "&partyId=" + st)), "$.contractId")).isNull();
        // A situation of another contract is refused.
        String far = open("ST-A-2", otherSite, 0), farLine = text(ok(get(gerant, "/api/subcontracts/" + far)), "$.lines[0].id");
        assertThat(join(gerant, f, validate(far, farLine, "10")).statusCode()).isEqualTo(409);
    }

    // ── what the pages say ───────────────────────────────────────────────────────

    private void everyPageSays(String amount) {
        assertThat(left()).as("compte").isEqualByComparingTo(amount);
        assertThat(toPay()).as("À payer").isEqualByComparingTo(amount);
        BigDecimal owed = num(ok(get(gerant, "/api/parties/list?type=SUB")), "$.totalOwed");
        assertThat(owed).as("Tiers").isEqualByComparingTo(amount);
        assertThat(forecast()).as("Prévision").isEqualByComparingTo(amount);
        assertThat(num(ok(get(gerant, "/api/home")), "$.money.owed")).as("Accueil").isEqualByComparingTo(amount);
    }

    private BigDecimal left() { return num(ok(get(gerant, "/api/subcontracts/" + contract)), "$.account.left"); }

    private BigDecimal toPay(String kind) { return num(ok(get(gerant, "/api/payables?kind=" + kind)), "$.totalLeft"); }

    private BigDecimal toPay() { return num(ok(get(gerant, "/api/payables")), "$.totalLeft"); }

    private BigDecimal forecast() {
        List<Object> out = JsonPath.read(ok(get(gerant, "/api/cash/insight/forecast")), "$.plan.lines[?(@.source == 'FACTURE' || @.source == 'SUBCONTRACT')].out");
        return out.stream().map(x -> new BigDecimal(x.toString())).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal costOfSite() { return jdbc.queryForObject("select coalesce(sum(cost), 0) from cost_part where org_id = ? and project_id = ?", BigDecimal.class, org, site); }

    private void same(String id) {
        BigDecimal page = num(ok(get(gerant, "/api/subcontracts/" + id)), "$.account.left");
        assertThat(jdbc.queryForObject("select hydra_sub_left(?::uuid, null)", BigDecimal.class, id)).isEqualByComparingTo(page);
    }

    // ── acts ─────────────────────────────────────────────────────────────────────

    private String work(int m3) { return validate(contract, line, Integer.toString(m3)); }

    private String validate(String contractId, String lineId, String qty) {
        String a = text(ok(post(gerant, "/api/subcontracts/" + contractId + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\"" + lineId + "\",\"quantity\":" + qty + "}]}")), "$.id");
        int version = jdbc.queryForObject("select version from sub_attachment where id = ?::uuid", Integer.class, a);
        ok(post(gerant, "/api/subcontracts/attachments/" + a + "/validate?version=" + version, "{}"));
        return a;
    }

    private String invoice(String ref, double ttc) { return invoice(site, st, ref, ttc); }

    private String invoice(UUID project, UUID supplier, String ref, double ttc) {
        return text(ok(post(gerant, "/api/factures", "{\"projectId\":\"" + project + "\",\"supplierPartyId\":\"" + supplier + "\",\"reference\":\"" + ref + "\",\"invoiceDate\":\"" + today
                + "\",\"amountHt\":" + ttc + ",\"amountTva\":0,\"amountTtc\":" + ttc + ",\"lines\":[{\"description\":\"Travaux\",\"qty\":1,\"uom\":\"ff\",\"unitPrice\":" + ttc + "}]}")), "$.id");
    }

    private String validated(String ref, double ttc, String... situations) {
        String f = invoice(ref, ttc);
        ok(join(gerant, f, situations));
        ok(post(gerant, "/api/factures/" + f + "/validate", "{}"));
        return f;
    }

    private HttpResponse<String> join(String who, String invoice, String... situations) {
        return put(who, "/api/subcontracts/invoices/" + invoice, "{\"situations\":[" + String.join(",", Stream.of(situations).map(s -> "\"" + s + "\"").toList()) + "]}");
    }

    private void pay(String invoice, double amount) {
        approve(text(ok(post(gerant, "/api/cash/operations", payment(site, st, invoice, amount, true))), "$.id"), "CASH_MOVEMENT", gerant);
    }

    private String pay(String invoice, double amount, int status) {
        HttpResponse<String> r = post(gerant, "/api/cash/operations", payment(site, st, invoice, amount, true));
        assertThat(r.statusCode()).as(r.body()).isEqualTo(status);
        return r.body();
    }

    private String payment(UUID project, UUID who, String invoice, double amount, boolean send) {
        return "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":" + send + ",\"amount\":" + amount + ",\"date\":\"" + today + "\",\"fromPotId\":\"" + bank
                + "\",\"projectId\":\"" + project + "\",\"partyId\":\"" + who + "\",\"label\":\"Situation\",\"paymentMode\":\"VIREMENT\",\"paymentRef\":\"V-" + UUID.randomUUID()
                + "\",\"factureId\":" + (invoice == null ? "null" : "\"" + invoice + "\"") + "}";
    }

    private String open(String ref, UUID project, double retention) { return text(ok(post(gerant, "/api/subcontracts", contractBody(ref, project, st, retention, "TTC", "10"))), "$.id"); }

    private String contractBody(String ref, UUID project, UUID who, double retention, String basis, String price) {
        return "{\"reference\":\"" + ref + "\",\"title\":\"Terrassement\",\"projectId\":\"" + project + "\",\"partyId\":\"" + who + "\",\"signedOn\":\"" + today.minusDays(30)
                + "\",\"priceBasis\":\"" + basis + "\",\"vatRate\":19,\"retentionRate\":" + retention + ",\"advanceCapRate\":10,\"supplyRule\":\"ASK\",\"note\":null,"
                + "\"lines\":[{\"code\":\"1\",\"designation\":\"Tranchée\",\"unit\":\"m³\",\"quantity\":5000,\"unitPrice\":" + price + "}],\"version\":null}";
    }

    private static List<Integer> both(java.util.function.Supplier<HttpResponse<String>> a, java.util.function.Supplier<HttpResponse<String>> b) {
        CompletableFuture<Integer> x = CompletableFuture.supplyAsync(() -> a.get().statusCode()), y = CompletableFuture.supplyAsync(() -> b.get().statusCode());
        return List.of(x.join(), y.join());
    }
}
