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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;

/** T398 (docs/modules/place/rocher.md RC1 to RC6): the rock begins, the rock ends, at two moments; nothing is assumed between. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RockMarksTest {

    private static final String ENTRIES = "/api/mobile/entries", EXAMPLE = "00000000-0000-4000-8000-0000000000";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final UUID line = UUID.randomUUID();
    private final String prefix = UUID.randomUUID().toString().substring(0, 34);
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

    private void refuse(UUID entry) { ok(co.post(office, "/api/field-entries/" + entry + "/refuse", "{\"reason\":\"Pas le bon endroit\"}")); }

    private List<Object> rock() { return all(page(), "$.lines[0].steps[?(@.label == 'Tranchée')].ground.rock"); }

    @Test
    void theExample_isReceivedOnce_andTheStretchHasOneOwner() throws IOException {
        String sent = Files.readString(Path.of("../contract/mobile/examples/rock-entries-request.json")).replace(EXAMPLE + "a1", co.site.toString()).replace(EXAMPLE + "d1", line.toString()).replace(EXAMPLE, prefix)
                .replaceAll("2026-12-29T1", Instant.now().minusSeconds(86_400).toString().substring(0, 11) + "1");
        assertThat(all(ok(co.phone(token, "POST", ENTRIES, sent)), "$.results[*].state")).containsExactly("created", "created");
        assertThat(all(ok(co.phone(token, "POST", ENTRIES, sent)), "$.results[*].state")).as("sent again: written once").containsExactly("duplicate", "duplicate");
        assertThat(co.text("select note from site_entry where id = ?::uuid", prefix + "61")).isEqualTo("Conduite 1 — Le rocher commence entre P1 et P2, à 68 m de P1");
        assertThat(co.text("select note from site_entry where id = ?::uuid", prefix + "62")).isEqualTo("Conduite 1 — Le rocher finit entre P1 et P2, à 85 m de P1");
        assertThat(rock()).containsExactly(17.0);
        assertThat(jdbc.queryForObject("select count(*) from lin_ground where org_id = ?", Integer.class, co.org)).as("one stretch, no second table of metres").isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from site_entry where org_id = ? and quantity is not null", Integer.class, co.org)).isZero();
        assertThat(all(places(), "$.sites[0].rocks")).isEmpty();
    }

    @Test
    void openTheNextMorning_nothingAssumedBetween() {
        UUID begin = UUID.randomUUID(), end = UUID.randomUUID();
        Instant yesterday = Instant.now().minusSeconds(86_400);
        send(begin(begin, 68, yesterday));
        assertThat(rock()).as("no metres before the end is said").isEmpty();
        String p = places();
        assertThat(all(p, "$.sites[0].rocks[*].id")).containsExactly(begin.toString());
        assertThat(all(p, "$.sites[0].rocks[*].pk")).containsExactly(68.0);
        assertThat(all(p, "$.sites[0].rocks[*].where")).containsExactly("entre P1 et P2, à 68 m de P1");
        assertThat(all(ok(co.get(office, "/api/places/evening")), "$.sites[*].alerts[?(@.kind == 'ROCK')].what").toString()).contains("Rocher commencé, Conduite 1 entre P1 et P2, à 68 m de P1", "dites où il finit");
        send(end(end, 90, begin, Instant.now()));
        assertThat(rock()).containsExactly(22.0);
        assertThat(all(places(), "$.sites[0].rocks")).isEmpty();
        assertThat(all(ok(co.get(office, "/api/places/evening")), "$.sites[*].alerts[?(@.kind == 'ROCK')].what").toString()).doesNotContain("Rocher commencé").contains("Rocher à mesurer : 22 m, Conduite 1");
    }

    /** Two phones without network: the end comes before the beginning, and nobody named it. */
    @Test
    void theEndArrivesFirst_theBeginningFindsIt() {
        UUID begin = UUID.randomUUID(), end = UUID.randomUUID();
        Instant now = Instant.now();
        send(end(end, 40, null, now));
        assertThat(rock()).isEmpty();
        assertThat(all(page(), "$.rocks[*].state")).containsExactly("ALONE");
        send(begin(begin, 60, now.minusSeconds(7200)));
        assertThat(rock()).as("the work goes from P3 to P1: the metres are the same").containsExactly(20.0);
    }

    /** Two rocks open, and an end that names none: HYDRA does not choose. */
    @Test
    void twoOpen_andAnEndThatNamesNone_isLeftToTheOffice() {
        Instant now = Instant.now();
        send(begin(UUID.randomUUID(), 20, now.minusSeconds(900)), begin(UUID.randomUUID(), 60, now.minusSeconds(600)), end(UUID.randomUUID(), 80, null, now));
        assertThat(rock()).isEmpty();
        assertThat(all(page(), "$.rocks[*].state")).containsExactlyInAnyOrder("OPEN", "OPEN", "ALONE");
    }

    @Test
    void correcting_theBeginning_keepsTheEnd_andTakesTheOldMetresAway() {
        UUID begin = UUID.randomUUID(), end = UUID.randomUUID(), again = UUID.randomUUID(), shorter = UUID.randomUUID();
        Instant now = Instant.now();
        send(begin(begin, 50, now.minusSeconds(900)), end(end, 90, begin, now.minusSeconds(600)));
        assertThat(rock()).containsExactly(40.0);
        refuse(begin);
        assertThat(send(mark(again, "BEGIN", 70, "", now, ",\"correctsId\":\"" + begin + "\""))).containsExactly("created");
        assertThat(rock()).containsExactly(20.0);
        refuse(end);
        assertThat(send(mark(shorter, "END", 80, "", now, ",\"correctsId\":\"" + end + "\""))).containsExactly("created");
        assertThat(rock()).containsExactly(10.0);
    }

    /** T406 (RC16): what the office refused is no longer on the line; the beginning waits for its end again. A correction without a place keeps the place. */
    @Test
    void refusedByTheOffice_theStretchAndItsRockGo_untilTheCorrection() {
        UUID begin = UUID.randomUUID(), end = UUID.randomUUID(), earth = UUID.randomUUID();
        Instant now = Instant.now();
        send(begin(begin, 50, now.minusSeconds(900)), end(end, 90, begin, now.minusSeconds(600)));
        refuse(end);
        assertThat(rock()).as("no metre left").isEmpty();
        assertThat(dug()).containsExactly(0.0);
        assertThat(all(page(), "$.rocks[*].state")).as("it has no end any more").containsExactly("OPEN");
        assertThat(all(places(), "$..rocks[*].id")).as("every phone is asked its end again").containsExactly(begin.toString());
        send("{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"WORK\",\"capturedAt\":\"" + now + "\",\"files\":0,\"note\":\"La photo est la bonne\",\"correctsId\":\"" + end + "\"}");
        assertThat(rock()).as("corrected, the place was right").containsExactly(40.0);
        assertThat(all(page(), "$.rocks")).isEmpty();
        send("{\"id\":\"" + earth + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"WORK\",\"capturedAt\":\"" + now + "\",\"files\":0,\"place\":{\"lineId\":\"" + line + "\",\"step\":\"Tranchée\",\"fromPk\":100,\"toPk\":180}}");
        assertThat(dug()).containsExactly(120.0);
        refuse(earth);
        assertThat(dug()).as("the same for a stretch without rock").containsExactly(40.0);
    }

    @Test
    void refusedBeginning_theEndStaysAlone_andTheNextBeginningTakesIt() {
        UUID begin = UUID.randomUUID(), end = UUID.randomUUID();
        Instant now = Instant.now();
        send(begin(begin, 50, now.minusSeconds(900)), end(end, 90, begin, now.minusSeconds(600)));
        refuse(begin);
        assertThat(rock()).isEmpty();
        assertThat(all(page(), "$.rocks[*].state")).containsExactly("ALONE");
        send(begin(UUID.randomUUID(), 60, now.minusSeconds(800)));
        assertThat(rock()).containsExactly(30.0);
        assertThat(all(page(), "$.rocks")).isEmpty();
    }

    @Test
    void refusedEnd_anotherEndMayCloseTheSameBeginning() {
        UUID begin = UUID.randomUUID(), end = UUID.randomUUID();
        Instant now = Instant.now();
        send(begin(begin, 50, now.minusSeconds(900)), end(end, 90, begin, now.minusSeconds(600)));
        refuse(end);
        assertThat(send(end(UUID.randomUUID(), 70, begin, now))).containsExactly("created");
        assertThat(rock()).containsExactly(20.0);
    }

    private List<Object> dug() { return all(page(), "$.lines[0].steps[?(@.label == 'Tranchée')].seen"); }

    /** The rough fifths of the day do not move what was marked at its beginning and its end (RC5). */
    @Test
    void theFifthsOfTheDay_doNotMoveTheMarks() {
        UUID begin = UUID.randomUUID();
        Instant now = Instant.now();
        send(begin(begin, 12, now.minusSeconds(900)), end(UUID.randomUUID(), 30, begin, now.minusSeconds(600)));
        send("{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"WORK\",\"capturedAt\":\"" + now + "\",\"files\":0,\"place\":{\"lineId\":\"" + line
                + "\",\"step\":\"Tranchée\",\"fromPk\":0,\"toPk\":100,\"grounds\":[{\"kind\":\"EARTH\",\"from\":0,\"to\":80},{\"kind\":\"ROCK\",\"from\":80,\"to\":100}]}}");
        assertThat(rock()).containsExactly(38.0);
        assertThat(all(page(), "$.lines[0].steps[?(@.label == 'Tranchée')].ground.earth")).containsExactly(62.0);
    }

    @Test
    void takenBack_byWhoSaidIt_orByWhoChecks_neverByAnotherCompany() {
        UUID begin = UUID.randomUUID();
        send(begin(begin, 20, Instant.now()));
        TestCompany other = new TestCompany(jdbc, encoder, port);
        assertThat(other.delete(other.signIn(other.gerant), "/api/places/rocks/" + begin).statusCode()).isEqualTo(404);
        assertThat(co.delete(co.signIn(co.member("CHEF_CHANTIER")), "/api/places/rocks/" + begin).statusCode()).isEqualTo(403);
        assertThat(all(page(), "$.rocks")).hasSize(1);
        ok(co.delete(office, "/api/places/rocks/" + begin));
        assertThat(all(page(), "$.rocks")).isEmpty();
        UUID theirs = UUID.randomUUID();
        ok(other.put(other.signIn(other.gerant), "/api/places/lines", "{\"id\":\"" + theirs + "\",\"projectId\":\"" + other.site + "\",\"name\":\"Ailleurs\",\"text\":\"P1;0\\nP2;100\",\"version\":null}"));
        assertThat(send(begin(UUID.randomUUID(), 20, Instant.now()).replace(line.toString(), theirs.toString()))).as("a line of another company").containsExactly("rejected");
    }
}
