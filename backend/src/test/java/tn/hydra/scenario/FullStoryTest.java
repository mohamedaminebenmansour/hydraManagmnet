package tn.hydra.scenario;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.ServerTest;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T125: one chantier from the bordereau to the money of the client, each step by the person of this job, through the real server.
 * Each module has its own tests; this one says that they agree with each other at the end. Fake data only.
 */
class FullStoryTest extends ServerTest {

    private final LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis"));
    private UUID site, bank;
    private String gerant, chefProjet, chefChantier, magasinier, achats, metreur, finance, qualite, bureau;

    @BeforeEach
    void people() {
        UUID boss = company("SOC-A");
        site = project("PRJ-A", boss);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, created_by) values (?, 'IN', 50000, 'TND', ?, ?, 'POSTED', ?) returning id",
                org, today.minusDays(60), bank, boss);
        gerant = signIn(boss);
        chefProjet = member("CHEF_PROJET", site);
        chefChantier = member("CHEF_CHANTIER", site);
        magasinier = member("MAGASIN", site);
        achats = member("ACHAT", site);
        metreur = member("METREUR", site);
        finance = member("FINANCE", site);
        qualite = member("QA", site);
        bureau = member("BUREAU", site);
    }

    @Test
    void oneChantier_eachPersonDoesTheirPart_andEveryPageSaysTheSameMoney() {
        Map<String, String> articles = bordereau();
        String pipe = articles.get("101"), trench = articles.get("102");

        // ── Buying: 500 ordered, 450 received, 450 invoiced ──
        String supplier = add(achats, "/api/parties", "{'name':'Fournisseur A','type':'SUPPLIER'}");
        String tube = add(magasinier, "/api/stock/items", "{'code':'T200','name':'Tube DN 200','uom':'ML'}");
        String depot = add(magasinier, "/api/stock/locations", "{'type':'SITE','projectId':'%s','code':'DEP','name':'Dépôt PRJ-A'}", site);
        String order = add(achats, "/api/purchase-orders", "{'projectId':'%s','supplierPartyId':'%s','orderedAt':'%s','lines':[{'itemId':'%s','qtyOrdered':500,'uom':'ML','unitPrice':40}]}",
                site, supplier, today.minusDays(30), tube);
        refused(post(magasinier, "/api/purchase-orders/" + order + "/confirm", "{}"), 403, "FORBIDDEN");
        ok(post(achats, "/api/purchase-orders/" + order + "/confirm", "{}"));
        approve(order, "PURCHASE_ORDER");
        assertThat(this.<String>read(achats, "/api/purchase-orders/" + order, "$.status")).isEqualTo("CONFIRMED");
        String line = read(achats, "/api/purchase-orders/" + order, "$.lines[0].id");
        assertThat(this.<Object>read(magasinier, "/api/purchase-orders/" + order, "$.lines[0].unitPrice")).as("the store keeper reads no price").isNull();
        for (int quantity : List.of(300, 150)) {
            String delivery = add(magasinier, "/api/bons-livraison", "{'projectId':'%s','bcId':'%s','supplierPartyId':'%s','reference':'BL-%s','locationId':'%s','lines':[{'bcLineId':'%s','itemId':'%s','qtyReceived':%s,'uom':'ML'}]}",
                    site, order, supplier, quantity, depot, line, tube, quantity);
            ok(post(magasinier, "/api/bons-livraison/" + delivery + "/post", "{}"));
        }
        ok(exit(depot, tube, pipe, 250));
        HttpResponse<String> tooMuch = exit(depot, tube, pipe, 900);
        refused(tooMuch, 409, "STOCK_NEGATIVE_BALANCE");
        assertThat(tooMuch.body()).contains("il reste 200, vous demandez 900.");
        assertThat(sum(read(magasinier, "/api/stock/balances?projectId=" + site, "$[*].qty"))).isEqualByComparingTo("200");
        refused(post(magasinier, "/api/factures", json("{'projectId':'%s'}", site)), 403, "FORBIDDEN");
        String invoice = invoice(supplier, order, tube, line, "F-1", 450, 40);
        ok(post(achats, "/api/factures/" + invoice + "/validate", "{}"));
        String wrong = invoice(supplier, order, tube, line, "F-2", 100, 45);
        refused(post(achats, "/api/factures/" + wrong + "/validate", "{}"), 409, "MATCH_REASON_REQUIRED");

        // ── The day on the site, checked by others ──
        work(pipe, trench);
        String test = UUID.randomUUID().toString(), start = ok(get(chefChantier, "/api/site-tests/start?projectId=" + site));
        String pressure = JsonPath.<List<String>>read(start, "$..[?(@.label == 'Pression' || @.name == 'Pression')].id").getFirst();
        ok(form(chefChantier, "/api/site-tests", "test", json("{'id':'%s','projectId':'%s','articleId':'%s','testId':'%s','day':'%s','place':'Regard 4','quantity':240,'conform':true,'values':[],'version':0}",
                test, site, pipe, pressure, today), "files", "image/png", 1));
        ok(post(qualite, "/api/site-tests/" + test + "/accept", "{\"version\":0}"));

        // ── The subcontractor: 200 m3 at 12 = 2 400 HT, 2 856 TTC, 10 % kept ──
        String sub = add(gerant, "/api/parties", "{'name':'ST-1','type':'SUB'}");
        String contract = add(metreur, "/api/subcontracts", "{'reference':'CT-1','title':'Tranchées','projectId':'%s','partyId':'%s','signedOn':'%s','priceBasis':'HT','vatRate':19,'retentionRate':10,'advanceCapRate':0,'supplyRule':'DEDUCT',"
                + "'lines':[{'code':'1','designation':'Tranchée','unit':'M3','quantity':500,'unitPrice':12,'articleId':'%s'}]}", site, sub, today.minusDays(40), trench);
        String contractLine = read(metreur, "/api/subcontracts/" + contract, "$.lines[0].id");
        String done = add(metreur, "/api/subcontracts/" + contract + "/attachments", "{'periodEnd':'%s','lines':[{'contractLineId':'%s','quantity':200}]}", today, contractLine);
        refused(post(metreur, "/api/subcontracts/attachments/" + done + "/validate?version=0", "{}"), 403, "FORBIDDEN");
        ok(post(chefProjet, "/api/subcontracts/attachments/" + done + "/validate?version=0", "{}"));
        assertThat(money(metreur, "/api/subcontracts/" + contract, "$.account.left")).isEqualByComparingTo("2570.4");

        // ── The client: 240 x 100 + 200 x 20 = 28 000 HT ──
        String client = add(gerant, "/api/parties", "{'name':'MO-A','type':'OTHER'}");
        String market = add(chefProjet, "/api/markets", "{'projectId':'%s','partyId':'%s','reference':'M-1','signedOn':'%s','vatRate':19,'retentionRate':10,'retentionBase':'TTC','rsRate':1.5,'vatWithholdingRate':25,'advanceAmount':0,'advanceRecoveryRate':0}",
                site, client, today.minusDays(60));
        String bill = add(metreur, "/api/markets/" + market + "/decomptes", "{'periodEnd':'%s','lines':[{'key':'%s','quantity':240},{'key':'%s','quantity':200}]}", today, pipe, trench);
        refused(post(metreur, "/api/markets/decomptes/" + bill + "/issue", "{\"version\":0}"), 403, "FORBIDDEN");
        ok(post(chefProjet, "/api/markets/decomptes/" + bill + "/issue", "{\"version\":0}"));
        for (String step : List.of("FILED", "ACCEPTED")) ok(post(metreur, "/api/markets/decomptes/" + bill + "/steps", json("{'kind':'%s','day':'%s'}", step, today)));
        assertThat(money(metreur, "/api/markets/" + market, "$.account.left")).isEqualByComparingTo("28158.2");

        // ── The money ──
        String received = moneyIn("28158.2", client);
        ok(post(gerant, "/api/cash/movements/" + received + "/post", "{}"));
        pay("21420", "'partyId':'" + supplier + "','factureId':'" + invoice + "','label':'Facture F-1'");
        pay("2570.4", "'partyId':'" + sub + "','label':'Situation 1','noInvoiceReason':'Document à venir'");

        // ── Every page says the same ──
        assertThat(money(finance, "/api/cash/pots/" + bank + "/balance", "$.balance")).isEqualByComparingTo("54167.8");           // 50 000 + 28 158,2 − 21 420 − 2 570,4
        assertThat(money(metreur, "/api/markets/" + market, "$.account.left")).isZero();
        assertThat(money(metreur, "/api/subcontracts/" + contract, "$.account.left")).isZero();
        assertThat(this.<Integer>read(finance, "/api/payables?projectId=" + site, "$.total")).isZero();
        String board = ok(get(gerant, "/api/cash/insight/dashboard/projects/" + site));
        assertThat(number(board, "$.in")).isEqualByComparingTo("28158.2");
        assertThat(number(board, "$.out")).isEqualByComparingTo("23990.4");
        assertThat(number(board, "$.cost")).isEqualByComparingTo("20400");                                                          // 18 000 + 2 400, HT
        assertThat(number(board, "$.account.margin.amount")).isEqualByComparingTo("7600");
        assertThat(number(board, "$.market")).as("the signed contract, when nobody typed an amount on the chantier").isEqualByComparingTo("116000");
        assertThat(board).doesNotContain("n'est pas rempli");
        assertThat(JsonPath.<List<List<String>>>read(ok(get(gerant, "/api/projects/" + site + "/start")), "$.missing[?(@.code == 'IDENTITY')].names")).as("the card « Dossier de départ » agrees")
                .allSatisfy(names -> assertThat(names).doesNotContain("AMOUNT"));
        assertThat(number(ok(get(finance, "/api/costs/summary?projectId=" + site)), "$.total.cost")).isEqualByComparingTo("20400");
    }

    /** T125: above the limit the author cannot validate it alone. Before, nobody was told, and the money of the client stayed out of the bank. */
    @Test
    void moneyReceived_waitsInTheListOfWhoMayValidateIt() {
        String client = add(gerant, "/api/parties", "{'name':'MO-A','type':'OTHER'}");
        String received = moneyIn("28158.2", client);
        for (String person : List.of(finance, chefProjet, magasinier)) assertThat(waiting(person)).as("the author, and who may not validate").isEmpty();
        assertThat(waiting(gerant)).containsExactly(received);
        assertThat(waiting(member("FINANCE", site))).as("a colleague with the same right").containsExactly(received);
        assertThat(this.<List<String>>read(gerant, "/api/home", "$.lines[?(@.code == 'MONEY_CHECK')].target")).containsExactly(received);
        assertThat(this.<List<Object>>read(finance, "/api/home", "$.lines[?(@.code == 'MONEY_CHECK')]")).isEmpty();
        ok(post(gerant, "/api/cash/movements/" + received + "/post", "{}"));
        assertThat(waiting(gerant)).isEmpty();

        // Under the limit: the finance person validates alone, nobody else is asked. Without that right, the amount does not matter.
        ok(post(finance, "/api/cash/operations", in("500", client, false)));
        assertThat(waiting(gerant)).isEmpty();
        String small = JsonPath.read(ok(post(chefProjet, "/api/cash/operations", in("300", client, false))), "$.id");
        assertThat(waiting(gerant)).containsExactly(small);
        assertThat(waiting(finance)).containsExactly(small);
    }

    // ── steps ───────────────────────────────────────────────────────────────────────────────────────────────────

    private Map<String, String> bordereau() {
        String version = JsonPath.read(ok(post(bureau, "/api/projects/" + site + "/bordereau/hand/add", json("{'versionId':null,'section':['Lot 1'],'reason':'FORGOTTEN','provisional':false,'lines':["
                + "{'articleNo':'101','designation':'Conduite DN 200','unit':'ML','quantity':1000,'unitPrice':100},{'articleNo':'102','designation':'Tranchée','unit':'M3','quantity':800,'unitPrice':20}]}"))), "$.versionId");
        ok(post(bureau, "/api/projects/" + site + "/bordereau/versions/" + version + "/activate", "{}"));
        String start = ok(get(chefChantier, "/api/site-days/start?projectId=" + site + "&day=" + today));
        return Map.of("101", JsonPath.<List<String>>read(start, "$.articles[?(@.label =~ /101.*/)].key").getFirst(),
                "102", JsonPath.<List<String>>read(start, "$.articles[?(@.label =~ /102.*/)].key").getFirst());
    }

    private HttpResponse<String> exit(String depot, String tube, String article, int quantity) {
        return form(chefChantier, "/api/stock/exits", "exit", json("{'id':'%s','kind':'WORK','locationId':'%s','projectId':'%s','day':'%s','lines':[{'itemId':'%s','quantity':%s}],'articleId':'%s','receiver':'Equipe A'}",
                UUID.randomUUID(), depot, site, today, tube, quantity, article), "files", "image/png", 0);
    }

    private String invoice(String supplier, String order, String tube, String line, String number, int quantity, int price) {
        int ht = quantity * price;
        BigDecimal vat = new BigDecimal(ht).multiply(new BigDecimal("0.19")), ttc = vat.add(new BigDecimal(ht));
        return add(achats, "/api/factures", "{'projectId':'%s','supplierPartyId':'%s','bcId':'%s','reference':'%s','invoiceDate':'%s','amountHt':%s,'amountTva':%s,'amountTtc':%s,"
                + "'lines':[{'itemId':'%s','bcLineId':'%s','description':'Tube','qty':%s,'uom':'ML','unitPrice':%s,'lineHt':%s}]}", site, supplier, order, number, today, ht, vat, ttc, tube, line, quantity, price, ht);
    }

    /** 240 ml and 200 m3 on the sheet of the day; the métreur accepts them, the author may not. */
    private void work(String pipe, String trench) {
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        ok(form(chefChantier, "/api/site-days", "sheet", json("{'id':'%s','projectId':'%s','day':'%s','lines':[{'kind':'PEOPLE','name':'Maçon','quantity':4,'hours':8,'articleId':'%s'}],'works':[{'id':'%s','articleId':'%s','quantity':240},{'id':'%s','articleId':'%s','quantity':200}]}",
                UUID.randomUUID(), site, today, pipe, first, pipe, second, trench), "files", "image/png", 1));
        String accept = json("{'work':{'articleKey':'%s','quantity':240,'uom':'ML'}}", pipe);
        refused(post(chefChantier, "/api/field-entries/" + first + "/accept", accept), 403, "FORBIDDEN");
        ok(post(metreur, "/api/field-entries/" + first + "/accept", accept));
        ok(post(metreur, "/api/field-entries/" + second + "/accept", json("{'work':{'articleKey':'%s','quantity':200,'uom':'M3'}}", trench)));
    }

    /** The finance person cannot validate it alone: it stays a draft. */
    private String moneyIn(String amount, String client) {
        refused(post(finance, "/api/cash/operations", in(amount, client, true)), 409, "SELF_POST_LIMIT");
        return JsonPath.read(ok(post(finance, "/api/cash/operations", in(amount, client, false))), "$.id");
    }

    private String in(String amount, String client, boolean send) {
        return json("{'key':'%s','kind':'IN','send':%s,'amount':%s,'date':'%s','toPotId':'%s','projectId':'%s','partyId':'%s','label':'Décompte 1','paymentMode':'VIREMENT'}",
                UUID.randomUUID(), send, amount, today, bank, site, client);
    }

    private void pay(String amount, String more) {
        String id = JsonPath.read(ok(post(finance, "/api/cash/operations", json("{'key':'%s','kind':'OUT','send':true,'amount':%s,'date':'%s','fromPotId':'%s','projectId':'%s','paymentMode':'VIREMENT',",
                UUID.randomUUID(), amount, today, bank, site) + more.replace('\'', '"') + "}")), "$.id");
        approve(id, "CASH_MOVEMENT");
        assertThat(this.<String>read(finance, "/api/cash/movements/" + id, "$.status")).isEqualTo("POSTED");
    }

    /** Each one does the steps of their own list, until nothing waits. */
    private void approve(String subject, String type) {
        for (int turn = 0; turn < 4; turn++) {
            for (String person : List.of(finance, chefProjet, gerant)) {
                String mine = ok(get(person, "/api/my-actions?size=100&type=" + type));
                List<Map<String, Object>> steps = JsonPath.read(mine, "$.items[?(@.subjectId == '" + subject + "')]");
                for (Map<String, Object> s : steps) ok(post(person, "/api/processes/" + s.get("instanceId") + "/steps/" + s.get("stepInstanceId") + "/complete", "{}"));
            }
        }
    }

    private List<String> waiting(String person) { return read(person, "/api/my-actions?type=MONEY_CHECK", "$.items[*].subjectId"); }

    // ── helpers ─────────────────────────────────────────────────────────────────────────────────────────────────

    private String add(String who, String path, String body, Object... args) { return JsonPath.read(ok(post(who, path, json(body, args))), "$.id"); }

    private <T> T read(String who, String path, String at) { return JsonPath.read(ok(get(who, path)), at); }

    private BigDecimal money(String who, String path, String at) { return number(ok(get(who, path)), at); }

    private static BigDecimal number(String body, String at) { return new BigDecimal(JsonPath.read(body, at).toString()); }

    private static BigDecimal sum(List<Number> all) { return all.stream().map(n -> new BigDecimal(n.toString())).reduce(BigDecimal.ZERO, BigDecimal::add); }

    /** JSON written with single quotes. */
    private static String json(String body, Object... args) { return String.format(body, args).replace('\'', '"'); }
}
