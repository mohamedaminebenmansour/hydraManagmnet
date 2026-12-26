package tn.hydra.subcontract;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.common.DayWords;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** T42 (docs/modules/period/ce-qui-manque.md MB1 to MB6): what is missing before a subcontractor works. Invented data only. */
class BeforeWorkTest extends WebCompany {

    private String contract;

    @BeforeEach
    void contract() {
        contract = text(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"CT-1\",\"title\":\"Pose\",\"projectId\":\"" + site + "\",\"partyId\":\"" + party("SUB", "ST-1")
                + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":10,\"advanceCapRate\":10,\"supplyRule\":\"ASK\",\"lines\":[{\"designation\":\"Pose\",\"unit\":\"ML\",\"quantity\":1000,\"unitPrice\":100}]}")), "$.id");
    }

    @Test
    void eachThingThatArrives_leavesTheList_untilItIsEmpty() {
        assertThat(codes()).containsExactly("SIGNED", "SIGNED", "FACTS", "SUPPLY", "GUARANTEE");
        assertThat(texts()).anyMatch(t -> t.startsWith("Le contrat ") && t.endsWith("marqué signé.")).contains("Personne n'a recopié ce que dit le contrat.", "Personne n'a dit s'il y a une garantie.");
        guarantee("MISSING");
        assertThat(texts()).contains("Sa garantie n'est pas encore reçue.");
        guarantee("NOT_NEEDED");
        ok(put(gerant, "/api/subcontracts/" + contract + "/proofs", "{\"approval\":\"NOT_NEEDED\",\"clauses\":[],\"version\":null}"));
        everyAnswer(today.plusDays(13));
        supply("FREE");
        assertThat(codes()).containsExactly("SIGNED");
        sign();
        assertThat(texts()).containsExactly("Le contrat est signé, mais son scan n'est pas là.", "3 réponses qui changent l'argent ne sont pas relues : s'il est en retard, plafond du retard, quand il est payé.");
        ok(form(gerant, "/api/subcontracts/" + contract + "/proofs/file?paper=CONTRACT", "nothing", null, "file", "image/png", 1));
        ok(post(member("CHEF_PROJET", site), "/api/subcontracts/" + contract + "/facts/read", "{\"ids\":[" + String.join(",", jdbc.queryForList("select '\"' || id || '\"' from sub_contract_fact where contract_id = ?::uuid and kind in ('LATE','LATE_CAP','PAY')", String.class, contract)) + "]}"));
        assertThat(codes()).isEmpty();
        assertThat(text(ready(), "$.sentence")).isEqualTo("Il commence le " + DayWords.near(today.plusDays(13), today) + ".").contains("dans 13 jours");
        assertThat(home()).as("everything is there").isEmpty();
        assertThat(points()).doesNotContain("SUB_NOT_READY");
    }

    /** MB5: seven days before, or when the site works for him; not three weeks before, and not after his first attachement. */
    @Test
    void home_saysIt_whenItIsTime() {
        assertThat(home()).as("nobody said when he starts").isEmpty();
        ok(put(gerant, "/api/subcontracts/" + contract + "/facts", "{\"facts\":[" + start(today.plusDays(20)) + "],\"rev\":null}"));
        assertThat(home()).isEmpty();
        jdbc.update("insert into control_rule (org_id, code, mode, limit_value) values (?, 'SUB_NOT_READY', 'WARN', 30)", org);
        assertThat(home()).as("the company wants to know 30 days before").containsExactly(contract);
        jdbc.update("update control_rule set mode = 'OFF' where org_id = ?", org);
        assertThat(home()).isEmpty();
        jdbc.update("delete from control_rule where org_id = ?", org);
        id("insert into site_entry (id, org_id, project_id, kind, source, status, captured_at, author_id, decided_by, decided_at, quantity, uom, article_label, done_quantity, done_uom, contract_id) "
                + "values (gen_random_uuid(), ?, ?, 'WORK', 'web', 'ACCEPTED', now(), ?, ?, now(), 5, 'ML', 'Pose', 5, 'ML', ?::uuid) returning id", org, site, gerantId, gerantId, contract);
        assertThat(home()).as("the site works for him already").containsExactly(contract);
        assertThat(text(ready(), "$.sentence")).startsWith("Le travail a commencé");
        ok(validate(draft(10), null));
        assertThat(home()).as("said at the attachement, not every morning after it").isEmpty();
    }

    /** MB6: once, at the first one; the company may ask a reason or block. */
    @Test
    void theFirstAttachement_saysIt_once() {
        assertThat(points()).contains("SUB_NOT_READY", "SUB_NOT_SIGNED");
        assertThat(JsonPath.<List<String>>read(preview(), "$.points[?(@.code == 'SUB_NOT_READY')].text").getFirst()).startsWith("Premier attachement, et il manque encore :").doesNotContain("marqué signé").doesNotContain("acheteur public");
        jdbc.update("insert into control_rule (org_id, code, mode) values (?, 'SUB_NOT_READY', 'BLOCK')", org);
        String first = draft(10);
        refused(validate(first, "Pressé"), 409, "CONTROL_BLOCKED");
        jdbc.update("update control_rule set mode = 'REASON' where org_id = ?", org);
        refused(validate(first, null), 409, "CONTROL_REASON_NEEDED");
        ok(validate(first, "Le chantier attend"));
        assertThat(jdbc.queryForList("select reason from control_pass where org_id = ? and code = 'SUB_NOT_READY'", String.class, org)).containsExactly("Le chantier attend");
        assertThat(points()).as("the second one").doesNotContain("SUB_NOT_READY");
    }

    @Test
    void onlyWhoMayReadTheContract() {
        String url = "/api/subcontracts/" + contract + "/proofs/ready";
        assertThat(get(stranger(), url).statusCode()).isEqualTo(404);
        assertThat(get(member("CHEF_PROJET", otherSite), url).statusCode()).isEqualTo(404);
        assertThat(get(member("CHEF_CHANTIER", site), url).statusCode()).isEqualTo(403);
        ok(get(member("CHEF_PROJET", site), url));
        ok(put(gerant, "/api/subcontracts/" + contract + "/facts", "{\"facts\":[" + start(today) + "],\"rev\":null}"));
        assertThat(home()).containsExactly(contract);
        assertThat(home(member("CHEF_PROJET", otherSite))).isEmpty();
    }

    @Test
    void daysAreSaidTheWayPeopleSayThem() {
        LocalDate day = LocalDate.of(2026, 12, 26);
        assertThat(DayWords.near(LocalDate.of(2027, 1, 8), day)).isEqualTo("vendredi 8 janvier, dans 13 jours");
        assertThat(DayWords.near(LocalDate.of(2027, 1, 1), day)).isEqualTo("vendredi 1er janvier, dans 6 jours");
        assertThat(DayWords.near(LocalDate.of(2026, 12, 21), day)).isEqualTo("lundi 21 décembre, il y a 5 jours");
        assertThat(DayWords.near(day.plusDays(1), day)).isEqualTo("demain, dimanche 27 décembre");
        assertThat(DayWords.near(LocalDate.of(2027, 9, 1), day)).isEqualTo("mercredi 1er septembre 2027, dans 249 jours");
    }

    // ── helpers ──

    private String ready() { return ok(get(gerant, "/api/subcontracts/" + contract + "/proofs/ready")); }
    private List<String> codes() { return JsonPath.read(ready(), "$.missing[*].code"); }
    private List<String> texts() { return JsonPath.read(ready(), "$.missing[*].text"); }
    private List<String> home() { return home(gerant); }
    private List<String> home(String who) { return JsonPath.read(ok(get(who, "/api/home")), "$.lines[?(@.code == 'SUB_START')].target"); }
    private List<String> points() { return JsonPath.read(preview(), "$.points[*].code"); }
    private String line() { return text(ok(get(gerant, "/api/subcontracts/" + contract)), "$.lines[0].id"); }
    private String preview() { return ok(post(gerant, "/api/subcontracts/" + contract + "/attachments/preview?end=" + today, "[{\"contractLineId\":\"" + line() + "\",\"quantity\":10}]")); }
    private String draft(int quantity) { return text(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\"" + line() + "\",\"quantity\":" + quantity + "}]}")), "$.id"); }
    private HttpResponse<String> validate(String id, String why) { return post(gerant, "/api/subcontracts/attachments/" + id + "/validate?version=0", why == null ? "{}" : "{\"reason\":\"" + why + "\"}"); }
    private void sign() { ok(post(gerant, "/api/subcontracts/" + contract + "/proofs/sign", "{\"signedOn\":\"" + today.minusDays(1) + "\"}")); }
    private static String start(LocalDate day) { return "{\"kind\":\"START\",\"answer\":\"VALUE\",\"choice\":[\"DAY\"],\"day\":\"" + day + "\"}"; }

    private void guarantee(String answer) {
        Integer v = jdbc.queryForList("select version from sub_guarantee where contract_id = ?::uuid", Integer.class, contract).stream().findFirst().orElse(0);
        ok(put(gerant, "/api/subcontracts/" + contract + "/papers/guarantee", "{\"answer\":\"" + answer + "\",\"version\":" + v + "}"));
    }

    private void everyAnswer(LocalDate start) {
        List<String> facts = new java.util.ArrayList<>(Arrays.stream(ContractFacts.Kind.values()).filter(k -> k != ContractFacts.Kind.START).map(k -> "{\"kind\":\"" + k + "\",\"answer\":\"NOTHING\"}").toList());
        facts.add(start(start));
        ok(put(gerant, "/api/subcontracts/" + contract + "/facts", "{\"facts\":[" + String.join(",", facts) + "],\"rev\":null}"));
    }

    private void supply(String who) {
        for (SupplyTerms.Kind k : SupplyTerms.Kind.values()) jdbc.update("insert into sub_supply_term (org_id, contract_id, kind, who, created_by) values (?, ?::uuid, ?, ?, ?)", org, contract, k.name(), who, gerantId);
    }
}
