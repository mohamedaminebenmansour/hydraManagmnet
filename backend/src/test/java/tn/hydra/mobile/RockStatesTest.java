package tn.hydra.mobile;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import tn.hydra.place.RockPage;
import tn.hydra.support.TestCompany;
import tn.hydra.user.AppUserRepository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;

/** T399 (docs/modules/place/rocher.md RC8 to RC12): said, measured, accepted, refused: four states never mixed, the same metres everywhere. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RockStatesTest {

    private static final String ENTRIES = "/api/mobile/entries", ROCKS = "/api/places/rocks";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;
    @Autowired private RockPage page;
    @Autowired private AppUserRepository users;

    private final UUID line = UUID.randomUUID();
    private TestCompany co;
    private String token, office;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        UUID chef = co.member("CHEF_CHANTIER");
        jdbc.update("update project set kind = 'CHANTIER' where id = ?", co.site);
        jdbc.update("update project_member set can_upload = true where user_id = ?", chef);
        token = co.phone(chef);
        office = co.signIn(co.gerant);
        ok(co.put(office, "/api/places/lines", "{\"id\":\"" + line + "\",\"projectId\":\"" + co.site + "\",\"name\":\"Conduite 1\",\"text\":\"P1;0;36.8;10.18\\nP2;100;36.8009;10.18\\nP3;200;36.8018;10.18\",\"version\":null}"));
    }

    private static <T> List<T> all(String json, String path) { return JsonPath.read(json, path); }

    private String places() { return ok(co.phone(token, "GET", "/api/mobile/places", null)); }

    private String page() { return ok(co.get(office, "/api/places?projectId=" + co.site)); }

    private List<String> send(String... entries) { return all(ok(co.phone(token, "POST", ENTRIES, "{\"sentAt\":\"" + Instant.now() + "\",\"entries\":[" + String.join(",", entries) + "]}")), "$.results[*].state"); }

    private String mark(UUID id, String side, double pk, String more, Instant at, String entry) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"WORK\",\"capturedAt\":\"" + at + "\",\"files\":1" + entry + ",\"place\":{\"lineId\":\"" + line + "\",\"rock\":\"" + side + "\",\"toPk\":" + pk + ",\"pictured\":true" + more + "}}";
    }

    private String begin(UUID id, double pk, Instant at) { return mark(id, "BEGIN", pk, "", at, ""); }

    private String end(UUID id, double pk, UUID begin, Instant at) { return mark(id, "END", pk, begin == null ? "" : ",\"rockId\":\"" + begin + "\"", at, ""); }

    /** Two places said on the phone: 20 m of rock. */
    private UUID rock(double from, double to) {
        UUID begin = UUID.randomUUID(), end = UUID.randomUUID();
        Instant now = Instant.now();
        send(begin(begin, from, now.minusSeconds(600)), end(end, to, begin, now));
        return end;
    }

    private List<Object> pieces(String field) { return all(page(), "$.rockPieces[*]." + field); }

    private String measure(UUID id, String piece, double from, double to) {
        return "{\"id\":\"" + id + "\",\"lineId\":\"" + line + "\",\"piece\":" + (piece == null ? "null" : "\"" + piece + "\"") + ",\"from\":" + from + ",\"to\":" + to + "}";
    }

    private String answer(UUID id, boolean accepted, String agent, String reason) {
        return "{\"projectId\":\"" + co.site + "\",\"ids\":[\"" + id + "\"],\"accepted\":" + accepted + ",\"agent\":" + (agent == null ? "null" : "\"" + agent + "\"") + ",\"reason\":" + (reason == null ? "null" : "\"" + reason + "\"") + "}";
    }

    private Object step(String field) { return all(page(), "$.lines[0].steps[?(@.label == 'Tranchée')].ground." + field).getFirst(); }

    @Test
    void said_measured_refused_measuredAgain_accepted() {
        rock(30, 50);
        assertThat(pieces("state")).containsExactly("SAID");
        assertThat(pieces("metres")).containsExactly(20.0);
        assertThat(pieces("where")).containsExactly("de P1 + 30 m à P1 + 50 m");
        assertThat(pieces("saidBy").getFirst()).isNotNull();
        UUID first = UUID.randomUUID(), again = UUID.randomUUID();
        String said = (String) pieces("id").getFirst();
        ok(co.post(office, ROCKS + "/measures", measure(first, said, 31, 49)));
        ok(co.post(office, ROCKS + "/measures", measure(first, said, 31, 49)));                       // sent twice: once
        assertThat(pieces("state")).as("the measure takes the place of what it answers").containsExactly("MEASURED");
        assertThat(pieces("metres")).containsExactly(18.0);
        assertThat(pieces("said")).containsExactly(20.0);
        assertThat(step("rock")).as("the metres of the line are those of the list").isEqualTo(18.0);
        assertThat(co.postPart(office, ROCKS + "/answers", "answer", answer(first, false, "Agent du client", null), "paper", null).statusCode()).as("a refusal says why").isEqualTo(400);
        assertThat(co.postPart(office, ROCKS + "/answers", "answer", answer(first, true, null, null), "paper", null).statusCode()).as("somebody accepted").isEqualTo(400);
        ok(co.postPart(office, ROCKS + "/answers", "answer", answer(first, false, "Agent du client", "Terrain dur, pas du rocher, au début"), "paper", null));
        assertThat(pieces("state")).containsExactly("REFUSED");
        assertThat(pieces("reason")).containsExactly("Terrain dur, pas du rocher, au début");
        ok(co.post(office, ROCKS + "/measures", measure(again, (String) pieces("id").getFirst(), 35, 49)));
        assertThat(pieces("state")).containsExactly("MEASURED");
        assertThat(pieces("metres")).containsExactly(14.0);
        assertThat(pieces("said")).containsExactly(20.0);
        ok(co.postPart(office, ROCKS + "/answers", "answer", answer(again, true, "Agent du client", null), "paper", null));
        assertThat(pieces("state")).containsExactly("ACCEPTED");
        assertThat(pieces("agent")).containsExactly("Agent du client");
        assertThat(co.post(office, ROCKS + "/measures", measure(UUID.randomUUID(), (String) pieces("id").getFirst(), 36, 49)).statusCode()).as("signed: it does not move").isEqualTo(409);
        assertThat(co.delete(office, "/api/places/seen/" + again).statusCode()).as("signed: not taken back").isEqualTo(409);
        assertThat(jdbc.queryForObject("select count(*) from site_entry where org_id = ? and quantity is not null", Integer.class, co.org)).as("no quantity to pay is born here").isZero();
    }

    /** RO6: what is not said is not earth. The metres of the map, of the list and of the step are the same. */
    @Test
    void severalPieces_theSameMetresEverywhere_andNeverCountedTwice() {
        rock(10, 30);
        rock(60, 80);
        assertThat(pieces("metres")).containsExactly(20.0, 20.0);
        UUID m = UUID.randomUUID();
        ok(co.post(office, ROCKS + "/measures", measure(m, (String) pieces("id").getFirst(), 12, 65)));   // longer than what was said, over a part of the next one
        assertThat(pieces("state")).containsExactly("MEASURED", "SAID");
        assertThat(pieces("metres")).containsExactly(53.0, 15.0);
        assertThat(step("rock")).isEqualTo(68.0);
        assertThat(step("earth")).isEqualTo(0.0);
        assertThat(co.post(office, ROCKS + "/measures", measure(UUID.randomUUID(), null, 40, 100)).statusCode()).as("the same metres are not measured twice").isEqualTo(409);
        ok(co.post(office, ROCKS + "/measures", measure(UUID.randomUUID(), null, 100, 110)));                 // rock that nobody said
        assertThat(pieces("state")).containsExactly("MEASURED", "SAID", "MEASURED");
        assertThat(step("rock")).isEqualTo(78.0);
        ok(co.delete(office, "/api/places/seen/" + m));
        assertThat(pieces("metres")).as("taken back: what the site said is there again").containsExactly(20.0, 20.0, 10.0);
    }

    @Test
    void notByTheSite_neverByAnotherCompany() {
        rock(30, 50);
        String said = (String) pieces("id").getFirst(), chef = co.signIn(co.member("CHEF_CHANTIER"));
        UUID m = UUID.randomUUID();
        assertThat(co.post(chef, ROCKS + "/measures", measure(m, said, 30, 50)).statusCode()).isEqualTo(403);
        TestCompany other = new TestCompany(jdbc, encoder, port);
        String theirs = other.signIn(other.gerant);
        assertThat(other.post(theirs, ROCKS + "/measures", measure(m, said, 30, 50)).statusCode()).isEqualTo(404);
        ok(co.post(office, ROCKS + "/measures", measure(m, said, 30, 50)));
        assertThat(co.postPart(chef, ROCKS + "/answers", "answer", answer(m, true, "Agent", null), "paper", null).statusCode()).isEqualTo(403);
        assertThat(other.postPart(theirs, ROCKS + "/answers", "answer", answer(m, true, "Agent", null), "paper", null).statusCode()).isEqualTo(404);
        assertThat(other.postPart(theirs, ROCKS + "/answers", "answer", answer(m, true, "Agent", null).replace(co.site.toString(), other.site.toString()), "paper", null).statusCode()).isEqualTo(404);
        assertThat(pieces("state")).containsExactly("MEASURED");
    }

    private String lay(UUID id, double from, double to, String why) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"WORK\",\"capturedAt\":\"" + Instant.now() + "\",\"files\":0,\"place\":{\"lineId\":\"" + line + "\",\"step\":\"Pose\",\"fromPk\":" + from + ",\"toPk\":" + to
                + (why == null ? "" : ",\"why\":\"" + why + "\"") + "}}";
    }

    private String seen(double from, double to, String why) { return "{\"id\":\"" + UUID.randomUUID() + "\",\"step\":\"Pose\",\"fromPk\":" + from + ",\"toPk\":" + to + (why == null ? "" : ",\"why\":\"" + why + "\"") + "}"; }

    private String alerts() { return all(ok(co.get(office, "/api/places/evening")), "$.sites[*].alerts[?(@.kind == 'ROCK')].what").toString(); }

    /** RC14: the pipe over a rock not measured asks a reason. The site is never stopped: a phone that did not ask still sends. */
    @Test
    void thePipeOverARockNotMeasured_asksAReason_andTheSiteIsNeverStopped() {
        rock(30, 50);
        assertThat(alerts()).as("before it is covered").contains("Rocher à mesurer", "20 m");
        assertThat(all(places(), "$.sites[0].rockToMeasure[*].from")).containsExactly(30.0);
        assertThat(all(places(), "$.sites[0].lines[0].steps[?(@.hidesRock)].label").toString()).contains("Pose", "Remblai").doesNotContain("Tranchée", "Essai");
        assertThat(all(ok(co.get(office, "/api/places/lines/" + line + "/ahead?step=Pose&from=0&to=40")), "$.rock[*].metres")).containsExactly(10.0);
        String path = "/api/places/lines/" + line + "/seen";
        TestCompany.refused(co.postPart(office, path, "seen", seen(0, 40, null), "photo", null), 409, "ROCK_NOT_MEASURED");
        ok(co.postPart(office, path, "seen", seen(0, 20, null), "photo", null));                                   // no rock under it: nothing is asked
        assertThat(send(lay(UUID.randomUUID(), 20, 40, null))).as("never stopped").containsExactly("created");
        assertThat(pieces("covered")).containsExactly(true);
        assertThat(pieces("why")).containsExactly("Dit au téléphone, sans raison");
        assertThat(alerts()).contains("déjà couvert");
        assertThat(send(lay(UUID.randomUUID(), 40, 60, "NO_WAIT"))).containsExactly("created");
        assertThat(co.text("select why from lin_seen where org_id = ? and step = 'Pose' and from_pk = 40", co.org)).isEqualTo("Le chantier ne pouvait pas attendre");
    }

    @Test
    void aMeasuredRock_asksNothing_butTheOfficeSeesThatNobodySigned() {
        rock(30, 50);
        UUID m = UUID.randomUUID();
        ok(co.post(office, ROCKS + "/measures", measure(m, (String) pieces("id").getFirst(), 30, 50)));
        assertThat(all(places(), "$.sites[0].rockToMeasure")).isEmpty();
        assertThat(alerts()).contains("Rocher à faire signer");
        ok(co.postPart(office, "/api/places/lines/" + line + "/seen", "seen", seen(0, 100, null), "photo", null));
        assertThat(pieces("covered")).containsExactly(true);
        ok(co.postPart(office, ROCKS + "/answers", "answer", answer(m, true, "Agent du client", null), "paper", null));
        assertThat(pieces("covered")).as("signed: nothing left to say").containsExactly(false);
        assertThat(alerts()).isEqualTo("[]");
    }

    /** RC13: one page for the week, one name and one signature (R13-3). */
    @Test
    void thePageOfTheWeek_isPrinted_forWhoSeesTheChantier() throws Exception {
        rock(30, 50);
        rock(60, 70);
        ok(co.post(office, ROCKS + "/measures", measure(UUID.randomUUID(), (String) pieces("id").getFirst(), 31, 49)));
        String path = ROCKS + "/page?projectId=" + co.site;
        assertThat(co.get(office, path).headers().firstValue("content-type")).hasValue("application/pdf");
        String text = new PdfTextExtractor(new PdfReader(page.of(users.findById(co.gerant).orElseThrow(), co.site, null))).getTextFromPage(1).replaceAll("[\\s\\u00a0]+", " ");
        assertThat(text).contains("Rocher de la semaine", "Conduite 1", "P1 + 31 m", "18 m", "Nom", "Signature", "pas encore mesuré");
        assertThat(text).as("no amount on this page").doesNotContain("TND").doesNotContain("Prix");
        TestCompany other = new TestCompany(jdbc, encoder, port);
        assertThat(other.get(other.signIn(other.gerant), path).statusCode()).isEqualTo(404);
        assertThat(co.get(co.signIn(co.stranger()), path).statusCode()).isIn(403, 404);
    }
}
