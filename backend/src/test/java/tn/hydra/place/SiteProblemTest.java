package tn.hydra.place;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.TestCompany;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T265 to T275 (docs/modules/place/suite.md, problemes.md, carte.md): the order of the steps, the holes, the difficult places, the problems. Invented data only. */
class SiteProblemTest extends WebCompany {

    private static final String POINTS = "P1;0;36.800000;10.180000\\nP2;100;36.800899;10.180000\\nP3;200;36.801799;10.180000\\nP4;300;36.802698;10.180000";

    private final UUID line = UUID.randomUUID();
    private String boss, chief;

    @BeforeEach
    void people() {
        boss = member("CHEF_PROJET", site);
        chief = member("CHEF_CHANTIER", site);
        ok(put(boss, "/api/places/lines", "{\"id\":\"" + line + "\",\"projectId\":\"" + site + "\",\"name\":\"T1\",\"text\":\"" + POINTS + "\",\"version\":null}"));
    }

    private HttpResponse<String> seen(String step, int from, int to, int daysAgo, String more, int photos) {
        return form(chief, "/api/places/lines/" + line + "/seen", "seen", "{\"id\":\"" + UUID.randomUUID() + "\",\"step\":\"" + step + "\",\"fromPk\":" + from + ",\"toPk\":" + to + ",\"day\":\"" + LocalDate.now().minusDays(daysAgo) + "\"" + more + "}",
                "photo", "image/png", photos);
    }

    private String page() { return ok(get(chief, "/api/places?projectId=" + site)); }

    private static <T> List<T> all(String json, String path) { return JsonPath.read(json, path); }

    private String ahead(String step, int from, int to) {
        return ok(get(chief, "/api/places/lines/" + line + "/ahead?step=" + java.net.URLEncoder.encode(step, java.nio.charset.StandardCharsets.UTF_8) + "&from=" + from + "&to=" + to));
    }

    // ---- The order ----

    @Test
    void theWorkBefore_isDeduced_theTestNever() {
        ok(seen("Tranchée", 0, 40, 1, "", 0));
        String look = ahead("Remblai", 0, 100);
        assertThat(all(look, "$.before[*].step")).containsExactly("Tranchée", "Pose");
        assertThat(all(look, "$.before[*].where")).containsExactly("de P1 + 40 m à P2", "de P1 à P2");
        assertThat(all(look, "$.tests[*].step")).as("a test is asked, never written").containsExactly("Essai");
        assertThat(text(look, "$.rule")).isEqualTo("WARN");
        for (String other : List.of(member("CHEF_CHANTIER", otherSite), stranger())) assertThat(get(other, "/api/places/lines/" + line + "/ahead?step=Pose&from=0&to=100").statusCode()).isEqualTo(404);
        ok(seen("Remblai", 0, 100, 0, ",\"withBefore\":true", 0));
        String p = page();
        assertThat(all(p, "$.lines[0].steps[*].seen").toString()).as("trench, laying, test, backfill").isEqualTo("[100.0,100.0,0.0,100.0]");
        assertThat(all(p, "$.lines[0].steps[?(@.label == 'Tranchée')].parts[*].implied")).containsExactly(false, true);
        String made = JsonPath.<List<String>>read(p, "$.lines[0].steps[?(@.label == 'Remblai')].parts[0].id").getFirst();
        ok(delete(chief, "/api/places/seen/" + made));
        assertThat(all(page(), "$.lines[0].steps[*].seen").toString()).as("what was deduced goes with it").isEqualTo("[40.0,0.0,0.0,0.0]");
    }

