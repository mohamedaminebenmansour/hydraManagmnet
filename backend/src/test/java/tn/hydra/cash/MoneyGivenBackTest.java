package tn.hydra.cash;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T295 (docs/modules/cash/argent-rendu.md, D357): money given back is counted once, on every page that says what is left. Invented data only. */
class MoneyGivenBackTest extends WebCompany {

    private UUID st;
    private String contract;
    private String line;
    private UUID client;
    private String market;

    // ── the subcontractor ────────────────────────────────────────────

    @Test
    void anAdvanceGivenBackByTheSubcontractor_isNoLongerPaid_onEveryPage() {
        contract("");
        pay(st, 3000, null, null);
        assertThat(num(read(), "$.account.left")).isEqualByComparingTo("-3000");
        assertThat(check("IN", st, 3000, null)).contains("Argent rendu par ce sous-traitant");
        String back = receive(st, 3000, null);
        theSubcontractorIsOwed("0");
        assertThat(num(read(), "$.account.paid")).isEqualByComparingTo("0");
        assertThat(text(read(), "$.account.state")).isEqualTo("UP_TO_DATE");
        assertThat(JsonPath.<List<String>>read(read(), "$.payments[*].state")).containsExactly("PAID", "GIVEN_BACK");
        assertThat(JsonPath.<List<Object>>read(read(), "$.payments[?(@.state == 'GIVEN_BACK')].amount").getFirst().toString()).startsWith("-3000");

        work(1000);                                                                 // 10 000, 5 % kept
        theSubcontractorIsOwed("9500");
        reverse(back);                                                              // the bank refused it: as if he gave nothing back
        theSubcontractorIsOwed("6500");
    }

    /** AR3: the advance that his work repays little by little. Given back, nothing stays open and nothing is added to what we owe. */
    @Test
    void anAdvanceRepaidByShare_givenBack_isClosedOnce() {
        contract(",\"advanceWay\":\"SHARE\",\"advanceShare\":10");
        pay(st, 6000, "ADVANCE", null);
        work(1000);                                                                 // 10 000 − 500 kept − 1 000 repaid
        theSubcontractorIsOwed("8500");
        assertThat(num(read(), "$.account.advanceOpen")).isEqualByComparingTo("5000");
        assertThat(check("IN", st, 5000, null)).contains("choisissez « Avance »");
        assertThat(check("IN", st, 5000, "ADVANCE")).contains("Il rend son avance");
        receive(st, 5000, "ADVANCE");
        theSubcontractorIsOwed("8500");
        assertThat(num(read(), "$.account.advanceOpen")).isEqualByComparingTo("0");
        work(1000);
        theSubcontractorIsOwed("18000");                                            // nothing more to repay
    }

    @Test
    void aLoanOrAGuarantee_isNotMoneyGivenBack() {
        contract("");
        pay(st, 3000, null, null);
        receive(st, 1000, "CAUTION");
        receive(st, 500, "LOAN");
        theSubcontractorIsOwed("-3000");
    }

    // ── the client ───────────────────────────────────────────────────

    @Test
    void whatWeGiveBackToTheClient_isNoLongerReceived_andIsNotACost() {
        market();
        bill(100);                                                                  // 1 000
        receive(client, 1500, null);
        theClientOwes("-500", "0");
        assertThat(check("OUT", client, 500, null)).contains("Argent rendu à ce client").contains("500,000 TND de trop");
        String back = pay(client, 500, null, null);
        theClientOwes("0", "0");
        assertThat(num(page(), "$.account.received")).isEqualByComparingTo("1000");
        assertThat(num(page(), "$.life.unplaced")).isEqualByComparingTo("0");
        assertThat(JsonPath.<List<String>>read(page(), "$.receipts[*].state")).containsExactly("COUNTED", "GIVEN_BACK");
        assertThat(cost(back)).as("not a cost of the chantier").isZero();

        bill(50);                                                                   // 500 more
        theClientOwes("500", "500");
        reverse(back);
        theClientOwes("0", "0");
    }

    /** AR4: more given back than he had paid too much: the last receipt pays less, and the bill is open again. */
    @Test
    void givingBackMoreThanTheSurplus_opensTheBillAgain() {
        market();
        bill(100);
        receive(client, 1000, null);
        assertThat(check("OUT", client, 200, null)).contains("il vous devra 200,000 TND").contains("WARN");
        pay(client, 200, null, null);
        theClientOwes("200", "200");
    }

    @Test
    void aFeePaidToTheClient_staysACost() {
        market();
        bill(100);
        assertThat(check("OUT", client, 80, null, "DIVERS")).doesNotContain("Argent rendu");
        String fee = pay(client, 80, null, "DIVERS");
        theClientOwes("1000", "1000");
        assertThat(cost(fee)).isEqualTo(1);
    }

