package tn.hydra.guard;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T96 (docs/modules/market/preuves-avant-facturation.md PF1 to PF5, docs/modules/platform/controles.md CT1 to CT5). */
class BillingProofTest extends ServerTest {

    private final LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis"));
    private String market;
    private List<String> keys;
    private String pressure;

    @BeforeEach
    void market() {
        company("SOC-A");
        bordereau();
        UUID client = id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", org);
        market = JsonPath.read(ok(post(owner, "/api/markets", "{\"projectId\":\"" + site + "\",\"partyId\":\"" + client + "\",\"reference\":\"M-1\",\"vatRate\":19,\"retentionRate\":10,"
                + "\"retentionBase\":\"TTC\",\"rsRate\":1.5,\"vatWithholdingRate\":25,\"advanceAmount\":0,\"advanceRecoveryRate\":0}")), "$.id");
        keys = JsonPath.read(ok(get(owner, "/api/markets/" + market)), "$.lines[*].key");
        pressure = test("Pression");
    }

    /** PF1: HYDRA proposes by the words, a person confirms; only then the bill is told. PF2, PF4: two reports add up, a refused one covers nothing. */
    @Test
    void aTestIsAsked_onlyOnceAPersonSaidIt_andTheReportsCoverTheirQuantity() {
        String page = ok(get(owner, "/api/quality/tests?projectId=" + site));
        assertThat(state(page, 0, "Pression")).isEqualTo("PROPOSED");
        assertThat(state(page, 1, "Pression")).isEqualTo("NONE");
        assertThat(texts(preview("400"), "TEST_MISSING")).isEmpty();

        need(keys.get(0), pressure, "true");
        assertThat(texts(preview("400"), "TEST_MISSING")).containsExactly("« Pose conduite PEHD DN110 », essai « Pression » : aucun PV conforme.");
        report(pressure, false, "400");
        report(pressure, true, "150");
        assertThat(texts(preview("400"), "TEST_MISSING").getFirst()).contains("PV conforme pour 150 sur 400 ML").contains("un essai n'est pas conforme");
        String second = report(pressure, true, "250");
        assertThat(texts(preview("400"), "TEST_MISSING")).isEmpty();
        assertThat(texts(preview("401"), "TEST_MISSING")).hasSize(1);

        // A report is cancelled with a reason, never changed.
        refused(post(owner, "/api/quality/tests/" + second + "/cancel", "{\"reason\":\"\"}"), 400, "REASON_REQUIRED");
        assertThatThrownBy(() -> jdbc.update("update quality_test set quantity = 9999 where id = ?::uuid", second)).hasMessageContaining("SIGNED_PAPER_LOCKED");
        ok(file(owner, "/api/quality/tests/" + second + "/file", "pv.pdf"));
        refused(file(owner, "/api/quality/tests/" + second + "/file", "pv.pdf"), 409, "SCAN_EXISTS");
        refused(file(owner, "/api/quality/tests/" + report(pressure, true, "1") + "/file", "pv.exe"), 400, "FILE_TYPE_NOT_ALLOWED");
        ok(post(owner, "/api/quality/tests/" + second + "/cancel", "{\"reason\":\"Mauvais article\"}"));
        assertThat(texts(preview("400"), "TEST_MISSING")).hasSize(1);
        report(pressure, true, null);
        assertThat(texts(preview("1000"), "TEST_MISSING")).isEmpty();
        need(keys.get(0), pressure, "false");
        assertThat(state(ok(get(owner, "/api/quality/tests?projectId=" + site)), 0, "Pression")).isEqualTo("NO");
    }

    /** CT2, CT3, CT4: nothing, warn, reason, block; the « from » amount; and what is kept. */
    @Test
    void theCompanyDecides_whatHappens() {
        need(keys.get(0), pressure, "true");
        rule(Control.ATTACHMENT_UNSIGNED, "OFF", "0", null);
        String draft = draft("40");                                       // 40 × 20 = 800 TND without a report
        rule(Control.TEST_MISSING, "BLOCK", "1000", null);
        assertThat(texts(preview("40"), "TEST_MISSING")).as("below 1 000 TND nothing is said").isEmpty();
        rule(Control.TEST_MISSING, "BLOCK", "800", null);
        refused(issue(draft, null), 409, "CONTROL_BLOCKED");
        refused(issue(draft, "Urgent"), 409, "CONTROL_BLOCKED");
        rule(Control.TEST_MISSING, "REASON", "0", null);
        refused(issue(draft, null), 409, "CONTROL_REASON_NEEDED");
        ok(issue(draft, "PV attendu du laboratoire lundi"));
        String passes = ok(get(owner, "/api/controls/passes"));
        assertThat(JsonPath.<List<String>>read(passes, "$.items[*].code")).containsExactly("TEST_MISSING");
        assertThat(JsonPath.<String>read(passes, "$.items[0].reason")).isEqualTo("PV attendu du laboratoire lundi");
        assertThatThrownBy(() -> jdbc.update("delete from control_pass where org_id = ?", org)).hasMessageContaining("SIGNED_PAPER_LOCKED");
    }