    @Test
    void beforeCovering_theCompanyChooses_nothing_aWord_orAReason() {
        ok(seen("Pose", 0, 50, 1, "", 1));
        ok(seen("Pose", 50, 100, 1, "", 0));
        ok(seen("Essai", 0, 100, 0, "", 0));
        String look = ahead("Remblai", 0, 100);
        assertThat(all(look, "$.tests")).isEmpty();
        assertThat(all(look, "$.photos[*].where")).as("half of the pipe was photographed").containsExactly("de P1 + 50 m à P2");
        ok(put(gerant, "/api/places/settings", "{\"coverRule\":\"REASON\"}"));
        refused(seen("Remblai", 0, 100, 0, "", 0), 409, "COVER_REASON");
        ok(seen("Remblai", 0, 50, 0, "", 0));
        ok(seen("Remblai", 50, 100, 0, ",\"why\":\"Photos prises par le client\"", 0));
        ok(put(gerant, "/api/places/settings", "{\"coverRule\":\"OFF\"}"));
        assertThat(all(ahead("Remblai", 0, 200), "$.tests")).isEmpty();
        refused(put(gerant, "/api/places/settings", "{\"coverRule\":\"BLOCK\"}"), 400, "COVER_RULE");
        assertThat(num(page(), "$.setting.stockDays")).as("the other choices stay").isEqualByComparingTo("5");
    }

    @Test
    void theOrder_andTheNatureOfAStep_areWrittenByTheCompany() {
        String steps = "$.lineSteps[?(@.label == '%s')].id";
        String controls = ok(get(gerant, "/api/controls"));
        assertThat(all(controls, "$.lineSteps[*].nature")).containsExactly("WORK", "WORK", "PROOF", "COVER");
        String test = JsonPath.<List<String>>read(controls, steps.formatted("Essai")).getFirst(), cover = JsonPath.<List<String>>read(controls, steps.formatted("Remblai")).getFirst();
        ok(post(gerant, "/api/controls/lists/LINE_STEP/" + cover + "/up", "{}"));
        ok(put(gerant, "/api/controls/lists/LINE_STEP/" + test, "{\"label\":\"Essai\",\"nature\":\"WORK\"}"));
        String now = ok(get(gerant, "/api/controls"));
        assertThat(all(now, "$.lineSteps[*].label")).containsExactly("Tranchée", "Pose", "Remblai", "Essai");
        assertThat(all(now, "$.lineSteps[*].nature")).containsExactly("WORK", "WORK", "COVER", "WORK");
        assertThat(all(ahead("Remblai", 0, 100), "$.tests")).as("the company tests after the backfill").isEmpty();
        assertThat(all(now, "$.specialKinds[?(@.label == 'Rocher')].words").toString()).contains("brise-roche");
    }

    @Test
    void aJump_leavesAHole_withItsReason_andTheEveningSaysItWhenItLasts() {
        ok(seen("Pose", 0, 60, 14, "", 0));
        String look = ahead("Pose", 100, 150);
        assertThat(num(look, "$.hole.metres")).isEqualByComparingTo("40");
        ok(seen("Pose", 100, 150, 12, ",\"why\":\"Rocher\"", 0));
        String p = page();
        assertThat(all(p, "$.lines[0].steps[?(@.label == 'Pose')].holes[*].why")).containsExactly("Rocher");
        assertThat(all(p, "$.lines[0].steps[?(@.label == 'Pose')].holes[*].metres").toString()).isEqualTo("[40.0]");
        String evening = ok(get(gerant, "/api/places/evening"));
        assertThat(all(evening, "$.sites[*].alerts[?(@.kind == 'HOLE')].what")).containsExactly("T1, pose : 40 m laissés de P1 + 60 m à P2 (Rocher)");
        ok(put(gerant, "/api/places/settings", "{\"holeDays\":20}"));
        assertThat(all(ok(get(gerant, "/api/places/evening")), "$.sites[*].alerts[?(@.kind == 'HOLE')]")).isEmpty();
        ok(seen("Pose", 60, 100, 0, "", 0));
        p = page();
        assertThat(all(p, "$.lines[0].steps[?(@.label == 'Pose')].holes[*]")).isEmpty();
        assertThat(all(p, "$.lines[0].steps[?(@.label == 'Pose')].next").toString()).as("a filled hole sends to the true end").isEqualTo("[150.0]");
    }

