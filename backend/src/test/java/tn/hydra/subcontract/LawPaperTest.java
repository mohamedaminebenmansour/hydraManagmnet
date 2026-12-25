package tn.hydra.subcontract;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** T166 (docs/modules/subcontract/papiers-du-sous-traitant.md PL-1 to PL-5): asked before paying, said, never blocking, and no word about the law. Invented data only. */
class LawPaperTest extends WebCompany {

    private static final String NOT_SAID = "personne n'a dit si ses ouvriers sont payés", NO_GUARANTEE = "personne n'a dit s'il y a une garantie";

    private UUID st;
    private String contract, line;

    @BeforeEach
    void contract() {
        st = party("SUB", "ST-1");
        String c = ok(post(gerant, "/api/subcontracts", "{\"reference\":\"ST-A-1\",\"title\":\"Tranchée\",\"projectId\":\"" + site + "\",\"partyId\":\"" + st
                + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":0,\"advanceCapRate\":10,\"supplyRule\":\"ASK\",\"note\":null,"
                + "\"lines\":[{\"designation\":\"Tranchée\",\"unit\":\"m³\",\"quantity\":5000,\"unitPrice\":10}]}"));
        contract = text(c, "$.id");
        line = text(ok(get(gerant, "/api/subcontracts/" + contract)), "$.lines[0].id");
    }

    /** « Done »: nobody said: the payment says it, and leaves all the same. Answered: silence. */
    @Test
    void nobodySaid_thePaymentWarns_andStillLeaves_thenTheAnswersEndIt() {
        assertThat(check(100)).as("no work yet: nothing to ask").doesNotContain(NOT_SAID).doesNotContain(NO_GUARANTEE);
        String s1 = work(100), s2 = work(200);
        assertThat(check(500)).contains(NO_GUARANTEE).contains(NOT_SAID + " pour les situations n° 1, n° 2.").doesNotContain("\"level\":\"BLOCK\"");
        ok(pay(500));
        assertThat(jdbc.queryForList("select code from control_pass where org_id = ? and code in ('SUB_GUARANTEE', 'SUB_WORKERS_PAID') and mode = 'WARN' order by code", String.class, org))
                .containsExactly("SUB_GUARANTEE", "SUB_WORKERS_PAID");

        ok(guarantee("GIVEN", "6000.500", today.plusDays(90).toString(), 0));
        ok(workers(gerant, s1, "\"YES\"", 0));
        ok(workers(gerant, s2, "\"NO\"", 0));
        assertThat(check(500)).doesNotContain(NO_GUARANTEE).doesNotContain(NOT_SAID).contains("« pas encore payés » pour la situation n° 2.");
        ok(workers(gerant, s2, "\"YES\"", 1));
        assertThat(check(500)).doesNotContain("ouvriers").doesNotContain("garantie");
        String page = papers(gerant);
        assertThat(num(page, "$.guarantee.amount")).isEqualByComparingTo("6000.500");
        assertThat(JsonPath.<List<Integer>>read(page, "$.situations[*].number")).containsExactly(2, 1);
    }

    /** Only the situations that this payment can be about: what is fully paid is not asked again, neither is the starting position. */
    @Test
    void aPaidSituation_isNotAskedAgain() {
        work(100);
        approve(text(ok(pay(1000)), "$.id"), "CASH_MOVEMENT", gerant);
        assertThat(check(100)).doesNotContain(NOT_SAID);
        work(100);
        assertThat(check(100)).contains(NOT_SAID + " pour la situation n° 2.");
        assertThat(ok(get(gerant, checkPath(100) + "&moneyKind=ADVANCE"))).as("an advance pays no work").doesNotContain(NOT_SAID);
    }

    @Test
    void aGuaranteeMissing_orOver_isSaid() {
        work(100);
        ok(guarantee("MISSING", null, null, 0));
        assertThat(check(100)).contains("« pas encore reçue »");
        ok(guarantee("GIVEN", null, today.minusDays(1).toString(), 1));
        assertThat(check(100)).contains("la garantie est finie depuis le");
        assertThat(JsonPath.<Boolean>read(papers(gerant), "$.guarantee.ended")).isTrue();
        ok(guarantee("NOT_NEEDED", "500", today.toString(), 2));
        assertThat(check(100)).doesNotContain("garantie");
        assertThat(JsonPath.<Object>read(papers(gerant), "$.guarantee.amount")).as("not needed: no amount is kept").isNull();
        ok(put(gerant, "/api/subcontracts/" + contract + "/papers/guarantee", "{\"answer\":null,\"version\":3}"));
        assertThat(check(100)).contains(NO_GUARANTEE);
    }

    /** The owner's order: warnings only. No setting can make them ask a reason or refuse; a company may silence them. */
    @ParameterizedTest
    @ValueSource(strings = {"SUB_GUARANTEE", "SUB_WORKERS_PAID"})
    void noSetting_canMakeThemBlock(String code) {
        work(100);
        for (String mode : List.of("BLOCK", "REASON")) refused(put(gerant, "/api/controls/" + code, "{\"mode\":\"" + mode + "\",\"fromAmount\":0,\"limit\":null}"), 400, "CONTROL_WARN_ONLY");
        String text = code.equals("SUB_GUARANTEE") ? NO_GUARANTEE : NOT_SAID;
        assertThat(check(100)).contains(text);
        ok(put(gerant, "/api/controls/" + code, "{\"mode\":\"OFF\",\"fromAmount\":0,\"limit\":null}"));
        assertThat(check(100)).doesNotContain(text);
    }

