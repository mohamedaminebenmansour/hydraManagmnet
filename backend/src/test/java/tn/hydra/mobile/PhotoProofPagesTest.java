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

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;

/** T392 (docs/modules/field/preuve-photo.md): the same sentence on the page of the entry, on the map, in the day, in the month and on the signalement; nothing is refused for its position. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PhotoProofPagesTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 7, 4};
    private static final String GOOD = "{\"lat\":36.8,\"lng\":10.18,\"accuracyM\":8.2,\"at\":\"2026-12-24T07:42:00Z\",\"mocked\":false}", FALSE = GOOD.replace("\"mocked\":false", "\"mocked\":true");

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private String token, office;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        jdbc.update("update project set kind = 'CHANTIER' where id = ?", co.site);
        UUID lead = co.member("CHEF_CHANTIER");
        jdbc.update("update project_member set can_upload = true where user_id = ?", lead);
        token = co.phone(lead);
        office = co.signIn(co.gerant);
    }

    private UUID sent(String kind, String position, String more) {
        UUID id = UUID.randomUUID();
        String answer = ok(co.phone(token, "POST", "/api/mobile/entries", "{\"sentAt\":\"" + Instant.now() + "\",\"entries\":[{\"id\":\"" + id + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"" + kind + "\",\"capturedAt\":\"" + Instant.now()
                + "\",\"files\":1,\"position\":" + position + more + "}]}"));
        assertThat(JsonPath.<List<String>>read(answer, "$.results[*].state")).as(answer).containsExactly("created");
        ok(co.phoneFile(token, UUID.randomUUID(), id, "PHOTO", PhoneFile.print(JPEG), JPEG));
        return id;
    }

    private String entry(UUID id) { return JsonPath.read(ok(co.get(office, "/api/field-entries/" + id)), "$.media[0].proof"); }

    @Test
    void theSameSentence_onEveryPage() {
        UUID id = sent("WORK", GOOD, ",\"note\":\"Pose\"");
        String said = entry(id);
        assertThat(said).startsWith("Prise dans HYDRA le ").contains(", reçue à ").endsWith(". Position à 9 m près.");
        LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis"));
        assertThat((String) JsonPath.read(ok(co.get(office, "/api/places?projectId=" + co.site)), "$.photos[0].proof")).isEqualTo(said);
        assertThat((String) JsonPath.read(ok(co.get(office, "/api/site-days/day?projectId=" + co.site + "&day=" + today)), "$.photos[0].proof")).isEqualTo(said);
        UUID ticket = jdbc.queryForObject("select ticket_id from site_problem where id = ?", UUID.class, sent("PROBLEM", GOOD, ",\"category\":\"AUTRE\",\"note\":\"Mur\""));
        assertThat((String) JsonPath.read(ok(co.get(office, "/api/tickets/" + ticket + "/photos")), "$[0].proof")).startsWith("Prise dans HYDRA le ").endsWith("Position à 9 m près.");
    }

    @Test
    void withoutPosition_orAFalseOne_acceptedAndMarked() {
        assertThat(entry(sent("WORK", "null", ",\"note\":\"Pose\""))).endsWith("Sans position.");
        assertThat(entry(sent("WORK", FALSE, ",\"note\":\"Pose\""))).endsWith("Position simulée, à vérifier.");
        assertThat(entry(sent("WORK", "{\"lat\":412,\"lng\":10}", ",\"note\":\"Pose\""))).as("outside the world: left out").endsWith("Sans position.");
    }

    /** « Il me faut » and « J'ai pris » too; a request made on the web says that its file comes from the office. */
    @Test
    void aRequest_keepsWhereItWasSaid() {
        for (String taken : List.of("false", "true")) {
            UUID id = sent("NEED", GOOD, ",\"need\":{\"kind\":\"MATERIAL\",\"taken\":" + taken + "}");
            assertThat(jdbc.queryForMap("select lat is not null as placed, accuracy_m::text as near, position_mocked, clock_gap_seconds is not null as clock from site_request where id = ?", id))
                    .containsEntry("placed", true).containsEntry("near", "8.2").containsEntry("position_mocked", false).containsEntry("clock", true);
            assertThat((String) JsonPath.read(ok(co.get(office, "/api/site-requests/" + id)), "$.photos[0].proof")).endsWith("Position à 9 m près.");
        }
        assertThat((String) JsonPath.read(ok(co.get(office, "/api/site-requests/" + sent("NEED", FALSE, ",\"need\":{\"kind\":\"OTHER\"}"))), "$.photos[0].proof")).endsWith("Position simulée, à vérifier.");
    }

    @Test
    void aFileOfTheOffice_isMarked() {
        UUID id = UUID.randomUUID();
        ok(co.postEntry(co.signIn(co.member("CHEF_CHANTIER")), "{\"id\":\"" + id + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"WORK\",\"note\":\"Pose\"}", JPEG));
        assertThat(entry(id)).startsWith("Fichier ajouté au bureau le ").doesNotContain("Prise");
    }
}
