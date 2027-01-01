package tn.hydra.draft;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.support.TrenchCompany;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T412 (docs/modules/market/egal.md). The line of {@link TrenchCompany}, invented data only. */
class SiteEqualTest extends TrenchCompany {

    private static final String API = "/api/month-equal";

    private String page(String who) { return ok(get(who, API + "?projectId=" + site + "&end=" + today)); }

    private static List<Map<String, Object>> rows(String page, String state) { return JsonPath.read(page, "$.rows[?(@.state == '" + state + "')]"); }

    private void papers() {
        ok(post(gerant, "/api/month-papers", "{\"projectId\":\"" + site + "\",\"end\":\"" + today + "\",\"ids\":[\"" + contract + "\",\"" + market + "\"]}"));
        UUID bill = jdbc.queryForObject("select id from mkt_decompte where market_id = ? and status = 'DRAFT'", UUID.class, market), paper = jdbc.queryForObject("select id from sub_attachment where contract_id = ? and status = 'DRAFT'", UUID.class, contract);
        ok(post(gerant, "/api/markets/decomptes/" + bill + "/issue", "{\"version\":0,\"reason\":\"Mesuré avec le client\"}"));
        ok(post(gerant, "/api/subcontracts/attachments/" + paper + "/validate?version=0", "{\"reason\":\"Mesuré avec lui\"}"));
    }

    @Test
    void acceptedThenOnPaper_thenOneWrongLine_isFoundAndNamed() {
        client(hard, "FULL");
        ok(put(gerant, PRICES, say(site, contract, hard, null, "SUPPLEMENT")));
        dug(500, 600);
        answer(true);
        String page = page(gerant);
        assertThat(text(page, "$.verdict")).isEqualTo("DIFFERENT");
        assertThat(rows(page, "DIFFERENT")).as("two lines of the client, two of the subcontractor, all without a paper").hasSize(4).allSatisfy(r -> assertThat(r.get("why").toString()).contains("validé"));

        papers();
        page = page(gerant);
        assertThat(text(page, "$.verdict")).isEqualTo("EQUAL");
        assertThat(rows(page, "EQUAL")).hasSize(4);
        assertThat(rows(page, "WAITS")).as("nobody is paid yet: said, and not a difference").isNotEmpty().allSatisfy(r -> assertThat(r.get("part")).isIn("MONEY", "RETENTION"));

        // ten cubic metres more, typed by hand on a second attachement
        String second = text(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\"" + hisDig + "\",\"quantity\":10}]}")), "$.id");
        ok(post(gerant, "/api/subcontracts/attachments/" + second + "/validate?version=0", "{\"reason\":\"Vu avec lui\"}"));
        page = page(gerant);
        assertThat(text(page, "$.verdict")).isEqualTo("DIFFERENT");
        assertThat(rows(page, "DIFFERENT")).hasSize(1);
        Map<String, Object> wrong = JsonPath.read(page, "$.rows[0]");
        assertThat(wrong.get("contract")).isEqualTo(contract.toString());
        assertThat(wrong.get("amount").toString()).as("10 × 6,000").isEqualTo("-60.0");
        assertThat(wrong.get("why").toString()).contains("10 m3 de plus sur les papiers");
        assertThat(new String(bytes(gerant, API + "/export?projectId=" + site + "&end=" + today), 0, 2, java.nio.charset.StandardCharsets.US_ASCII)).isEqualTo("PK");
        assertThat(text(ok(get(gerant, API + "?projectId=" + site + "&end=" + today.minusMonths(2))), "$.verdict")).as("before the work, nothing on both sides").isEqualTo("EQUAL");
    }

    @Test
    void moneyOutsideEveryAccount_isNamed() {
        UUID alone = id("insert into party (org_id, type, name) values (?, 'SUB', 'ST sans contrat') returning id", org), box = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'Banque A', 'Banque A') returning id", org);
        jdbc.update("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, party_id, status, created_by) values (?, 'OUT', 250, 'TND', current_date, ?, ?, ?, 'POSTED', (select id from app_user where org_id = ? and is_owner limit 1))", org, box, site, alone, org);
        String page = page(gerant);
        assertThat(rows(page, "DIFFERENT")).singleElement().satisfies(r -> { assertThat(r.get("name")).isEqualTo("ST sans contrat"); assertThat(r.get("why").toString()).contains("aucun compte"); });
    }

    @Test
    void eachPersonReadsTheirPart_andNobodyElse() {
        dug(500, 600);
        assertThat(get(member("CHEF_CHANTIER", site), API + "?projectId=" + site).statusCode()).isEqualTo(403);
        for (String none : List.of(member("CHEF_PROJET", otherSite), stranger())) {
            assertThat(get(none, API + "?projectId=" + site).statusCode()).isEqualTo(404);
            assertThat(get(none, API + "/export?projectId=" + site).statusCode()).isEqualTo(404);
        }
        jdbc.update("insert into role (id, org_id, code, label) values (gen_random_uuid(), ?, 'LIT_MARCHE', 'Lit les marchés')", org);
        jdbc.update("insert into role_permission (role_id, permission_id) select id, p from role, unnest(array['PROJECT_READ', 'MARKET_READ']) p where org_id = ? and code = 'LIT_MARCHE'", org);
        UUID who = user(null, false);
        jdbc.update("insert into user_role (user_id, role_id) select ?, id from role where org_id = ? and code = 'LIT_MARCHE'", who, org);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, who);
        String page = page(signIn(who));
        assertThat(JsonPath.<Boolean>read(page, "$.client")).isTrue();
        assertThat(JsonPath.<Boolean>read(page, "$.subs")).isFalse();
        assertThat(JsonPath.<List<Boolean>>read(page, "$.rows[*].client")).isNotEmpty().doesNotContain(false);
    }
}
