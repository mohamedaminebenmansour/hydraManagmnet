package tn.hydra.stock.holder;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

/** T144 (docs/modules/stock/entre-ses-mains.md EM1 to EM9, D286): what a subcontractor has in his hands. Invented data only. */
class HolderAccountTest extends WebCompany {

    private UUID st, article, tube, bolt, store, bank;
    private String contract, line, keeper, works;

    @BeforeEach
    void material() {
        st = party("SUB", "ST-A");
        article = id("insert into project_article (org_id, project_id) values (?, ?) returning id", org, site);
        UUID version = id("insert into bordereau_version (org_id, project_id, label, version_no, status, created_by) values (?, ?, 'V1', 1, 'ACTIVE', ?) returning id", org, site, gerantId);
        jdbc.update("insert into bordereau_line (org_id, version_id, article_id, article_no, sort_order, designation, unit, quantity) values (?, ?, ?, '1', 1, 'Pose de tube DE 110', 'ML', 1000)", org, version, article);
        contract = text(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"CT-1\",\"title\":\"Pose\",\"projectId\":\"" + site + "\",\"partyId\":\"" + st
                + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":0,\"advanceCapRate\":10,\"supplyRule\":\"OFFERED\",\"note\":null,"
                + "\"lines\":[{\"designation\":\"Pose\",\"unit\":\"ML\",\"quantity\":1000,\"unitPrice\":10,\"articleId\":\"" + article + "\"}]}")), "$.id");
        line = jdbc.queryForObject("select id::text from sub_contract_line where contract_id = ?::uuid", String.class, contract);
        UUID family = id("insert into item_family (org_id, prefix, name, unit, to_count) values (?, 'TPE', 'Tube PEHD', 'mL', true) returning id", org);
        tube = id("insert into stock_item (org_id, code, name, uom, family_id, identity_key, created_by) values (?, 'TPE-1', 'Tube PEHD DE 110', 'ML', ?, 'k1', ?) returning id", org, family, gerantId);
        bolt = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'BOU-1', 'Boulon M16', 'U', ?) returning id", org, gerantId);
        store = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt PRJ-A', ?) returning id", org, site, gerantId);
        for (UUID i : List.of(tube, bolt)) {
            id("insert into stock_move (org_id, move_type, qty, uom, item_id, to_location_id, project_id, created_by) values (?, 'IN', 1000, ?, ?, ?, ?, ?) returning id", org, i.equals(tube) ? "ML" : "U", i, store, site, gerantId);
        }
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        keeper = member("MAGASIN", site);
        works = member("CONDUCTEUR", site);
    }

    /** « Done » of the road: 600 m given, 540 laid, 40 returned: 20 to explain, the same on every page, and said before he is paid. */
    @Test
    void sixHundredGiven_fiveFortyLaid_fortyBack_twentyToExplain() {
        ok(give(tube, 600));
        need();
        laid(540);
        String who = holder();
        ok(act(keeper, who, UUID.randomUUID(), "RETURN", 40, null, 1));

        String page = page(keeper, who);
        assertThat(num(page, "$.rows[0].received")).isEqualByComparingTo("600");
        assertThat(num(page, "$.rows[0].returned")).isEqualByComparingTo("40");
        assertThat(num(page, "$.rows[0].laid")).isEqualByComparingTo("540");
        assertThat(num(page, "$.rows[0].toExplain")).isEqualByComparingTo("20");
        assertThat(text(page, "$.rows[0].laidUntil")).isEqualTo(today.toString());
        assertThat(num(ok(get(keeper, "/api/stock/holders?status=LEFT")), "$.items[0].toExplain")).isEqualByComparingTo("20");
        assertThat(num(ok(get(gerant, "/api/subcontracts/" + contract + "/hands")), "$.open[0].toExplain")).isEqualByComparingTo("20");
        assertThat(check()).contains("20 ML de « Tube PEHD DE 110 »");
        assertThat(num(ok(get(gerant, "/api/subcontracts/" + contract)), "$.account.supplied")).as("nothing is deducted alone").isEqualByComparingTo("0");
        assertThat(jdbc.queryForObject("select balance_qty from stock_balance where location_id = ? and item_id = ?", BigDecimal.class, store, tube)).isEqualByComparingTo("440");
        assertThat(jdbc.queryForObject("select total_qty from stock_balance_org where org_id = ? and item_id = ?", BigDecimal.class, org, tube)).as("what he has is not in our stores").isEqualByComparingTo("440");
        assertThat(get(keeper, "/api/stock/holders/export").statusCode()).isEqualTo(200);
        String paper = JsonPath.<List<String>>read(page, "$.acts[?(@.kind == 'RETURN')].paper").getFirst();
        assertThat(get(keeper, "/api/stock/holders/" + who + "/papers/" + paper).statusCode()).isEqualTo(200);

        ok(act(works, who, UUID.randomUUID(), "OFFCUT", 15, "Bouts de moins de 2 m", 0));
        refused(act(works, who, UUID.randomUUID(), "LOSS", 6, "Volé la nuit", 0), 409, "HANDS_NOTHING_LEFT");
        ok(act(works, who, UUID.randomUUID(), "LOSS", 5, "Volé la nuit", 0));
        assertThat(text(page(keeper, who), "$.rows[0].state")).isEqualTo("OK");
        assertThat(check()).doesNotContain("Matériel reçu");
    }

    /** Without the need of one unit, HYDRA does not invent a gap. More laid than received is said too. The tolerance of the company hides a small gap from the payment. */
    @Test
    void whatIsNotKnownIsSaidSo_andTheToleranceIsTheCompanys() {
        ok(give(tube, 600));
        laid(590);
        String who = holder();
        assertThat(JsonPath.<Object>read(page(keeper, who), "$.rows[0].laid")).isNull();
        assertThat(text(page(keeper, who), "$.rows[0].state")).isEqualTo("UNKNOWN");
        assertThat(JsonPath.<Integer>read(ok(get(gerant, "/api/subcontracts/" + contract + "/hands")), "$.unknown")).isEqualTo(1);
        assertThat(check()).doesNotContain("Matériel reçu");
        need();
        assertThat(text(page(keeper, who), "$.rows[0].state")).as("10 of 600 is under 2 %").isEqualTo("SMALL");
        assertThat(check()).doesNotContain("Matériel reçu");
        laid(20);
        assertThat(text(page(keeper, who), "$.rows[0].state")).isEqualTo("OVER");
        assertThat(num(page(keeper, who), "$.rows[0].toExplain")).isEqualByComparingTo("-10");
    }

    /** Only the costly material is followed; the rest leaves the stock as before. An exit cancelled leaves nothing in his hands. */
    @Test
    void onlyWhatIsFollowed_goesInHisHands() {
        ok(give(bolt, 50));
        assertThat(jdbc.queryForObject("select count(*) from sub_hands where org_id = ?", Integer.class, org)).isZero();
        ok(give(tube, 100));
        assertThat(JsonPath.<Integer>read(ok(get(keeper, "/api/stock/exits")), "$.total")).isEqualTo(2);
        String move = jdbc.queryForObject("select id::text from stock_move where org_id = ? and move_type = 'TRANSFER'", String.class, org);
        assertThat(num(ok(get(gerant, "/api/subcontracts/" + contract)), "$.handed.length()")).as("both are on his account").isEqualByComparingTo("2");
        refused(post(keeper, "/api/stock/holders/" + holder() + "/acts/" + move + "/cancel", "{\"reason\":\"Erreur\"}"), 409, "HANDS_NOT_HERE");
        ok(post(keeper, "/api/stock/moves/" + move + "/reverse", "{\"reason\":\"Erreur\"}"));
        assertThat(jdbc.queryForObject("select count(*) from sub_hands where org_id = ?", Integer.class, org)).isZero();
        assertThat(num(ok(get(gerant, "/api/subcontracts/" + contract)), "$.handed.length()")).isEqualByComparingTo("1");
    }

    /** Sent twice = written once; not more than he has; a reason to explain; a mistake is taken back and stays readable. */
    @Test
    void theActs_areGuarded() {
        ok(give(tube, 100));
        String who = holder();
        UUID once = UUID.randomUUID();
        ok(act(keeper, who, once, "RETURN", 30, null, 0));
        ok(act(keeper, who, once, "RETURN", 30, null, 0));
        assertThat(num(page(keeper, who), "$.rows[0].returned")).isEqualByComparingTo("30");
        refused(act(keeper, who, UUID.randomUUID(), "RETURN", 71, null, 0), 409, "HANDS_TOO_MUCH");
        refused(act(works, who, UUID.randomUUID(), "LOSS", 5, null, 0), 400, "HANDS_REASON");
        refused(act(keeper, who, UUID.randomUUID(), "LOSS", 5, "Volé", 0), 403, "");
        String move = jdbc.queryForObject("select move_id::text from holder_act where id = ?", String.class, once);
        refused(post(keeper, "/api/stock/holders/" + who + "/acts/" + move + "/cancel", "{\"reason\":\"\"}"), 400, "HANDS_REASON");
        ok(post(keeper, "/api/stock/holders/" + who + "/acts/" + move + "/cancel", "{\"reason\":\"Mauvais compte\"}"));
        assertThat(num(page(keeper, who), "$.rows[0].returned")).isEqualByComparingTo("0");
        assertThat(JsonPath.<List<Boolean>>read(page(keeper, who), "$.acts[?(@.kind == 'RETURN')].cancelled")).containsExactly(true);
    }

    /** T41 GL1 to GL3: the lines add up to « Posé », the family has its own tolerance, and what he holds is read against what is left to lay. */
    @Test
    void theLinesMakeLaid_theFamilyHasItsTolerance_andWhatIsLeftToLay() {
        ok(give(tube, 600));
        need();
        laid(540);
        String who = holder(), page = page(keeper, who);
        assertThat(num(page, "$.details[0].works[0].quantity")).isEqualByComparingTo("540");
        assertThat(num(page, "$.details[0].works[0].contracted")).isEqualByComparingTo("1000");
        assertThat(num(page, "$.details[0].works[0].laid")).as("the lines are the figure of « Chez qui ? »").isEqualByComparingTo(num(page, "$.rows[0].laid"));
        assertThat(num(page, "$.details[0].toLay")).isEqualByComparingTo("460");
        assertThat(num(page, "$.details[0].tooMuch")).as("he can still lay his 60").isEqualByComparingTo("0");
        assertThat(num(page, "$.rows[0].tolerance")).isEqualByComparingTo("2");
        assertThat(JsonPath.<Boolean>read(page, "$.rows[0].ownTolerance")).isFalse();
        assertThat(text(page, "$.rows[0].state")).isEqualTo("LEFT");

        jdbc.update("update item_family set tolerance_pct = 10 where org_id = ?", org);
        page = page(keeper, who);
        assertThat(text(page, "$.rows[0].state")).as("60 of 600 is 10 %").isEqualTo("SMALL");
        assertThat(JsonPath.<Boolean>read(page, "$.rows[0].ownTolerance")).isTrue();
        assertThat(check()).as("the payment reads the same tolerance").doesNotContain("Matériel reçu");
        assertThat(JsonPath.<List<Object>>read(ok(get(gerant, "/api/subcontracts/" + contract + "/hands")), "$.open")).isEmpty();

        laid(445);
        page = page(keeper, who);
        assertThat(num(page, "$.rows[0].toExplain")).as("more laid than received").isEqualByComparingTo("-385");
        ok(give(tube, 400));
        page = page(keeper, who);
        assertThat(num(page, "$.rows[0].toExplain")).isEqualByComparingTo("15");
        assertThat(num(page, "$.details[0].toLay")).isEqualByComparingTo("15");
    }

    /** GL4: one has too much, the other laid more than he received: a loan is asked on both accounts, written on none. */
    @Test
    void aForgottenLoan_isAskedOnBothSides() {
        ok(give(tube, 600));
        need();
        laid(540);
        String mine = holder();
        UUID other = party("SUB", "ST-B");
        String ct = text(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"CT-2\",\"title\":\"Pose\",\"projectId\":\"" + site + "\",\"partyId\":\"" + other
                + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":0,\"advanceCapRate\":10,\"supplyRule\":\"OFFERED\",\"note\":null,"
                + "\"lines\":[{\"designation\":\"Pose\",\"unit\":\"ML\",\"quantity\":500,\"unitPrice\":10,\"articleId\":\"" + article + "\"}]}")), "$.id");
        st = other;
        ok(give(tube, 100));
        contract = ct;
        line = jdbc.queryForObject("select id::text from sub_contract_line where contract_id = ?::uuid", String.class, ct);
        assertThat(JsonPath.<List<Object>>read(page(keeper, mine), "$.details[0].lends")).isEmpty();
        laid(150);
        assertThat(text(page(keeper, mine), "$.details[0].lends[0].party")).isEqualTo("ST-B");
        assertThat(num(page(keeper, mine), "$.details[0].lends[0].quantity")).isEqualByComparingTo("50");
        String his = text(page(keeper, mine), "$.details[0].lends[0].holderId");
        assertThat(text(page(keeper, his), "$.rows[0].state")).isEqualTo("OVER");
        assertThat(text(page(keeper, his), "$.details[0].lends[0].party")).isEqualTo("ST-A");
        assertThat(num(page(keeper, his), "$.rows[0].toExplain")).isEqualByComparingTo("-50");
    }

    /** EM10 (T445): 50 m given by ST-A to ST-B in one act. Both accounts of quantities and both of money move together, the store does not; taken back together, never by half. */
    @Test
    void givenToAnother_movesBothAccounts() {
        ok(give(tube, 600));
        need();
        String mine = holder(), first = contract;
        UUID a = st, b = party("SUB", "ST-B");
        refused(lend(keeper, mine, UUID.randomUUID(), b, 50), 400, "HOLDER_UNKNOWN");
        String ct = text(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"CT-2\",\"title\":\"Pose\",\"projectId\":\"" + site + "\",\"partyId\":\"" + b
                + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":0,\"advanceCapRate\":10,\"supplyRule\":\"OFFERED\",\"note\":null,"
                + "\"lines\":[{\"designation\":\"Pose\",\"unit\":\"ML\",\"quantity\":500,\"unitPrice\":10,\"articleId\":\"" + article + "\"}]}")), "$.id");
        BigDecimal before = inStore();
        assertThat(JsonPath.<List<String>>read(page(keeper, mine), "$.others[*].name")).containsExactly("ST-B");
        refused(lend(keeper, mine, UUID.randomUUID(), a, 50), 400, "HANDS_OTHER");
        refused(lend(keeper, mine, UUID.randomUUID(), b, 601), 409, "HANDS_TOO_MUCH");
        UUID once = UUID.randomUUID();
        ok(lend(keeper, mine, once, b, 50));
        ok(lend(keeper, mine, once, b, 50));
        String his = jdbc.queryForObject("select id::text from stock_location where org_id = ? and type = 'HOLDER' and party_id = ?", String.class, org, b);
        assertThat(num(page(keeper, mine), "$.rows[0].returned")).isEqualByComparingTo("50");
        assertThat(num(page(keeper, his), "$.rows[0].received")).isEqualByComparingTo("50");
        assertThat(inStore()).as("the store is not touched").isEqualByComparingTo(before);
        assertThat(JsonPath.<List<String>>read(page(keeper, mine), "$.acts[?(@.kind == 'LENT')].place")).containsExactly("ST-B");
        assertThat(JsonPath.<List<String>>read(page(keeper, his), "$.acts[*].place")).containsExactly("ST-A");
        assertThat(JsonPath.<List<Object>>read(ok(get(gerant, "/api/subcontracts/" + ct)), "$.handed[*].quantity").toString()).contains("50");
        assertThat(JsonPath.<List<Object>>read(ok(get(gerant, "/api/subcontracts/" + first)), "$.handed[*].quantity").toString()).contains("-50");

        String move = jdbc.queryForObject("select move_id::text from holder_act where org_id = ? and kind = 'BORROWED'", String.class, org);
        refused(post(keeper, "/api/stock/moves/" + move + "/reverse", "{\"reason\":\"Erreur\"}"), 409, "MOVE_OF_LOAN");
        ok(post(keeper, "/api/stock/holders/" + his + "/acts/" + move + "/cancel", "{\"reason\":\"Pas donné\"}"));
        assertThat(num(page(keeper, mine), "$.rows[0].returned")).isEqualByComparingTo("0");
        assertThat(JsonPath.<List<Object>>read(page(keeper, his), "$.rows")).isEmpty();
        assertThat(inStore()).isEqualByComparingTo(before);
    }

    private BigDecimal inStore() { return jdbc.queryForObject("select balance_qty from stock_balance where location_id = ? and item_id = ?", BigDecimal.class, store, tube); }

    private HttpResponse<String> lend(String who, String holder, UUID id, UUID to, int quantity) {
        return form(who, "/api/stock/holders/" + holder + "/acts", "act", "{\"id\":\"" + id + "\",\"itemId\":\"" + tube + "\",\"kind\":\"LENT\",\"quantity\":" + quantity + ",\"toPartyId\":\"" + to + "\"}", "paper", "image/png", 0);
    }

    @Test
    void anotherChantierAndAnotherCompany_seeNothing() {
        ok(give(tube, 100));
        String who = holder(), elsewhere = member("MAGASIN", otherSite);
        refused(get(elsewhere, "/api/stock/holders/" + who), 404, "HOLDER_NOT_FOUND");
        refused(act(elsewhere, who, UUID.randomUUID(), "RETURN", 1, null, 0), 404, "HOLDER_NOT_FOUND");
        assertThat(JsonPath.<Integer>read(ok(get(elsewhere, "/api/stock/holders")), "$.total")).isZero();
        refused(get(stranger(), "/api/stock/holders/" + who), 404, "HOLDER_NOT_FOUND");
        refused(get(stranger(), "/api/subcontracts/" + contract + "/hands"), 404, "");
    }

    /** He pays for the material: a return gives him back the same price, everywhere the same figure. */
    @Test
    void aReturn_givesBackWhatWasDeducted_andTheFiguresAgree() {
        jdbc.update("update sub_contract set supply_rule = 'DEDUCT' where id = ?::uuid", contract);
        ok(give(tube, 100));
        ok(charge("20"));
        same("-2000");
        ok(act(keeper, holder(), UUID.randomUUID(), "RETURN", 30, null, 0));
        String page = ok(get(gerant, "/api/subcontracts/" + contract));
        assertThat(num(page, "$.handed[0].amount")).isEqualByComparingTo("-600");
        assertThat(num(page, "$.handed[0].price")).isEqualByComparingTo("20");
        ok(charge("20"));
        same("-1400");
        String move = jdbc.queryForObject("select move_id::text from holder_act where org_id = ?", String.class, org);
        ok(post(keeper, "/api/stock/holders/" + holder() + "/acts/" + move + "/cancel", "{\"reason\":\"Pas rendu\"}"));
        same("-2000");
    }

    /** « À sa charge » is a proposal: his account asks, a person decides. */
    @Test
    void owed_isProposed_neverDeductedAlone() {
        ok(give(tube, 100));
        need();
        laid(80);
        ok(act(works, holder(), UUID.randomUUID(), "OWED", 20, "Il ne sait pas où ils sont", 0));
        String page = ok(get(gerant, "/api/subcontracts/" + contract));
        assertThat(JsonPath.<List<String>>read(page, "$.handed[?(@.decision == 'ASK')].label")).containsExactly("Tube PEHD DE 110 (pas rendu, à sa charge)");
        assertThat(num(page, "$.account.supplied")).isEqualByComparingTo("0");
    }

    private void same(String left) {
        assertThat(num(ok(get(gerant, "/api/subcontracts/" + contract)), "$.account.left")).as("his page").isEqualByComparingTo(left);
        assertThat(jdbc.queryForObject("select hydra_sub_left(?::uuid, null)", BigDecimal.class, contract)).as("the payment form").isEqualByComparingTo(left);
        assertThat(jdbc.queryForObject("select sum(ht) from sub_cost where contract_id = ?::uuid", BigDecimal.class, contract)).as("« Coûts »").isEqualByComparingTo(left);
    }

    private HttpResponse<String> charge(String price) {
        String ref = text(ok(get(gerant, "/api/subcontracts/" + contract)), "$.handed[0].refId");
        return post(gerant, "/api/subcontracts/" + contract + "/charges", "{\"source\":\"STOCK\",\"refId\":\"" + ref + "\",\"unitPrice\":" + price + "}");
    }

    private HttpResponse<String> give(UUID item, int quantity) {
        return form(keeper, "/api/stock/exits", "exit", "{\"id\":\"" + UUID.randomUUID() + "\",\"kind\":\"WORK\",\"locationId\":\"" + store + "\",\"day\":\"" + today + "\",\"lines\":[{\"itemId\":\"" + item
                + "\",\"quantity\":" + quantity + "}],\"wholeSite\":true,\"partyId\":\"" + st + "\"}", "files", "image/png", 0);
    }

    private void need() {
        jdbc.update("insert into item_need (org_id, project_id, item_id, article_id, per_unit, created_by) values (?, ?, ?, ?, 1, ?)", org, site, tube, article, gerantId);
    }

    private void laid(int quantity) {
        String a = text(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\"" + line + "\",\"quantity\":" + quantity + "}],\"note\":null}")), "$.id");
        ok(post(gerant, "/api/subcontracts/attachments/" + a + "/validate?version=0", "{}"));
    }

    private String holder() { return jdbc.queryForObject("select id::text from stock_location where org_id = ? and type = 'HOLDER'", String.class, org); }

    private String page(String who, String holder) { return ok(get(who, "/api/stock/holders/" + holder)); }

    private HttpResponse<String> act(String who, String holder, UUID id, String kind, int quantity, String reason, int papers) {
        return form(who, "/api/stock/holders/" + holder + "/acts", "act", "{\"id\":\"" + id + "\",\"itemId\":\"" + tube + "\",\"kind\":\"" + kind + "\",\"quantity\":" + quantity + ",\"toLocationId\":"
                + ("RETURN".equals(kind) ? "\"" + store + "\"" : "null") + ",\"reason\":" + (reason == null ? "null" : "\"" + reason + "\"") + "}", "paper", "image/png", papers);
    }

    private String check() { return ok(get(gerant, "/api/cash/operations/check?kind=OUT&amount=100&fromPotId=" + bank + "&projectId=" + site + "&partyId=" + st + "&paymentMode=VIREMENT")); }
}
