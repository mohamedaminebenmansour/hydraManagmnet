package tn.hydra.quality.site;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.ServerTest;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T123 (docs/modules/market/essais-chantier.md EC1 to EC8): noted with the phone, checked by another person, then a report. Fake data only. */
class SiteTestTest extends ServerTest {

    private static final String API = "/api/site-tests";
    private final LocalDate today = SiteTestQuery.today();
    private UUID gerant, site, article;
    private String owner, chef;

    @BeforeEach
    void data() {
        gerant = company("SOC-A");
        site = project("PRJ-A", gerant);
        article = id("insert into project_article (org_id, project_id) values (?, ?) returning id", org, site);
        UUID version = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'V1', 'ACTIVE') returning id", org, site);
        jdbc.update("insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price, article_id) values (?, ?, '101', 1, 'Pose de conduite PEHD', 'ML', 400, 20, ?)", org, version, article);
        owner = signIn(gerant);
        chef = member("CHEF_CHANTIER", site);
    }

    // ---- Helpers ----

    private static String q(Object v) { return v == null ? "null" : "\"" + v + "\""; }

    private String kind(String label, String path) { return JsonPath.<List<Object>>read(ok(get(owner, API + "/options")), "$.kinds[?(@.label == '" + label + "')]" + path).getFirst().toString(); }

    private String pressure() { return kind("Pression", ".id"); }

    private String drop() { return kind("Pression", ".measures[2].id"); }

    /** value: the pressure lost, when it is a pressure test. */
    private String test(UUID id, String kind, String place, Boolean conform, String value, String note, String more, int version) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"articleId\":\"" + article + "\",\"testId\":\"" + kind + "\",\"day\":\"" + today + "\",\"place\":" + q(place) + ",\"quantity\":250,\"conform\":" + conform
                + ",\"note\":" + q(note) + ",\"values\":[" + (value == null ? "" : "{\"measureId\":\"" + drop() + "\",\"value\":" + value + "}") + "],\"version\":" + version + more + "}";
    }

    private HttpResponse<String> send(String session, String json, int photos) { return form(session, API, "test", json, "files", "image/png", photos); }

    private UUID noted(Boolean conform, String place) {
        UUID id = UUID.randomUUID();
        ok(send(chef, test(id, pressure(), place, conform, "0.1", null, "", 0), 1));
        return id;
    }

    private String state(UUID id) { return JsonPath.read(ok(get(owner, API + "/" + id)), "$.state"); }

    private int reports() { return JsonPath.<List<Object>>read(ok(get(owner, "/api/quality/tests?projectId=" + site)), "$.reports").size(); }

    private List<Integer> home(String session, String code) { return JsonPath.read(ok(get(session, "/api/home")), "$.lines[?(@.code == '" + code + "')].count"); }

    // ---- Tests ----

    /** EC1, EC5: it covers nothing before the check, then it is one report with its photo. */
    @Test
    void theSiteNotes_anotherPersonChecks_thenItIsAReport() {
        UUID one = UUID.randomUUID();
        String body = test(one, pressure(), "Regard 4", true, "0.1", null, ",\"witness\":\"Le contrôleur\"", 0);
        refused(send(chef, body, 0), 409, "SITE_TEST_PHOTO");
        ok(send(chef, body, 1));
        ok(send(chef, body, 1));                                                                                // the network sent it twice
        assertThat(JsonPath.<Integer>read(ok(get(chef, API)), "$.total")).isEqualTo(1);
        assertThat(state(one)).isEqualTo("TO_CHECK");
        assertThat(reports()).isZero();
        assertThat(home(owner, "SITE_TEST_CHECK")).containsExactly(1);
        assertThat(home(chef, "SITE_TEST_CHECK")).isEmpty();
        refused(post(chef, API + "/" + one + "/accept", "{\"version\":0}"), 403, "");
        ok(post(owner, API + "/" + one + "/accept", "{\"version\":0}"));
        assertThat(state(one)).isEqualTo("REPORT");
        String page = ok(get(owner, "/api/quality/tests?projectId=" + site));
        assertThat(JsonPath.<String>read(page, "$.reports[0].note")).isEqualTo("Baisse de pression 0,1 bar. Regard 4");
        assertThat(JsonPath.<String>read(page, "$.reports[0].documentId")).isNotNull();
        refused(put(chef, API + "/" + one, body), 409, "SITE_TEST_STATE");
        ok(form(chef, API + "/" + one + "/files", "none", "{}", "file", "image/png", 1));                      // the signed paper comes after
        ok(post(owner, "/api/quality/tests/" + JsonPath.<String>read(page, "$.reports[0].id") + "/cancel", "{\"reason\":\"Mauvais article\"}"));
        assertThat(state(one)).isEqualTo("CANCELLED");
        assertThat(get(chef, "/api/history/SITE_TEST?id=" + one).statusCode()).isEqualTo(200);
    }

    /** EC6: given back with a reason, corrected by the author. */
    @Test
    void aMistakeGoesBackToTheAuthor() {
        UUID one = noted(true, "Regard 4");
        refused(post(owner, API + "/" + one + "/give-back", "{\"version\":0}"), 400, "REASON_REQUIRED");
        ok(post(owner, API + "/" + one + "/give-back", "{\"reason\":\"La photo ne montre pas le manomètre\",\"version\":0}"));
        assertThat(state(one)).isEqualTo("BACK");
        assertThat(home(chef, "SITE_TEST_BACK")).containsExactly(1);
        refused(put(chef, API + "/" + one, test(one, pressure(), "Regard 5", true, "0.1", null, "", 0)), 409, "SITE_TEST_OLD_VERSION");
        ok(put(chef, API + "/" + one, test(one, pressure(), "Regard 5", true, "0.1", null, "", 1)));
        assertThat(state(one)).isEqualTo("TO_CHECK");
        ok(post(chef, API + "/" + one + "/cancel", "{\"reason\":\"Noté deux fois\",\"version\":2}"));
        assertThat(state(one)).isEqualTo("CANCELLED");
    }

    /** EC3: the laboratory answers 28 days later. */
    @Test
    void theResultComesLater() {
        String concrete = kind("Béton 28 jours", ".id");
        UUID one = UUID.randomUUID();
        ok(send(chef, test(one, concrete, null, null, null, null, "", 0), 1));
        String row = ok(get(chef, API + "/" + one));
        assertThat(JsonPath.<String>read(row, "$.state")).isEqualTo("WAITING_RESULT");
        assertThat(JsonPath.<String>read(row, "$.due")).isEqualTo(today.plusDays(28).toString());
        refused(post(owner, API + "/" + one + "/accept", "{\"version\":0}"), 409, "SITE_TEST_STATE");
        jdbc.update("update site_test set day = ?, due_on = ? where id = ?", today.minusDays(29), today.minusDays(1), one);
        assertThat(home(chef, "SITE_TEST_RESULT")).containsExactly(1);
        ok(put(chef, API + "/" + one, test(one, concrete, null, false, null, "22 MPa", "", 0)));
        assertThat(state(one)).isEqualTo("TO_CHECK");
        assertThat(home(chef, "SITE_TEST_RESULT")).isEmpty();
    }

    /** T349 (EC9): a sample broken at 12 days does not prove 28 days, whatever is written on the paper. */
    @Test
    void theAgeComesFromTheTwoDates() {
        String concrete = kind("Béton 28 jours", ".id");
        UUID one = UUID.randomUUID();
        ok(send(chef, test(one, concrete, null, null, null, null, "", 0), 1));
        jdbc.update("update site_test set day = ?, due_on = ? where id = ?", today.minusDays(40), today.minusDays(12), one);
        String body = test(one, concrete, null, true, null, null, ",\"labOn\":\"%s\"", 0).replace("\"day\":\"" + today, "\"day\":\"" + today.minusDays(40));
        HttpResponse<String> young = put(chef, API + "/" + one, body.formatted(today.minusDays(28)));
        refused(young, 409, "SITE_TEST_OUTSIDE");
        assertThat(young.body()).contains("12 jours au lieu de 28");
        refused(put(chef, API + "/" + one, body.formatted(today.minusDays(41))), 400, "SITE_TEST_LAB");
        refused(put(chef, API + "/" + one, body.formatted(today.plusDays(1))), 400, "SITE_TEST_LAB");
        String row = ok(put(chef, API + "/" + one, body.formatted(today.minusDays(12))));
        assertThat(JsonPath.<Integer>read(row, "$.age")).isEqualTo(28);
        assertThat(JsonPath.<Object>read(row, "$.young")).isNull();
        ok(post(owner, API + "/" + one + "/accept", "{\"version\":1}"));
        assertThat(JsonPath.<String>read(ok(get(owner, "/api/quality/tests?projectId=" + site)), "$.reports[0].note")).startsWith("Essayé au laboratoire le ").endsWith("à 28 jours");
        assertThat(get(owner, API + "/export").statusCode()).isEqualTo(200);
    }

    /** EC2, EC4: a value outside the limit of the company, and the same test twice. */
    @Test
    void mistakesAreSaidBeforeTheyAreWritten() {
        String limits = "{\"resultDays\":0,\"measures\":[{\"label\":\"Baisse de pression\",\"unit\":\"bar\",\"max\":0.2}]}";
        refused(put(chef, API + "/kinds/" + pressure(), limits), 403, "");
        String old = drop();
        ok(put(owner, API + "/kinds/" + pressure(), limits));
        String same = kind("Pression", ".measures[0].id");
        assertThat(same).as("the same name is the same measure").isEqualTo(old);
        String body = test(UUID.randomUUID(), pressure(), "Regard 4", true, null, null, "", 0).replace("\"values\":[]", "\"values\":[{\"measureId\":\"" + same + "\",\"value\":0.5}]");
        HttpResponse<String> r = send(chef, body, 1);
        refused(r, 409, "SITE_TEST_OUTSIDE");
        assertThat(r.body()).contains("0,5 bar, le maximum est 0,2");
        refused(send(chef, body.replace("\"version\":0", "\"version\":0,\"sureConform\":true"), 1), 409, "SITE_TEST_OUTSIDE");
        ok(send(chef, body.replace("\"note\":null", "\"note\":\"Tolérance du cahier des charges : 0,6\"").replace("\"version\":0", "\"version\":0,\"sureConform\":true"), 1));

        String again = body.replace("\"conform\":true", "\"conform\":false").replaceFirst("\"id\":\"[^\"]+\"", "\"id\":\"" + UUID.randomUUID() + "\"");
        refused(send(chef, again, 1), 409, "SITE_TEST_TWIN");
        ok(send(chef, again.replace("\"version\":0", "\"version\":0,\"sameAgain\":true"), 1));
        refused(send(chef, again.replace(today.toString(), today.plusDays(1).toString()).replaceFirst("\"id\":\"[^\"]+\"", "\"id\":\"" + UUID.randomUUID() + "\""), 1), 400, "SITE_TEST_DAY");
    }

    /** EC7: a small company may do without the second person; who checks is never asked to check himself. */
    @Test
    void theCompanyDecidesWhoChecks() {
        ok(put(owner, API + "/settings", "{\"needPhoto\":false,\"needCheck\":false}"));
        UUID one = UUID.randomUUID(), mine = UUID.randomUUID();
        ok(send(chef, test(one, pressure(), "Regard 1", true, "0.1", null, "", 0), 0));
        assertThat(state(one)).isEqualTo("REPORT");
        ok(put(owner, API + "/settings", "{\"needPhoto\":true,\"needCheck\":true}"));
        ok(send(owner, test(mine, pressure(), "Regard 2", true, "0.1", null, "", 0), 1));
        assertThat(state(mine)).isEqualTo("REPORT");
        assertThat(reports()).isEqualTo(2);
        assertThat(get(chef, API + "/export").statusCode()).isEqualTo(200);
        assertThat(get(owner, "/api/history/COMPANY").statusCode()).isEqualTo(200);
    }

    @Test
    void whoHasNoRight_andAnotherCompany_getNothing() {
        UUID one = noted(true, null);
        assertThat(get(member("MAGASIN", site), API).statusCode()).isEqualTo(403);
        String elsewhere = member("CHEF_CHANTIER", project("PRJ-B", gerant));
        assertThat(get(elsewhere, API + "/" + one).statusCode()).isEqualTo(404);
        assertThat(send(elsewhere, test(UUID.randomUUID(), pressure(), null, true, null, null, "", 0), 1).statusCode()).isEqualTo(404);
        refused(post(member("CHEF_CHANTIER", site), API + "/" + one + "/cancel", "{\"reason\":\"Pas à moi\",\"version\":0}"), 403, "");
        String stranger = signIn(company("SOC-B"));
        assertThat(get(stranger, API + "/" + one).statusCode()).isEqualTo(404);
        assertThat(JsonPath.<Integer>read(ok(get(stranger, API)), "$.total")).isZero();
    }
}
