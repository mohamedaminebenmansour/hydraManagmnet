package tn.hydra.auth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tn.hydra.auth.support.SupportAccess;
import tn.hydra.support.Addresses;
import tn.hydra.support.OneOfEach;
import tn.hydra.support.WebCompany;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** T201 (docs/modules/platform/partir-et-support.md PS1 to PS8). Invented data only. */
class SupportAccessTest extends WebCompany {

    private static final String PLACE = "/api/company/support";

    @Autowired private SupportAccess access;
    @Autowired @Qualifier("requestMappingHandlerMapping") private RequestMappingHandlerMapping routes;
    @Autowired private LoginRateLimiter limiter;
    private String gerant;

    @BeforeEach
    void enter() {
        gerant = signIn(gerantId);
        limiter.recordSuccess("support 127.0.0.1");
    }

    private UUID role(String code) { return id("select id from role where org_id is null and code = ?", code); }

    private HttpResponse<String> open(String session, UUID id, String role, UUID project, int hours, String why) {
        return post(session, PLACE, "{\"id\":\"%s\",\"reason\":\"%s\",\"hours\":%d,\"roleId\":\"%s\",\"projectId\":%s}".formatted(id, why, hours, role(role), project == null ? "null" : "\"" + project + "\""));
    }

    private String code(String role, UUID project) { return at(open(gerant, UUID.randomUUID(), role, project, 4, "Une facture ne passe pas"), "$.code"); }

    private HttpResponse<String> knock(String code, String name) {
        String csrf = UUID.randomUUID().toString();
        return send(HttpRequest.newBuilder(uri("/api/support/sign-in")).header("Content-Type", "application/json").header("X-XSRF-TOKEN", csrf).header("Cookie", "XSRF-TOKEN=" + csrf)
                .POST(HttpRequest.BodyPublishers.ofString("{\"code\":\"" + code + "\",\"name\":\"" + name + "\"}")));
    }

    private String come(String code) {
        HttpResponse<String> r = knock(code, "Aide Une");
        ok(r);
        return r.headers().allValues("set-cookie").stream().filter(c -> !c.startsWith("XSRF-TOKEN=")).map(c -> c.substring(0, c.indexOf(';'))).findFirst().orElseThrow();
    }

    @Test
    void theSupport_reads_changesNothing_opensNoFile_andTheGerantSeesWhatWasRead() {
        String code = code("FINANCE", null);
        assertThat(code).matches("[2-9A-Z]{4}-[2-9A-Z]{4}-[2-9A-Z]{4}");
        assertThat(jdbc.queryForObject("select code_hash from support_access where org_id = ?", String.class, org)).doesNotContain(code.substring(0, 4));
        String support = come(code.toLowerCase().replace('-', ' '));
        assertThat((String) at(get(support, "/api/auth/me"), "$.support.role")).isEqualTo("Finance");
        ok(get(support, "/api/cash/pots"));
        ok(get(support, "/api/cash/pots"));
        refused(post(support, "/api/parties", "{\"name\":\"X\"}"), 403, "SUPPORT_READ_ONLY");
        refused(delete(support, "/api/tags/" + UUID.randomUUID()), 403, "SUPPORT_READ_ONLY");
        refused(get(support, "/api/sites/export"), 409, "SUPPORT_NO_FILE");
        refused(get(support, PLACE), 403, "FORBIDDEN");
        refused(get(support, "/api/company/takeout"), 403, "FORBIDDEN");

        assertThat((String) at(get(gerant, PLACE), "$.open.enteredBy")).isEqualTo("Aide Une");
        List<String> read = at(get(gerant, PLACE), "$.open.read[*].place");
        assertThat(read).contains("Caisses et opérations", "Chantiers");
        List<Integer> times = at(get(gerant, PLACE), "$.open.read[?(@.place == 'Caisses et opérations')].times");
        assertThat(times).containsExactly(2);
        assertThat(jdbc.queryForList("select action from event_log where org_id = ? and action like 'SUPPORT%' order by created_at", String.class, org)).containsExactly("SUPPORT_OPENED", "SUPPORT_ENTERED");
        // PS7: nowhere among the people of the company.
        assertThat(ok(get(gerant, "/api/users"))).doesNotContain("Support HYDRA");
        UUID ghost = id("select id from app_user where org_id = ? and is_support", org);
        refused(post(gerant, "/api/users/" + ghost + "/reactivate", "{}"), 409, "USER_NOT_FOUND");
        ok(post(support, "/api/auth/logout", "{}"));
        assertThat(get(support, "/api/cash/pots").statusCode()).isEqualTo(401);
    }

    @Test
    void aRoleOfTheChantier_seesOneChantier() {
        UUID other = project("PRJ-Z", gerantId);
        refused(open(gerant, UUID.randomUUID(), "CHEF_PROJET", null, 4, "Aide"), 400, "SUPPORT_SITE");
        String support = come(code("CHEF_PROJET", site));
        ok(get(support, "/api/projects/" + site));
        assertThat(get(support, "/api/projects/" + other).statusCode()).isEqualTo(404);
    }

