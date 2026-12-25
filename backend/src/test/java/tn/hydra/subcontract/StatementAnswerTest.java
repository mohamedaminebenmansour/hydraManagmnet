package tn.hydra.subcontract;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

/** T169 (docs/modules/subcontract/releve.md RL1 to RL7, D287): he says yes to his statement, or contests a line. Invented data only. */
class StatementAnswerTest extends WebCompany {

    private UUID st, bank;
    private String contract, line, charge;

    /** 1 000 of work, 200 of material deducted: due 800. */
    @BeforeEach
    void account() {
        st = party("SUB", "ST-A");
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        contract = text(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"CT-1\",\"title\":\"Pose\",\"projectId\":\"" + site + "\",\"partyId\":\"" + st
                + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":0,\"advanceCapRate\":10,\"supplyRule\":\"DEDUCT\",\"note\":null,"
                + "\"lines\":[{\"designation\":\"Pose\",\"unit\":\"ML\",\"quantity\":1000,\"unitPrice\":10}]}")), "$.id");
        line = jdbc.queryForObject("select id::text from sub_contract_line where contract_id = ?::uuid", String.class, contract);
        work(100);
        UUID item = id("insert into stock_item (org_id, name, uom, created_by) values (?, 'Ciment', 'SAC', ?) returning id", org, gerantId);
        UUID store = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt', ?) returning id", org, site, gerantId);
        id("insert into stock_move (org_id, move_type, qty, uom, item_id, to_location_id, project_id, created_by) values (?, 'IN', 100, 'SAC', ?, ?, ?, ?) returning id", org, item, store, site, gerantId);
        UUID move = id("insert into stock_move (org_id, move_type, qty, uom, item_id, from_location_id, project_id, party_id, created_by) values (?, 'OUT', 20, 'SAC', ?, ?, ?, ?, ?) returning id", org, item, store, site, st, gerantId);
        charge = text(ok(post(gerant, "/api/subcontracts/" + contract + "/charges", "{\"source\":\"STOCK\",\"refId\":\"" + move + "\",\"unitPrice\":10}")), "$.id");
        same("800");
    }

    /** « Done »: the payment says that he did not answer, then nothing once he signed; new work makes his yes an old one. */
    @Test
    void hisYes_isAboutTheAmountsOfThatDay() {
        assertThat(state()).isEqualTo("NONE");
        assertThat(check()).contains("il n'a pas encore dit oui à son relevé");
        refused(yes(gerant, UUID.randomUUID(), 0), 400, "SUB_ANSWER_PAPER");
        UUID id = UUID.randomUUID();
        ok(yes(gerant, id, 1));
        ok(yes(gerant, id, 1));
        assertThat(jdbc.queryForObject("select count(*) from sub_statement_answer where contract_id = ?::uuid", Integer.class, contract)).as("sent twice, written once").isEqualTo(1);
        assertThat(state()).isEqualTo("AGREED");
        assertThat(num(page(), "$.yes.due")).isEqualByComparingTo("800");
        assertThat(check()).doesNotContain("relevé");
        work(10);
        assertThat(state()).isEqualTo("CHANGED");
        assertThat(check()).contains("relevé plus ancien");
        assertThat(ok(get(gerant, "/api/history/CONTRACT?id=" + contract))).contains("Relevé signé");
    }

    /** AS4: a contested deduction counts for nothing until a person decides, on every page; kept, it counts again with its answer. */
    @Test
    void aContestedDeduction_waits_andCountsTheSameEverywhere() {
        refused(no(gerant, "CHARGE", charge, ""), 400, "SUB_DISPUTE_REASON");
        ok(no(gerant, "CHARGE", charge, "Il a reçu 15 sacs, pas 20"));
        same("1000");
        assertThat(state()).isEqualTo("CONTESTED");
        assertThat(check()).contains("il conteste « Fourni par nous : Ciment »");
        refused(no(gerant, "CHARGE", charge, "Encore"), 404, "SUB_DISPUTE_LINE");
        refused(yes(gerant, UUID.randomUUID(), 1), 409, "SUB_ANSWER_OPEN");
        assertThat(JsonPath.<List<Integer>>read(ok(get(gerant, "/api/home")), "$.lines[?(@.code == 'SUB_CONTESTED')].count")).containsExactly(1);
        assertThat(JsonPath.<List<Integer>>read(ok(get(gerant, "/api/home")), "$.lines[?(@.code == 'SUB_DECIDE')].count")).as("said once").isEmpty();
        String dispute = text(page(), "$.disputes[0].id");
        refused(decide(gerant, dispute, "KEPT", ""), 400, "SUB_DISPUTE_ANSWER");
        ok(decide(gerant, dispute, "KEPT", "Bon de sortie signé pour 20 sacs"));
        same("800");
        refused(decide(gerant, dispute, "CORRECTED", "Non"), 409, "SUB_DISPUTE_DONE");
        assertThat(text(page(), "$.disputes[0].status")).isEqualTo("KEPT");
        assertThat(get(gerant, "/api/subcontracts/" + contract + "/statement.pdf").statusCode()).isEqualTo(200);

        ok(no(gerant, "CHARGE", charge, "Il refuse encore"));
        ok(decide(gerant, text(page(), "$.disputes[0].id"), "CORRECTED", "Accord du chef de projet"));
        same("1000");
    }

    /** The same deduction may be decided on the page of the deductions: his question is answered too. Work contested changes no amount. */
    @Test
    void decidedElsewhere_closesHisQuestion_andContestedWorkChangesNothing() {
        ok(no(gerant, "CHARGE", charge, "Trop cher"));
        int version = jdbc.queryForObject("select version from sub_charge where id = ?::uuid", Integer.class, charge);
        ok(put(gerant, "/api/subcontracts/charges/" + charge, "{\"decision\":\"DEDUCT\",\"unitPrice\":8,\"note\":\"Prix corrigé\",\"version\":" + version + "}"));
        same("840");
        assertThat(state()).isEqualTo("NONE");
        String situation = JsonPath.<List<String>>read(page(), "$.choices[?(@.kind == 'ATTACHMENT')].refId").getFirst();
        ok(no(gerant, "ATTACHMENT", situation, "Il a posé 110"));
        same("840");
        assertThat(state()).isEqualTo("CONTESTED");
        ok(no(gerant, "OTHER", null, "Il attend un avenant"));
        assertThat(num(page(), "$.disputes.length()")).isEqualByComparingTo("3");
    }

    @Test
    void whoMayWrite_whoMayDecide_andWhoSeesNothing() {
        String reader = member("FINANCE", site), elsewhere = member("CHEF_PROJET", otherSite);
        ok(get(reader, "/api/subcontracts/" + contract + "/answer"));
        refused(yes(reader, UUID.randomUUID(), 1), 403, "");
        refused(get(elsewhere, "/api/subcontracts/" + contract + "/answer"), 404, "");
        refused(no(elsewhere, "OTHER", null, "Test de droits"), 404, "");
        ok(no(gerant, "OTHER", null, "Il attend un avenant"));
        String dispute = text(page(), "$.disputes[0].id");
        refused(decide(reader, dispute, "KEPT", "Non"), 403, "");
        refused(decide(elsewhere, dispute, "KEPT", "Test"), 404, "");
        refused(decide(stranger(), dispute, "KEPT", "Test"), 404, "SUB_DISPUTE_NOT_FOUND");
    }

    private void work(int quantity) {
        String a = text(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\"" + line + "\",\"quantity\":" + quantity + "}],\"note\":null}")), "$.id");
        ok(post(gerant, "/api/subcontracts/attachments/" + a + "/validate?version=0", "{}"));
    }

    private void same(String due) {
        assertThat(num(ok(get(gerant, "/api/subcontracts/" + contract)), "$.account.due")).as("his page").isEqualByComparingTo(due);
        assertThat(num(page(), "$.due")).as("his statement").isEqualByComparingTo(due);
        assertThat(jdbc.queryForObject("select hydra_sub_due(?::uuid)", BigDecimal.class, contract)).as("the check before paying").isEqualByComparingTo(due);
        assertThat(jdbc.queryForObject("select hydra_sub_left(?::uuid, null)", BigDecimal.class, contract)).as("the payment form").isEqualByComparingTo(due);
    }

    private String page() { return ok(get(gerant, "/api/subcontracts/" + contract + "/answer")); }

    private String state() { return text(page(), "$.state"); }

    private String check() { return ok(get(gerant, "/api/cash/operations/check?kind=OUT&amount=100&fromPotId=" + bank + "&projectId=" + site + "&partyId=" + st + "&paymentMode=VIREMENT")); }

    private HttpResponse<String> yes(String who, UUID id, int papers) {
        return form(who, "/api/subcontracts/" + contract + "/answer/yes", "yes", "{\"id\":\"" + id + "\",\"day\":\"" + today + "\"}", "paper", "image/png", papers);
    }

    private HttpResponse<String> no(String who, String kind, String ref, String reason) {
        return form(who, "/api/subcontracts/" + contract + "/answer/no", "no", "{\"id\":\"" + UUID.randomUUID() + "\",\"kind\":\"" + kind + "\",\"refId\":" + (ref == null ? "null" : "\"" + ref + "\"")
                + ",\"reason\":\"" + reason + "\"}", "paper", "image/png", 0);
    }

    private HttpResponse<String> decide(String who, String dispute, String decision, String answer) {
        return post(who, "/api/subcontracts/disputes/" + dispute + "/decide", "{\"decision\":\"" + decision + "\",\"answer\":\"" + answer + "\"}");
    }
}
