package tn.hydra.subaccess;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tn.hydra.auth.LoginRateLimiter;
import tn.hydra.support.Addresses;
import tn.hydra.support.OneOfEach;
import tn.hydra.support.WebCompany;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** T381 (docs/modules/subcontract/compte-du-sous-traitant.md CS1 to CS7): closed by default, and for every address of the server « refused » or « his own ». Invented data only. */
class SubAccountTest extends WebCompany {

    private static final String PLACE = "/api/sub-accounts";
    /** Everybody may call them, signed in or not: SecurityConfig. They know nothing of a token. */
    private static final Set<String> OPEN = Set.of("POST /api/auth/login", "POST /api/auth/login/code", "GET /api/auth/password-policy", "GET /api/auth/mail-status", "POST /api/auth/forgot-password", "POST /api/auth/reset-password",
            "GET /api/auth/reset-password/check", "POST /api/mobile/sign-in", "POST /api/support/sign-in", "POST /api/sub/sign-in");

    @Autowired @Qualifier("requestMappingHandlerMapping") private RequestMappingHandlerMapping routes;
    @Autowired private LoginRateLimiter limiter;
    private UUID firm;

    @BeforeEach
    void firm() {
        limiter.recordSuccess("sub-code 127.0.0.1");
        firm = party("SUB", "ST-1");
        contract(firm, "CT-1");
    }

    private UUID contract(UUID party, String reference) {
        return id("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, ?, 'Pose', ?, ?, ?) returning id", org, reference, site, party, gerantId);
    }

    private void door(boolean open) { ok(put(gerant, PLACE + "/door", "{\"open\":" + open + "}")); }

    private HttpResponse<String> open(String session, UUID party, String name) { return post(session, PLACE, "{\"partyId\":\"" + party + "\",\"name\":\"" + name + "\"}"); }

    private HttpResponse<String> enter(String code) { return app(null, "POST", "/api/sub/sign-in", "{\"code\":\"" + code + "\",\"phoneName\":\"Samsung A15\"}"); }

    private HttpResponse<String> start(String token) { return app(token, "GET", "/api/sub/start", null); }

    private String person() { return at(get(gerant, PLACE), "$.people[0].id"); }

    /** The phone of one person of this firm. */
    private String phone(UUID party, String name) { return at(enter(at(open(gerant, party, name), "$.code")), "$.token"); }

    @Test
    void closedByDefault_thenOneCode_onePhone_hisContractsOnly() {
        assertThat((Boolean) at(get(gerant, PLACE), "$.open")).isFalse();
        refused(open(gerant, firm, "MO-S"), 409, "SUB_DOOR_CLOSED");
        door(true);
        contract(party("SUB", "ST-2"), "CT-2");
        refused(open(gerant, firm, " "), 400, "SUB_NAME");
        String shown = ok(open(gerant, firm, "MO-S")), code = JsonPath.read(shown, "$.code");
        assertThat(code.replace(" ", "")).as("CS3: the one box of the app knows him by the first digit").matches("9\\d{9}");
        assertThat(JsonPath.<List<String>>read(shown, "$.rows")).isNotEmpty();
        assertThat(jdbc.queryForObject("select code_hash from sub_code where org_id = ?", String.class, org)).doesNotContain(code.substring(0, 5));
        refused(open(gerant, firm, "mo-s"), 409, "SUB_ALREADY");

        List<HttpResponse<String>> both = Stream.of(1, 2).map(i -> CompletableFuture.supplyAsync(() -> enter("HYDRA-ST-" + code.replace(" ", "")))).toList().stream().map(CompletableFuture::join).toList();
        assertThat(both.stream().map(HttpResponse::statusCode).sorted().toList()).as("two phones with one code: one enters").containsExactly(200, 401);
        String entered = both.stream().filter(r -> r.statusCode() == 200).findFirst().orElseThrow().body(), token = JsonPath.read(entered, "$.token");
        assertThat(JsonPath.<String>read(entered, "$.firm")).isEqualTo("ST-1");
        assertThat(jdbc.queryForObject("select token_hash from sub_phone where org_id = ?", String.class, org)).isNotEqualTo(token);

        String his = ok(start(token));
        assertThat(JsonPath.<List<String>>read(his, "$.contracts[*].reference")).containsExactly("CT-1");
        assertThat(his).doesNotContain("CT-2").doesNotContain("ST-2");
        assertThat((String) at(get(gerant, PLACE), "$.people[0].state")).isEqualTo("ON");
        ok(app(token, "POST", "/api/sub/sign-out", null));
        assertThat(start(token).statusCode()).isEqualTo(401);
        assertThat((String) at(get(gerant, PLACE), "$.people[0].state")).isEqualTo("WAITING");
    }

