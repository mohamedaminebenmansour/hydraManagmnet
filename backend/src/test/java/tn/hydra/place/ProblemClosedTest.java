package tn.hydra.place;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T363 (docs/modules/place/problemes.md PB10): who checks the chantier closes a problem or gives it, and its photo is seen in its file and at its place. Invented data only. */
class ProblemClosedTest extends WebCompany {

    private static final String POINTS = "P1;0;36.800000;10.180000\\nP2;100;36.800899;10.180000\\nP3;200;36.801799;10.180000";

    private final UUID line = UUID.randomUUID(), problem = UUID.randomUUID();
    private String chief, checker, takerName;
    private UUID taker;
    private String door;

    @BeforeEach
    void aProblemSaidByTheChief_onTheLine_withAPhoto() {
        chief = signIn(on("CHEF_CHANTIER", site));
        checker = signIn(on("CONDUCTEUR", site));
        taker = on("CHEF_CHANTIER", site);
        takerName = jdbc.queryForObject("select coalesce(full_name, email) from app_user where id = ?", String.class, taker);
        ok(put(gerant, "/api/places/lines", "{\"id\":\"" + line + "\",\"projectId\":\"" + site + "\",\"name\":\"T1\",\"text\":\"" + POINTS + "\",\"version\":null}"));
        ok(post(chief, "/api/places/problems", "{\"id\":\"" + problem + "\",\"projectId\":\"" + site + "\",\"kind\":\"Rocher\",\"text\":\"Vu au fond\",\"lineId\":\"" + line + "\",\"fromPk\":40,\"toPk\":50,\"urgent\":false}"));
        door = "/api/places/problems/" + problem;
    }

    @Test
    void whoChecksTheChantier_closesIt_evenWhenSomebodyElseHasIt() {
        assertThat(item(checker, "maySolve")).containsExactly(true);
        assertThat(item(signIn(taker), "maySolve")).as("reads only").containsExactly(false);
        jdbc.update("update ticket set assigned_to = ? where id = ?", taker, problem);
        assertThat(item(chief, "maySolve")).as("somebody else has it now").containsExactly(false);
        assertThat(item(signIn(taker), "maySolve")).containsExactly(true);
        ok(post(checker, door + "/solve", "{\"solution\":\"Brise-roche passé\"}"));
        assertThat(text(ok(get(chief, "/api/tickets/" + problem)), "$.status")).isEqualTo("RESOLVED");
        assertThat(item(checker, "maySolve")).containsExactly(false);
    }

    @Test
    void whoChecksTheChantier_closesItInItsFile_butOnlyAProblem() {
        assertThat(JsonPath.<List<String>>read(ok(get(checker, "/api/tickets/" + problem + "/actions")), "$")).contains("RESOLVE");
        String request = text(ok(post(chief, "/api/tickets", "{\"title\":\"Plan à jour\",\"projectId\":\"" + site + "\",\"type\":\"DEMANDE\",\"category\":\"AUTRE\"}")), "$.id");
        assertThat(post(checker, "/api/tickets/" + request + "/resolve", "{\"note\":\"Envoyé hier\"}").statusCode()).as("a request belongs to its people").isEqualTo(403);
        ok(post(checker, "/api/tickets/" + problem + "/resolve", "{\"note\":\"Brise-roche passé\"}"));
    }

    @Test
    void whoChecksTheChantier_givesIt_toSomebodyWhoSeesIt() {
        assertThat(item(checker, "mayGive")).containsExactly(true);
        assertThat(item(signIn(taker), "mayGive")).containsExactly(false);
        assertThat(JsonPath.<List<String>>read(ok(get(checker, door + "/people")), "$[*].id")).contains(taker.toString());
        ok(put(checker, door + "/person", "{\"personId\":\"" + taker + "\"}"));
        assertThat(item(checker, "forWhom")).containsExactly(takerName);
        assertThat(JsonPath.<List<String>>read(ok(get(chief, "/api/tickets/" + problem + "/timeline")), "$[*].body")).contains("Confié à " + takerName);
        refused(put(checker, door + "/person", "{\"personId\":\"" + on("CHEF_CHANTIER", otherSite) + "\"}"), 409, "NOT_FOR_THIS_PERSON");
        ok(post(signIn(taker), door + "/solve", "{\"solution\":\"Brise-roche passé\"}"));
        refused(put(checker, door + "/person", "{\"personId\":\"" + taker + "\"}"), 409, "TICKET_OVER");
    }

    @Test
    void theWrongPerson_andTheOtherCompany_doNothing() {
        String reads = signIn(taker), elsewhere = signIn(on("CONDUCTEUR", otherSite)), body = "{\"personId\":\"" + taker + "\"}";
        assertThat(get(reads, door + "/people").statusCode()).isEqualTo(403);
        assertThat(put(reads, door + "/person", body).statusCode()).isEqualTo(403);
        assertThat(post(reads, door + "/solve", "{\"solution\":\"Brise-roche passé\"}").statusCode()).isEqualTo(403);
        String photo = photo();
        for (String who : List.of(elsewhere, stranger())) {
            assertThat(get(who, door + "/people").statusCode()).isIn(403, 404);
            assertThat(put(who, door + "/person", body).statusCode()).isIn(403, 404);
            assertThat(post(who, door + "/solve", "{\"solution\":\"Brise-roche passé\"}").statusCode()).isIn(403, 404);
            assertThat(get(who, photo).statusCode()).isIn(403, 404);
        }
        assertThat(text(ok(get(chief, "/api/tickets/" + problem)), "$.status")).isEqualTo("OPEN");
    }

    @Test
    void itsPhoto_isSeenInItsFile_inTheList_andAtItsPlace() {
        String photo = photo();
        for (String who : List.of(checker, chief, gerant, signIn(on("BUREAU", site)), signIn(on("FINANCE", site)))) {
            for (String url : JsonPath.<List<String>>read(ok(get(who, "/api/tickets/" + problem + "/photos")), "$[*].downloadUrl")) assertThat(get(who, url).statusCode()).as("in its file: " + url).isEqualTo(200);
            assertThat(get(who, photo).statusCode()).as("in the list").isEqualTo(200);
        }
        String story = ok(get(checker, "/api/places/lines/" + line + "/story?from=0&to=100"));
        assertThat(JsonPath.<List<String>>read(story, "$.events[?(@.kind == 'PROBLEM')].photo")).as("at its place").containsExactly(photo);
        assertThat(JsonPath.<List<String>>read(ok(get(checker, "/api/places?projectId=" + site)), "$.spots[*].photo")).as("on the map").containsExactly(photo);
        assertThat(item(checker, "photos")).containsExactly(1);
        assertThat(get(checker, "/api/tickets/" + problem + "/photos/" + UUID.randomUUID()).statusCode()).isEqualTo(404);
    }

    private String photo() {
        ok(form(chief, "/api/tickets/" + problem + "/photos", "nothing", null, "file", "image/png", 1));
        List<String> url = item(checker, "photo");
        assertThat(url).doesNotContainNull();
        return url.getFirst();
    }

    private <T> List<T> item(String who, String field) { return JsonPath.read(ok(get(who, "/api/places/problems?projectId=" + site)), "$.items[*]." + field); }

    private UUID on(String role, UUID chantier) {
        UUID who = user(role, false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", chantier, who);
        return who;
    }
}
