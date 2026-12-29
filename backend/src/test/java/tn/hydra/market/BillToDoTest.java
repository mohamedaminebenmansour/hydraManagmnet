package tn.hydra.market;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T314 (docs/modules/market/vie-du-decompte.md, CB11): a bill to issue or to hand in is on « Accueil » and in « Mes actions », for who may do it, with one number. Invented data only. */
class BillToDoTest extends WebCompany {

    private UUID client;
    private UUID pipe;
    private String market;

    @Test
    void aBillToIssue_thenToHandIn_untilTheClientHasIt() {
        market();
        String finance = member("FINANCE", site), chief = member("CHEF_PROJET", site), measurer = member("METREUR", site), store = member("MAGASIN", site), elsewhere = member("CHEF_PROJET", otherSite);
        String bill = draft(100);
        waits(gerant, "BILL_ISSUE", 1);
        waits(chief, "BILL_ISSUE", 1);
        for (String who : List.of(finance, measurer, store)) waits(who, "BILL_ISSUE", 0);        // he prepares it, or follows the money: another person issues
        waits(stranger(), "BILL_ISSUE", 0);
        waits(elsewhere, "BILL_ISSUE", 0);
        assertThat(JsonPath.<List<Object>>read(actions(gerant, "BILL_ISSUE"), "$.items[*].subjectId")).containsExactly(market);

        ok(post(gerant, "/api/markets/decomptes/" + bill + "/issue", "{\"version\":0,\"reason\":\"Mesuré avec le client\"}"));
        waits(gerant, "BILL_ISSUE", 0);
        waits(gerant, "BILL_FILE", 1);
        for (String who : List.of(finance, chief, measurer)) waits(who, "BILL_FILE", 1);
        waits(store, "BILL_FILE", 0);

        said(bill, "FILED", null);
        waits(gerant, "BILL_FILE", 0);
        said(bill, "RETURNED", "Attachement non signé");
        waits(gerant, "BILL_FILE", 1);
        assertThat(actions(gerant, "BILL_FILE")).contains("Renvoyé par le client");
        said(bill, "FILED", null);
        waits(gerant, "BILL_FILE", 0);
    }

    /** The client already paid, or already has the next bill: the date was only not written, nobody is asked. */
    @Test
    void aBillPaid_orBeforeOneAlreadyHandedIn_isNotAsked() {
        market();
        String first = issued(100);                                                 // 1 000
        waits(gerant, "BILL_FILE", 1);
        receive(999);
        waits(gerant, "BILL_FILE", 0);                                              // 1 TND left: a rounding (CB4)
        String second = issued(50);
        assertThat(JsonPath.<List<Object>>read(actions(gerant, "BILL_FILE"), "$.items[*].subjectLabel").toString()).contains("n°2").doesNotContain("n°1");
        issued(30);
        waits(gerant, "BILL_FILE", 2);
        said(second, "FILED", null);
        waits(gerant, "BILL_FILE", 1);
        assertThat(first).isNotEqualTo(second);
    }

    /** A draft without quantities has nothing to issue. */
    @Test
    void anEmptyDraft_isNotReady() {
        market();
        String bill = draft(100);
        waits(gerant, "BILL_ISSUE", 1);
        jdbc.update("update mkt_decompte_line set quantity = 0 where decompte_id = ?::uuid", bill);
        waits(gerant, "BILL_ISSUE", 0);
    }

    // ── helpers ──────────────────────────────────────────────────────

    /** The same number on the home page and in the list. */
    private void waits(String who, String kind, int count) {
        List<Integer> home = JsonPath.read(ok(get(who, "/api/home")), "$.lines[?(@.code == '" + kind + "')].count");
        assertThat(home.isEmpty() ? 0 : home.getFirst()).as("Accueil " + kind).isEqualTo(count);
        assertThat(num(actions(who, kind), "$.total").intValue()).as("Mes actions " + kind).isEqualTo(count);
    }

    private String actions(String who, String kind) { return ok(get(who, "/api/my-actions?type=" + kind)); }

    private void said(String bill, String kind, String note) {
        assertThat(post(gerant, "/api/markets/decomptes/" + bill + "/steps", "{\"kind\":\"" + kind + "\",\"day\":\"" + today + "\",\"note\":" + (note == null ? "null" : "\"" + note + "\"") + "}").statusCode()).isEqualTo(204);
    }

    private void receive(int amount) {
        ok(post(gerant, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"IN\",\"send\":true,\"amount\":" + amount + ",\"date\":\"" + today + "\",\"projectId\":\"" + site
                + "\",\"partyId\":\"" + client + "\",\"label\":\"Virement\",\"toPotId\":\"" + bank + "\"}"));
    }

    private String body(int quantity) { return "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"key\":\"" + pipe + "\",\"quantity\":" + quantity + "}]}"; }

    private String draft(int quantity) { return text(ok(post(gerant, "/api/markets/" + market + "/decomptes", body(quantity))), "$.id"); }

    private String issued(int quantity) {
        String d = draft(quantity);
        ok(post(gerant, "/api/markets/decomptes/" + d + "/issue", "{\"version\":0,\"reason\":\"Mesuré avec le client\"}"));
        return d;
    }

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
}