    // ---- The difficult places ----

    @Test
    void aDifficultPlace_warnsBeforeTheWorkArrives_untilItIsReady() {
        UUID road = UUID.randomUUID();
        String path = "/api/places/lines/" + line + "/specials", body = "{\"id\":\"" + road + "\",\"kind\":\"Traversée de route\",\"fromPk\":240,\"toPk\":260,\"needs\":[\"Autorisation\",\"Plaques\",\"autorisation \"]}";
        refused(put(chief, path, body), 403, "FORBIDDEN");
        refused(put(boss, path, body.replace("\"Autorisation\",\"Plaques\",\"autorisation \"", "")), 400, "SPECIAL_NEEDS");
        refused(put(boss, path, body.replace("260", "900")), 400, "LINE_OUTSIDE");
        ok(put(boss, path, body.replace(",\"autorisation \"", "")));
        ok(put(boss, path, body));
        ok(seen("Tranchée", 0, 50, 2, "", 0));
        ok(seen("Tranchée", 50, 100, 1, "", 0));
        String p = page();
        assertThat(all(p, "$.specials[*].state")).containsExactly("SOON");
        assertThat(all(p, "$.specials[*].days").toString()).as("140 m at 50 m a day").isEqualTo("[2]");
        assertThat(all(ok(get(gerant, "/api/places/evening")), "$.sites[*].alerts[?(@.kind == 'SPECIAL')].what")).containsExactly("Traversée de route, T1 de P3 + 40 m à P3 + 60 m : 2 choses à préparer");
        for (String need : JsonPath.<List<String>>read(p, "$.specials[0].needs[*].id")) ok(put(chief, "/api/places/needs/" + need, "{\"ready\":true}"));
        assertThat(num(page(), "$.specials[0].ready")).isEqualByComparingTo("2");
        assertThat(all(ok(get(gerant, "/api/places/evening")), "$.sites[*].alerts[?(@.kind == 'SPECIAL')]")).as("ready is silent").isEmpty();
        assertThat(delete(member("CHEF_PROJET", otherSite), "/api/places/specials/" + road).statusCode()).isEqualTo(404);
        ok(delete(boss, "/api/places/specials/" + road));
        assertThat(all(page(), "$.specials")).isEmpty();
    }

    // ---- The problems ----

    private UUID said(String kind, int from, int to, int hoursAgo) {
        UUID id = UUID.randomUUID();
        ok(post(chief, "/api/places/problems", body(id, kind, from, to, hoursAgo)));
        return id;
    }