    @Test
    void anotherCompanySeesNothingOfIt() {
        contract("");
        pay(st, 3000, null, null);
        receive(st, 3000, null);
        assertThat(get(stranger(), "/api/subcontracts/" + contract).statusCode()).isEqualTo(404);
    }

    // ── the box of a chantier, no chantier said (T358) ───────────────

    /** The box says the chantier. The form, the contract, what is left to pay and the cost give one answer. */
    @Test
    void fromTheBoxOfTheChantier_withoutSayingTheChantier_everyPageSaysTheSame() {
        contract("");
        UUID box = box();
        work(1000);                                                                 // 10 000, 5 % kept
        assertThat(ok(get(gerant, "/api/cash/operations/check?kind=OUT&amount=3000&fromPotId=" + box + "&partyId=" + st))).contains("9 500,000").contains("6 500,000");
        String paid = boxOperation("OUT", 3000, ",\"fromPotId\":\"" + box + "\",\"paymentMode\":\"ESPECE\"");
        approve(paid, "CASH_MOVEMENT", gerant);
        theSubcontractorIsOwed("6500");
        theChantierCosts("8403.361", "2521.008", paid);
        assertThat(ok(get(gerant, "/api/cash/operations/check?kind=IN&amount=1000&toPotId=" + box + "&partyId=" + st))).contains("7 500,000");
        String back = boxOperation("IN", 1000, ",\"toPotId\":\"" + box + "\"");
        theSubcontractorIsOwed("7500");
        assertThat(JsonPath.<List<String>>read(read(), "$.payments[*].state")).containsExactly("PAID", "GIVEN_BACK");
        theChantierCosts("8403.361", "1680.672", back);
    }

    /** A receipt first written on the bank, then moved to the box of the chantier: the box says the chantier here too. */
    @Test
    void aDraftMovedToTheBoxOfTheChantier_isOnTheAccountOfTheContract() {
        contract("");
        UUID box = box();
        pay(st, 3000, null, null);
        String fields = "\"movementType\":\"IN\",\"amount\":1000,\"movementDate\":\"" + today + "\",\"partyId\":\"" + st + "\",\"label\":\"Argent\",\"toPotId\":\"";
        String draft = text(ok(post(gerant, "/api/cash/movements", "{" + fields + bank + "\"}")), "$.id");
        ok(put(gerant, "/api/cash/movements/" + draft, "{" + fields + box + "\"}"));
        ok(post(gerant, "/api/cash/movements/" + draft + "/post", "{}"));
        theSubcontractorIsOwed("-2000");
        assertThat(JsonPath.<List<String>>read(read(), "$.payments[*].state")).containsExactly("PAID", "GIVEN_BACK");
    }