    @Test
    void closing_isTrueAtOnce_forThePerson_forTheDoor_forTheModule_andForASilentPhone() {
        door(true);
        String token = phone(firm, "MO-S");
        ok(start(token));
        door(false);
        assertThat(start(token).statusCode()).as("the door is closed").isEqualTo(401);
        door(true);
        ok(start(token));
        ok(put(gerant, "/api/modules/SUBCONTRACT", "{\"enabled\":false}"));
        assertThat(start(token).statusCode()).as("the module is off").isIn(401, 403, 409);
        ok(put(gerant, "/api/modules/SUBCONTRACT", "{\"enabled\":true}"));
        ok(start(token));
        jdbc.update("update sub_phone set last_seen_at = now() - interval '31 days' where org_id = ?", org);
        assertThat(start(token).statusCode()).as("silent for a month").isEqualTo(401);
        jdbc.update("update sub_phone set last_seen_at = now() where org_id = ?", org);
        String id = person(), waiting = at(post(gerant, PLACE + "/" + id + "/code", "{}"), "$.code");
        ok(post(gerant, PLACE + "/" + id + "/close", "{}"));
        ok(post(gerant, PLACE + "/" + id + "/close", "{}"));                                                                  // pressed twice
        assertThat(start(token).statusCode()).as("the person is closed").isEqualTo(401);
        refused(enter(waiting), 401, "WRONG_PHONE_CODE");
        refused(post(gerant, PLACE + "/" + id + "/code", "{}"), 409, "SUB_CLOSED");
    }

    /** CS5: after two firms are joined, the account would show the contracts of both: it stays closed until somebody of the office opens one again. */
    @Test
    void twoFirmsJoined_theAccountOfTheOneThatGoesAway_staysClosed() {
        door(true);
        String token = phone(firm, "MO-S"), id = person();
        UUID kept = party("SUB", "ST-2");
        id("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, 'CT-2', 'Pose', ?, ?, ?) returning id", org, otherSite, kept, gerantId);
        ok(post(gerant, "/api/parties/" + kept + "/merge", "{\"mergeIds\":[\"" + firm + "\"],\"reason\":\"Même société\"}"));
        assertThat(start(token).statusCode()).isEqualTo(401);
        assertThat((String) at(get(gerant, PLACE), "$.people[0].state")).isEqualTo("JOINED");
        refused(post(gerant, PLACE + "/" + id + "/code", "{}"), 409, "SUB_JOINED");
    }

    @Test
    void whoOpens_andTheNeighbour() {
        door(true);
        String token = phone(firm, "MO-S"), id = person();
        for (String role : List.of("CONDUCTEUR", "FINANCE", "ACHAT")) {
            String who = member(role, site);
            assertThat(List.of(get(who, PLACE).statusCode(), open(who, firm, "MO-T").statusCode(), put(who, PLACE + "/door", "{\"open\":false}").statusCode())).as(role).containsOnly(403);
        }
        String other = stranger();
        refused(open(other, firm, "MO-T"), 409, "SUB_DOOR_CLOSED");
        ok(put(other, PLACE + "/door", "{\"open\":true}"));
        refused(open(other, firm, "MO-T"), 404, "PARTY_NOT_FOUND");
        refused(post(other, PLACE + "/" + id + "/code", "{}"), 404, "SUB_PERSON_NOT_FOUND");
        refused(post(other, PLACE + "/" + id + "/close", "{}"), 404, "SUB_PERSON_NOT_FOUND");
        assertThat(ok(get(other, PLACE))).doesNotContain("ST-1").doesNotContain("MO-S");
        ok(start(token));
        // What opens the office opens nothing here.
        assertThat(get(gerant, "/api/sub/start").statusCode()).isEqualTo(401);
        assertThat(start(phoneOf(gerantId)).statusCode()).isEqualTo(401);
        assertThat(start(token.substring(0, 37) + "0".repeat(64)).statusCode()).isEqualTo(401);
    }

