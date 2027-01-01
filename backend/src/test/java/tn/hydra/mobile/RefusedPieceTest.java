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

/** T414 (docs/modules/place/pieces.md PC10): a step of a piece that the office refused is not done any more, until somebody corrects it. The same rule as the stretches of a line (T406). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RefusedPieceTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final UUID base = UUID.randomUUID(), wall = UUID.randomUUID();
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
        UUID tank = co.id("insert into ouvrage (org_id, project_id, type, name) values (?, ?, 'RESERVOIR', 'Réservoir exemple') returning id", co.org, co.site);
        ok(co.put(office, "/api/places/pieces", "{\"id\":\"" + UUID.randomUUID() + "\",\"ouvrageId\":\"" + tank + "\",\"shape\":\"ROUND\",\"version\":null,\"pieces\":[{\"id\":\"" + base + "\",\"label\":\"Radier\",\"kind\":\"BASE\",\"level\":0},{\"id\":\""
                + wall + "\",\"label\":\"Voile 1\",\"kind\":\"WALL\",\"level\":1}]}"));
    }

    private static <T> List<T> all(String json, String path) { return JsonPath.read(json, path); }

    private List<String> send(String entry) { return all(ok(co.phone(token, "POST", "/api/mobile/entries", "{\"sentAt\":\"" + Instant.now() + "\",\"entries\":[" + entry + "]}")), "$.results[*].state"); }

    private String entry(UUID id, UUID corrects, String more) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"WORK\",\"capturedAt\":\"" + Instant.now() + "\",\"files\":0" + (corrects == null ? "" : ",\"correctsId\":\"" + corrects + "\"") + more + "}";
    }

    private UUID say(UUID piece, String step, UUID corrects) {
        UUID id = UUID.randomUUID();
        assertThat(send(entry(id, corrects, ",\"place\":{\"pieceId\":\"" + piece + "\",\"step\":\"" + step + "\"}"))).containsExactly("created");
        return id;
    }

    private UUID photoIsGood(UUID corrects) {
        UUID id = UUID.randomUUID();
        assertThat(send(entry(id, corrects, ",\"note\":\"La photo est la bonne\""))).containsExactly("created");
        return id;
    }

    private void refuse(UUID entry) { ok(co.post(office, "/api/field-entries/" + entry + "/refuse", "{\"reason\":\"Ce n'est pas fini\"}")); }

    private List<String> steps(UUID piece) { return all(ok(co.get(office, "/api/places?projectId=" + co.site)), "$.structures[0].pieces[?(@.id == '" + piece + "')].steps[*].step"); }

    private List<String> phone(UUID piece) { return all(ok(co.phone(token, "GET", "/api/mobile/places", null)), "$.sites[0].structures[0].pieces[?(@.id == '" + piece + "')].done[*]"); }

    private String evening() { return ok(co.get(office, "/api/places/evening")); }

    @Test
    void refused_itIsNotDoneAnyMore_atTheOffice_onThePhone_andInTheEvening() {
        say(base, "STEEL", null);
        UUID pour = say(base, "POUR", null), done = say(base, "DONE", null);
        assertThat(steps(base)).containsExactly("STEEL", "POUR", "DONE");
        refuse(done);
        assertThat(steps(base)).as("« fini » is gone, the concrete stays").containsExactly("STEEL", "POUR");
        assertThat(phone(base)).containsExactly("STEEL", "POUR");
        assertThat(evening()).contains("Radier : ferraillage, béton coulé").doesNotContain("béton coulé, fini");
        assertThat(ok(co.get(office, "/api/places/pieces/" + base + "/story"))).contains("Béton coulé").doesNotContain("\"Fini\"");
        refuse(pour);
        assertThat(steps(base)).containsExactly("STEEL");
        say(wall, "STEEL", null);
        assertThat(all(ok(co.get(office, "/api/places?projectId=" + co.site)), "$.structures[0].pieces[1].below[*]")).as("the level under is not poured").containsExactly("Radier");
        assertThat(jdbc.queryForObject("select count(*) from pce_step where org_id = ? and cancelled_at is not null", Integer.class, co.org)).as("nothing is written at the refusal").isZero();
    }

    @Test
    void correctedWithoutAPlace_itIsDoneAgain_andRefusedAgain_itGoes() {
        say(base, "POUR", null);
        UUID done = say(base, "DONE", null);
        refuse(done);
        UUID again = photoIsGood(done);
        assertThat(steps(base)).containsExactly("POUR", "DONE");
        refuse(again);
        assertThat(steps(base)).containsExactly("POUR");
        say(wall, "STEEL", again);
        assertThat(steps(base)).as("the correction says another piece: the first word does not come back").containsExactly("POUR");
        assertThat(steps(wall)).containsExactly("STEEL");
    }

    /** « Fini » stands on the concrete: without it, it is not said done; with it again, it is. */
    @Test
    void refusedConcrete_takesFiniAway_untilItIsSaidAgain() {
        UUID pour = say(base, "POUR", null), done = say(base, "DONE", null);
        refuse(pour);
        assertThat(steps(base)).isEmpty();
        assertThat(phone(base)).isEmpty();
        UUID again = say(base, "POUR", pour);
        assertThat(steps(base)).as("corrected").containsExactly("POUR", "DONE");
        refuse(again);
        assertThat(steps(base)).isEmpty();
        refuse(done);
        say(wall, "STEEL", done);
        assertThat(steps(wall)).as("the correction of a « fini » whose concrete is away is not lost").containsExactly("STEEL");
    }

    @Test
    void refused_anotherPersonMaySayTheSameStep() {
        UUID pour = say(base, "POUR", null);
        refuse(pour);
        ok(co.postPart(office, "/api/places/pieces/" + base + "/steps", "done", "{\"id\":\"" + UUID.randomUUID() + "\",\"step\":\"POUR\",\"day\":null,\"why\":\"Vu sur place\"}", "photo", null));
        assertThat(steps(base)).containsExactly("POUR");
        photoIsGood(pour);
        assertThat(steps(base)).as("one only").containsExactly("POUR");
    }

    @Test
    void anotherCompany_changesNothing() {
        UUID pour = say(base, "POUR", null);
        TestCompany other = new TestCompany(jdbc, encoder, port);
        assertThat(other.post(other.signIn(other.gerant), "/api/field-entries/" + pour + "/refuse", "{\"reason\":\"Ce n'est pas fini\"}").statusCode()).isGreaterThanOrEqualTo(400);
        assertThat(steps(base)).containsExactly("POUR");
    }
}
