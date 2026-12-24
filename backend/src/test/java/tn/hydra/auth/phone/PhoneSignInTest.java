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

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** T128 (docs/modules/user/connexion-telephone.md): the sign-in of a phone through the real server. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PhoneSignInTest {

    private static final String START = "/api/mobile/start", PHONES = "/api/phones";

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

    @Test
    void onePassword_thenTheTokenOpensTheApp_withTheRightsOfToday() {
        HttpResponse<String> in = co.phoneSignIn(chef, ",\"phoneName\":\"  Samsung A15 \"");
        String token = JsonPath.read(ok(in), "$.token");
        assertThat(in.headers().allValues("set-cookie")).as("no session").isEmpty();
        String start = ok(app(token));
        assertThat((String) JsonPath.read(start, "$.personId")).isEqualTo(chef.toString());
        assertThat((List<String>) JsonPath.read(start, "$.rights")).contains("FIELD_CREATE").doesNotContain("CASH_POST");
        assertThat(co.text("select name from mobile_phone where user_id = ?", chef)).isEqualTo("Samsung A15");

        jdbc.update("delete from user_role where user_id = ?", chef);
        assertThat((List<String>) JsonPath.read(ok(app(token)), "$.rights")).doesNotContain("FIELD_CREATE");
    }

    @Test
    void withoutAGoodToken_nothingOpens() {
        String token = co.phone(chef);
        String other = co.phone(co.member("CHEF_CHANTIER"));
        for (String bad : new String[] {null, "", "x", "x.y", UUID.randomUUID() + ".y", token + "0", token.split("\\.")[0] + "." + other.split("\\.")[1]}) {
            assertThat(app(bad).statusCode()).as("token " + bad).isEqualTo(401);
        }
    }

    @Test
    void theTokenOpensOnlyTheApp_andASessionOnlyTheOffice() {
        assertThat(co.phone(co.phone(chef), "GET", "/api/projects", null).statusCode()).isEqualTo(401);
        assertThat(co.get(co.signIn(chef), START).statusCode()).isEqualTo(401);
        assertThat(co.phone(null, "POST", "/api/mobile/sign-out", "{}").statusCode()).as("no token").isIn(401, 403);
    }

    @Test
    void theOfficeStopsALostPhone_theOtherOneGoesOn() {
        String lost = co.phone(chef), kept = co.phone(chef), boss = co.signIn(co.gerant);
        UUID id = UUID.fromString(lost.split("\\.")[0]);
        refused(co.post(co.signIn(chef), PHONES + "/" + id + "/stop", "{}"), 403, "FORBIDDEN");
        TestCompany elsewhere = new TestCompany(jdbc, encoder, port);
        refused(elsewhere.post(elsewhere.signIn(elsewhere.gerant), PHONES + "/" + id + "/stop", "{}"), 404, "PHONE_NOT_FOUND");
        assertThat((List<?>) JsonPath.read(ok(elsewhere.get(elsewhere.signIn(elsewhere.gerant), PHONES)), "$.items")).isEmpty();
        ok(app(lost));

        ok(co.post(boss, PHONES + "/" + id + "/stop", "{}"));
        assertThat(app(lost).statusCode()).isEqualTo(401);
        ok(app(kept));
        assertThat((List<String>) JsonPath.read(ok(co.get(boss, PHONES)), "$.items[*].state")).containsExactlyInAnyOrder("ON", "STOPPED");
        assertThat(co.events(id)).contains("PHONE_SIGN_IN", "PHONE_STOPPED");
    }

    @Test
    void signOut_stopsThisPhone() {
        String token = co.phone(chef);
        ok(co.phone(token, "POST", "/api/mobile/sign-out", "{}"));
        assertThat(app(token).statusCode()).isEqualTo(401);
    }

    @Test
    void aNewPassword_aClosedAccount_andTheOtherDevicesDisconnected_stopThePhone() {
        String token = co.phone(chef);
        String old = co.text("select password_hash from app_user where id = ?", chef);
        jdbc.update("update app_user set password_hash = ? where id = ?", encoder.encode(co.secret()), chef);
        assertThat(app(token).statusCode()).as("new password").isEqualTo(401);
        jdbc.update("update app_user set password_hash = ?, is_active = false where id = ?", old, chef);
        assertThat(app(token).statusCode()).as("closed account").isEqualTo(401);
        jdbc.update("update app_user set is_active = true where id = ?", chef);
        ok(app(token));
        ok(co.post(co.signIn(chef), "/api/me/sessions/revoke-others", "{}"));
        assertThat(app(token).statusCode()).as("stopped by the person").isEqualTo(401);
    }

    @Test
    void aSilentPhoneStops_afterTheDaysOfTheCompany() {
        String token = co.phone(chef), boss = co.signIn(co.gerant);
        lastSeen(29);
        ok(app(token));
        assertThat(jdbc.queryForObject("select last_seen_at > now() - interval '1 minute' from mobile_phone where user_id = ?", Boolean.class, chef)).isTrue();
        lastSeen(31);
        assertThat(app(token).statusCode()).isEqualTo(401);
        assertThat((List<String>) JsonPath.read(ok(co.get(boss, PHONES)), "$.items[*].state")).containsExactly("SILENT");

        refused(co.put(co.signIn(chef), PHONES + "/setting", setting(60)), 403, "FORBIDDEN");
        refused(co.put(boss, PHONES + "/setting", setting(91)), 400, "PHONE_DAYS");
        ok(co.put(boss, PHONES + "/setting", setting(60)));
        ok(app(token));
    }

    @Test
    void theSameDoorsAsOnAComputer() {
        refused(co.phone(null, "POST", "/api/mobile/sign-in", "{}"), 400, "SIGN_IN_EMPTY");
        jdbc.update("update app_user set must_change_password = true where id = ?", chef);
        refused(co.phoneSignIn(chef, ""), 403, "PASSWORD_CHANGE_REQUIRED");
        jdbc.update("update app_user set must_change_password = false where id = ?", chef);

        jdbc.update("insert into second_step_setting (org_id, who) values (?, 'ALL')", co.org);
        refused(co.phoneSignIn(chef, ""), 403, "SECOND_STEP_REQUIRED");
        jdbc.update("insert into second_step (org_id, user_id, secret_box, confirmed_at) values (?, ?, 'open:AAAA', now())", co.org, chef);
        HttpResponse<String> half = co.phoneSignIn(chef, "");
        assertThat(half.statusCode()).isEqualTo(202);
        assertThat(half.body()).contains("secondStep").doesNotContain("token");
        refused(co.phoneSignIn(chef, ",\"code\":\"12345\""), 401, "WRONG_CODE");

        String wrong = "{\"email\":\"" + chef + "@hydra.test\",\"password\":\"no\"}";
        for (int i = 0; i < 4; i++) refused(co.phone(null, "POST", "/api/mobile/sign-in", wrong), 401, "LOGIN_FAILED");
        refused(co.phoneSignIn(chef, ""), 429, "TOO_MANY_ATTEMPTS");
    }

    @Test
    void noTokenInTheHistory() {
        String token = co.phone(chef);
        String kept = co.text("select string_agg(coalesce(before::text, '') || coalesce(after::text, ''), ' ') from change_log where org_id = ?", co.org);
        assertThat(kept).contains("Téléphone").doesNotContain(token.split("\\.")[1])
                .doesNotContain(co.text("select token_hash from mobile_phone where user_id = ?", chef));
    }

    private static String setting(int days) { return "{\"signedInDays\":" + days + ",\"voiceSeconds\":60,\"photosOnWifi\":true,\"reminderHour\":null}"; }

    private void lastSeen(int daysAgo) {
        jdbc.update("update mobile_phone set last_seen_at = now() - make_interval(days => ?) where user_id = ?", daysAgo, chef);
    }

    private HttpResponse<String> app(String token) { return co.phone(token, "GET", START, null); }
}