    @Test
    void theHourCloses_theGerantCloses_andTheCodeIsDead() {
        String code = code("FINANCE", null), support = come(code);
        UUID one = id("select id from support_access where org_id = ?", org);
        jdbc.update("update support_access set opened_at = now() - interval '5 hours', ends_at = now() - interval '1 second' where id = ?", one);
        refused(get(support, "/api/cash/pots"), 401, "SUPPORT_ENDED");                                  // before any clock
        assertThat(get(support, "/api/cash/pots").statusCode()).isEqualTo(401);
        refused(knock(code, "Aide Une"), 401, "WRONG_CODE");
        access.closeEnded(org);
        assertThat(jdbc.queryForObject("select closed_at = ends_at and closed_by is null from support_access where id = ?", Boolean.class, one)).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from user_role ur join app_user u on u.id = ur.user_id where u.org_id = ? and u.is_support", Integer.class, org)).isZero();

        String again = code("FINANCE", null), inside = come(again);
        UUID two = id("select id from support_access where org_id = ? and closed_at is null", org);
        ok(post(gerant, PLACE + "/" + two + "/close", "{}"));
        ok(post(gerant, PLACE + "/" + two + "/close", "{}"));                                           // pressed twice
        refused(get(inside, "/api/cash/pots"), 401, "SUPPORT_ENDED");
        assertThat(jdbc.queryForList("select action from event_log where org_id = ? and action like 'SUPPORT_CLOSED%' order by created_at", String.class, org)).containsExactly("SUPPORT_CLOSED_ALONE", "SUPPORT_CLOSED");
    }

    @Test
    void onlyTheGerantOpens_once_forSomeHours() {
        String almost = signIn(user("OWNER", false));
        refused(open(almost, UUID.randomUUID(), "FINANCE", null, 4, "Aide"), 403, "FORBIDDEN");
        refused(open(gerant, UUID.randomUUID(), "FINANCE", null, 48, "Aide"), 400, "SUPPORT_HOURS");
        refused(open(gerant, UUID.randomUUID(), "FINANCE", null, 4, " "), 400, "SUPPORT_REASON");
        // Two at once: one opens.
        List<CompletableFuture<Integer>> both = Stream.of(1, 2).map(i -> CompletableFuture.supplyAsync(() -> open(gerant, UUID.randomUUID(), "FINANCE", null, 4, "Aide " + i).statusCode())).toList();
        assertThat(both.stream().map(CompletableFuture::join).sorted().toList()).containsExactly(200, 409);
        UUID mine = id("select id from support_access where org_id = ?", org);
        String neighbour = signIn(company("SOC-B"));
        refused(post(neighbour, PLACE + "/" + mine + "/close", "{}"), 404, "SUPPORT_NOT_FOUND");
        refused(open(neighbour, UUID.randomUUID(), "CHEF_PROJET", site, 4, "Aide"), 404, "PROJECT_NOT_FOUND");
        assertThat(ok(get(neighbour, PLACE))).contains("\"open\":null");
    }

    @Test
    void aWrongCode_opensNothing_andTryingIsStopped() {
        refused(knock("", "Aide Une"), 401, "WRONG_CODE");
        refused(knock("AAAA-BBBB-CCCC", " "), 400, "NAME_REQUIRED");
        for (int i = 0; i < 4; i++) refused(knock("AAAA-BBBB-CCC" + i, "Aide Une"), 401, "WRONG_CODE");
        refused(knock(code("FINANCE", null), "Aide Une"), 429, "TOO_MANY_ATTEMPTS");
    }

    /** Every address of the server, read from the server itself, tried by the support with every right: no act, no file, and a French word for the gérant. */
    @Test
    void noAddressOfTheServer_letsTheSupportWrite_orTakeAFile() throws Exception {
        OneOfEach his = OneOfEach.in(jdbc, org, site, gerantId);
        jdbc.update("delete from support_view where org_id = ?", org);
        jdbc.update("delete from support_access where org_id = ?", org);
        Files.createDirectories(Path.of("target/test-files"));
        Files.write(Path.of("target/test-files", OneOfEach.MARK), PHOTO);
        String support = come(code("OWNER", null));
        List<String> wrong = new ArrayList<>();
        Addresses addresses = new Addresses(routes);
        for (Addresses.Call c : addresses.calls(his.ids())) {
            if (c.pattern().startsWith("/api/mobile/") || c.pattern().startsWith("/api/auth/") || c.pattern().startsWith("/api/support/")) continue;
            HttpResponse<String> r = call(support, c);
            // T381: the phone of a subcontractor has its own door; a session of the office, this one too, is nobody there.
            if (c.pattern().startsWith("/api/sub/")) { if (r.statusCode() != 401 && r.statusCode() != 403) wrong.add(c.name() + " opened: " + r.statusCode()); continue; }
            if (!c.method().equals("GET") && !(r.statusCode() == 403 && r.body().contains("SUPPORT_READ_ONLY"))) wrong.add(c.name() + " wrote: " + r.statusCode());
            String type = r.headers().firstValue("content-type").orElse("");
            if (c.method().equals("GET") && r.statusCode() == 200 && !r.body().isEmpty() && !type.startsWith("application/json") && !type.startsWith("text/plain")) wrong.add(c.name() + " gave a file: " + type);
        }
        assertThat(wrong).isEmpty();
        assertThat(jdbc.queryForList("select place from support_view v join support_access a on a.id = v.access_id where a.org_id = ?", String.class, org)).as("a word for the new address in SupportPlaces").doesNotContain("Autre page").hasSizeGreaterThan(20);
    }
}
