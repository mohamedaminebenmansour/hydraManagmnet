package tn.hydra.subcontract;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T167 (docs/modules/subcontract/avance-reprise.md): the advance repaid at once, by a share of each situation or by a fixed amount. Invented data only. */
class AdvanceRepaidTest extends WebCompany {

    private UUID st;
    private String contract;
    private String line;

    /** 100 000 TTC, 5 % kept, an advance of 10 % at most: the example of argent-du-sous-traitant.md §2. */
    @BeforeEach
    void contract() {
        st = party("SUB", "ST-1");
        contract = create(site, st, "ST-A-1", "");
        line = text(read(), "$.lines[0].id");
    }

    @Test
    void theExampleOfTheDocument_7800AtOnce_13800ByShare_onEveryPage() {
        pay(10000, true, 20);
        work(4000, 10);                                                              // 40 000
        jdbc.update("""
                insert into sub_attachment (org_id, contract_id, number, period_end, created_by) values (?, ?::uuid, 99, current_date, ?)
                """, org, contract, gerantId);                                      // a draft does not count
        deduct(3000, 1800, 400);
        pay(15000, false, 5);
        everyPageSays("7800");
        assertThat(num(read(), "$.account.due")).isEqualByComparingTo("32800");

        ok(way("SHARE", "10", null, "Écrit dans le contrat"));
        everyPageSays("13800");
        assertThat(num(read(), "$.account.advanceOpen")).isEqualByComparingTo("6000");
        assertThat(num(read(), "$.account.advanceGiven")).isEqualByComparingTo("10000");
        assertThat(read()).contains("Avance encore ouverte").contains("reprise 10 % de chaque situation");
        String page = advance();
        assertThat(num(page, "$.steps[0].proposed")).isEqualByComparingTo("4000");
        assertThat(num(page, "$.open")).isEqualByComparingTo("6000");

        ok(way("FIXED", null, "2500", "Accord du 3"));
        everyPageSays("15300");
        ok(way("ONCE", null, null, "Retour à la règle de départ"));
        everyPageSays("7800");
    }

    /** AV2, AV3, AV4: each situation repays its part, a person changes one with a reason, and at the end nothing stays open. */
    @Test
    void situationAfterSituation_untilNothingIsOpen() {
        jdbc.update("update sub_contract set retention_rate = 0 where id = ?::uuid", contract);
        ok(way("SHARE", "20", null, null));
        String s1 = work(1000, 30);                                                 // 10 000, before the advance: repays nothing
        pay(10000, false, 29);
        pay(10000, true, 25);
        everyPageSays("0");
        assertThat(text(read(), "$.account.state")).isEqualTo("ADVANCE");
        String s2 = work(2000, 20);                                                 // 20 000: repays 4 000
        assertThat(num(advance(), "$.steps[0].taken")).isEqualByComparingTo("0");
        assertThat(num(advance(), "$.steps[1].taken")).isEqualByComparingTo("4000");
        everyPageSays("16000");

        assertThat(say(gerant, s2, "1000", null).statusCode()).as("a reason is needed").isEqualTo(400);
        assertThat(say(gerant, s2, "10001", "Trop").body()).contains("SUB_ADVANCE_TOO_MUCH");
        ok(say(gerant, s2, "1000", "Accord avec le sous-traitant"));
        everyPageSays("19000");
        assertThat(num(advance(), "$.steps[1].proposed")).isEqualByComparingTo("4000");
        assertThat(text(advance(), "$.steps[1].reason")).isEqualTo("Accord avec le sous-traitant");
        ok(say(gerant, s2, null, null));
        everyPageSays("16000");
        assertThat(say(gerant, s1, "1", "Rien").body()).contains("SUB_ADVANCE_TOO_MUCH");

        pay(16000, false, 15);
        work(6800, 10);                                                             // 98 000 done of 100 000: 2 000 of work left, only 2 000 may stay open
        assertThat(num(advance(), "$.open")).isEqualByComparingTo("0");             // 20 % of 68 000 is more than the 6 000 left
        everyPageSays("62000");
        pay(62000, false, 5);
        work(200, 1);
        everyPageSays("2000");
        pay(2000, false, 0);
        everyPageSays("0");
        assertThat(num(read(), "$.account.paid")).as("paid in all = the contract").isEqualByComparingTo("100000");
    }

