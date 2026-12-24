package tn.hydra.auth.second;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.beans.factory.annotation.Value;
import tn.hydra.support.TestCompany;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.cookie;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** T121 (docs/modules/user/connexion-deux-etapes.md): the sign-in in two steps through the real server. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SecondStepTest {

    private static final String MINE = "/api/me/second-step", RULE = "/api/second-step/rule";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;
    @Autowired private SecretBox box;

    private TestCompany co;
    private UUID person;
    private String session;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        person = co.member("FINANCE");
        session = co.signIn(person);
    }

    @Test
    void withoutIt_theSignInIsTheSameAsBefore() {
        assertThat((Boolean) JsonPath.read(ok(co.get(session, MINE)), "$.on")).isFalse();
        assertThat((Boolean) JsonPath.read(ok(co.password(person, "")), "$.mustSetSecondStep")).isFalse();
    }

    @Test
    void aPhoneThatDidNotReadTheImage_locksNobodyOut() {
        refused(co.post(session, MINE + "/start", "{\"password\":\"" + co.secret() + "x\"}"), 409, "WRONG_PASSWORD");
        String start = ok(co.post(session, MINE + "/start", "{\"password\":\"" + co.secret() + "\"}"));
        assertThat((List<String>) JsonPath.read(start, "$.rows")).hasSizeGreaterThan(20).allMatch(r -> r.matches("[01]+"));
        assertThat((String) JsonPath.read(start, "$.address")).startsWith("otpauth://totp/HYDRA:").endsWith("&issuer=HYDRA");
        refused(co.post(session, MINE + "/confirm", "{\"code\":\"000\"}"), 409, "WRONG_CODE");
        assertThat(co.password(person, "").statusCode()).as("not on yet: the password is enough").isEqualTo(200);
    }

    @Test
    void thePasswordAloneOpensNothing_thenTheCodeOpens_onceOnly() {
        turnOn(session, person);
        HttpResponse<String> first = co.password(person, "");
        assertThat(first.statusCode()).isEqualTo(202);
        assertThat(first.body()).contains("\"secondStep\":true", "\"deviceDays\":30").doesNotContain("@", "permissions");
        String half = cookie(first, "SESSION");
        assertThat(co.get(half, "/api/auth/me").statusCode()).as("half a sign-in opens nothing").isEqualTo(401);

        String code = code(person);
        HttpResponse<String> second = send(half, code, false);
        assertThat((String) JsonPath.read(ok(second), "$.email")).isEqualTo(person + "@hydra.test");
        String open = cookie(second, "SESSION");
        assertThat(open).as("a new session number").isNotEqualTo(half);
        ok(co.get(open, "/api/auth/me"));

        String other = cookie(co.password(person, ""), "SESSION");
        refused(send(other, code, false), 401, "WRONG_CODE");                // someone looked over the shoulder
        refused(send("", code, false), 401, "SIGN_IN_AGAIN");                  // no password step before
    }

    @Test
    void fiveWrongCodes_closeTheDoorForAWhile() {
        turnOn(session, person);
        String half = cookie(co.password(person, ""), "SESSION");
        for (int i = 0; i < 5; i++) refused(send(half, "12345", false), 401, "WRONG_CODE");
        refused(send(half, code(person), false), 429, "TOO_MANY_ATTEMPTS");
        assertThat(co.password(person, "").statusCode()).as("the good password does not open the door again").isEqualTo(429);
    }

    @Test
    void aLostPhone_aCodeOnPaper_onceOnly() {
        List<String> paper = turnOn(session, person);
        assertThat(paper).hasSize(8).allMatch(c -> c.matches("[A-Z2-7]{5}-[A-Z2-7]{5}"));
        ok(send(cookie(co.password(person, ""), "SESSION"), paper.getFirst().toLowerCase().replace("-", " "), false));
        refused(send(cookie(co.password(person, ""), "SESSION"), paper.getFirst(), false), 401, "WRONG_CODE");
        assertThat((Integer) JsonPath.read(ok(co.get(session, MINE)), "$.codesLeft")).isEqualTo(7);
        assertThat(co.events(person)).contains("SECOND_STEP_ON", "SECOND_STEP_PAPER", "SECOND_STEP_FAILURE");

        List<String> fresh = JsonPath.read(ok(co.post(session, MINE + "/codes", "{\"code\":\"" + code(person) + "\"}")), "$.codes");
        refused(send(cookie(co.password(person, ""), "SESSION"), paper.get(1), false), 401, "WRONG_CODE");
        ok(send(cookie(co.password(person, ""), "SESSION"), fresh.getFirst(), false));
    }

    @Test
    void aKnownDeviceIsNotAsked_untilThePasswordChanges_orTheOthersAreDisconnected() {
        turnOn(session, person);
        HttpResponse<String> in = send(cookie(co.password(person, ""), "SESSION"), code(person), true);
        assertThat(in.headers().allValues("set-cookie")).anyMatch(c -> c.startsWith("HYDRA_DEVICE=") && c.contains("HttpOnly") && c.contains("SameSite=Lax"));
        String device = cookie(in, "HYDRA_DEVICE");
        assertThat(co.password(person, device).statusCode()).isEqualTo(200);
        assertThat(co.password(person, "").statusCode()).as("another device is asked").isEqualTo(202);

        String hash = co.text("select password_hash from app_user where id = ?", person);
        jdbc.update("update app_user set password_hash = ? where id = ?", encoder.encode(co.secret()), person);
        assertThat(co.password(person, device).statusCode()).as("new password").isEqualTo(202);
        jdbc.update("update app_user set password_hash = ? where id = ?", hash, person);
        assertThat(co.password(person, device).statusCode()).isEqualTo(200);

        String elsewhere = cookie(co.password(person, device), "SESSION");
        ok(co.post(session, "/api/me/sessions/revoke-others", "{}"));
        ok(co.get(session, "/api/auth/me"));
        assertThat(co.get(elsewhere, "/api/auth/me").statusCode()).isEqualTo(401);
        assertThat(co.password(person, device).statusCode()).as("disconnected by the person").isEqualTo(202);
    }

    @Test
    void theCompanyChooses_whoGivesTheRuleHasItFirst_andNobodyWorksWithoutIt() {
        UUID site = co.member("CHEF_CHANTIER");
        String boss = co.signIn(co.gerant);
        refused(co.put(session, RULE, rule("ALL", 30)), 403, "FORBIDDEN");
        refused(co.put(boss, RULE, rule("SENSITIVE", 30)), 409, "SECOND_STEP_FIRST_YOU");
        refused(co.put(boss, RULE, rule("ALL", 91)), 400, "SECOND_STEP_RULE");
        turnOn(boss, co.gerant);
        String people = ok(co.put(boss, RULE, rule("SENSITIVE", 30)));
        assertThat((List<Boolean>) JsonPath.read(people, "$.people[?(@.id == '" + person + "')].required")).containsExactly(true);
        assertThat((List<Boolean>) JsonPath.read(people, "$.people[?(@.id == '" + site + "')].required")).containsExactly(false);
        ok(co.get(session, "/api/projects"));                                       // the work of today is not cut

        HttpResponse<String> in = co.password(person, "");
        assertThat((Boolean) JsonPath.read(ok(in), "$.mustSetSecondStep")).isTrue();
        String next = cookie(in, "SESSION");
        refused(co.get(next, "/api/projects"), 403, "SECOND_STEP_REQUIRED");
        turnOn(next, person);
        ok(co.get(next, "/api/projects"));
        ok(co.post(next, MINE + "/stop", "{\"code\":\"" + code(person) + "\"}"));   // a new phone
        refused(co.get(next, "/api/projects"), 403, "SECOND_STEP_REQUIRED");
        assertThat((Boolean) JsonPath.read(ok(co.password(site, "")), "$.mustSetSecondStep")).isFalse();
    }

    @Test
    void zeroDays_asksEveryTime_alsoTheDevicesAlreadyKnown() {
        turnOn(session, person);
        String device = cookie(send(cookie(co.password(person, ""), "SESSION"), code(person), true), "HYDRA_DEVICE");
        String boss = co.signIn(co.gerant);
        ok(co.put(boss, RULE, rule("NOBODY", 0)));
        assertThat(co.password(person, device).statusCode()).isEqualTo(202);
        HttpResponse<String> in = send(cookie(co.password(person, ""), "SESSION"), code(person), true);
        assertThat(in.headers().allValues("set-cookie")).noneMatch(c -> c.startsWith("HYDRA_DEVICE="));
    }

    @Test
    void phoneAndPaperLost_aPersonOfTheCompanyResets_neverHisOwn_neverTheGerant_neverAnotherCompany() {
        turnOn(session, person);
        String boss = co.signIn(co.gerant);
        String colleague = co.signIn(co.member("CHEF_CHANTIER"));
        refused(co.post(colleague, reset(person), "{}"), 403, "FORBIDDEN");
        TestCompany other = new TestCompany(jdbc, encoder, port);
        refused(other.post(other.signIn(other.gerant), reset(person), "{}"), 409, "USER_NOT_FOUND");
        refused(co.post(boss, reset(co.gerant), "{}"), 409, "SELF_ACTION");

        ok(co.post(boss, reset(person), "{}"));
        assertThat(co.get(session, "/api/auth/me").statusCode()).as("signed out everywhere").isEqualTo(401);
        assertThat(co.password(person, "").statusCode()).isEqualTo(200);
        refused(co.post(boss, reset(person), "{}"), 409, "SECOND_STEP_NOT_ON");
        assertThat(co.events(person)).contains("SECOND_STEP_RESET");
    }

    @Test
    void noSecretInTheHistory() {
        List<String> paper = turnOn(session, person);
        String kept = co.text("select string_agg(coalesce(before::text, '') || coalesce(after::text, ''), ' ') from change_log where org_id = ?", co.org);
        String secret = co.text("select secret_box from second_step where user_id = ?", person);
        assertThat(kept).isNotBlank().doesNotContain(secret).doesNotContain(box.print(paper.getFirst().replace("-", "")));
    }

    private HttpResponse<String> send(String half, String code, boolean remember) {
        return co.post(half, "/api/auth/login/code", "{\"code\":\"" + code + "\",\"remember\":" + remember + "}");
    }

    private List<String> turnOn(String s, UUID who) {
        ok(co.post(s, MINE + "/start", "{\"password\":\"" + co.secret() + "\"}"));
        return JsonPath.read(ok(co.post(s, MINE + "/confirm", "{\"code\":\"" + code(who) + "\"}")), "$.codes");
    }

    /** What the phone shows now. The test does not wait 30 seconds between two sign-ins: it forgets the last code used. */
    private String code(UUID who) {
        jdbc.update("update second_step set last_step = 0 where user_id = ?", who);
        return Totp.code(box.open(co.text("select secret_box from second_step where user_id = ?", who), who.toString()), Totp.stepAt(System.currentTimeMillis() / 1000));
    }

    private static String rule(String who, int days) { return "{\"who\":\"" + who + "\",\"deviceDays\":" + days + "}"; }

    private static String reset(UUID id) { return "/api/second-step/people/" + id + "/reset"; }
}
