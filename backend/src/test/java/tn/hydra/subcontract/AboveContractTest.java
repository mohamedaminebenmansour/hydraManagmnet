package tn.hydra.subcontract;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tn.hydra.auth.LoginRateLimiter;
import tn.hydra.support.TrenchCompany;

import java.net.http.HttpResponse;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** T442 (docs/modules/subcontract/au-dessus-du-contrat.md): work above the contract. 900 m³ at 6,000 in the contract, TTC, no retention. Invented data only. */
class AboveContractTest extends TrenchCompany {

    private static final String API = "/api/subcontracts/", WHY = "{\"reason\":\"Terrain plus dur que prévu\"}";
    @Autowired private LoginRateLimiter limiter;
    private String third, phone;

    @BeforeEach
    void people() {
        limiter.recordSuccess("sub-code 127.0.0.1");
        third = member("CHEF_PROJET", site);
        jdbc.update("update sub_contract set price_basis = 'TTC', retention_rate = 0 where id = ?", contract);
        ok(put(gerant, "/api/sub-accounts/door", "{\"open\":true}"));
        String code = at(post(gerant, "/api/sub-accounts", "{\"partyId\":\"" + id("select party_id from sub_contract where id = ?", contract) + "\",\"name\":\"MO-S\"}"), "$.code");
        phone = at(app(null, "POST", "/api/sub/sign-in", "{\"code\":\"" + code + "\",\"phoneName\":\"T\"}"), "$.token");
    }

    private String lines(String quantity) { return "[{\"contractLineId\":\"" + hisDig + "\",\"quantity\":" + quantity + "}]"; }

    private String draft(String who, String quantity) { return text(ok(post(who, API + contract + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":" + lines(quantity) + "}")), "$.id"); }

    private HttpResponse<String> validate(String who, String paper, String reason) {
        return post(who, API + "attachments/" + paper + "/validate?version=" + jdbc.queryForObject("select version from sub_attachment where id = ?::uuid", Integer.class, paper), reason);
    }

    private String status(String paper) { return jdbc.queryForObject("select status from sub_attachment where id = ?::uuid", String.class, paper); }

    /** Every page that says what we owe him. */
    private void nothingIsOwed() {
        assertThat(num(ok(get(gerant, API + contract)), "$.account.left")).isEqualByComparingTo("0");
        assertThat(ok(get(gerant, "/api/payables"))).doesNotContain("ST-A");
        assertThat(ok(app(phone, "GET", "/api/sub/work", null))).doesNotContain("7200");
    }

    private List<String> waits(String who) { return JsonPath.read(ok(get(who, "/api/my-actions?size=100&type=SUB_ATTACHMENT")), "$.items[*].stepName"); }

    /** From the first unit: the quantity and the amount. Nobody is stopped. */
    @Test
    void oneMore_isSaid_withItsAmount() {
        String look = ok(post(other, API + contract + "/attachments/preview", lines("901"))).replace('\u00a0', ' ');
        assertThat(JsonPath.<List<String>>read(look, "$.warnings")).anySatisfy(w -> assertThat(w).contains("dépasse le contrat de 1 m3").contains("6,000 TND"));
        assertThat(JsonPath.<List<String>>read(look, "$.points[*].code")).doesNotContain("SUB_OVER");
        String paper = draft(other, "901");
        ok(validate(other, paper, null));
        assertThat(status(paper)).isEqualTo("VALIDATED");
    }

