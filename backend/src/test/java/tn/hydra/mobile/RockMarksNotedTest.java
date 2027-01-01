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
import static tn.hydra.support.TestCompany.refused;

/** T415 (docs/modules/place/rocher.md RC17): the two marks of a rock wait for nobody. They stay readable, and the office may refuse them. Everything else of the site still waits. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RockMarksNotedTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final UUID line = UUID.randomUUID(), begin = UUID.randomUUID(), end = UUID.randomUUID();
    private TestCompany co;
    private String token, office;

    @BeforeEach
    void twoMarks() {
        co = new TestCompany(jdbc, encoder, port);
        UUID chef = co.member("CHEF_CHANTIER");
        jdbc.update("update project set kind = 'CHANTIER' where id = ?", co.site);
        jdbc.update("update project_member set can_upload = true where user_id = ?", chef);
        token = co.phone(chef);
        office = co.signIn(co.gerant);
        ok(co.put(office, "/api/places/lines", "{\"id\":\"" + line + "\",\"projectId\":\"" + co.site + "\",\"name\":\"Conduite 1\",\"text\":\"P1;0;36.8;10.18\\nP2;100;36.8009;10.18\",\"version\":null}"));
        send(begin, ",\"place\":{\"lineId\":\"" + line + "\",\"rock\":\"BEGIN\",\"toPk\":20,\"pictured\":true}");
        send(end, ",\"place\":{\"lineId\":\"" + line + "\",\"rock\":\"END\",\"toPk\":50,\"rockId\":\"" + begin + "\",\"pictured\":true}");
    }

    private static <T> List<T> all(String json, String path) { return JsonPath.read(json, path); }

    private void send(UUID id, String more) {
        String entry = "{\"id\":\"" + id + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"WORK\",\"capturedAt\":\"" + Instant.now() + "\",\"files\":0" + more + "}";
        assertThat(all(ok(co.phone(token, "POST", "/api/mobile/entries", "{\"sentAt\":\"" + Instant.now() + "\",\"entries\":[" + entry + "]}")), "$.results[*].state")).containsExactly("created");
    }

    private String list(String status) { return ok(co.get(office, "/api/field-entries" + (status == null ? "" : "?status=" + status))); }

    private int todo() { return JsonPath.read(ok(co.get(office, "/api/my-actions?family=ENTRY")), "$.todo"); }

    private List<String> step(UUID id) { return all(ok(co.phone(token, "GET", "/api/mobile/entries", null)), "$.items[?(@.id == '" + id + "')].step"); }

    private List<String> ids(String status) { return all(list(status), "$.items[*].id"); }

    @Test
    void nobodyHasToAcceptThem_andEverybodyCanReadThem() {
        assertThat(ids("PENDING")).isEmpty();
        assertThat((int) JsonPath.read(list(null), "$.pending")).isZero();
        assertThat(all(list(null), "$.items[*].status")).containsExactly("NOTED", "NOTED");
        assertThat(ids("NOTED")).containsExactlyInAnyOrder(begin.toString(), end.toString());
        assertThat(todo()).as("« À faire » of the office").isZero();
        assertThat(step(begin)).as("the phone does not say « en attente »").containsExactly("NOTED");
        assertThat(ok(co.get(office, "/api/field-entries/" + begin))).contains("Le rocher commence", "\"NOTED\"");
        assertThat(all(ok(co.get(office, "/api/places?projectId=" + co.site)), "$.lines[0].steps[?(@.label == 'Tranchée')].ground.rock")).containsExactly(30.0);
    }

    @Test
    void theOfficeMayStillRefuse_neverAccept() {
        refused(co.post(office, "/api/field-entries/" + begin + "/accept", "{\"work\":{\"articleKey\":null,\"quantity\":3,\"uom\":\"m\"}}"), 409, "ENTRY_NOTED");
        ok(co.post(office, "/api/field-entries/" + end + "/refuse", "{\"reason\":\"Pas le bon endroit\"}"));
        assertThat(ids("REFUSED")).containsExactly(end.toString());
        assertThat(all(ok(co.phone(token, "GET", "/api/mobile/entries", null)), "$.items[?(@.id == '" + end + "')].state")).containsExactly("REFUSED");
        UUID again = UUID.randomUUID();
        send(again, ",\"note\":\"La photo est la bonne\",\"correctsId\":\"" + end + "\"");
        assertThat(ids("NOTED")).as("the answer of the site brings the mark back: it waits for nobody either").containsExactlyInAnyOrder(begin.toString(), again.toString());
        assertThat(ids("PENDING")).isEmpty();
    }

    @Test
    void everythingElse_stillWaits() {
        UUID work = UUID.randomUUID(), stretch = UUID.randomUUID(), counted = UUID.randomUUID();
        send(work, ",\"quantity\":4,\"uom\":\"m\"");
        send(stretch, ",\"place\":{\"lineId\":\"" + line + "\",\"step\":\"Pose\",\"fromPk\":0,\"toPk\":10}");
        send(counted, ",\"quantity\":6,\"uom\":\"m\",\"place\":{\"lineId\":\"" + line + "\",\"rock\":\"BEGIN\",\"toPk\":70,\"pictured\":true}");
        assertThat(ids("PENDING")).as("a quantity is never hidden, even with a mark").containsExactlyInAnyOrder(work.toString(), stretch.toString(), counted.toString());
        assertThat(todo()).isEqualTo(3);
        assertThat(step(work)).containsExactly((String) null);
        ok(co.post(office, "/api/field-entries/" + end + "/refuse", "{\"reason\":\"Pas le bon endroit\"}"));
        UUID other = UUID.randomUUID();
        send(other, ",\"correctsId\":\"" + end + "\",\"place\":{\"lineId\":\"" + line + "\",\"step\":\"Pose\",\"fromPk\":10,\"toPk\":20}");
        assertThat(ids("PENDING")).as("the mark became a stretch: it waits").contains(other.toString());
    }
}