    private UUID box() {
        UUID box = id("insert into cash_pot (org_id, type, name, project_id) values (?, 'PROJECT', 'Caisse A', ?) returning id", org, site);
        id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, project_id, status, money_kind, created_by) values (?, 'IN', 20000, 'TND', current_date, ?, ?, 'POSTED', 'INTERNAL', ?) returning id",
                org, box, site, gerantId);
        return box;
    }

    private String boxOperation(String way, int amount, String more) {
        return text(ok(post(gerant, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"" + way + "\",\"send\":true,\"amount\":" + amount + ",\"date\":\"" + today
                + "\",\"partyId\":\"" + st + "\",\"label\":\"Argent\"" + more + "}")), "$.id");
    }

    /** The work without its tax is the cost, once: the money is a part of it, never a second cost. */
    private void theChantierCosts(String cost, String paid, String movement) {
        assertThat(cost(movement)).as("pas un second coût").isZero();
        assertThat(jdbc.queryForObject("select round(sum(cost), 3) from cost_part where org_id = ? and project_id = ?", BigDecimal.class, org, site)).as("coût").isEqualByComparingTo(cost);
        assertThat(jdbc.queryForObject("select round(sum(paid), 3) from cost_part where org_id = ? and project_id = ?", BigDecimal.class, org, site)).as("payé").isEqualByComparingTo(paid);
    }

    // ── helpers ──────────────────────────────────────────────────────

    private void theSubcontractorIsOwed(String left) {
        String owed = new BigDecimal(left).max(BigDecimal.ZERO).toPlainString();
        assertThat(num(read(), "$.account.left")).as("compte").isEqualByComparingTo(left);
        assertThat(jdbc.queryForObject("select hydra_sub_left(?::uuid, null)", BigDecimal.class, contract)).as("base").isEqualByComparingTo(left);
        assertThat(num(ok(get(gerant, "/api/subcontracts")), "$.rows[0].left")).as("liste").isEqualByComparingTo(left);
        assertThat(num(ok(get(gerant, "/api/payables")), "$.totalLeft")).as("À payer").isEqualByComparingTo(owed);
        assertThat(num(ok(get(gerant, "/api/home")), "$.money.owed")).as("Accueil").isEqualByComparingTo(owed);
    }

    private void theClientOwes(String left, String bills) {
        assertThat(num(page(), "$.account.left")).as("compte").isEqualByComparingTo(left);
        assertThat(num(ok(get(gerant, "/api/markets")), "$.rows[0].left")).as("liste").isEqualByComparingTo(left);
        BigDecimal open = JsonPath.<List<Object>>read(page(), "$.life.bills[*].left").stream().map(v -> new BigDecimal(v.toString())).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(open).as("décomptes").isEqualByComparingTo(bills);
    }

    private int cost(String movement) { return jdbc.queryForObject("select count(*) from cost_document where id = ?::uuid", Integer.class, movement); }

    private String read() { return ok(get(gerant, "/api/subcontracts/" + contract)); }

    private String page() { return ok(get(gerant, "/api/markets/" + market)); }

    private String pay(UUID to, int amount, String kind, String nature) {
        String m = operation("OUT", to, amount, kind, ",\"fromPotId\":\"" + bank + "\",\"nature\":" + quoted(nature) + ",\"paymentMode\":\"VIREMENT\",\"paymentRef\":\"V-" + UUID.randomUUID() + "\"");
        approve(m, "CASH_MOVEMENT", gerant);
        return m;
    }

    private String receive(UUID from, int amount, String kind) { return operation("IN", from, amount, kind, ",\"toPotId\":\"" + bank + "\""); }

    private String operation(String way, UUID who, int amount, String kind, String more) {
        return text(ok(post(gerant, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"" + way + "\",\"send\":true,\"amount\":" + amount + ",\"date\":\"" + today
                + "\",\"projectId\":\"" + site + "\",\"partyId\":\"" + who + "\",\"label\":\"Argent\",\"moneyKind\":" + quoted(kind) + more + "}")), "$.id");
    }

    private void reverse(String movement) { ok(post(gerant, "/api/cash/movements/" + movement + "/reverse", "{\"reason\":\"Refusé par la banque\"}")); }

    private String check(String way, UUID who, int amount, String kind, String... nature) {
        return ok(get(gerant, "/api/cash/operations/check?kind=" + way + "&amount=" + amount + ("IN".equals(way) ? "&toPotId=" : "&fromPotId=") + bank + "&projectId=" + site + "&partyId=" + who
                + (kind == null ? "" : "&moneyKind=" + kind) + (nature.length == 0 ? "" : "&nature=" + nature[0])));
    }

    private static String quoted(String v) { return v == null ? "null" : "\"" + v + "\""; }

    private void contract(String more) {
        st = party("SUB", "ST-1");
        contract = text(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"ST-A-1\",\"title\":\"Pose\",\"projectId\":\"" + site + "\",\"partyId\":\"" + st + "\",\"signedOn\":\""
                + today.minusDays(90) + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":5,\"advanceCapRate\":10,\"supplyRule\":\"ASK\",\"note\":null,"
                + "\"lines\":[{\"code\":\"1\",\"designation\":\"Pose\",\"unit\":\"ml\",\"quantity\":10000,\"unitPrice\":10}],\"version\":null" + more + "}")), "$.id");
        line = text(read(), "$.lines[0].id");
    }

    private void work(int quantity) {
        String a = text(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\"" + line + "\",\"quantity\":" + quantity
                + "}],\"note\":null}")), "$.id");
        int version = jdbc.queryForObject("select version from sub_attachment where id = ?::uuid", Integer.class, a);
        ok(post(gerant, "/api/subcontracts/attachments/" + a + "/validate?version=" + version, "{}"));
    }

    private UUID pipe;

    /** 2 000 ml at 10, no tax, no retention. */
    private void market() {
        UUID version = id("insert into bordereau_version (org_id, project_id, version_no, label, status, created_by) values (?, ?, 1, 'V1', 'ACTIVE', ?) returning id", org, site, gerantId);
        pipe = id("insert into project_article (org_id, project_id) values (?, ?) returning id", org, site);
        jdbc.update("insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit_raw, unit, quantity, unit_price, article_id) values (?, ?, array['L'], '101', 1, 'Tuyau', 'ML', 'ML', 2000, 10, ?)",
                org, version, pipe);
        client = party("OTHER", "MO-A");
        market = id("insert into mkt_market (org_id, project_id, party_id, reference, vat_rate, retention_rate, retention_base, rs_rate, vat_withholding_rate, advance_amount, advance_recovery_rate, created_by) values (?, ?, ?, 'M-1', 0, 0, 'TTC', 0, 0, 0, 0, ?) returning id",
                org, site, client, gerantId).toString();
    }

    private void bill(int quantity) {
        String d = text(ok(post(gerant, "/api/markets/" + market + "/decomptes", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"key\":\"" + pipe + "\",\"quantity\":" + quantity + "}]}")), "$.id");
        ok(post(gerant, "/api/markets/decomptes/" + d + "/issue", "{\"version\":0,\"reason\":\"Mesuré avec le client\"}"));
    }
}
