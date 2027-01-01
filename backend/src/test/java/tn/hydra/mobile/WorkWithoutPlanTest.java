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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;

/** T395 (docs/modules/place/grands-ouvrages.md GO7 to GO10): the office has drawn nothing, the site says its work, and gets its place later. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class WorkWithoutPlanTest {

    private static final String ENTRIES = "/api/mobile/entries", EXAMPLE = "00000000-0000-4000-8000-0000000000";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final String prefix = UUID.randomUUID().toString().substring(0, 34);
    private TestCompany co;
    private UUID station;
    private String token, office;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        UUID chef = co.member("CHEF_CHANTIER");
        jdbc.update("update project set kind = 'CHANTIER' where id = ?", co.site);
        jdbc.update("update project_member set can_upload = true where user_id = ?", chef);
        token = co.phone(chef);
        office = co.signIn(co.gerant);
        station = co.id("insert into ouvrage (org_id, project_id, type, name) values (?, ?, 'STATION_POMPAGE', 'Station exemple') returning id", co.org, co.site);
    }

    private static <T> List<T> all(String json, String path) { return JsonPath.read(json, path); }

    private String page() { return ok(co.get(office, "/api/places?projectId=" + co.site)); }

    private String send(String entries) { return ok(co.phone(token, "POST", ENTRIES, "{\"sentAt\":\"" + Instant.now() + "\",\"entries\":[" + entries + "]}")); }

    private String entry(UUID id, String place, String more) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"WORK\",\"capturedAt\":\"" + Instant.now() + "\",\"files\":1" + more + ",\"place\":{" + place + "}}";
    }

    @Test
    void theExample_isReceivedOnce_andWaitsForItsPlace() throws IOException {
        String p = ok(co.phone(token, "GET", "/api/mobile/places", null));
        assertThat(all(p, "$.sites[0].works[*].kind")).as("the phone knows the chantier before any drawing").containsExactly("STATION");
        assertThat(all(p, "$.bigWorks[*].kind")).containsExactly("PIPE", "TANK", "STATION", "OTHER");
        String sent = Files.readString(Path.of("../contract/mobile/examples/work-without-plan-request.json")).replace(EXAMPLE + "a1", co.site.toString()).replace(EXAMPLE + "e5", station.toString()).replace(EXAMPLE, prefix)
                .replace("2026-12-29T16:", Instant.now().minusSeconds(86_400).toString().substring(0, 11) + "16:");
        assertThat(all(ok(co.phone(token, "POST", ENTRIES, sent)), "$.results[*].state")).containsExactly("created", "created");
        assertThat(all(ok(co.phone(token, "POST", ENTRIES, sent)), "$.results[*].state")).as("sent again: written once").containsExactly("duplicate", "duplicate");
        assertThat(co.text("select note from site_entry where id = ?::uuid", prefix + "51")).isEqualTo("Station exemple — Pompes et équipement");
        assertThat(all(page(), "$.waiting[*].name")).containsExactly("Autre ouvrage", "Station exemple");
        assertThat(all(page(), "$.waiting[*].note")).containsExactly("Clôture côté route", null);
        assertThat(jdbc.queryForObject("select quantity from site_entry where id = ?::uuid", java.math.BigDecimal.class, prefix + "51")).as("never a quantity").isNull();
    }

    @Test
    void theOffice_givesTheLine_orThePiece_orSaysItIsGood() {
        UUID pipe = UUID.randomUUID(), steel = UUID.randomUUID(), fence = UUID.randomUUID(), line = UUID.randomUUID(), base = UUID.randomUUID();
        send(entry(pipe, "\"workKind\":\"PIPE\",\"step\":\"Pose\"", "") + "," + entry(steel, "\"workKind\":\"TANK\",\"step\":\"Ferraillage\"", "") + "," + entry(fence, "\"workKind\":\"OTHER\",\"step\":\"Montage\"", ""));
        assertThat(all(page(), "$.waiting")).hasSize(3);
        ok(co.put(office, "/api/places/lines", "{\"id\":\"" + line + "\",\"projectId\":\"" + co.site + "\",\"name\":\"Conduite 1\",\"text\":\"P1;0\\nP2;100\",\"version\":null}"));
        ok(co.postPart(office, "/api/places/lines/" + line + "/seen", "seen", "{\"id\":\"" + UUID.randomUUID() + "\",\"step\":\"Pose\",\"toPk\":40,\"entryId\":\"" + pipe + "\"}", "photo", null));
        ok(co.put(office, "/api/places/pieces", "{\"id\":\"" + UUID.randomUUID() + "\",\"ouvrageId\":\"" + station + "\",\"shape\":\"FREE\",\"version\":null,\"pieces\":[{\"id\":\"" + base + "\",\"label\":\"Radier\",\"kind\":\"BASE\",\"level\":0}]}"));
        ok(co.postPart(office, "/api/places/pieces/" + base + "/steps", "done", "{\"id\":\"" + UUID.randomUUID() + "\",\"step\":\"STEEL\",\"entryId\":\"" + steel + "\"}", "photo", null));
        assertThat(all(page(), "$.waiting[*].entryId")).containsExactly(fence.toString());
        ok(co.put(office, "/api/places/waiting/" + fence, "{\"ouvrageId\":\"" + station + "\"}"));
        ok(co.put(office, "/api/places/waiting/" + fence, "{}"));
        assertThat(all(page(), "$.waiting")).isEmpty();
        assertThat(co.text("select o.name from wrk_step w join ouvrage o on o.id = w.ouvrage_id where w.entry_id = ?", fence)).isEqualTo("Station exemple");
    }

    /** What is said on site is never refused for a word that this HYDRA does not know, nor for a work taken away meanwhile. */
    @Test
    void aWorkThatIsGone_orAKindNotKnown_isReceived() {
        assertThat(all(send(entry(UUID.randomUUID(), "\"workKind\":\"BRIDGE\",\"ouvrageId\":\"" + UUID.randomUUID() + "\",\"step\":\"Montage\"", "")), "$.results[*].state")).containsExactly("created");
        assertThat(all(page(), "$.waiting[*].kind")).containsExactly("OTHER");
    }

    @Test
    void aCorrection_leavesOneWork_andARefusedOneGoes() {
        UUID first = UUID.randomUUID(), again = UUID.randomUUID();
        send(entry(first, "\"workKind\":\"STATION\",\"step\":\"Béton\"", ""));
        ok(co.post(office, "/api/field-entries/" + first + "/refuse", "{\"reason\":\"Pas la bonne étape\"}"));
        assertThat(all(page(), "$.waiting")).isEmpty();
        assertThat(all(send(entry(again, "\"workKind\":\"STATION\",\"step\":\"Maçonnerie\"", ",\"correctsId\":\"" + first + "\"")), "$.results[*].state")).containsExactly("created");
        assertThat(all(page(), "$.waiting[*].step")).containsExactly("Maçonnerie");
    }

    @Test
    void anotherCompany_orAPersonWithoutTheRight_changesNothing() {
        UUID entry = UUID.randomUUID();
        send(entry(entry, "\"workKind\":\"OTHER\",\"ouvrageId\":\"" + station + "\",\"step\":\"Montage\"", ""));
        TestCompany other = new TestCompany(jdbc, encoder, port);
        assertThat(other.put(other.signIn(other.gerant), "/api/places/waiting/" + entry, "{}").statusCode()).isEqualTo(404);
        assertThat(co.put(co.signIn(co.member("CHEF_CHANTIER")), "/api/places/waiting/" + entry, "{}").statusCode()).isEqualTo(403);
        UUID theirs = other.id("insert into ouvrage (org_id, project_id, type, name) values (?, ?, 'AUTRE', 'Ailleurs') returning id", other.org, other.site);
        assertThat(co.put(office, "/api/places/waiting/" + entry, "{\"ouvrageId\":\"" + theirs + "\"}").statusCode()).isEqualTo(404);
        assertThat(all(page(), "$.waiting")).hasSize(1);
    }
}
