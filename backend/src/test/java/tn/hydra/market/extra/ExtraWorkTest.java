package tn.hydra.market.extra;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.market.MarketAccess;
import tn.hydra.support.ServerTest;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T122 (docs/modules/market/travaux-en-plus.md TP1 to TP7): the site writes the work the same day, the office asks the client, nothing is asked twice. Fake data only. */
class ExtraWorkTest extends ServerTest {

    private static final String API = "/api/extra-works";
    private final LocalDate today = LocalDate.now(MarketAccess.TUNIS);
    private UUID gerant, site, article, version;
    private String owner, chef, marketId;

    @BeforeEach
    void data() {
        gerant = company("SOC-A");
        site = project("PRJ-A", gerant);
        article = id("insert into project_article (org_id, project_id) values (?, ?) returning id", org, site);
        version = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'V1', 'ACTIVE') returning id", org, site);
        jdbc.update("insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price, article_id) values (?, ?, '101', 1, 'Pose PEHD', 'ML', 400, 20, ?)", org, version, article);
        UUID client = id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", org);
        owner = signIn(gerant);
        marketId = at(post(owner, "/api/markets", "{\"projectId\":\"" + site + "\",\"partyId\":\"" + client + "\",\"reference\":\"M-1\",\"vatRate\":0,\"retentionRate\":0,"
                + "\"retentionBase\":\"TTC\",\"rsRate\":0,\"vatWithholdingRate\":0,\"advanceAmount\":0,\"advanceRecoveryRate\":0}"), "$.id");
        chef = member("CHEF_CHANTIER", site);
    }

    // ---- Helpers ----

    private static String q(Object v) { return v == null ? "null" : "\"" + v + "\""; }

    private String cause() { return JsonPath.read(ok(get(chef, API + "/start?projectId=" + site)), "$.causes[0].id"); }

    private String work(UUID id, LocalDate day, String what, UUID art, String quantity, String unit, boolean sure, int v) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"day\":\"" + day + "\",\"causeId\":\"" + cause() + "\",\"what\":" + q(what) + ",\"articleId\":" + q(art) + ",\"quantity\":" + quantity
                + ",\"unit\":" + q(unit) + ",\"askedBy\":\"Le contrôleur\",\"sure\":" + sure + ",\"version\":" + v + "}";
    }

    private HttpResponse<String> send(String session, String json, int photos) { return form(session, API, "extra", json, "files", "image/png", photos); }

    private UUID noted(LocalDate day, String what, UUID art, String quantity, String unit) {
        UUID id = UUID.randomUUID();
        ok(send(chef, work(id, day, what, art, quantity, unit, false, 0), 1));
        return id;
    }

    private String row(UUID id) { return ok(get(owner, API + "/" + id)); }

    private String state(UUID id) { return JsonPath.read(row(id), "$.state"); }

    private BigDecimal found() {
        List<Object> all = JsonPath.read(ok(get(owner, "/api/claims")), "$.rows.items[?(@.kind == 'EXTRA_WORK' && @.state == 'FOUND')].amount");
        return all.isEmpty() ? null : new BigDecimal(all.getFirst().toString());
    }

    private HttpResponse<String> claim(UUID id, String amount, String dropReason) {
        return post(owner, "/api/claims", "{\"id\":\"" + id + "\",\"marketId\":\"" + marketId + "\",\"kind\":\"EXTRA_WORK\",\"amount\":" + amount + ",\"dropReason\":" + q(dropReason) + ",\"version\":0}");
    }

    private List<Integer> home(String code) { return JsonPath.read(ok(get(owner, "/api/home")), "$.lines[?(@.code == '" + code + "')].count"); }

    // ---- Tests ----

    /** TP1, TP2: the chef needs a photo, sees no price; the price of the article is already there for the office. */
    @Test
    void theSiteNotesIt_withoutSeeingAPrice() {
        UUID one = UUID.randomUUID();
        refused(send(chef, work(one, today, "Pose plus longue", article, "10", "ml", false, 0), 0), 409, "EXTRA_PHOTO_REQUIRED");
        ok(send(chef, work(one, today, "Pose plus longue", article, "10", "ml", false, 0), 1));
        ok(send(chef, work(one, today, "Pose plus longue", article, "10", "ml", false, 0), 1));                 // the network sent it twice
        String mine = ok(get(chef, API));
        assertThat(JsonPath.<Integer>read(mine, "$.rows.total")).isEqualTo(1);
        assertThat(JsonPath.<Object>read(mine, "$.amount")).isNull();
        assertThat(JsonPath.<Object>read(mine, "$.rows.items[0].price")).isNull();
        assertThat(new BigDecimal(JsonPath.read(ok(get(owner, API)), "$.amount").toString())).isEqualByComparingTo("200");
        assertThat(state(one)).isEqualTo("TO_ASK");
        assertThat(get(chef, API + "/" + one + "/files/" + JsonPath.<String>read(row(one), "$.files[0]")).statusCode()).isEqualTo(200);
        assertThat(get(chef, API + "/export").statusCode()).isEqualTo(200);
        assertThat(get(chef, "/api/history/EXTRA?id=" + one).body()).doesNotContain("Prix unitaire");
    }

    /** TP3: the mistakes of the site. */
    @Test
    void mistakesAreStopped_orCorrected() {
        UUID first = noted(today, "Traversée de route", null, "2", "u");
        refused(send(chef, work(UUID.randomUUID(), today, "traversée de route", null, "3", "u", false, 0), 1), 409, "EXTRA_TWIN");
        ok(send(chef, work(UUID.randomUUID(), today, "traversée de route", null, "3", "u", true, 0), 1));
        refused(send(chef, work(UUID.randomUUID(), today.plusDays(1), "Autre", null, "1", "u", false, 0), 1), 400, "EXTRA_DAY");
        refused(send(chef, work(UUID.randomUUID(), today, "Autre", null, "0", "u", false, 0), 1), 400, "EXTRA_QUANTITY");
        refused(send(chef, work(UUID.randomUUID(), today, "Autre", UUID.randomUUID(), "1", "u", false, 0), 1), 400, "EXTRA_ARTICLE");
        ok(put(chef, API + "/" + first, work(first, today, "Traversée de route", null, "4", "u", false, 0)));
        refused(put(chef, API + "/" + first, work(first, today, "Traversée de route", null, "5", "u", false, 0)), 409, "EXTRA_OLD_VERSION");
        refused(post(member("INGENIEUR", site), API + "/" + first + "/cancel", "{\"reason\":\"Erreur\",\"version\":1}"), 409, "EXTRA_NOT_YOURS");
        ok(post(chef, API + "/" + first + "/cancel", "{\"reason\":\"Noté deux fois\",\"version\":1}"));
        assertThat(state(first)).isEqualTo("CANCELLED");
        refused(put(chef, API + "/" + first, work(first, today, "Traversée de route", null, "5", "u", false, 2)), 409, "EXTRA_STATE");
    }

    /** TP5, TP6, TP7: a price, one request for all, the letter with each line, and back when the request is cancelled. */
    @Test
    void theOfficeGivesThePrice_andAsksOnce() {
        UUID known = noted(today.minusDays(10), "Pose plus longue", article, "10", "ML"), other = noted(today.minusDays(2), "Démolition d'un mur", null, "3", "m3");
        assertThat(JsonPath.<Boolean>read(row(known), "$.late")).isTrue();
        assertThat(state(other)).isEqualTo("TO_PRICE");
        assertThat(home("EXTRA_PRICE")).containsExactly(1);
        assertThat(found()).as("the one without a price does not hold the other").isEqualByComparingTo("200");
        refused(put(chef, API + "/" + other + "/price", "{\"price\":50,\"version\":0}"), 403, "");
        ok(put(owner, API + "/" + other + "/price", "{\"price\":50,\"version\":0}"));
        assertThat(home("EXTRA_PRICE")).isEmpty();
        assertThat(found()).isEqualByComparingTo("350");

        UUID claim = UUID.randomUUID();
        ok(claim(claim, "350", null));
        assertThat(found()).isNull();
        refused(claim(UUID.randomUUID(), "350", null), 409, "CLAIM_NO_EXTRA");
        assertThat(state(known)).isEqualTo("LETTER");
        refused(put(owner, API + "/" + known + "/price", "{\"price\":70,\"version\":1}"), 409, "EXTRA_STATE");
        jdbc.update("update bordereau_line set unit_price = 99 where version_id = ?", version);
        assertThat(new BigDecimal(JsonPath.read(row(known), "$.price").toString())).as("what was asked does not move").isEqualByComparingTo("20");
        String letter = ok(post(owner, "/api/letters/prepare", "{\"code\":\"EXTRA_WORK\",\"claimId\":\"" + claim + "\"}"));
        assertThat(JsonPath.<String>read(letter, "$.body")).contains("Pose plus longue, 10 ML x 20 = 200 TND (demandé par Le contrôleur)", "Démolition d'un mur").doesNotContain("[à compléter");

        ok(form(chef, API + "/" + known + "/files?orderRef=OS-7", "none", "{}", "file", "image/png", 1));       // the written order arrives after
        assertThat(JsonPath.<String>read(row(known), "$.orderRef")).isEqualTo("OS-7");
        ok(post(owner, "/api/claims/" + claim + "/asked", "{\"on\":\"" + today + "\",\"version\":0}"));
        assertThat(state(known)).isEqualTo("WAITING");
        assertThat(JsonPath.<Boolean>read(row(known), "$.late")).isFalse();
        ok(post(owner, "/api/claims/" + claim + "/cancel", "{\"reason\":\"Mauvais montant\",\"version\":1}"));
        assertThat(state(known)).isEqualTo("TO_ASK");
        assertThat(found()).isEqualByComparingTo("350");
    }

    @Test
    void theCompanyMayDecideNotToAsk_andChangeItsMind() {
        UUID one = noted(today, "Petit terrassement", null, "1", "h");
        refused(post(owner, API + "/" + one + "/drop", "{\"version\":0}"), 400, "REASON_REQUIRED");
        ok(post(owner, API + "/" + one + "/drop", "{\"reason\":\"Geste commercial\",\"version\":0}"));
        assertThat(state(one)).isEqualTo("DROPPED");
        ok(post(owner, API + "/" + one + "/take-back", "{\"version\":1}"));
        assertThat(state(one)).isEqualTo("TO_PRICE");
    }

    /** The days and the photo change from company to company. */
    @Test
    void theRulesBelongToTheCompany() {
        refused(put(chef, API + "/settings", "{\"askDays\":3,\"needPhoto\":false}"), 403, "");
        ok(put(owner, API + "/settings", "{\"askDays\":3,\"needPhoto\":false}"));
        UUID one = UUID.randomUUID();
        ok(send(chef, work(one, today.minusDays(4), "Sans photo", null, "1", "h", false, 0), 0));
        assertThat(JsonPath.<Boolean>read(row(one), "$.late")).isTrue();
        assertThat(get(owner, "/api/history/COMPANY").statusCode()).isEqualTo(200);
    }

    @Test
    void whoHasNoRight_andAnotherCompany_getNothing() {
        UUID one = noted(today, "Traversée", null, "2", "u");
        assertThat(get(member("MAGASIN", site), API).statusCode()).isEqualTo(403);
        UUID hidden = project("PRJ-B", gerant);
        String elsewhere = member("CHEF_CHANTIER", hidden);
        assertThat(JsonPath.<Integer>read(ok(get(elsewhere, API)), "$.rows.total")).isZero();
        assertThat(get(elsewhere, API + "/" + one).statusCode()).isEqualTo(404);
        String mine = work(UUID.randomUUID(), today, "Volé", null, "1", "u", false, 0);
        assertThat(send(elsewhere, mine, 1).statusCode()).isEqualTo(404);
        String stranger = signIn(company("SOC-B"));
        assertThat(get(stranger, API + "/" + one).statusCode()).isEqualTo(404);
        assertThat(JsonPath.<Integer>read(ok(get(stranger, API)), "$.rows.total")).isZero();
    }
}