    /** AV4: a small share never lets the company pay more than the contract. */
    @Test
    void atTheEndOfTheWork_whatIsStillOpenComesBack() {
        ok(way("SHARE", "1", null, null));
        pay(10000, true, 25);
        work(10000, 5);
        assertThat(num(advance(), "$.open")).isEqualByComparingTo("0");
        assertThat(num(advance(), "$.atEnd")).isEqualByComparingTo("9000");
        everyPageSays("85000");                                                     // 100 000 − 5 000 kept − 10 000
    }

    /** AV7: too large is said in red before it leaves; a payment that is not marked « Avance » is as before. */
    @Test
    void anAdvanceLargerThanTheWorkLeft_isSaidBeforeItIsPaid() {
        ok(way("SHARE", "10", null, null));
        work(9500, 5);
        pay(90250, false, 4);
        String red = check(6000, true);
        assertThat(JsonPath.<List<String>>read(red, "$.lines[?(@.level == 'DANGER')].text").getFirst()).contains("Avance trop grande").contains("5 000,000");
        assertThat(check(4000, true)).contains("Avance encore ouverte après ce paiement : 4 000,000").doesNotContain("DANGER");
        assertThat(check(4000, false)).contains("Rien n'est dû").doesNotContain("DANGER");
    }

    /** AV6: his advance is followed on his contract, once. */
    @Test
    void hisAdvance_isNotInTheAdvancesOfPeople() {
        pay(10000, true, 60);
        assertThat(num(ok(get(gerant, "/api/cash/advances")), "$.openTotal")).isEqualByComparingTo("0");
        assertThat(ok(get(gerant, "/api/cash/insight/accounts"))).doesNotContain("\"ADVANCE\"");
    }

    /** T365, AV8: what must still come back is one figure, on the page of the chantier and on the page of the contract. */
    @Test
    void thePageOfTheChantier_saysTheAdvanceOfTheContract() {
        ok(way("SHARE", "10", null, null));
        pay(10000, true, 20);
        chantierSays("10000");
        work(4000, 10);                                                             // 40 000: repays 4 000
        chantierSays("6000");
        assertThat(num(read(), "$.account.advanceOpen")).isEqualByComparingTo("6000");
        ok(way("ONCE", null, null, "Tout de suite"));                               // 38 000 due, 10 000 given: all is repaid
        chantierSays("0");
        pay(30000, false, 5);                                                       // 2 000 more than what is due
        assertThat(num(read(), "$.account.left")).isEqualByComparingTo("-2000");
        assertThat(num(read(), "$.account.advancePaid")).isEqualByComparingTo("2000");
        chantierSays("2000");
        assertThat(num(ok(get(gerant, "/api/cash/insight/dashboard/projects/" + otherSite)), "$.advanced")).as("another chantier").isEqualByComparingTo("0");
    }

    /** T439: what is taken back from him is a cost below zero; « Coûts par lot » says a share, never more than 100 %. */
    @Test
    void theShareOfTheCost_staysUnderHundred_withMoneyTakenBack() {
        UUID v = UUID.fromString(jdbc.queryForObject("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'V1', 'ACTIVE') returning id::text", String.class, org, site));
        jdbc.update("insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit, quantity, unit_price) values (?, ?, array['Lot 1'], '1', 1, 'Pose', 'ML', 1000, 10)", org, v);
        jdbc.update("update sub_contract_line set article_id = (select article_id from bordereau_line where version_id = ?) where contract_id = ?::uuid", v, contract);
        work(4000, 10);                                                             // 40 000 with the tax: 33 613,445 on the article
        jdbc.update("insert into sub_charge (org_id, contract_id, source, unit_price, decision, decided_by, created_by, lent_ref, lent_day, lent_name) values (?, ?::uuid, 'LATE', 30000, 'DEDUCT', ?, ?, ?::uuid, current_date, 'Retard')", org, contract, gerantId, gerantId, contract);
        String page = ok(get(gerant, "/api/costs/summary?projectId=" + site));
        assertThat(num(page, "$.total.cost")).isEqualByComparingTo("3613.445");
        assertThat(num(page, "$.articlePercent")).as("33 613,445 of 63 613,445 written, and not 930 %").isEqualByComparingTo("53");
        assertThat(num(page, "$.assignedPercent")).isEqualByComparingTo("100");
    }

