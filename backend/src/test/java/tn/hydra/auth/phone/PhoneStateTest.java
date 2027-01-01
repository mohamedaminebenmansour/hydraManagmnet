package tn.hydra.auth.phone;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import tn.hydra.support.TestCompany;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** T408 (docs/modules/user/connexion-telephone.md, TP12): « État du téléphone ». Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PhoneStateTest {

    private static final String STATE = "/api/mobile/state";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private UUID chef;
    private String phone;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        chef = co.member("CHEF_CHANTIER");
        phone = co.phone(chef);
    }

    /** The example that the app reads too. Its clock is days late: only the time between two hours of the phone counts. */
    @Test
    void theOfficeReadsWhatThePhoneSaid_andIsToldThatItDoesNotLeave() throws Exception {
        assertThat((Object) told().get("told")).as("nothing said yet").isNull();
        say(Files.readString(Path.of("../contract/mobile/examples/phone-state-request.json")));

        Map<String, Object> s = state();
        assertThat(s).containsEntry("byPerson", true).containsEntry("version", "2.0.0+20").containsEntry("model", "Samsung SM-A127F").containsEntry("system", "Android 11").containsEntry("freeMb", 812)
                .containsEntry("camera", true).containsEntry("place", false).containsEntry("microphone", null).containsEntry("entries", 2).containsEntry("files", 3).containsEntry("stopped", 1).containsEntry("stuck", true);
        Instant at = Instant.parse((String) s.get("at")), since = Instant.parse((String) s.get("since"));
        assertThat(ChronoUnit.MINUTES.between(since, at)).as("two days, 7 h 20").isBetween(55L * 60 + 19, 55L * 60 + 21);
        assertThat((List<?>) s.get("failures")).hasSize(1);
        assertThat(home(co.gerant)).containsExactly(1);
        assertThat(home(chef)).as("no right to the list").isEmpty();
    }

    @Test
    void waitingSinceThisMorning_isNormal_andItStopsWhenAllHasLeft() {
        say(waiting(2, 0, 5, 0));
        assertThat(state()).containsEntry("stuck", false);
        assertThat(home(co.gerant)).isEmpty();

        say(waiting(2, 1, 30, 0));
        assertThat(state()).containsEntry("stuck", true);
        assertThat(home(co.gerant)).containsExactly(1);

        say(waiting(0, 0, 30, 0));
        assertThat(state()).containsEntry("stuck", false).containsEntry("since", null);
        assertThat(home(co.gerant)).isEmpty();

        say(waiting(0, 0, 0, 1));
        assertThat(state()).as("refused: it never leaves alone").containsEntry("stuck", true);
        assertThat(jdbc.queryForObject("select count(*) from mobile_phone_state where org_id = ?", Integer.class, co.org)).as("one line for a phone").isOne();
    }

    /** Never a photo, a text, a position or an amount: what is not of the list does not enter, and the rest is kept. */
    @Test
    void nothingElseCanEnter() {
        say("""
                {"entries":-4,"files":2000000000,"freeMb":-1,"version":"<b>2</b>","model":"Ma note : \\n payé","system":"  ","note":"un texte","latitude":36.8,"amount":125.500,
                 "failures":[{"what":"un texte","why":"un autre","at":"2999-01-01T00:00:00Z"},null,{"what":"VOICE","why":"GONE"},{},{},{},{},{}]}""");
        Map<String, Object> s = state();
        assertThat(s).containsEntry("entries", 0).containsEntry("files", 1_000_000).containsEntry("freeMb", 0).containsEntry("version", null).containsEntry("system", null).containsEntry("byPerson", false);
        List<Map<String, Object>> failures = JsonPath.read(ok(co.get(co.signIn(co.gerant), "/api/phones")), "$.items[0].told.failures");
        assertThat(failures).hasSize(5);
        assertThat(failures.getFirst()).containsEntry("what", "ENTRY").containsEntry("why", "OTHER");
        assertThat(Instant.parse((String) failures.getFirst().get("at"))).isBeforeOrEqualTo(Instant.now().plusSeconds(5));
        assertThat(failures.get(1)).containsEntry("what", "VOICE").containsEntry("why", "GONE");
        String row = jdbc.queryForObject("select to_jsonb(s)::text from mobile_phone_state s where org_id = ?", String.class, co.org);
        assertThat(row).doesNotContain("un texte", "36.8", "125.5", "un autre", "\\n");
    }

    @Test
    void onlyTheLastPhone_stillConnected_andOfThisCompany() {
        say(waiting(1, 0, 48, 0));
        refused(co.get(co.signIn(chef), "/api/phones"), 403, "FORBIDDEN");
        assertThat(co.put(co.signIn(chef), STATE, "{}").statusCode()).as("a browser is not a phone").isIn(401, 403);

        TestCompany elsewhere = new TestCompany(jdbc, encoder, port);
        assertThat((List<?>) JsonPath.read(ok(elsewhere.get(elsewhere.signIn(elsewhere.gerant), "/api/home")), "$.lines[?(@.code == 'PHONE_STUCK')]")).isEmpty();
        assertThat((List<?>) JsonPath.read(ok(elsewhere.get(elsewhere.signIn(elsewhere.gerant), "/api/phones")), "$.items")).isEmpty();

        co.phone(chef);
        assertThat(home(co.gerant)).as("a new phone replaced it").isEmpty();
    }

    @Test
    void aStoppedPhone_isNoLongerAnAlert() {
        say(waiting(1, 0, 48, 0));
        assertThat(home(co.gerant)).containsExactly(1);
        ok(co.post(co.signIn(co.gerant), "/api/phones/" + phone.split("\\.")[0] + "/stop", "{}"));
        assertThat(home(co.gerant)).isEmpty();
    }

    private static String waiting(int entries, int files, int hours, int stopped) {
        return "{\"sentAt\":\"%s\",\"entries\":%d,\"files\":%d,\"since\":\"%s\",\"stopped\":%d}".formatted(Instant.now(), entries, files, Instant.now().minus(hours, ChronoUnit.HOURS), stopped);
    }

    private void say(String body) { ok(co.phone(phone, "PUT", STATE, body)); }

    private Map<String, Object> told() { return JsonPath.read(ok(co.get(co.signIn(co.gerant), "/api/phones")), "$.items[0]"); }

    @SuppressWarnings("unchecked")
    private Map<String, Object> state() { return (Map<String, Object>) told().get("told"); }

    private List<Integer> home(UUID person) { return JsonPath.read(ok(co.get(co.signIn(person), "/api/home")), "$.lines[?(@.code == 'PHONE_STUCK')].count"); }
}