    /** PF3, PF5: the signed cumul is the reference, before the bill and after it. */
    @Test
    void theSignedAttachement_isTheReference() {
        assertThat(texts(preview("400"), "ATTACHMENT_UNSIGNED")).hasSize(1);
        String draft = draft("400");
        String sid = JsonPath.read(ok(sign(draft, "390", "SOC-A")), "$.id");
        assertThat(texts(preview("400"), "ATTACHMENT_UNSIGNED")).isEmpty();
        assertThat(texts(preview("400"), "SIGNED_DIFFERENT").getFirst()).contains("400 au lieu de 390");
        assertThat(texts(preview("390"), "SIGNED_DIFFERENT")).isEmpty();
        assertThat(texts(preview("390"), "SIGNED_OTHER_NAME")).isEmpty();
        refused(sign(draft, "1", "SOC-A"), 409, "SIGNED_EXISTS");
        assertThatThrownBy(() -> jdbc.update("update mkt_signed_line set quantity = 400 where signed_id = ?::uuid", sid)).hasMessageContaining("SIGNED_PAPER_LOCKED");

        ok(issue(draft, null));                                            // the default only warns
        String page = ok(get(owner, "/api/markets/" + market + "/signed"));
        assertThat(num(page, "$.papers[0].differences[0].signed")).isEqualByComparingTo("390");
        assertThat(num(page, "$.papers[0].differences[0].billed")).isEqualByComparingTo("400");
        ok(file(owner, "/api/markets/signed/" + sid + "/file", "attachement.pdf"));
        assertThat(JsonPath.<String>read(ok(get(owner, "/api/markets/" + market + "/signed")), "$.papers[0].documentId")).isNotNull();

        // Another name than ours; a groupement of the company is ours too.
        ok(post(owner, "/api/markets/signed/" + sid + "/cancel", "{\"reason\":\"Mauvais papier\"}"));
        String next = draft("10");
        ok(sign(next, "410", "SOC-B"));
        assertThat(texts(preview("10"), "SIGNED_OTHER_NAME")).hasSize(1);
        jdbc.update("insert into groupement (org_id, nom, type) values (?, 'SOC-B', 'SOLIDAIRE')", org);
        assertThat(texts(preview("10"), "SIGNED_OTHER_NAME")).isEmpty();
    }

    /** PF5: a paper names the articles of its period. Work billed before is not a difference; work of this period that the paper does not name is one. */
    @Test
    void anArticleThePaperDoesNotName_keepsItsCumul() {
        ok(issue(draft("400"), null));
        String next = JsonPath.read(ok(post(owner, "/api/markets/" + market + "/decomptes", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"key\":\"" + keys.get(1) + "\",\"quantity\":2}]}")), "$.id");
        ok(post(owner, "/api/markets/decomptes/" + next + "/signed", "{\"signedOn\":\"" + today + "\",\"signatory\":\"MO-A\",\"lines\":[{\"key\":\"" + keys.get(1) + "\",\"quantity\":2}]}"));
        String signed = "/api/markets/" + market + "/signed";
        assertThat(JsonPath.<List<Object>>read(ok(get(owner, signed)), "$.papers[0].differences")).isEmpty();
        assertThat(texts(preview("0"), "SIGNED_DIFFERENT").getFirst()).contains("0 au lieu de 2");
        assertThat(texts(preview("50"), "SIGNED_DIFFERENT").getFirst()).contains("450 au lieu de 400");
    }

    /** Rights and companies: the conducteur writes reports and papers but does not change the settings; another company sees nothing. */
    @Test
    void rights_andTheOtherCompany() {
        String conducteur = signIn(user("CONDUCTEUR")), hse = signIn(user("HSE")), draft = draft("10");
        ok(get(conducteur, "/api/quality/tests?projectId=" + site));
        ok(put(conducteur, "/api/quality/needs?projectId=" + site, "[{\"articleId\":\"" + keys.get(0) + "\",\"testId\":\"" + pressure + "\",\"needed\":true}]"));
        assertThat(get(conducteur, "/api/controls").statusCode()).isEqualTo(403);
        assertThat(put(conducteur, "/api/controls/TEST_MISSING", "{\"mode\":\"OFF\"}").statusCode()).isEqualTo(403);
        assertThat(get(hse, "/api/quality/tests?projectId=" + site).statusCode()).isEqualTo(403);
        assertThat(get(hse, "/api/markets/" + market + "/signed").statusCode()).isEqualTo(403);
        assertThat(sign(hse, draft, "10", "SOC-A").statusCode()).isEqualTo(403);
        ok(sign(conducteur, draft, "10", "SOC-A"));

        UUID ours = org, ourSite = site;
        String ourMarket = market;
        company("SOC-B");
        assertThat(get(owner, "/api/quality/tests?projectId=" + ourSite).statusCode()).isEqualTo(404);
        assertThat(get(owner, "/api/markets/" + ourMarket + "/signed").statusCode()).isEqualTo(404);
        assertThat(sign(owner, draft, "10", "SOC-B").statusCode()).isEqualTo(404);
        rule(Control.TEST_MISSING, "BLOCK", "0", null);
        assertThat(jdbc.queryForObject("select count(*) from control_rule where org_id = ?", Integer.class, ours)).isZero();
    }