    /** T55 stays true: 0 changes nothing, and an advance of before HYDRA is repaid by the situations that follow. */
    @Test
    void theStartingPosition_keepsItsAdvance() {
        ok(way("SHARE", "10", null, null));
        ok(put(gerant, opening(), start("30000", "null")));
        everyPageSays("8000");                                                      // 40 000 − 2 000 − 30 000
        int version = JsonPath.<Integer>read(read(), "$.opening.version");
        String more = start("30000", "9000").replace("\"version\":null", "\"version\":" + version);
        assertThat(num(ok(post(gerant, opening() + "/preview", more)), "$.account.left")).isEqualByComparingTo("17000");
        assertThat(put(gerant, opening(), start("5000", "9000").replace("\"version\":null", "\"version\":" + version)).statusCode()).isEqualTo(400);
        ok(put(gerant, opening(), more));
        everyPageSays("17000");
        work(1000, 0);                                                              // 10 000 − 500 − 1 000 repaid
        everyPageSays("25500");
        assertThat(num(advance(), "$.open")).isEqualByComparingTo("8000");
    }

    /** Said at the creation; after the signature or the first situation, only with a reason; two people at once: one wins. */
    @Test
    void theContractSaysIt_andAChangeNeedsAReason() {
        String c = create(otherSite, party("SUB", "ST-2"), "ST-B", ",\"advanceWay\":\"SHARE\",\"advanceShare\":12.5");
        assertThat(num(ok(get(gerant, "/api/subcontracts/" + c + "/advance")), "$.way.share")).isEqualByComparingTo("12.5");
        assertThat(way("SHARE", "0", null, null).statusCode()).isEqualTo(400);
        assertThat(way("SHARE", "101", null, null).statusCode()).isEqualTo(400);
        assertThat(way("FIXED", null, null, null).statusCode()).isEqualTo(400);
        ok(way("SHARE", "10", null, null));
        work(100, 1);
        assertThat(way("SHARE", "20", null, null).body()).contains("REASON_REQUIRED");
        assertThat(put(gerant, "/api/subcontracts/" + contract + "/advance", "{\"way\":\"ONCE\",\"reason\":\"Accord\",\"version\":0}").statusCode()).isEqualTo(409);
        ok(way("SHARE", "20", null, "Accord du 5"));
        assertThat(jdbc.queryForObject("select count(*) from change_log where row_id = ? and table_name = 'sub_contract'", Integer.class, contract)).isGreaterThan(1);
    }

    @Test
    void rights_otherChantier_otherCompany() {
        String s = work(100, 1), achats = member("ACHAT", site), elsewhere = member("CONDUCTEUR", otherSite), him = member("SOUS_TRAITANT", site), other = stranger();
        String url = "/api/subcontracts/" + contract + "/advance", body = "{\"way\":\"ONCE\",\"reason\":\"Essai\",\"version\":0}";
        assertThat(put(achats, url, body).statusCode()).isEqualTo(403);
        assertThat(get(him, url).statusCode()).isEqualTo(403);
        assertThat(say(him, s, "1", "Essai").statusCode()).isEqualTo(403);
        assertThat(get(elsewhere, url).statusCode()).isEqualTo(404);
        assertThat(get(other, url).statusCode()).isEqualTo(404);
        assertThat(put(other, url, body).statusCode()).isEqualTo(404);
        assertThat(say(other, s, "1", "Essai").statusCode()).isEqualTo(404);
    }

    // ── helpers ──────────────────────────────────────────────────────

    private void everyPageSays(String amount) {
        assertThat(num(read(), "$.account.left")).as("compte").isEqualByComparingTo(amount);
        assertThat(jdbc.queryForObject("select hydra_sub_left(?::uuid, null)", BigDecimal.class, contract)).as("base").isEqualByComparingTo(amount);
        assertThat(num(ok(get(gerant, "/api/payables")), "$.totalLeft")).as("À payer").isEqualByComparingTo(amount);
        assertThat(num(ok(get(gerant, "/api/parties/list?type=SUB")), "$.totalOwed")).as("Tiers").isEqualByComparingTo(amount);
        assertThat(num(ok(get(gerant, "/api/home")), "$.money.owed")).as("Accueil").isEqualByComparingTo(amount);
        assertThat(num(ok(get(gerant, "/api/subcontracts")), "$.rows[0].left")).as("liste").isEqualByComparingTo(amount);
    }

    private void chantierSays(String amount) {
        assertThat(num(ok(get(gerant, "/api/cash/insight/dashboard/projects/" + site)), "$.advanced")).as("page du chantier").isEqualByComparingTo(amount);
    }

