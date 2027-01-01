package tn.hydra.mobile;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import tn.hydra.support.TestCompany;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;

/** T259 (docs/modules/place/hors-ligne.md): the places on the phone, and what it says of them hours later. The two examples are the files of the app. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MobilePlacesTest {

    private static final String ENTRIES = "/api/mobile/entries", PLACES = "/api/mobile/places", EXAMPLE = "00000000-0000-4000-8000-0000000000";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final UUID line = UUID.randomUUID(), base = UUID.randomUUID(), wall = UUID.randomUUID(), plan = UUID.randomUUID();
    private final String prefix = UUID.randomUUID().toString().substring(0, 34);
    private TestCompany co;
    private UUID chef;
    private String token, office;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        chef = co.member("CHEF_CHANTIER");
        jdbc.update("update project set kind = 'CHANTIER' where id = ?", co.site);
        jdbc.update("update project_member set can_upload = true where user_id = ?", chef);
        token = co.phone(chef);
        office = co.signIn(co.gerant);
        ok(co.put(office, "/api/places/lines", "{\"id\":\"" + line + "\",\"projectId\":\"" + co.site + "\",\"name\":\"Conduite 1\",\"text\":\"P1;0;36.8;10.18\\nP2;100;36.8009;10.18\\nP3;200;36.8018;10.18\",\"version\":null}"));
        UUID res = co.id("insert into ouvrage (org_id, project_id, type, name) values (?, ?, 'RESERVOIR', 'Réservoir exemple') returning id", co.org, co.site);
        ok(co.put(office, "/api/places/pieces", "{\"id\":\"" + plan + "\",\"ouvrageId\":\"" + res + "\",\"shape\":\"ROUND\",\"version\":null,\"pieces\":[{\"id\":\"" + base + "\",\"label\":\"Radier\",\"kind\":\"BASE\",\"level\":0},{\"id\":\"" + wall
                + "\",\"label\":\"Voile 1\",\"kind\":\"WALL\",\"level\":1}]}"));
    }

    private HttpResponse<String> app(String method, String path, String body) { return co.phone(token, method, path, body); }

    private String places() { return ok(app("GET", PLACES, null)); }

    private String send(String entries) { return ok(app("POST", ENTRIES, "{\"sentAt\":\"" + Instant.now() + "\",\"entries\":[" + entries + "]}")); }

    private String entry(UUID id, String kind, String place, String more) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"" + kind + "\",\"capturedAt\":\"" + Instant.now() + "\",\"files\":0" + more + ",\"place\":{" + place + "}}";
    }

    private String upTo(double to) { return "\"lineId\":\"" + line + "\",\"step\":\"Remblai\",\"fromPk\":0,\"toPk\":" + to; }

    private static <T> List<T> all(String json, String path) { return JsonPath.read(json, path); }

    private String page() { return ok(co.get(office, "/api/places?projectId=" + co.site)); }

    @Test
    void theExamples_areReceived_andThePlacesHaveTheShapeOfTheExample() {
        String sent = example("places-entries-request").replace(EXAMPLE + "a1", co.site.toString()).replace(EXAMPLE + "d1", line.toString()).replace(EXAMPLE + "e1", base.toString()).replace(EXAMPLE, prefix);
        sent = sent.replace("2026-12-27T15:", Instant.now().minusSeconds(86_400).toString().substring(0, 11) + "15:");
        assertThat(all(ok(app("POST", ENTRIES, sent)), "$.results[*].state")).containsExactly("created", "created", "created", "created");
        assertThat(all(ok(app("POST", ENTRIES, sent)), "$.results[*].state")).as("sent again: written once").containsExactly("duplicate", "duplicate", "duplicate", "duplicate");
        String p = page();
        assertThat(all(p, "$.lines[0].steps[?(@.label == 'Pose')].parts[*].pictured")).containsExactly(true);
        assertThat(all(p, "$.lines[0].steps[*].seen").toString()).as("the trench is deduced").isEqualTo("[60.0,60.0,0.0,0.0]");
        assertThat(all(p, "$.structures[0].pieces[0].steps[*].step")).containsExactly("STEEL");
        assertThat(all(ok(co.get(office, "/api/places/problems?state=OPEN")), "$.items[*].piece")).contains("Réservoir exemple — Radier");
        assertThat(co.text("select note from site_entry where id = ?::uuid", prefix + "31")).isEqualTo("Conduite 1 — Pose de P1 à P1 + 60 m\nTerrain facile");
        assertThat(all(p, "$.spots[?(@.kind == 'Météo')]")).as("on the map by its line").hasSize(1);

        ok(co.put(office, "/api/places/lines/" + line + "/specials", "{\"id\":\"" + UUID.randomUUID() + "\",\"kind\":\"Traversée de route\",\"fromPk\":120,\"toPk\":130,\"note\":\"Bus\",\"needs\":[\"Autorisation\"]}"));
        UUID old = UUID.randomUUID(), said = UUID.randomUUID();
        ok(co.post(office, "/api/places/problems", "{\"id\":\"" + old + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"Rocher\",\"text\":\"Rocher au fond\",\"lineId\":\"" + line + "\",\"fromPk\":100,\"urgent\":false}"));
        ok(co.post(office, "/api/places/problems/" + old + "/solve", "{\"solution\":\"Brise-roche\",\"cost\":987}"));
        ok(co.post(office, "/api/places/messages", "{\"id\":\"" + said + "\",\"projectId\":\"" + co.site + "\",\"lat\":36.8,\"lng\":10.18,\"assignedToId\":\"" + chef + "\",\"problem\":false,\"urgent\":false,\"voice\":\"T2dnUzAwMDBzb3Vu\"}"));
        send(entry(UUID.randomUUID(), "WORK", "\"lineId\":\"" + line + "\",\"step\":\"Pose\",\"fromPk\":80,\"toPk\":100", ""));
        co.id("insert into ouvrage (org_id, project_id, type, name) values (?, ?, 'STATION_POMPAGE', 'Station exemple') returning id", co.org, co.site);
        String places = places();
        assertThat(shape(places)).isEqualTo(shape(example("places-response")));
        assertThat(TestCompany.withoutMarks(places)).as("no amount on a phone").doesNotContain("987").doesNotContainIgnoringCase("cost").doesNotContain("amount");
        assertThat(all(places, "$.sites[0].lines[0].steps[?(@.label == 'Pose')].holes[*].from").toString()).isEqualTo("[60.0]");
        assertThat(all(places, "$.sites[0].structures[0].pieces[*].beforePour").toString()).isEqualTo("[[],[\"STEEL_PHOTO\",\"BELOW\"]]");

        assertThat(app("GET", "/api/mobile/answers/" + said + "/voice", null).statusCode()).isEqualTo(200);
        assertThat(all(places(), "$.messages[*].heard")).containsExactly(false);
        ok(app("POST", PLACES + "/heard", "{\"ids\":[\"" + said + "\",\"" + UUID.randomUUID() + "\"]}"));
        assertThat(all(places(), "$.messages[*].heard")).containsExactly(true);
        assertThat(all(page(), "$.spots[*].voice.heard[*]")).hasSize(1);
    }

    /** T393: the person chooses the big work first; the phone needs to know which one each structure is. */
    @Test
    void eachStructure_saysWhichBigWorkItIs() {
        for (String[] x : new String[][] {{"STATION_POMPAGE", "Station exemple", "STATION"}, {"FORAGE", "Forage exemple", "OTHER"}}) {
            UUID o = co.id("insert into ouvrage (org_id, project_id, type, name) values (?, ?, ?, ?) returning id", co.org, co.site, x[0], x[1]);
            ok(co.put(office, "/api/places/pieces", "{\"id\":\"" + UUID.randomUUID() + "\",\"ouvrageId\":\"" + o + "\",\"shape\":\"FREE\",\"version\":null,\"pieces\":[{\"id\":\"" + UUID.randomUUID() + "\",\"label\":\"Massif\",\"kind\":\"BASE\",\"level\":0}]}"));
            assertThat(all(places(), "$.sites[0].structures[?(@.name == '" + x[1] + "')].kind")).containsExactly(x[2]);
        }
        assertThat(all(places(), "$.sites[0].structures[?(@.name == 'Réservoir exemple')].kind")).containsExactly("TANK");
    }

    /** T394: each big work has its list, and the company chooses the picture of a step. */
    @Test
    void theStepsOfEachBigWork_areWrittenByTheCompany_withTheirPicture() {
        assertThat(all(places(), "$.sites[0].lines[0].steps[*].picture")).containsExactly("dig", "layPipe", "test", "backfill");
        String lists = ok(co.get(office, "/api/controls"));
        assertThat(all(lists, "$.tankSteps[*].label")).contains("Ferraillage", "Étanchéité").doesNotContain("Tranchée", "Pose");
        assertThat(all(lists, "$.stationSteps[*].byRule")).contains("pump");
        assertThat(all(lists, "$.otherSteps")).isNotEmpty();
        String laying = "/api/controls/lists/LINE_STEP/" + JsonPath.<List<String>>read(lists, "$.lineSteps[?(@.label == 'Pose')].id").getFirst(), body = "{\"label\":\"Pose\",\"picture\":\"%s\"}";
        assertThat(co.put(office, laying, body.formatted("inconnue")).statusCode()).isEqualTo(400);
        ok(co.put(office, laying, body.formatted("valve")));
        ok(co.put(office, laying, "{\"label\":\"Pose\"}"));
        assertThat(all(places(), "$.sites[0].lines[0].steps[?(@.label == 'Pose')].picture")).as("without a word about it, it stays").containsExactly("valve");
        ok(co.put(office, laying, body.formatted("")));
        assertThat(all(places(), "$.sites[0].lines[0].steps[?(@.label == 'Pose')].picture")).containsExactly("layPipe");
        ok(co.post(office, "/api/controls/lists/STATION_STEP", "{\"label\":\"Groupe électrogène\",\"picture\":\"pump\"}"));
        assertThat(all(ok(co.get(office, "/api/controls")), "$.stationSteps[?(@.label == 'Groupe électrogène')].picture")).containsExactly("pump");
    }

    @Test
    void whatWasSaidWithoutNetwork_isNotAskedAgain() {
        ok(co.put(office, "/api/places/settings", "{\"coverRule\":\"REASON\"}"));
        UUID covered = UUID.randomUUID(), poured = UUID.randomUUID(), twice = UUID.randomUUID();
        assertThat(all(send(entry(covered, "WORK", upTo(50), "")), "$.results[*].state")).containsExactly("created");
        assertThat(all(page(), "$.lines[0].steps[?(@.label == 'Remblai')].parts[*].why")).containsExactly("Dit au téléphone, sans raison");
        assertThat(all(send(entry(poured, "WORK", "\"pieceId\":\"" + wall + "\",\"step\":\"POUR\"", "")), "$.results[*].state")).containsExactly("created");
        assertThat(all(send(entry(twice, "WORK", "\"pieceId\":\"" + wall + "\",\"step\":\"POUR\"", "")), "$.results[*].state")).as("another phone said it: once").containsExactly("created");
        assertThat(all(page(), "$.structures[0].pieces[1].steps[*].why")).containsExactly("Dit au téléphone, sans raison");
    }

    @Test
    void aPlaceThatIsGone_refusesTheWork_withWords_butNeverAProblem() {
        String answer = send(entry(UUID.randomUUID(), "WORK", upTo(900), "") + "," + entry(UUID.randomUUID(), "PROBLEM", "\"lineId\":\"" + UUID.randomUUID() + "\",\"fromPk\":5", ",\"category\":\"METEO\",\"note\":\"Vent\""));
        assertThat(all(answer, "$.results[*].state")).containsExactly("rejected", "created");
        assertThat((String) JsonPath.read(answer, "$.results[0].message")).isNotBlank();
        assertThat(jdbc.queryForObject("select count(*) from site_entry where org_id = ?", Long.class, co.org)).as("the entry and its place, or neither").isZero();
        assertThat(co.text("select description from ticket where org_id = ?", co.org)).contains("Vent").contains("n'existe plus");
    }

    @Test
    void aCorrection_takesBackWhatTheFirstOneSaid() {
        UUID first = UUID.randomUUID(), again = UUID.randomUUID();
        send(entry(first, "WORK", upTo(80), ""));
        ok(co.post(office, "/api/field-entries/" + first + "/refuse", "{\"reason\":\"Pas jusque là\"}"));
        assertThat(all(send(entry(again, "WORK", upTo(40), ",\"correctsId\":\"" + first + "\"")), "$.results[*].state")).containsExactly("created");
        assertThat(all(page(), "$.lines[0].steps[?(@.label == 'Remblai')].seen").toString()).isEqualTo("[40.0]");
    }

    /** T420: the phone sends the note of the refused entry again, and its first line is the place that was wrong. */
    @Test
    void aCorrection_doesNotRepeatTheWrongPlace_andKeepsWhatThePersonWrote() {
        UUID first = UUID.randomUUID(), again = UUID.randomUUID();
        send(entry(first, "WORK", upTo(80), ",\"note\":\"Avec la pelle louée\""));
        ok(co.post(office, "/api/field-entries/" + first + "/refuse", "{\"reason\":\"Pas jusque là\"}"));
        String note = "select note from site_entry where id = ?", old = co.text(note, first), place = old.split("\n")[0];
        assertThat(old).isEqualTo(place + "\nAvec la pelle louée");
        send(entry(again, "WORK", upTo(40), ",\"note\":\"" + old.replace("\n", "\\n") + "\",\"correctsId\":\"" + first + "\""));
        assertThat(co.text(note, again)).endsWith("\nAvec la pelle louée").doesNotContain(place);
    }

    @Test
    void anotherChantier_isNeverOnThisPhone() {
        TestCompany other = new TestCompany(jdbc, encoder, port);
        UUID stranger = other.member("CHEF_CHANTIER");
        String theirs = ok(other.phone(other.phone(stranger), "GET", PLACES, null));
        assertThat(all(theirs, "$.sites")).isEmpty();
        HttpResponse<String> first = app("GET", PLACES, null);
        assertThat(first.headers().firstValue("etag")).as("nothing changed costs nothing").isPresent();
        assertThat(places()).isEqualTo(first.body());
        jdbc.update("delete from project_member where user_id = ?", chef);
        assertThat(all(places(), "$.sites")).as("a right taken away removes the copy").isEmpty();
    }

    /** WrongPersonTest cannot try the door of a voice: a voice has the id of its record. */
    @Test
    void aVoice_isHeardOnlyByWhoReadsItsMessage() {
        UUID said = UUID.randomUUID();
        ok(co.post(office, "/api/places/messages", "{\"id\":\"" + said + "\",\"projectId\":\"" + co.site + "\",\"lat\":36.8,\"lng\":10.18,\"assignedToId\":null,\"problem\":false,\"urgent\":false,\"voice\":\"T2dnUzAwMDBzb3Vu\"}"));
        TestCompany other = new TestCompany(jdbc, encoder, port);
        String boss = other.signIn(other.gerant), theirPhone = other.phone(other.member("CHEF_CHANTIER")), web = "/api/tickets/" + said, phone = "/api/mobile/answers/" + said + "/voice", ids = "{\"ids\":[\"" + said + "\"]}";
        assertThat(co.get(office, web + "/voice").statusCode()).isEqualTo(200);
        assertThat(other.get(boss, web + "/voice").statusCode()).isEqualTo(404);
        assertThat(other.phone(theirPhone, "GET", phone, null).statusCode()).isEqualTo(404);
        other.post(boss, web + "/heard", "{}");
        ok(other.phone(theirPhone, "POST", PLACES + "/heard", ids));

        jdbc.update("delete from project_member where user_id = ?", chef);
        assertThat(app("GET", phone, null).statusCode()).as("same company, another chantier").isEqualTo(404);
        ok(app("POST", PLACES + "/heard", ids));
        assertThat(jdbc.queryForObject("select count(*) from ticket_heard where ticket_id = ?", Integer.class, said)).isZero();
    }

    private static String example(String name) {
        try {
            return Files.readString(Path.of("../contract/mobile/examples/" + name + ".json"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Every name of field, wherever it is: the same on both sides. */
    private static Set<String> shape(String json) {
        Set<String> out = new TreeSet<>();
        names(JsonPath.read(json, "$"), "", out);
        return out;
    }

    private static void names(Object node, String at, Set<String> out) {
        if (node instanceof Map<?, ?> m) m.forEach((k, v) -> { out.add(at + "." + k); names(v, at + "." + k, out); });
        if (node instanceof List<?> l) l.forEach(v -> names(v, at + "[]", out));
    }
}