    /** CT5: the lists and the wrong values of the settings screen. */
    @Test
    void theLists_areTheCompanys() {
        ok(post(owner, "/api/controls/lists/TEST", "{\"label\":\"Fumée\",\"words\":\"regard\"}"));
        refused(post(owner, "/api/controls/lists/TEST", "{\"label\":\"fumée\"}"), 409, "LIST_LABEL_TAKEN");
        assertThat(state(ok(get(owner, "/api/quality/tests?projectId=" + site)), 1, "Fumée")).isEqualTo("PROPOSED");
        ok(put(owner, "/api/controls/lists/TEST/" + test("Fumée"), "{\"label\":\"Fumée\",\"words\":\"regard\",\"stopped\":true}"));
        assertThat(JsonPath.<List<Object>>read(ok(get(owner, "/api/quality/tests?projectId=" + site)), "$.articles[1].needs[?(@.state == 'PROPOSED')]")).isEmpty();
        refused(put(owner, "/api/controls/TEST_MISSING", "{\"mode\":\"WARN\",\"fromAmount\":-1}"), 400, "CONTROL_AMOUNT_INVALID");
        refused(put(owner, "/api/controls/TEST_MISSING", "{\"fromAmount\":1}"), 400, "CONTROL_MODE_INVALID");
        refused(put(owner, "/api/controls/ORDER_DUPLICATE", "{\"mode\":\"WARN\",\"limit\":99999}"), 400, "CONTROL_LIMIT_INVALID");
    }

    private String test(String label) {
        return JsonPath.<List<String>>read(ok(get(owner, "/api/controls")), "$.tests[?(@.label == '" + label + "')].id").getFirst();
    }

    private String state(String page, int article, String label) {
        return JsonPath.<List<String>>read(page, "$.articles[" + article + "].needs[?(@.testId == '" + test(label) + "')].state").getFirst();
    }

    private void need(String article, String test, String needed) {
        ok(put(owner, "/api/quality/needs?projectId=" + site, "[{\"articleId\":\"" + article + "\",\"testId\":\"" + test + "\",\"needed\":" + needed + "}]"));
    }

    private String report(String test, boolean conform, String quantity) {
        return JsonPath.read(ok(post(owner, "/api/quality/tests", "{\"projectId\":\"" + site + "\",\"articleId\":\"" + keys.get(0) + "\",\"testId\":\"" + test + "\",\"testedOn\":\"" + today
                + "\",\"conform\":" + conform + ",\"quantity\":" + quantity + "}")), "$.id");
    }

    private String preview(String quantity) {
        return ok(post(owner, "/api/markets/" + market + "/decomptes/preview", "[{\"key\":\"" + keys.get(0) + "\",\"quantity\":" + quantity + "}]"));
    }

    private static List<String> texts(String preview, String code) {
        return JsonPath.read(preview, "$.points[?(@.code == '" + code + "')].text");
    }

    private String draft(String quantity) {
        return JsonPath.read(ok(post(owner, "/api/markets/" + market + "/decomptes", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"key\":\"" + keys.get(0) + "\",\"quantity\":" + quantity + "}]}")), "$.id");
    }

    private HttpResponse<String> issue(String decompte, String reason) {
        return post(owner, "/api/markets/decomptes/" + decompte + "/issue", "{\"version\":0,\"reason\":" + (reason == null ? null : "\"" + reason + "\"") + "}");
    }

    private HttpResponse<String> sign(String decompte, String cumul, String name) { return sign(owner, decompte, cumul, name); }

    private HttpResponse<String> sign(String session, String decompte, String cumul, String name) {
        return post(session, "/api/markets/decomptes/" + decompte + "/signed", "{\"signedOn\":\"" + today + "\",\"signatory\":\"MO-A\",\"inNameOf\":\"" + name + "\",\"lines\":[{\"key\":\"" + keys.get(0)
                + "\",\"quantity\":" + cumul + "}]}");
    }
}
