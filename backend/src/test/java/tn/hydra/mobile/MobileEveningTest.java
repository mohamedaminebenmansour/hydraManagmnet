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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** T374 (docs/modules/field/fin-de-journee.md FD1 to FD6): what was received, what is missing, « c'est ça »; nothing invented, nothing locked. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MobileEveningTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 4};

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private UUID lead;
    private String token;
    private final Instant now = Instant.now();
    private final LocalDate today = LocalDate.ofInstant(now, ZoneId.of("Africa/Tunis"));

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        lead = co.member("CHEF_CHANTIER");
        jdbc.update("update project set kind = 'CHANTIER', status = 'ACTIF' where id = ?", co.site);
        jdbc.update("update project_member set can_upload = true where user_id = ?", lead);
        token = co.phone(lead);
    }

    private String entry(UUID id, String kind, String more) { return "{\"id\":\"" + id + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"" + kind + "\",\"capturedAt\":\"" + now + "\"" + more + "}"; }

    private List<String> send(String... entries) {
        return JsonPath.read(ok(co.phone(token, "POST", "/api/mobile/entries", "{\"sentAt\":\"" + now + "\",\"entries\":[" + String.join(",", entries) + "]}")), "$.results[*].state");
    }

    private String evening() { return ok(co.phone(token, "GET", "/api/mobile/evening?projectId=" + co.site, null)); }

    private static List<String> missing(String day) { return JsonPath.read(day, "$.missing"); }

    @Test
    void nothingReceived_isSaidAsMissing_neverAsZero_andTheDayMayStillBeClosed() {
        String empty = evening();
        assertThat((Object) JsonPath.read(empty, "$.people")).as("nobody said it").isNull();
        assertThat(missing(empty)).containsExactly("PEOPLE", "WORK");
        assertThat((Object) JsonPath.read(empty, "$.closed")).isNull();
        UUID id = UUID.randomUUID();
        assertThat(send(entry(id, "DAY", ",\"day\":\"" + today + "\""))).containsExactly("created");
        assertThat(send(entry(id, "DAY", ",\"day\":\"" + today + "\""), entry(UUID.randomUUID(), "DAY", ""))).as("sent twice, said twice: one").containsExactly("duplicate", "duplicate");
        String closed = evening();
        assertThat(missing(closed)).as("closing invents nothing").containsExactly("PEOPLE", "WORK");
        assertThat((Object) JsonPath.read(closed, "$.closed.by")).isNotNull();
        assertThat(jdbc.queryForObject("select count(*) from site_day where project_id = ?", Integer.class, co.site)).as("no empty sheet is written").isZero();
    }

    @Test
    void whatTheDayLeft_isCounted_andAFileOnItsWayIsSaid() {
        UUID photo = UUID.randomUUID();
        send(entry(UUID.randomUUID(), "TEAM", ",\"team\":[{\"trade\":\"Maçon\",\"count\":3,\"hours\":8},{\"trade\":\"Manœuvre\",\"count\":4,\"hours\":8}],\"machines\":[{\"name\":\"Pelle\",\"count\":1,\"hours\":6}]"),
                entry(photo, "WORK", ",\"note\":\"Tranchée\",\"files\":1"), entry(UUID.randomUUID(), "RECEPTION", ",\"arrived\":\"ALL\",\"files\":0"),
                entry(UUID.randomUUID(), "NEED", ",\"quantity\":2,\"files\":0,\"need\":{\"kind\":\"OTHER\",\"words\":\"Gants\"}"));
        String day = evening();
        assertThat(JsonPath.<Number>read(day, "$.people").intValue()).isEqualTo(7);
        assertThat(JsonPath.<Number>read(day, "$.machines").intValue()).isEqualTo(1);
        assertThat(JsonPath.<Map<String, Object>>read(day, "$")).containsEntry("deliveries", 1).containsEntry("needs", 1).containsEntry("photos", 0);
        assertThat(missing(day)).containsExactly("WORK", "FILES");
        ok(co.phoneFile(token, UUID.randomUUID(), photo, "PHOTO", PhoneFile.print(JPEG), JPEG));
        assertThat(missing(evening())).isEmpty();
    }

    @Test
    void afterTheClosing_theDayStaysOpen_andTheOfficeSeesWhoClosedIt() {
        send(entry(UUID.randomUUID(), "DAY", ""));
        assertThat(send(entry(UUID.randomUUID(), "WORK", ",\"note\":\"Après\",\"files\":0"))).as("nothing is locked").containsExactly("created");
        assertThat(JsonPath.<List<Object>>read(ok(co.get(co.signIn(co.gerant), "/api/places/evening")), "$.sites[*].closed.by")).hasSize(1);
        assertThat(JsonPath.<List<String>>read(ok(co.phone(token, "GET", "/api/mobile/entries", null)), "$.items[?(@.kind == 'DAY')].stateLabel")).containsExactly("Journée fermée");
    }

    @Test
    void aMachineOfTheLastDays_thatNobodySaysToday_isMissing() {
        UUID day = UUID.randomUUID();
        jdbc.update("insert into site_day (id, org_id, project_id, day, created_by) values (?, ?, ?, current_date - 1, ?)", day, co.org, co.site, lead);
        UUID pelle = co.id("insert into site_resource (org_id, kind, name, created_by) values (?, 'MACHINE', 'Pelle', ?) returning id", co.org, lead);
        jdbc.update("insert into site_day_line (org_id, day_id, position, resource_id, quantity, hours) values (?, ?, 1, ?, 1, 8)", co.org, day, pelle);
        assertThat(missing(evening())).containsExactly("PEOPLE", "MACHINES", "WORK");
    }

    @Test
    void theWrongPerson_andTheOtherCompany_readAndCloseNothing() {
        TestCompany other = new TestCompany(jdbc, encoder, port);
        String theirs = other.phone(other.member("CHEF_CHANTIER")), reader = co.phone(co.member("DOC_CTRL")), address = "/api/mobile/evening?projectId=" + co.site;
        assertThat(other.phone(theirs, "GET", address, null).statusCode()).isEqualTo(404);
        assertThat(co.phone(reader, "GET", address, null).statusCode()).isEqualTo(403);
        UUID id = UUID.randomUUID();
        String body = "{\"sentAt\":\"" + now + "\",\"entries\":[" + entry(id, "DAY", "") + "]}";
        assertThat(JsonPath.<List<String>>read(ok(other.phone(theirs, "POST", "/api/mobile/entries", body)), "$.results[*].state")).containsExactly("rejected");
        assertThat(JsonPath.<List<String>>read(ok(co.phone(reader, "POST", "/api/mobile/entries", body)), "$.results[*].state")).containsExactly("rejected");
        assertThat(send(entry(id, "DAY", ""))).containsExactly("created");
        String colleague = co.phone(colleague());
        assertThat(JsonPath.<List<String>>read(ok(co.phone(colleague, "POST", "/api/mobile/entries", body)), "$.results[*].code")).as("the id of somebody else").containsExactly("ENTRY_ID_USED");
        refused(co.phone(token, "GET", address + "&day=" + today.minusDays(30), null), 400, "DAY_FAR");
    }

    private UUID colleague() {
        UUID id = co.member("CHEF_CHANTIER");
        jdbc.update("update project_member set can_upload = true where user_id = ?", id);
        return id;
    }

    /** The files of the contract, the same in hydra_v0. */
    @Test
    void theExample_isReceived_andTheAnswerHasTheSameWords() throws IOException {
        String p = "00000000-0000-4000-8000-0000000000";
        String sent = Files.readString(Path.of("../contract/mobile/examples/day-entries-request.json")).replace(p + "a1", co.site.toString()).replace(p + "61", UUID.randomUUID().toString()).replace("2026-12-29T16:41:00Z", now.toString()).replace("2026-12-29", today.toString());
        assertThat(JsonPath.<List<String>>read(ok(co.phone(token, "POST", "/api/mobile/entries", sent)), "$.results[*].state")).containsExactly("created");
        String given = Files.readString(Path.of("../contract/mobile/examples/evening-response.json")), day = evening();
        assertThat(JsonPath.<Map<String, Object>>read(day, "$").keySet()).isEqualTo(JsonPath.<Map<String, Object>>read(given, "$").keySet());
        assertThat(JsonPath.<Map<String, Object>>read(day, "$.closed").keySet()).isEqualTo(JsonPath.<Map<String, Object>>read(given, "$.closed").keySet());
    }
}