    @Test
    void aWrongCode_opensNothing_andTryingIsStopped() {
        door(true);
        for (int i = 0; i < 5; i++) refused(enter("000000000" + i), 401, "WRONG_PHONE_CODE");
        refused(enter(at(open(gerant, firm, "MO-S"), "$.code")), 429, "TOO_MANY_ATTEMPTS");
    }

    /** The same files are in hydra_v0. */
    @Test
    void theExamples_areWhatTheServerSaysAndReads() throws Exception {
        door(true);
        String code = JsonPath.read(ok(open(gerant, firm, "MO-S")), "$.code");
        ok(app(null, "POST", "/api/sub/sign-in", example("sub-sign-in-request").replaceAll("ST-\\d+", "ST-" + code.replace(" ", ""))));
        String token = phone(firm, "MO-T");
        assertThat(JsonPath.<Map<String, Object>>read(ok(enter(at(open(gerant, firm, "MO-U"), "$.code"))), "$").keySet()).isEqualTo(JsonPath.<Map<String, Object>>read(example("sub-sign-in-response"), "$").keySet());
        String said = ok(start(token)), given = example("sub-start-response");
        assertThat(JsonPath.<Map<String, Object>>read(said, "$").keySet()).isEqualTo(JsonPath.<Map<String, Object>>read(given, "$").keySet());
        assertThat(JsonPath.<Map<String, Object>>read(said, "$.contracts[0]").keySet()).isEqualTo(JsonPath.<Map<String, Object>>read(given, "$.contracts[0]").keySet());
    }

    private static String example(String name) throws Exception { return Files.readString(Path.of("../contract/mobile/examples/" + name + ".json")); }

    /** « Finished when »: every address of the server, read from the server itself, called with his token and with the numbers of the records of somebody else. */
    @Test
    void everyAddressOfTheServer_isRefused_orHisOwn() {
        OneOfEach others = OneOfEach.in(jdbc, org, otherSite, gerantId);
        door(true);
        String token = phone(firm, "MO-S");
        Map<String, String> before = OneOfEach.print(jdbc, "org_id", org);
        List<String> wrong = new ArrayList<>(), his = new ArrayList<>();
        List<Addresses.Call> calls = new Addresses(routes).calls(others.ids());
        for (Addresses.Call c : calls) {
            if (OPEN.contains(c.name()) || c.name().equals("POST /api/sub/sign-out")) continue;
            HttpResponse<String> r = knock(token, c);
            if (c.pattern().startsWith("/api/sub/")) {
                his.add(c.name());
                if (r.statusCode() >= 500) wrong.add(c.name() + " broke: " + r.body());
                if (r.body().contains(OneOfEach.MARK) || others.ids().values().stream().anyMatch(id -> !id.equals(org) && r.body().contains(id.toString()))) wrong.add(c.name() + " shows somebody else: " + r.body());
            } else if (r.statusCode() != 401 && r.statusCode() != 403) {
                wrong.add(c.name() + " opened: " + r.statusCode());
            }
        }
        assertThat(calls).hasSizeGreaterThan(900);
        assertThat(wrong).isEmpty();
        assertThat(his).contains("GET /api/sub/start");
        assertThat(OneOfEach.print(jdbc, "org_id", org)).as("nothing of the company changed").isEqualTo(before);
    }

    /** As his phone would: his token, and even the word of the browser against forged pages, so that only the token decides. */
    private HttpResponse<String> knock(String token, Addresses.Call c) {
        String csrf = UUID.randomUUID().toString();
        String type = c.form() ? "multipart/form-data; boundary=b" : "application/json";
        return send(HttpRequest.newBuilder(uri(c.path())).header("Authorization", "Bearer " + token).header("Content-Type", type).header("X-XSRF-TOKEN", csrf).header("Cookie", "XSRF-TOKEN=" + csrf)
                .method(c.method(), c.json() == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(c.json())));
    }
}
