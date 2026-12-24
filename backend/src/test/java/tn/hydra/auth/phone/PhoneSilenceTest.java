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

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** T146 (docs/modules/user/connexion-telephone.md, TP11): a phone of the site that gives no more news. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PhoneSilenceTest {

    private static final String RULE = "/api/phones/silence";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private UUID chef;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        chef = co.member("CHEF_CHANTIER");
    }

    /** 21/12/2026 is a Monday. */
    @Test
    void sundayDoesNotCount() {
        assertThat(PhoneSilence.workingDaysBefore(LocalDate.of(2026, 12, 24), 2)).isEqualTo("2026-12-22");
        assertThat(PhoneSilence.workingDaysBefore(LocalDate.of(2026, 12, 21), 1)).isEqualTo("2026-12-19");
        assertThat(PhoneSilence.workingDaysBefore(LocalDate.of(2026, 12, 21), 2)).isEqualTo("2026-12-18");
    }

    @Test
    void withoutNews_theOfficeIsTold_andTheListSaysWhichOne() {
        String token = co.phone(chef);
        co.phone(co.member("CHEF_CHANTIER"));
        assertThat(told(co.gerant)).isEmpty();
        silentSince(phoneOf(token), 5);
        assertThat(told(co.gerant)).containsExactly(1);
        assertThat(told(chef)).as("no right to the list").isEmpty();
        assertThat(quietOnes()).containsExactly(phoneOf(token).toString());
        assertThat((List<Boolean>) JsonPath.read(ok(co.get(co.signIn(co.gerant), "/api/phones")), "$.items[*].quiet")).as("who to call comes first").containsExactly(true, false);

        ok(co.phone(token, "GET", "/api/mobile/start", null));
        assertThat(told(co.gerant)).as("it came back").isEmpty();
        assertThat(quietOnes()).isEmpty();
    }

    @Test
    void onlyTheLastPhone_ofSomebodyStillHere() {
        UUID old = phoneOf(co.phone(chef)), last = phoneOf(co.phone(chef));
        silentSince(old, 8);
        assertThat(told(co.gerant)).as("a new phone replaced it").isEmpty();
        silentSince(last, 5);
        assertThat(quietOnes()).containsExactly(last.toString());
        jdbc.update("update app_user set is_active = false where id = ?", chef);
        assertThat(told(co.gerant)).as("closed account").isEmpty();
        jdbc.update("update app_user set is_active = true where id = ?", chef);
        silentSince(old, 40);
        silentSince(last, 31);
        assertThat(told(co.gerant)).as("must sign in again: the list says it already").isEmpty();
    }

    @Test
    void theCompanyChooses_orNever_andTheOtherSettingsStay() {
        String boss = co.signIn(co.gerant);
        UUID phone = phoneOf(co.phone(chef));
        silentSince(phone, 5);
        refused(co.put(co.signIn(chef), RULE, "{\"days\":3}"), 403, "FORBIDDEN");
        refused(co.put(boss, RULE, "{\"days\":0}"), 400, "PHONE_SILENCE");
        refused(co.put(boss, RULE, "{\"days\":16}"), 400, "PHONE_SILENCE");
        assertThat((Integer) JsonPath.read(ok(co.get(boss, "/api/phones")), "$.silentDays")).isEqualTo(2);

        String saved = ok(co.put(boss, RULE, "{\"days\":15}"));
        assertThat((Integer) JsonPath.read(saved, "$.silentDays")).isEqualTo(15);
        assertThat((Integer) JsonPath.read(saved, "$.setting.signedInDays")).isEqualTo(30);
        assertThat(told(co.gerant)).isEmpty();

        ok(co.put(boss, RULE, "{\"days\":null}"));
        silentSince(phone, 25);
        assertThat(told(co.gerant)).as("never").isEmpty();
        ok(co.put(boss, "/api/phones/setting", "{\"signedInDays\":60,\"voiceSeconds\":60,\"photosOnWifi\":true,\"reminderHour\":null}"));
        assertThat(jdbc.queryForObject("select silent_days from mobile_setting where org_id = ?", Integer.class, co.org)).as("not touched by the other settings").isNull();
    }

    @Test
    void anotherCompanySeesNothing() {
        silentSince(phoneOf(co.phone(chef)), 5);
        TestCompany elsewhere = new TestCompany(jdbc, encoder, port);
        assertThat((List<?>) JsonPath.read(ok(elsewhere.get(elsewhere.signIn(elsewhere.gerant), "/api/home")), "$.lines[?(@.code == 'PHONE_SILENT')]")).isEmpty();
    }

    private List<Integer> told(UUID person) {
        return JsonPath.read(ok(co.get(co.signIn(person), "/api/home")), "$.lines[?(@.code == 'PHONE_SILENT')].count");
    }

    private List<String> quietOnes() {
        return JsonPath.read(ok(co.get(co.signIn(co.gerant), "/api/phones")), "$.items[?(@.quiet == true)].id");
    }

    private static UUID phoneOf(String token) { return UUID.fromString(token.split("\\.")[0]); }

    private void silentSince(UUID phone, int daysAgo) {
        jdbc.update("update mobile_phone set last_seen_at = now() - make_interval(days => ?) where id = ?", daysAgo, phone);
    }
}