    @Test
    void thePaper_followsTheAnswer_andIsFiledInDocuments() {
        String s = work(100), url = "/api/subcontracts/attachments/" + s + "/workers-paid/file", own = "/api/subcontracts/" + contract + "/papers/guarantee/file";
        refused(paper(url), 409, "SUB_PAPER_ANSWER_FIRST");
        refused(paper(own), 409, "SUB_PAPER_ANSWER_FIRST");
        ok(workers(gerant, s, "\"YES\"", 0));
        ok(guarantee("GIVEN", "10", null, 0));
        ok(paper(url));
        ok(paper(own));
        String page = papers(gerant);
        assertThat(text(page, "$.situations[0].documentId")).isNotBlank();
        assertThat(text(page, "$.guarantee.documentId")).isNotBlank();
        assertThat(jdbc.queryForList("select title from document where org_id = ? order by title", String.class, org)).containsExactly("Garantie ST-A-1", "Ouvriers payés ST-A-1 situation 1");
    }

    @Test
    void whoMayRead_whoMaySay_andWhatIsRefused() {
        String s = work(100), chef = member("CHEF_PROJET", site), elsewhere = member("CHEF_PROJET", otherSite), store = member("MAGASIN", site), sub = member("SOUS_TRAITANT", site);
        ok(workers(chef, s, "\"YES\"", 0));
        for (String who : List.of(store, sub)) {
            assertThat(get(who, "/api/subcontracts/" + contract + "/papers").statusCode()).isEqualTo(403);
            assertThat(workers(who, s, "\"NO\"", 1).statusCode()).isEqualTo(403);
        }
        for (String who : List.of(elsewhere, stranger())) {
            assertThat(get(who, "/api/subcontracts/" + contract + "/papers").statusCode()).isEqualTo(404);
            assertThat(workers(who, s, "\"NO\"", 1).statusCode()).isEqualTo(404);
            assertThat(put(who, "/api/subcontracts/" + contract + "/papers/guarantee", "{\"answer\":\"MISSING\",\"version\":0}").statusCode()).isEqualTo(404);
        }
        refused(guarantee("GIVEN", "0", null, 0), 400, "SUB_GUARANTEE_AMOUNT");
        refused(guarantee("GIVEN", "1.0005", null, 0), 400, "SUB_GUARANTEE_AMOUNT");
        refused(guarantee("GIVEN", null, "1026-01-01", 0), 400, "SUB_GUARANTEE_DATE");
        refused(guarantee("MAYBE", null, null, 0), 400, "SUB_PAPER_ANSWER");
        String draft = text(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments", quantity(10))), "$.id");
        refused(workers(gerant, draft, "\"YES\"", 0), 409, "SUB_WORKERS_NOT_VALIDATED");
    }

    /** Two people at the same moment: one answer is kept, the other person reads again. */
    @Test
    void twoPeopleAtOnce_oneIsToldToReadAgain() {
        String s = work(100), second = signIn(user("OWNER", true));
        for (int seen : new int[]{0, 1}) {
            List<Integer> codes = Stream.of(CompletableFuture.supplyAsync(() -> workers(gerant, s, "\"YES\"", seen)), CompletableFuture.supplyAsync(() -> workers(second, s, "\"NO\"", seen)))
                    .toList().stream().map(CompletableFuture::join).map(HttpResponse::statusCode).sorted().toList();
            assertThat(codes).containsExactly(204, 409);
        }
    }

    /** « No lawyer has answered yet »: what HYDRA says never names a law, a rate or a duty. */
    @Test
    void theWarnings_neverSayWhatTheLawAsks() {
        work(100);
        List<String> said = JsonPath.<List<String>>read(check(100), "$.lines[*].text").stream().filter(t -> t.startsWith("Contrat ")).toList();
        assertThat(said).as("guarantee, workers paid, and no answer to his statement (T169)").hasSize(3);
        assertThat(String.join(" ", said).toLowerCase()).doesNotContain("la loi").doesNotContain("obligatoire").doesNotContain("décret").doesNotContain("20 %").doesNotContain("article");
    }

    private String work(int m3) {
        String a = text(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments", quantity(m3))), "$.id");
        ok(post(gerant, "/api/subcontracts/attachments/" + a + "/validate?version=" + jdbc.queryForObject("select version from sub_attachment where id = ?::uuid", Integer.class, a), "{}"));
        return a;
    }

    private String quantity(int m3) { return "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\"" + line + "\",\"quantity\":" + m3 + "}]}"; }

    private HttpResponse<String> paper(String url) { return form(gerant, url, null, null, "file", "image/png", 1); }

    private String papers(String who) { return ok(get(who, "/api/subcontracts/" + contract + "/papers")); }

    private HttpResponse<String> workers(String who, String situation, String answer, int version) {
        return put(who, "/api/subcontracts/attachments/" + situation + "/workers-paid", "{\"answer\":" + answer + ",\"version\":" + version + "}");
    }

    private HttpResponse<String> guarantee(String answer, String amount, String until, int version) {
        return put(gerant, "/api/subcontracts/" + contract + "/papers/guarantee",
                "{\"answer\":\"" + answer + "\",\"amount\":" + amount + ",\"until\":" + (until == null ? "null" : "\"" + until + "\"") + ",\"version\":" + version + "}");
    }

    private String checkPath(int amount) { return "/api/cash/operations/check?kind=OUT&amount=" + amount + "&date=" + today + "&fromPotId=" + bank + "&projectId=" + site + "&partyId=" + st; }

    private String check(int amount) { return ok(get(gerant, checkPath(amount))); }

    private HttpResponse<String> pay(int amount) {
        return post(gerant, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":" + amount + ",\"date\":\"" + today + "\",\"fromPotId\":\"" + bank
                + "\",\"projectId\":\"" + site + "\",\"partyId\":\"" + st + "\",\"label\":\"Situation\",\"paymentMode\":\"VIREMENT\",\"paymentRef\":\"V-1\",\"factureId\":null}");
    }
}
