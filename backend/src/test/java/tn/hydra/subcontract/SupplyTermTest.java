package tn.hydra.subcontract;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T165 (docs/modules/subcontract/qui-apporte-quoi.md QA-1 to QA-6): the contract says who brings what, and an exit of stock proposes the right decision by itself. Invented data only. */
class SupplyTermTest extends WebCompany {

    private UUID st, pipe, cement, fuel;
    private String contract;

    @BeforeEach
    void contract() {
        st = party("SUB", "ST-1");
        pipe = item("Tube PVC 315", "ML");
        cement = item("Ciment", "SAC");
        fuel = item("Gasoil 50", "L");
        contract = text(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"ST-A-1\",\"title\":\"Pose\",\"projectId\":\"" + site + "\",\"partyId\":\"" + st
                + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":5,\"advanceCapRate\":10,\"supplyRule\":\"DEDUCT\",\"note\":null,"
                + "\"lines\":[{\"designation\":\"Pose\",\"unit\":\"ML\",\"quantity\":1000,\"unitPrice\":100}]}")), "$.id");
    }

    /** « Done »: a contract without the table behaves as today. */
    @Test
    void withoutATable_theOneRuleOfTheContractStillCounts() {
        UUID exit = exit(pipe, "ML", 10);
        String c = candidate(exit);
        assertThat(text(c, "$[0].decision")).isEqualTo("DEDUCT");
        assertThat(JsonPath.<Object>read(c, "$[0].said")).isNull();
        assertThat(decision(link(exit, "3.500"))).isEqualTo("DEDUCT");
        assertThat(JsonPath.<Object>read(ok(get(gerant, "/api/subcontracts/supply?contractId=" + contract)), "$.from")).isNull();
    }

    /** « Done »: an exit of stock proposes the right decision by itself. Exact to the millime. */
    @Test
    void anExit_proposesWhatTheContractSays_articleFirst_thenItsKind() {
        ok(save("contractId=" + contract, terms("MATERIAL:FREE", "FUEL:DEDUCT:2.205:l", "MACHINE:HE", "MATERIAL:DEDUCT:18.333:x:" + cement)));
        UUID p = exit(pipe, "ML", 10), c = exit(cement, "SAC", 7), f = exit(fuel, "L", 33.333);
        assertThat(List.of(proposed(p), proposed(c), proposed(f))).containsExactly("OFFERED", "DEDUCT", "DEDUCT");
        assertThat(num(candidate(c), "$[0].price")).isEqualByComparingTo("18.333");

        refused(tryLink(c, "17"), 409, "SUB_CHARGE_PRICE_FIXED");
        String cid = link(c, "18.333");
        link(f, "2.205");
        link(p, "3");
        assertThat(num(page(), "$.account.supplied")).as("7 × 18,333 + 33,333 × 2,205; the pipes are given").isEqualByComparingTo("201.830");
        assertThat(num(page(), "$.account.offered")).isEqualByComparingTo("30");
        assertThat(num(page(), "$.account.toDecide")).isEqualByComparingTo("0");

        // Against the contract: possible, with a reason.
        refused(decide(cid, "OFFERED", null, 0), 409, "SUB_CHARGE_REASON");
        refused(decide(cid, "DEDUCT", "15", null, 0), 409, "SUB_CHARGE_REASON");
        ok(decide(cid, "OFFERED", "Sacs mouillés", 0));
        assertThat(num(page(), "$.account.supplied")).isEqualByComparingTo("73.499");
    }

    /** Nothing said, or something he had to bring: never deducted by a guess. */
    @Test
    void whatHeMustBring_orWhatNobodySaid_waitsForAPerson() {
        ok(save("contractId=" + contract, terms("MATERIAL:HE", "MACHINE:FREE")));
        UUID p = exit(pipe, "ML", 10), f = exit(fuel, "L", 5);
        assertThat(List.of(proposed(p), proposed(f))).containsExactly("ASK", "ASK");
        assertThat(text(candidate(p), "$[0].said")).contains("à lui de l'apporter");
        assertThat(text(candidate(f), "$[0].said")).contains("à décider");
        String id = link(p, "3");
        ok(decide(id, "DEDUCT", null, 0));                                       // the answer to an open question needs no reason
    }

    /** VA5: the nearest table counts. The signature copies it: what the company changes afterwards does not touch a signed contract. */
    @Test
    void theNearestTableCounts_andTheSignatureFreezesIt() {
        ok(save("", terms("MATERIAL:HE")));
        UUID e = exit(cement, "SAC", 1);
        assertThat(from()).isEqualTo("COMPANY");
        assertThat(proposed(e)).isEqualTo("ASK");
        ok(save("projectId=" + site, terms("MATERIAL:DEDUCT")));
        assertThat(from()).isEqualTo("SITE");
        assertThat(proposed(e)).isEqualTo("DEDUCT");

        ok(post(gerant, "/api/subcontracts/" + contract + "/proofs/sign", "{\"signedOn\":\"" + today + "\"}"));
        assertThat(from()).isEqualTo("CONTRACT");
        ok(save("projectId=" + site, terms("MATERIAL:FREE")));
        ok(save("", terms()));
        assertThat(proposed(e)).as("frozen").isEqualTo("DEDUCT");
        refused(save("contractId=" + contract, terms("MATERIAL:FREE")), 409, "SUBCONTRACT_SUPPLY_FROZEN");
        assertThat(JsonPath.<Boolean>read(ok(get(gerant, "/api/subcontracts/supply?contractId=" + contract)), "$.canEdit")).isFalse();
        assertThatThrownBy(() -> jdbc.update("update sub_supply_term set who = 'FREE' where contract_id = ?::uuid", contract)).hasMessageContaining("ne change plus");

        int version = JsonPath.<Integer>read(ok(get(gerant, "/api/subcontracts/" + contract + "/proofs")), "$.version");
        ok(post(gerant, "/api/subcontracts/" + contract + "/proofs/unsign", "{\"reason\":\"Pas encore signé\",\"version\":" + version + "}"));
        ok(save("contractId=" + contract, terms("MATERIAL:FREE")));
        assertThat(proposed(e)).isEqualTo("OFFERED");
    }

    /** A contract signed before this page: nothing changes for it, until a person copies the paper, once. */
    @Test
    void aContractSignedBefore_keepsItsRule_andMayBeCopiedOnceFromThePaper() {
        ok(post(gerant, "/api/subcontracts/" + contract + "/proofs/sign", "{\"signedOn\":\"" + today + "\"}"));
        ok(save("", terms("MATERIAL:HE")));
        UUID e = exit(cement, "SAC", 1);
        assertThat(proposed(e)).isEqualTo("DEDUCT");
        assertThat(JsonPath.<Boolean>read(ok(get(gerant, "/api/subcontracts/supply?contractId=" + contract)), "$.onPaper")).isTrue();
        ok(save("contractId=" + contract, terms("MATERIAL:FREE")));
        assertThat(proposed(e)).isEqualTo("OFFERED");
        refused(save("contractId=" + contract, terms("MATERIAL:DEDUCT")), 409, "SUBCONTRACT_SUPPLY_FROZEN");
    }

    /** « J'ai besoin de… » and the exit form say it before anybody gives anything, without an amount. */
    @Test
    void theStoreAndTheRequest_readTheContract_withoutAPrice() {
        ok(save("contractId=" + contract, terms("MATERIAL:HE", "FUEL:DEDUCT:2.205:L", "MACHINE:HE")));
        String store = member("MAGASIN", site);
        String said = ok(get(store, "/api/subcontracts/supply/said?projectId=" + site + "&partyId=" + st + "&items=" + pipe + "," + fuel));
        assertThat(JsonPath.<List<String>>read(said, "$[*].who")).containsExactly("HE", "DEDUCT");
        assertThat(said).doesNotContain("2.205").doesNotContain("2,205");
        String chef = member("CHEF_CHANTIER", site);
        String a = ok(post(chef, "/api/site-requests/answers", "{\"projectId\":\"" + site + "\",\"itemId\":\"" + pipe + "\",\"quantity\":5,\"partyId\":\"" + st + "\"}"));
        assertThat(JsonPath.<List<String>>read(a, "$[?(@.code == 'CONTRACT')].text").getFirst()).contains("à lui de l'apporter");
        String m = ok(post(chef, "/api/site-requests/answers", "{\"projectId\":\"" + site + "\",\"kind\":\"MACHINE\",\"partyId\":\"" + st + "\"}"));
        assertThat(JsonPath.<List<String>>read(m, "$[?(@.code == 'CONTRACT')].text").getFirst()).startsWith("Engin");
    }

    @Test
    void whoMayWrite_andWhatIsRefused() {
        String chef = member("CHEF_PROJET", site), elsewhere = member("CHEF_PROJET", otherSite), store = member("MAGASIN", site), sub = member("SOUS_TRAITANT", site);
        String t = terms("MATERIAL:HE");
        ok(save(chef, "contractId=" + contract, t, rev(chef, "contractId=" + contract)));
        assertThat(save(store, "contractId=" + contract, t, "0").statusCode()).isEqualTo(403);
        assertThat(save(sub, "contractId=" + contract, t, "0").statusCode()).isEqualTo(403);
        assertThat(save(chef, "", t, "0").statusCode()).as("the company's rule").isEqualTo(403);
        assertThat(save(elsewhere, "contractId=" + contract, t, "0").statusCode()).isEqualTo(404);
        assertThat(save(elsewhere, "projectId=" + site, t, "0").statusCode()).isEqualTo(404);
        assertThat(get(stranger(), "/api/subcontracts/supply?contractId=" + contract).statusCode()).isEqualTo(404);
        assertThat(get(store, "/api/subcontracts/supply?contractId=" + contract).statusCode()).isEqualTo(403);

        String here = "contractId=" + contract;
        refused(save(here, terms("MATERIAL:DEDUCT:5:U")), 400, "SUBCONTRACT_SUPPLY_PRICE");
        refused(save(here, terms("FUEL:DEDUCT:0:L")), 400, "SUBCONTRACT_SUPPLY_PRICE");
        refused(save(here, terms("FUEL:DEDUCT:2.2055:L")), 400, "SUBCONTRACT_SUPPLY_PRICE");
        refused(save(here, terms("FUEL:HE", "FUEL:FREE")), 400, "SUBCONTRACT_SUPPLY_TWICE");
        refused(save(here, terms("FUEL:NOBODY")), 400, "SUBCONTRACT_SUPPLY_INVALID");
        refused(save(here, terms("MATERIAL:FREE::x:" + UUID.randomUUID())), 400, "SUBCONTRACT_SUPPLY_ITEM");
    }

    /** Two people at the same moment: one table, written by one of them. */
    @Test
    void twoPeopleAtOnce_oneIsToldToReadAgain() {
        String here = "contractId=" + contract, rev = rev(gerant, here), second = signIn(user("OWNER", true));
        List<Integer> codes = Stream.of(CompletableFuture.supplyAsync(() -> save(gerant, here, terms("MATERIAL:HE"), rev)), CompletableFuture.supplyAsync(() -> save(second, here, terms("MATERIAL:FREE"), rev)))
                .toList().stream().map(CompletableFuture::join).map(HttpResponse::statusCode).sorted().toList();
        assertThat(codes).containsExactly(204, 409);
        assertThat(jdbc.queryForObject("select count(*) from sub_supply_term where org_id = ?", Integer.class, org)).isEqualTo(1);
    }

    private UUID item(String name, String unit) { return id("insert into stock_item (org_id, name, uom, created_by) values (?, ?, ?, ?) returning id", org, name, unit, gerantId); }

    private UUID exit(UUID item, String unit, double qty) {
        UUID store = jdbc.queryForList("select id from stock_location where org_id = ? and project_id = ? limit 1", UUID.class, org, site).stream().findFirst()
                .orElseGet(() -> id("insert into stock_location (org_id, project_id, name, type, created_by) values (?, ?, 'Dépôt', 'SITE', ?) returning id", org, site, gerantId));
        id("insert into stock_move (org_id, move_type, qty, uom, item_id, to_location_id, project_id, created_by) values (?, 'IN', ?, ?, ?, ?, ?, ?) returning id", org, qty, unit, item, store, site, gerantId);
        return id("insert into stock_move (org_id, move_type, qty, uom, item_id, from_location_id, project_id, party_id, created_by) values (?, 'OUT', ?, ?, ?, ?, ?, ?, ?) returning id",
                org, qty, unit, item, store, site, st, gerantId);
    }

    /** « KIND:WHO[:price:unit[:item]] ». */
    private static String terms(String... rows) {
        return "[" + String.join(",", Stream.of(rows).map(r -> r.split(":")).map(p -> "{\"kind\":\"" + p[0] + "\",\"who\":\"" + p[1] + "\",\"price\":" + (p.length > 2 && !p[2].isEmpty() ? p[2] : "null")
                + ",\"unit\":" + (p.length > 3 ? "\"" + p[3] + "\"" : "null") + ",\"itemId\":" + (p.length > 4 ? "\"" + p[4] + "\"" : "null") + "}").toList()) + "]";
    }

    private String rev(String who, String place) { return text(ok(get(who, "/api/subcontracts/supply?" + place)), "$.rev"); }

    private HttpResponse<String> save(String place, String terms) { return save(gerant, place, terms, rev(gerant, place)); }

    private HttpResponse<String> save(String who, String place, String terms, String rev) { return put(who, "/api/subcontracts/supply?" + place, "{\"rev\":\"" + rev + "\",\"terms\":" + terms + "}"); }

    private String from() { return text(ok(get(gerant, "/api/subcontracts/supply?contractId=" + contract)), "$.from"); }

    /** The one candidate of this exit, as a list of one. */
    private String candidate(UUID exit) {
        return com.jayway.jsonpath.Configuration.defaultConfiguration().jsonProvider().toJson(JsonPath.read(ok(get(gerant, "/api/subcontracts/" + contract + "/candidates")), "$[?(@.refId == '" + exit + "')]"));
    }

    private String proposed(UUID exit) { return text(candidate(exit), "$[0].decision"); }

    private HttpResponse<String> tryLink(UUID exit, String price) {
        return post(gerant, "/api/subcontracts/" + contract + "/charges", "{\"source\":\"STOCK\",\"refId\":\"" + exit + "\",\"unitPrice\":" + price + "}");
    }

    private String link(UUID exit, String price) { return text(ok(tryLink(exit, price)), "$.id"); }

    private String page() { return ok(get(gerant, "/api/subcontracts/" + contract)); }

    private String decision(String charge) { return JsonPath.<List<String>>read(page(), "$.charges[?(@.id == '" + charge + "')].decision").getFirst(); }

    private HttpResponse<String> decide(String charge, String decision, String note, int version) { return decide(charge, decision, "null", note, version); }

    private HttpResponse<String> decide(String charge, String decision, String price, String note, int version) {
        return put(gerant, "/api/subcontracts/charges/" + charge, "{\"decision\":\"" + decision + "\",\"unitPrice\":" + price + ",\"note\":" + (note == null ? "null" : "\"" + note + "\"") + ",\"version\":" + version + "}");
    }

}
