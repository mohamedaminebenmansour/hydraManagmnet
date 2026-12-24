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

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** T130 (docs/modules/cash/demande-argent.md, terrain-mobile.md SV11): the team of the day and a request of money, from the phone to the office and back. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MobileTeamAndMoneyTest {

    private static final String ENTRIES = "/api/mobile/entries", REQUESTS = "/api/cash/money-requests";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private UUID chef;
    private UUID box;
    private String token;
    private String office;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        chef = co.member("CHEF_CHANTIER");
        jdbc.update("update project set kind = 'CHANTIER' where id = ?", co.site);
        jdbc.update("update project_member set can_upload = true where user_id = ?", chef);
        box = box(chef);
        token = co.phone(chef);
        office = co.signIn(co.gerant);
    }

    // ── money ───────────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    void aRequest_isAnsweredByTheOffice_andTheAnswerComesBack() {
        UUID id = UUID.randomUUID();
        assertThat(state(send(money(id, box, "300")))).isEqualTo("created");
        assertThat(jdbc.queryForObject("select count(*) from cash_movement where org_id = ? and to_pot_id = ?", Integer.class, co.org, box)).as("asking moves nothing").isZero();
        assertThat(JsonPath.<List<String>>read(ok(co.get(office, "/api/my-actions")), "$..subjectType")).contains("MONEY_REQUEST");
        assertThat(ok(co.get(office, "/api/home"))).contains("MONEY_REQUEST");
        assertThat(this.<Boolean>one(REQUESTS, id, "canAnswer")).isTrue();

        refused(co.post(office, REQUESTS + "/" + id + "/send", "{}"), 400, "REQUEST_SOURCE");
        refused(co.post(office, REQUESTS + "/" + id + "/send", "{\"fromPotId\":\"" + box + "\"}"), 400, "REQUEST_SOURCE");
        String sent = ok(co.post(office, REQUESTS + "/" + id + "/send", "{\"fromPotId\":\"" + co.bank + "\",\"amount\":250}"));
        assertThat(JsonPath.<String>read(sent, "$.warning")).isNull();
        refused(co.post(office, REQUESTS + "/" + id + "/send", "{\"fromPotId\":\"" + co.bank + "\"}"), 409, "REQUEST_DECIDED");
        assertThat(this.<String>mine(id, "state")).isEqualTo("ACCEPTED");
        assertThat(this.<String>mine(id, "stateLabel")).isEqualTo("Argent en route");
        assertThat(this.<String>mine(id, "step")).isEqualTo("IN_TRANSIT");
        assertThat(this.<String>mine(id, "result")).as("what is sent, not what was asked").isEqualTo("250 TND");

        String movement = JsonPath.read(sent, "$.movementId");
        assertThat(co.post(co.signIn(chef), "/api/my-cash-boxes/" + box + "/arrivals/" + movement + "/receive", "{}").statusCode()).isEqualTo(204);
        assertThat(this.<String>mine(id, "stateLabel")).isEqualTo("Argent reçu");
        assertThat(JsonPath.<Number>read(ok(app("GET", "/api/mobile/money", null)), "$.boxes[0].box.left").doubleValue()).isEqualTo(250);
        assertThat(co.events(id)).contains("MONEY_REQUESTED", "MONEY_REQUEST_GRANTED");
    }

    @Test
    void refused_withAReason_thenAskedAgain() {
        UUID id = UUID.randomUUID();
        send(money(id, box, "300"));
        assertThat(code(send(money(UUID.randomUUID(), box, "100")))).as("one waiting request per box").isEqualTo("MONEY_ALREADY_ASKED");
        refused(co.post(office, REQUESTS + "/" + id + "/refuse", "{\"reason\":\" \"}"), 400, "REASON_REQUIRED");
        assertThat(co.post(office, REQUESTS + "/" + id + "/refuse", "{\"reason\":\"Envoyez d'abord vos tickets\"}").statusCode()).isEqualTo(204);
        assertThat(this.<String>mine(id, "state")).isEqualTo("REFUSED");
        assertThat(this.<String>mine(id, "reason")).isEqualTo("Envoyez d'abord vos tickets");
        assertThat(state(send(money(UUID.randomUUID(), box, "100")))).isEqualTo("created");
    }

    /** T141 (docs/modules/field/refus.md): a reason that the phone says in its language, and the voice of the office. */
    @Test
    void aRefusal_hasAReasonOfTheList_andAVoice_forThePersonWhoSentIt() {
        UUID request = UUID.randomUUID(), work = UUID.randomUUID();
        send(money(request, box, "300"));
        send("{\"id\":\"" + work + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"WORK\",\"capturedAt\":\"" + java.time.Instant.now() + "\",\"note\":\"R1\"}");
        String entry = "/api/field-entries/" + work, sound = java.util.Base64.getEncoder().encodeToString(new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 1, 2});

        refused(co.post(office, entry + "/refuse", "{\"code\":\"TICKETS_FIRST\"}"), 400, "REASON_UNKNOWN");
        refused(co.post(office, entry + "/refuse", "{\"voice\":\"" + sound + "\"}"), 400, "REASON_REQUIRED");
        refused(co.post(office, entry + "/refuse", "{\"code\":\"QUANTITY\",\"voice\":\"AAAA\"}"), 400, "VOICE_TYPE");
        assertThat(this.<String>mine(work, "state")).as("a bad voice refuses nothing").isEqualTo("PENDING");
        ok(co.post(office, entry + "/refuse", "{\"code\":\"QUANTITY\",\"reason\":\"R1 fait 12 m\",\"voice\":\"" + sound + "\"}"));
        assertThat(this.<String>mine(work, "reason")).isEqualTo("Quantité à revoir : R1 fait 12 m");
        assertThat(this.<String>mine(work, "reasonCode")).isEqualTo("QUANTITY");
        assertThat(this.<String>mine(work, "reasonNote")).isEqualTo("R1 fait 12 m");
        assertThat(this.<Boolean>mine(work, "reasonVoice")).isTrue();
        assertThat(co.get(office, entry + "/answer-voice").headers().firstValue("Content-Type")).contains("audio/webm");

        assertThat(co.post(office, REQUESTS + "/" + request + "/refuse", "{\"code\":\"TICKETS_FIRST\",\"voice\":\"" + sound + "\"}").statusCode()).isEqualTo(204);
        assertThat(this.<String>mine(request, "reason")).isEqualTo("Envoyez d'abord vos tickets");
        assertThat(this.<String>mine(request, "reasonNote")).isNull();
        for (UUID id : List.of(work, request)) assertThat(app("GET", "/api/mobile/answers/" + id + "/voice", null).statusCode()).isEqualTo(200);

        UUID other = co.member("CHEF_CHANTIER");
        refused(co.phone(co.phone(other), "GET", "/api/mobile/answers/" + work + "/voice", null), 404, "VOICE_NOT_FOUND");
    }

    @Test
    void sentTenTimesAtOnce_isOneRequest() {
        String entry = money(UUID.randomUUID(), box, "300");
        List<String> states = IntStream.range(0, 10).mapToObj(i -> CompletableFuture.supplyAsync(() -> state(send(entry)))).toList().stream().map(CompletableFuture::join).toList();
        assertThat(states).containsOnly("created", "duplicate").containsOnlyOnce("created");
    }

    @Test
    void onlyMyBox_andOnlyWhoMaySendMoneyAnswers() {
        UUID other = co.id("insert into cash_pot (org_id, type, name, holder_id) values (?, 'COMPANY', 'Caisse centrale', ?) returning id", co.org, co.member("CHEF_CHANTIER"));
        UUID id = UUID.randomUUID();
        assertThat(code(send(money(UUID.randomUUID(), other, "300")))).isEqualTo("POT_NOT_FOUND");
        for (String wrong : List.of("0", "-5", "2000000", "1.2345", "null")) assertThat(code(send(money(UUID.randomUUID(), box, wrong)))).as(wrong).isEqualTo("AMOUNT_REQUIRED");
        send(money(id, box, "300"));
        String session = co.signIn(chef);
        assertThat(co.get(session, REQUESTS).statusCode()).isEqualTo(403);
        assertThat(co.post(session, REQUESTS + "/" + id + "/send", "{\"fromPotId\":\"" + co.bank + "\"}").statusCode()).isEqualTo(403);
        assertThat(co.post(session, REQUESTS + "/" + id + "/refuse", "{\"reason\":\"x\"}").statusCode()).isEqualTo(403);
        TestCompany foreign = new TestCompany(jdbc, encoder, port);
        assertThat(foreign.post(foreign.signIn(foreign.gerant), REQUESTS + "/" + id + "/refuse", "{\"reason\":\"x\"}").statusCode()).isEqualTo(404);
        assertThat(ok(foreign.get(foreign.signIn(foreign.gerant), REQUESTS))).isEqualTo("[]");

        assertThat(co.phone(co.phone(co.member("HSE")), "GET", "/api/mobile/money", null).statusCode()).as("without the right").isEqualTo(403);
        assertThat(ok(co.phone(co.phone(co.member("CHEF_CHANTIER")), "GET", "/api/mobile/money", null))).as("no box, no money").isEqualTo("{\"boxes\":[]}");
    }

    // ── team ────────────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    void theTeam_isTheSheetOfTheDay_andYesterdayIsProposed() {
        UUID id = UUID.randomUUID();
        String entry = team(id, "[" + line("Maçon", 4, 8) + "," + line("Manœuvre", 6, 8) + "]");
        assertThat(state(send(entry))).isEqualTo("created");
        assertThat(state(send(entry))).isEqualTo("duplicate");
        assertThat(jdbc.queryForObject("select sum(quantity) from site_day_line where day_id = ?", Integer.class, id)).isEqualTo(10);
        String start = ok(app("GET", "/api/mobile/start", null));
        assertThat(JsonPath.<List<String>>read(start, "$.trades")).containsExactlyInAnyOrder("Maçon", "Manœuvre");
        assertThat(JsonPath.<List<String>>read(start, "$.sites[0].team[*].trade")).containsExactly("Maçon", "Manœuvre");
        assertThat(this.<Number>mine(id, "quantity").intValue()).isEqualTo(10);
    }

    @Test
    void saidAgain_changesThePeople_andKeepsTheRest() {
        UUID day = UUID.randomUUID();
        send(team(day, "[" + line("Maçon", 4, 8) + "]"));
        UUID machine = co.id("insert into site_resource (org_id, kind, name, created_by) values (?, 'MACHINE', 'Pelle', ?) returning id", co.org, co.gerant);
        jdbc.update("insert into site_day_line (org_id, day_id, position, resource_id, quantity, hours) values (?, ?, 2, ?, 1, 6)", co.org, day, machine);
        jdbc.update("update site_day set note = 'Pluie le matin' where id = ?", day);

        assertThat(state(send(team(UUID.randomUUID(), "[" + line("Maçon", 5, 8) + "]")))).isEqualTo("created");
        assertThat(jdbc.queryForList("select r.name || ' ' || trim_scale(l.quantity) from site_day_line l join site_resource r on r.id = l.resource_id where l.day_id = ? order by l.position",
                String.class, day)).containsExactly("Maçon 5", "Pelle 1");
        assertThat(co.text("select note from site_day where id = ?", day)).isEqualTo("Pluie le matin");
    }

    @Test
    void theSheetOfSomebodyElse_isNotChangedInSilence() {
        send(team(UUID.randomUUID(), "[" + line("Maçon", 4, 8) + "]"));
        UUID other = co.member("CHEF_CHANTIER");
        jdbc.update("update project_member set can_upload = true where user_id = ?", other);
        String answer = ok(co.phone(co.phone(other), "POST", ENTRIES, "{\"entries\":[" + team(UUID.randomUUID(), "[" + line("Maçon", 1, 8) + "]") + "]}"));
        assertThat(code(answer)).isEqualTo("DAY_EXISTS");
        assertThat(code(send(team(UUID.randomUUID(), "[]")))).isEqualTo("TEAM_EMPTY");
        assertThat(code(send(team(UUID.randomUUID(), "[" + line("Maçon", 900, 8) + "]")))).isEqualTo("LINE_QUANTITY");
    }

    // ── small tools ─────────────────────────────────────────────────────────────────────────────────────────────

    private UUID box(UUID holder) {
        return co.id("insert into cash_pot (org_id, type, project_id, name, holder_id) values (?, 'PROJECT', ?, 'Caisse PRJ-A', ?) returning id", co.org, co.site, holder);
    }

    private String app(String method, String path) { return ok(app(method, path, null)); }

    private java.net.http.HttpResponse<String> app(String method, String path, String body) { return co.phone(token, method, path, body); }

    private String send(String entry) { return ok(app("POST", ENTRIES, "{\"entries\":[" + entry + "]}")); }

    private static String state(String answer) { return JsonPath.read(answer, "$.results[0].state"); }

    private static String code(String answer) { return JsonPath.read(answer, "$.results[0].code"); }

    private <T> T mine(UUID id, String field) { return JsonPath.<List<T>>read(app("GET", ENTRIES), "$.items[?(@.id=='" + id + "')]." + field).getFirst(); }

    private <T> T one(String path, UUID id, String field) { return JsonPath.<List<T>>read(ok(co.get(office, path)), "$[?(@.id=='" + id + "')]." + field).getFirst(); }

    private String money(UUID id, UUID pot, String amount) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"MONEY\",\"boxId\":\"" + pot + "\",\"amount\":" + amount + ",\"note\":\"Gasoil\"}";
    }

    private String team(UUID id, String lines) { return "{\"id\":\"" + id + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"TEAM\",\"team\":" + lines + "}"; }

    private static String line(String trade, int count, int hours) { return "{\"trade\":\"" + trade + "\",\"count\":" + count + ",\"hours\":" + hours + "}"; }
}