    private String body(UUID id, String kind, int from, int to, int hoursAgo) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"kind\":\"" + kind + "\",\"text\":\"Vu au fond\",\"lineId\":\"" + line + "\",\"step\":\"Tranchée\",\"fromPk\":" + from + ",\"toPk\":" + to + ",\"happenedAt\":\"" + Instant.now().minus(Duration.ofHours(hoursAgo)) + "\",\"urgent\":false}";
    }

    private void solved(UUID id, int hoursAgo, String numbers) {
        ok(post(chief, "/api/places/problems/" + id + "/solve", "{\"solution\":\"Pompe la nuit\",\"solvedAt\":\"" + Instant.now().minus(Duration.ofHours(hoursAgo)) + "\"" + numbers + "}"));
    }

    @Test
    void aProblem_isATicket_atItsPlace_withItsTimes_andNobodyIsJudged() {
        UUID id = said("Eau dans la tranchée", 100, 120, 30);
        ok(post(chief, "/api/places/problems", body(id, "Eau dans la tranchée", 100, 120, 30)));
        refused(post(chief, "/api/places/problems", body(UUID.randomUUID(), "Sorte inventée", 0, 10, 1)), 400, "PROBLEM_KIND");
        refused(post(chief, "/api/places/problems", body(UUID.randomUUID(), "Rocher", 0, 900, 1)), 400, "LINE_OUTSIDE");
        assertThat(text(ok(get(chief, "/api/tickets/" + id)), "$.type")).isEqualTo("PROBLEME");
        assertThat(all(page(), "$.spots[*].kind")).as("placed on the map by its line").containsExactly("Eau dans la tranchée");
        refused(post(chief, "/api/places/problems/" + id + "/solve", "{\"solution\":\"ok\"}"), 400, "PROBLEM_SOLUTION");
        refused(post(chief, "/api/places/problems/" + id + "/solve", "{\"solution\":\"Pompe la nuit\",\"solvedAt\":\"" + Instant.now().minus(Duration.ofHours(40)) + "\"}"), 400, "PROBLEM_WHEN");
        assertThat(text(ok(get(chief, "/api/tickets/" + id)), "$.status")).as("a refusal changes nothing").isEqualTo("OPEN");
        solved(id, 10, ",\"lostHours\":12");
        String list = ok(get(chief, "/api/places/problems?projectId=" + site));
        assertThat(num(list, "$.items[0].hours")).as("from 30 hours ago to 10 hours ago").isEqualByComparingTo("20");
        assertThat(text(list, "$.items[0].solution")).isEqualTo("Pompe la nuit");
        assertThat(num(list, "$.items[0].lostHours")).isEqualByComparingTo("12");
    }

    @Test
    void theCost_isSeenByWhoSeesCosts_orWroteIt_andEntersNoAccount() {
        String money = "select (select count(*) from cash_movement where org_id = ?) + (select count(*) from cost_key where org_id = ?)";
        Long before = jdbc.queryForObject(money, Long.class, org, org);
        UUID id = said("Rocher", 0, 20, 5);
        solved(id, 1, ",\"cost\":350,\"lostHours\":8");
        String path = "/api/places/problems?projectId=" + site;
        assertThat(num(ok(get(chief, path)), "$.items[0].cost")).as("who wrote it").isEqualByComparingTo("350");
        String other = ok(get(member("CHEF_CHANTIER", site), path));
        assertThat(all(other, "$.items[?(@.cost != null)]")).isEmpty();
        assertThat(all(other, "$.counts[?(@.cost != null)]")).isEmpty();
        assertThat(num(ok(get(gerant, path)), "$.counts[0].cost")).isEqualByComparingTo("350");
        assertThat(jdbc.queryForObject(money, Long.class, org, org)).as("a note, never an account").isEqualTo(before);
        ok(post(chief, "/api/places/problems/" + id + "/solve", "{\"lostHours\":9}"));
        assertThat(num(ok(get(chief, path)), "$.items[0].cost")).as("completed, not erased").isEqualByComparingTo("350");
        assertThat(post(member("CHEF_CHANTIER", site), "/api/places/problems/" + id + "/solve", "{\"lostHours\":1}").statusCode()).isEqualTo(403);
        assertThat(post(member("CHEF_CHANTIER", otherSite), "/api/places/problems/" + id + "/solve", "{\"lostHours\":1}").statusCode()).isEqualTo(404);
    }

    @Test
    void theCounts_giveTheMiddle_andSayNothingUnderThree() {
        int[][] hours = {{50, 48}, {60, 56}, {900, 100}};
        for (int[] h : hours) solved(said("Eau dans la tranchée", 0, 10, h[0]), h[1], ",\"lostHours\":2");
        solved(said("Rocher", 0, 10, 9), 1, "");
        said("Rocher", 0, 10, 1);
        String p = ok(get(gerant, "/api/places/problems"));
        assertThat(num(p, "$.total")).isEqualByComparingTo("5");
        assertThat(all(p, "$.counts[*].kind")).as("the lost hours first").containsExactly("Eau dans la tranchée", "Rocher");
        assertThat(num(p, "$.counts[0].usualHours")).as("2, 4 and 800: the middle is 4").isEqualByComparingTo("4");
        assertThat(JsonPath.<Object>read(p, "$.counts[1].usualHours")).isNull();
        assertThat(num(ok(get(gerant, "/api/places/problems?state=OPEN")), "$.total")).isEqualByComparingTo("1");
        assertThat(num(ok(get(gerant, "/api/places/problems?kind=Rocher")), "$.total")).isEqualByComparingTo("2");
        assertThat(get(gerant, "/api/places/problems/export?projectId=" + site).statusCode()).isEqualTo(200);
        assertThat(num(ok(get(member("CHEF_CHANTIER", otherSite), "/api/places/problems")), "$.total")).as("another chantier").isZero();
    }

    @Test
    void whatWorkedBefore_isShown_forTheSameKind_threeAtMost() {
        for (int i = 0; i < 4; i++) solved(said("Rocher", 0, 10, 20 + i), 10, "");
        solved(said("Météo", 0, 10, 20), 10, "");
        said("Rocher", 0, 10, 1);
        String before = ok(get(chief, "/api/places/problems/before?projectId=" + site + "&kind=Rocher"));
        assertThat(all(before, "$[*].solution")).containsExactly("Pompe la nuit", "Pompe la nuit", "Pompe la nuit");
        assertThat(ok(get(member("CHEF_CHANTIER", otherSite), "/api/places/problems/before?projectId=" + site + "&kind=Rocher"))).isEqualTo("[]");
    }

    @Test
    void aProblemSaidByAnotherDoor_countsWithTheOthers() {
        String t = ok(post(chief, "/api/tickets", "{\"title\":\"Pelle arrêtée\",\"projectId\":\"" + site + "\",\"type\":\"PROBLEME\",\"category\":\"PANNE_ENGIN\"}"));
        assertThat(all(ok(get(gerant, "/api/places/problems")), "$.counts[*].kind")).containsExactly("Panne d'engin");
        ok(post(chief, "/api/places/problems/" + text(t, "$.id") + "/solve", "{\"solution\":\"Flexible changé\",\"lostHours\":4}"));
        assertThat(num(ok(get(gerant, "/api/places/problems?kind=Panne%20d'engin")), "$.counts[0].lostHours")).isEqualByComparingTo("4");
    }

    // ---- One place ----

    @Test
    void aPlace_tellsAllThatHappenedThere_andNothingElse() {
        ok(seen("Pose", 0, 100, 1, ",\"withBefore\":true", 1));
        solved(said("Rocher", 40, 50, 20), 3, ",\"cost\":350");
        said("Météo", 250, 260, 2);
        String path = "/api/places/lines/" + line + "/story?from=0&to=100";
        String story = ok(get(chief, path));
        assertThat(all(story, "$.events[*].kind")).containsExactlyInAnyOrder("SEEN", "DEDUCED", "PROBLEM", "SOLVED");
        assertThat(text(story, "$.where")).isEqualTo("de P1 à P2");
        assertThat(TestCompany.withoutMarks(story)).doesNotContain("350").doesNotContainIgnoringCase("cost");
        assertThat(get(member("CHEF_CHANTIER", otherSite), path).statusCode()).isEqualTo(404);
        assertThat(get(stranger(), path).statusCode()).isEqualTo(404);
        refused(get(chief, path.replace("from=0", "from=150")), 400, "LINE_WHERE");
    }

    @Test
    void theTower_placesEachChantier_thatHasAPosition() {
        ok(put(boss, "/api/places/sites/" + site + "/position", "{\"lat\":36.8,\"lng\":10.18}"));
        String e = ok(get(gerant, "/api/places/evening"));
        assertThat(all(e, "$.sites[?(@.lat != null)].name")).containsExactly("PRJ-A");
    }
}
