package tn.hydra.auth.phone;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import tn.hydra.auth.LoginRateLimiter;
import tn.hydra.support.TestCompany;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** T142 (docs/modules/user/connexion-telephone.md TP7 to TP10): a phone signs in with the code shown by the office. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PhoneCodeTest {

    private static final String CODES = "/api/phones/codes", MINE = "/api/me/phone-code", SIGN_IN = "/api/mobile/sign-in";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;
    @Autowired private LoginRateLimiter tries;

    private TestCompany co;
    private UUID chef;
    private String boss;

    @BeforeEach
    void company() {
        forgetTries();
        co = new TestCompany(jdbc, encoder, port);
        chef = co.member("CHEF_CHANTIER");
        boss = co.signIn(co.gerant);
    }

    /** All the tests call from one address: the wrong codes of one must not stop the next. */
    @AfterEach
    void forgetTries() { ((Map<?, ?>) ReflectionTestUtils.getField(tries, "failures")).clear(); }

    @Test
    void theCodeOfTheOffice_opensTheApp_once_evenBeforeAFirstPassword() throws IOException {
        jdbc.update("update app_user set must_change_password = true where id = ?", chef);
        String shown = ok(co.post(boss, CODES, person(chef)));
        assertThat((String) JsonPath.read(shown, "$.personName")).isEqualTo("MO-A");
        assertThat((List<String>) JsonPath.read(shown, "$.rows")).hasSizeGreaterThan(20);
        String code = JsonPath.read(shown, "$.code");
        assertThat(code).matches("\\d{4} \\d{4}");

        // The body that the app sends, with the good code in it.
        String body = Files.readString(Path.of("../contract/mobile/examples/sign-in-code-request.json")).replace("48271935", code.replace(" ", ""));
        String in = ok(co.phone(null, "POST", SIGN_IN, body));
        assertThat(co.text("select name from mobile_phone where user_id = ?", chef)).isEqualTo("Téléphone d'essai");
        assertThat((String) JsonPath.read(in, "$.personId")).isEqualTo(chef.toString());
        ok(co.phone(JsonPath.read(in, "$.token"), "GET", "/api/mobile/start", null));
        refused(enter(code), 401, "WRONG_PHONE_CODE");
        assertThat(co.events(chef)).contains("PHONE_CODE");
        assertThat(jdbc.queryForObject("select made_by from phone_code where user_id = ?", UUID.class, chef)).isEqualTo(co.gerant);
    }

    /** TP13: the app has one box and reads the first digit: 9 is a subcontractor, ten digits; anything else is the company, eight. */
    @Test
    void theFirstDigit_isNeverTheOneOfASubcontractor() {
        for (int i = 0; i < 40; i++) assertThat(code(co.post(boss, CODES, person(chef))).replace(" ", "")).matches("[0-8]\\d{7}");
    }

    @Test
    void whoMayMakeACode() {
        String site = co.signIn(chef);
        refused(co.post(site, CODES, person(co.member("CHEF_CHANTIER"))), 403, "FORBIDDEN");
        assertThat(co.post("", CODES, person(chef)).statusCode()).isIn(401, 403);
        assertThat(co.post("", MINE, "{}").statusCode()).isIn(401, 403);

        refused(co.post(boss, CODES, person(co.gerant)), 409, "SELF_ACTION");
        refused(co.post(boss, CODES, person(UUID.randomUUID())), 409, "USER_NOT_FOUND");
        TestCompany elsewhere = new TestCompany(jdbc, encoder, port);
        refused(elsewhere.post(elsewhere.signIn(elsewhere.gerant), CODES, person(chef)), 409, "USER_NOT_FOUND");
        // A role that the company made, with the right to manage the accounts. Its code is its own: other tests look for the roles of HYDRA by their code.
        UUID office = co.stranger(), role = co.id("insert into role (org_id, code, label) values (?, 'ACCOUNT_KEEPER', 'Bureau') returning id", co.org);
        jdbc.update("insert into role_permission (role_id, permission_id) values (?, 'USER_UPDATE')", role);
        jdbc.update("insert into user_role (user_id, role_id) values (?, ?)", office, role);
        String admin = co.signIn(office);
        refused(co.post(admin, CODES, person(co.gerant)), 409, "OWNER_PROTECTED");
        refused(co.post(admin, CODES, person(chef)), 409, "MORE_THAN_YOURS");
        ok(co.post(admin, CODES, person(co.stranger())));

        assertThat((String) JsonPath.read(ok(enter(code(co.post(site, MINE, "{}")))), "$.personId")).isEqualTo(chef.toString());
        assertThat((List<String>) JsonPath.read(ok(co.get(boss, "/api/phones")), "$.people[*].id")).contains(chef.toString()).doesNotContain(co.gerant.toString());
    }

    @Test
    void whatStopsACode() {
        String first = code(co.post(boss, CODES, person(chef))), second = code(co.post(boss, CODES, person(chef)));
        refused(enter(first), 401, "WRONG_PHONE_CODE");
        jdbc.update("update phone_code set expires_at = now() - interval '1 second' where user_id = ?", chef);
        refused(enter(second), 401, "WRONG_PHONE_CODE");

        String beforePassword = code(co.post(boss, CODES, person(chef)));
        String old = co.text("select password_hash from app_user where id = ?", chef);
        jdbc.update("update app_user set password_hash = ? where id = ?", encoder.encode(co.secret()), chef);
        refused(enter(beforePassword), 401, "WRONG_PHONE_CODE");
        jdbc.update("update app_user set password_hash = ? where id = ?", old, chef);

        String beforeRevoke = code(co.post(boss, CODES, person(chef)));
        ok(co.post(co.signIn(chef), "/api/me/sessions/revoke-others", "{}"));
        refused(enter(beforeRevoke), 401, "WRONG_PHONE_CODE");

        String closed = code(co.post(boss, CODES, person(chef)));
        jdbc.update("update app_user set is_active = false where id = ?", chef);
        refused(enter(closed), 401, "WRONG_PHONE_CODE");
    }

    @Test
    void theSecondStepIsStillAsked_whenSomebodyElseMadeTheCode() {
        jdbc.update("insert into second_step_setting (org_id, who) values (?, 'ALL')", co.org);
        jdbc.update("insert into second_step (org_id, user_id, secret_box, confirmed_at) values (?, ?, 'open:AAAA', now())", co.org, co.gerant);
        refused(co.post(boss, CODES, person(chef)), 409, "SECOND_STEP_REQUIRED");
        jdbc.update("insert into second_step (org_id, user_id, secret_box, confirmed_at) values (?, ?, 'open:AAAA', now())", co.org, chef);
        String code = code(co.post(boss, CODES, person(chef)));
        assertThat(enter(code).statusCode()).isEqualTo(202);
        refused(co.phone(null, "POST", SIGN_IN, "{\"phoneCode\":\"" + code + "\",\"code\":\"12345\"}"), 401, "WRONG_CODE");
        assertThat(jdbc.queryForObject("select used_at is null from phone_code where user_id = ?", Boolean.class, chef)).as("still good").isTrue();
        ok(enter(code(co.post(boss, MINE, "{}"))));
    }

    @Test
    void nobodyCanTryManyCodes_andNoCodeIsKept() {
        String good = code(co.post(boss, CODES, person(chef)));
        for (String bad : List.of("1", "abcd", "0000 0000x", "' or 1=1", "123456789")) refused(enter(bad), 401, "WRONG_PHONE_CODE");
        refused(enter(good), 429, "TOO_MANY_ATTEMPTS");
        String kept = co.text("select string_agg(coalesce(before::text, '') || coalesce(after::text, ''), ' ') from change_log where org_id = ?", co.org);
        assertThat(kept).contains("made_by").doesNotContain(good.replace(" ", "")).doesNotContain(co.text("select code_hash from phone_code where user_id = ?", chef));
    }

    private static String person(UUID id) { return "{\"person\":\"" + id + "\"}"; }

    private static String code(HttpResponse<String> shown) { return JsonPath.read(ok(shown), "$.code"); }

    private HttpResponse<String> enter(String code) {
        return co.phone(null, "POST", SIGN_IN, "{\"phoneCode\":\"" + code + "\",\"phoneName\":\"Essai\"}");
    }
}