    private String read() { return ok(get(gerant, "/api/subcontracts/" + contract)); }

    private String advance() { return ok(get(gerant, "/api/subcontracts/" + contract + "/advance")); }

    private String opening() { return "/api/subcontracts/" + contract + "/opening"; }

    private String start(String paid, String advance) {
        return "{\"asOf\":\"" + today.minusDays(10) + "\",\"number\":3,\"lines\":[{\"contractLineId\":\"" + line + "\",\"quantity\":4000}],\"paid\":" + paid
                + ",\"supplied\":0,\"paidFor\":0,\"advance\":" + advance + ",\"note\":null,\"reason\":null,\"version\":null}";
    }

    private HttpResponse<String> way(String way, String share, String fixed, String reason) {
        int version = jdbc.queryForObject("select version from sub_contract where id = ?::uuid", Integer.class, contract);
        return put(gerant, "/api/subcontracts/" + contract + "/advance", "{\"way\":\"" + way + "\",\"share\":" + share + ",\"fixed\":" + fixed + ",\"reason\":"
                + (reason == null ? "null" : "\"" + reason + "\"") + ",\"version\":" + version + "}");
    }

    private HttpResponse<String> say(String who, String attachment, String amount, String reason) {
        return put(who, "/api/subcontracts/attachments/" + attachment + "/advance", "{\"amount\":" + amount + ",\"reason\":" + (reason == null ? "null" : "\"" + reason + "\"") + "}");
    }

    private String work(int quantity, int daysAgo) {
        String a = text(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + today.minusDays(daysAgo) + "\",\"lines\":[{\"contractLineId\":\""
                + line + "\",\"quantity\":" + quantity + "}],\"note\":null}")), "$.id");
        int version = jdbc.queryForObject("select version from sub_attachment where id = ?::uuid", Integer.class, a);
        ok(post(gerant, "/api/subcontracts/attachments/" + a + "/validate?version=" + version, "{}"));
        return a;
    }

    private void pay(int amount, boolean advance, int daysAgo) {
        String m = text(ok(post(gerant, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":" + amount + ",\"date\":\""
                + today.minusDays(daysAgo) + "\",\"fromPotId\":\"" + bank + "\",\"projectId\":\"" + site + "\",\"partyId\":\"" + st + "\",\"label\":\"Paiement\",\"moneyKind\":"
                + (advance ? "\"ADVANCE\"" : "null") + ",\"paymentMode\":\"VIREMENT\",\"paymentRef\":\"V-" + UUID.randomUUID() + "\"}")), "$.id");
        approve(m, "CASH_MOVEMENT", gerant);
    }

    private String check(int amount, boolean advance) {
        return ok(get(gerant, "/api/cash/operations/check?kind=OUT&amount=" + amount + "&fromPotId=" + bank + "&projectId=" + site + "&partyId=" + st
                + (advance ? "&moneyKind=ADVANCE" : "")));
    }

    /** Three deductions, as three payments made in his place. */
    private void deduct(int... amounts) {
        for (int a : amounts) {
            UUID m = jdbc.queryForObject("""
                    insert into cash_movement (org_id, movement_type, from_pot_id, project_id, party_id, for_party_id, amount, movement_date, status, label, created_by, posted_at, money_kind)
                    values (?, 'OUT', ?, ?, ?, ?, ?, current_date, 'POSTED', 'Pour lui', ?, now(), 'REAL') returning id
                    """, UUID.class, org, UUID.fromString(bank.toString()), site, party("SUPPLIER", "FRN-" + a), st, a, gerantId);
            jdbc.update("insert into sub_charge (org_id, contract_id, source, movement_id, decision, decided_by, created_by) values (?, ?::uuid, 'PAYMENT', ?, 'DEDUCT', ?, ?)",
                    org, contract, m, gerantId, gerantId);
        }
    }

    private String create(UUID project, UUID who, String ref, String more) {
        return text(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"" + ref + "\",\"title\":\"Pose\",\"projectId\":\"" + project + "\",\"partyId\":\"" + who + "\",\"signedOn\":\""
                + today.minusDays(90) + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":5,\"advanceCapRate\":10,\"supplyRule\":\"ASK\",\"note\":null,"
                + "\"lines\":[{\"code\":\"1\",\"designation\":\"Pose\",\"unit\":\"ml\",\"quantity\":10000,\"unitPrice\":10}],\"version\":null" + more + "}")), "$.id");
    }
}
