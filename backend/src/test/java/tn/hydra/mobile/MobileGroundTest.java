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

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;

/** T369 (docs/modules/place/lignes.md LI16): one stretch said once gives the metres of trench, of rock and of sand. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MobileGroundTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final UUID line = UUID.randomUUID();
    private TestCompany co;
    private UUID chef;
    private String token, office;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        chef = co.member("CHEF_CHANTIER");
        jdbc.update("update project set kind = 'CHANTIER' where id = ?", co.site);
        token = co.phone(chef);
        office = co.signIn(co.gerant);
        ok(co.put(office, "/api/places/lines", "{\"id\":\"" + line + "\",\"projectId\":\"" + co.site + "\",\"name\":\"Conduite 1\",\"text\":\"P1;0;36.8;10.18\\nP2;100;36.8009;10.18\\nP3;200;36.8018;10.18\",\"version\":null}"));
    }

    private static String ground(String kind, int from, int to) { return "{\"kind\":\"" + kind + "\",\"from\":" + from + ",\"to\":" + to + "}"; }

    /** grounds null: the phone of before. */
    private String say(UUID id, String step, int from, int to, String grounds, String more) {
        String place = "{\"lineId\":\"" + line + "\",\"step\":\"" + step + "\",\"fromPk\":" + from + ",\"toPk\":" + to + (grounds == null ? "" : ",\"grounds\":[" + grounds + "]") + "}";
        String entry = "{\"id\":\"" + id + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"WORK\",\"capturedAt\":\"" + Instant.now() + "\",\"files\":0" + more + ",\"place\":" + place + "}";
        String answer = ok(co.phone(token, "POST", "/api/mobile/entries", "{\"sentAt\":\"" + Instant.now() + "\",\"entries\":[" + entry + "]}"));
        return JsonPath.read(answer, "$.results[0].state");
    }

    private String trench(String what) { return JsonPath.read(ok(co.get(office, "/api/places?projectId=" + co.site)), "$.lines[0].steps[?(@.label == 'Tranchée')]" + what).toString(); }

    @Test
    void oneStretch_givesTrench_rockAndSand() {
        UUID id = UUID.randomUUID();
        String said = ground("EARTH", 0, 100) + "," + ground("ROCK", 40, 60) + "," + ground("SAND", 40, 60);
        assertThat(say(id, "Tranchée", 0, 100, said, "")).isEqualTo("created");
        assertThat(say(id, "Tranchée", 0, 100, said, "")).as("sent twice").isEqualTo("duplicate");
        assertThat(trench("['seen','asksGround']")).isEqualTo("[{\"seen\":100.0,\"asksGround\":true}]");
        assertThat(trench(".ground['earth','rock','sand']")).isEqualTo("[{\"earth\":80.0,\"rock\":20.0,\"sand\":20.0}]");
        assertThat(jdbc.queryForObject("select note from site_entry where id = ?", String.class, id)).contains("terre 80 m, rocher 20 m, sable 20 m");
    }

    /** The same file is in hydra_v0. */
    @Test
    void theExample_isReceived() throws java.io.IOException {
        String example = java.nio.file.Files.readString(java.nio.file.Path.of("../contract/mobile/examples/ground-entries-request.json")), prefix = "00000000-0000-4000-8000-0000000000";
        ok(co.phone(token, "POST", "/api/mobile/entries", example.replace(prefix + "a1", co.site.toString()).replace(prefix + "d1", line.toString()).replace(prefix + "35", UUID.randomUUID().toString())));
        assertThat(trench(".ground['earth','rock','sand']")).isEqualTo("[{\"earth\":80.0,\"rock\":20.0,\"sand\":20.0}]");
    }

    @Test
    void aPhoneOfBefore_stillSends_andNothingIsInvented() {
        assertThat(say(UUID.randomUUID(), "Tranchée", 0, 100, null, "")).isEqualTo("created");
        assertThat(trench(".seen")).isEqualTo("[100.0]");
        assertThat(trench(".ground")).as("not said is not earth").isEqualTo("[]");
    }

    @Test
    void theLastWordWins_andTheSameMetresCountOnce() {
        say(UUID.randomUUID(), "Tranchée", 0, 100, ground("EARTH", 0, 100), "");
        say(UUID.randomUUID(), "Tranchée", 50, 120, ground("ROCK", 50, 120) + "," + ground("SAND", 50, 120), "");
        assertThat(trench(".ground['earth','rock','sand']")).isEqualTo("[{\"earth\":50.0,\"rock\":70.0,\"sand\":70.0}]");
        assertThat(trench(".seen")).isEqualTo("[120.0]");
    }

    @Test
    void takenBackWithItsStretch_andNothingOutsideOfIt_orOnAnotherStep_orUnknown() {
        UUID first = UUID.randomUUID();
        assertThat(say(first, "Tranchée", 0, 50, ground("ROCK", 0, 500) + "," + ground("LAVA", 0, 50) + "," + ground("SAND", 30, 10), "")).as("never refused for its ground").isEqualTo("created");
        assertThat(trench(".ground['earth','rock','sand']")).isEqualTo("[{\"earth\":0.0,\"rock\":50.0,\"sand\":0.0}]");
        ok(co.post(office, "/api/field-entries/" + first + "/refuse", "{\"reason\":\"Pas jusque là\"}"));
        assertThat(say(UUID.randomUUID(), "Tranchée", 0, 40, ground("EARTH", 0, 40), ",\"correctsId\":\"" + first + "\"")).isEqualTo("created");
        assertThat(trench(".ground['earth','rock','sand']")).isEqualTo("[{\"earth\":40.0,\"rock\":0.0,\"sand\":0.0}]");
        say(UUID.randomUUID(), "Pose", 0, 40, ground("ROCK", 0, 40), "");
        assertThat(jdbc.queryForObject("select count(*) from lin_ground where org_id = ?", Long.class, co.org)).isEqualTo(2);
    }

    @Test
    void theOffice_saysIt_too_andThePhoneKnowsWhereToAsk() {
        ok(co.postPart(office, "/api/places/lines/" + line + "/seen", "seen", "{\"id\":\"" + UUID.randomUUID() + "\",\"step\":\"Tranchée\",\"fromPk\":0,\"toPk\":30,\"grounds\":[" + ground("ROCK", 0, 30) + "]}", "photo", null));
        assertThat(trench(".ground.rock")).isEqualTo("[30.0]");
        String phone = ok(co.phone(token, "GET", "/api/mobile/places", null));
        List<String> asks = JsonPath.read(phone, "$.sites[0].lines[0].steps[?(@.asksGround == true)].label");
        assertThat(asks).containsExactly("Tranchée");
        assertThat(phone).as("no figure to read as a bill").doesNotContain("\"rock\"");
    }

    @Test
    void anotherCompany_neverReadsIt() {
        say(UUID.randomUUID(), "Tranchée", 0, 100, ground("ROCK", 0, 100), "");
        TestCompany other = new TestCompany(jdbc, encoder, port);
        assertThat(other.get(other.signIn(other.gerant), "/api/places?projectId=" + co.site).body()).doesNotContain("\"rock\"");
    }
}