    /** 1 200 for 900: 300 more, 1 800,000. The same person wrote it and wants it to count: it waits, and it is owed nowhere. */
    @Test
    void farAbove_waitsForAnotherPerson() {
        assertThat(JsonPath.<List<String>>read(ok(post(other, API + contract + "/attachments/preview", lines("1200"))).replace('\u00a0', ' '), "$.points[?(@.code == 'SUB_OVER' && @.mode == 'SECOND')].text").getFirst()).contains("300 m3").contains("1 800,000 TND");
        String paper = draft(other, "1200");
        refused(validate(other, paper, null), 409, "CONTROL_REASON_NEEDED");
        assertThat(JsonPath.<Boolean>read(ok(validate(other, paper, WHY)), "$.waiting")).isTrue();
        assertThat(status(paper)).isEqualTo("DRAFT");
        nothingIsOwed();
        refused(validate(other, paper, WHY), 409, "SUB_OVER_WAITS");
        assertThat(waits(other)).as("who asked may not confirm").isEmpty();
        assertThat(waits(third)).containsExactly("Travail au-dessus du contrat à confirmer");
        assertThat(JsonPath.<List<String>>read(ok(get(third, API + contract)), "$.attachments[*].overReason")).containsExactly("Terrain plus dur que prévu");

        refused(validate(boss, paper, WHY), 403, "FORBIDDEN");
        assertThat(JsonPath.<Boolean>read(ok(validate(third, paper, null)), "$.waiting")).isFalse();
        assertThat(status(paper)).isEqualTo("VALIDATED");
        assertThat(num(ok(get(gerant, API + contract)), "$.account.left")).isEqualByComparingTo("7200");
        assertThat(jdbc.queryForList("select reason from control_pass where org_id = ? and code = 'SUB_OVER' and mode = 'SECOND'", String.class, org)).containsExactly("Terrain plus dur que prévu");
        assertThat(jdbc.queryForObject("select count(*) from event_log where entity_id = ?::uuid and action = 'SUB_ATTACHMENT_OVER_ASKED'", Integer.class, paper)).isEqualTo(1);
    }

    /** Another quantity is another question. */
    @Test
    void changedAfterTheQuestion_isAskedAgain() {
        String paper = draft(other, "1200");
        ok(validate(other, paper, WHY));
        ok(put(third, API + "attachments/" + paper, "{\"periodEnd\":\"" + today + "\",\"lines\":" + lines("1300") + ",\"version\":1}"));
        assertThat(JsonPath.<Boolean>read(ok(validate(third, paper, WHY)), "$.waiting")).as("who changed it is now a writer").isTrue();
        nothingIsOwed();
    }

    @Test
    void theSignedAvenant_answersTheQuestion() {
        ok(validate(other, draft(other, "10"), null));
        String paper = draft(other, "1190");
        ok(validate(other, paper, WHY));
        ok(post(gerant, API + contract + "/amendments", "{\"signedOn\":\"" + today + "\",\"object\":\"Plus de fouille\",\"deltas\":[{\"contractLineId\":\"" + hisDig + "\",\"quantity\":300}],\"lines\":[],\"version\":"
                + jdbc.queryForObject("select version from sub_contract where id = ?", Integer.class, contract) + "}"));
        assertThat(JsonPath.<Boolean>read(ok(validate(other, paper, null)), "$.waiting")).isFalse();
        assertThat(status(paper)).isEqualTo("VALIDATED");
    }

    @Test
    void theGerantMayConfirmAlone_andItIsKept() {
        String paper = draft(gerant, "1200");
        refused(validate(gerant, paper, null), 409, "CONTROL_REASON_NEEDED");
        ok(validate(gerant, paper, WHY));
        assertThat(status(paper)).isEqualTo("VALIDATED");
        assertThat(jdbc.queryForList("select passed_by from control_pass where org_id = ? and code = 'SUB_OVER'", java.util.UUID.class, org)).containsExactly(gerantId);
    }

    /** The three ready sets: small, a reason; medium and large, a second person. Another control does not know how to wait. */
    @Test
    void theThreeSets() {
        for (String[] s : new String[][] {{"PETITE", "REASON"}, {"MOYENNE", "SECOND"}, {"GRANDE", "SECOND"}}) {
            ok(post(gerant, "/api/controls/sets/" + s[0], "{}"));
            assertThat(JsonPath.<List<String>>read(ok(get(gerant, "/api/controls")), "$.controls[?(@.code == 'SUB_OVER')].mode")).containsExactly(s[1]);
        }
        refused(put(gerant, "/api/controls/PAY_SAME", "{\"mode\":\"SECOND\",\"fromAmount\":null,\"limit\":null}"), 400, "CONTROL_NO_SECOND");
        ok(post(gerant, "/api/controls/sets/PETITE", "{}"));
        String paper = draft(other, "1200");
        assertThat(JsonPath.<Boolean>read(ok(validate(other, paper, WHY)), "$.waiting")).isFalse();
        assertThat(status(paper)).isEqualTo("VALIDATED");
    }
}
