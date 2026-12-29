package tn.hydra.home;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import tn.hydra.support.TestCompany;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;

/** T375 (docs/modules/field/premiere-minute.md PM1 to PM4): one real thing to do, nothing invented, gone once it is done. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HomeFirstTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 5};

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        jdbc.update("update project set kind = 'CHANTIER', status = 'ACTIF' where id = ?", co.site);
    }

    private String first(TestCompany of, UUID person) { return ok(of.get(of.signIn(person), "/api/home/first")); }

    private UUID photo() {
        UUID lead = co.member("CHEF_CHANTIER"), entry = UUID.randomUUID();
        jdbc.update("update project_member set can_upload = true where user_id = ?", lead);
        ok(co.postPart(co.signIn(lead), "/api/field-entries", "entry", "{\"id\":\"" + entry + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"WORK\",\"note\":\"Tranchée\"}", "files", JPEG));
        return entry;
    }

    @Test
    void theConducteur_answersARealPhoto_thenItIsGone() {
        UUID boss = co.member("CHEF_PROJET");
        assertThat(first(co, boss)).as("no photo waits: the chantiers of the day").contains("\"EVENING\"");
        UUID entry = photo();
        String f = first(co, boss);
        assertThat((String) JsonPath.read(f, "$.kind")).isEqualTo("CHECK");
        assertThat((String) JsonPath.read(f, "$.entryId")).isEqualTo(entry.toString());
        ok(co.post(co.signIn(boss), "/api/field-entries/" + entry + "/refuse", "{\"code\":\"CALL\"}"));
        photo();
        assertThat(first(co, boss)).as("one answer is enough").doesNotContain("CHECK");
    }

    @Test
    void theGerant_readsTheDay_onlyWhenNew_andOnlyWithAChantier() {
        String f = first(co, co.gerant);
        assertThat((String) JsonPath.read(f, "$.kind")).isEqualTo("EVENING");
        assertThat((Integer) JsonPath.read(f, "$.sites")).isEqualTo(1);
        jdbc.update("update app_user set created_at = now() - interval '40 days' where id = ?", co.gerant);
        assertThat(first(co, co.gerant)).as("not a newcomer any more").isEmpty();
        jdbc.update("update app_user set created_at = now() where id = ?", co.gerant);
        jdbc.update("update project set status = 'CLOTURE' where id = ?", co.site);
        assertThat(first(co, co.gerant)).as("no chantier: nothing is promised").isEmpty();
    }

    @Test
    void theWrongPerson_andTheOtherCompany_seeNothing() {
        photo();
        assertThat(first(co, co.member("MAGASIN"))).isEmpty();
        assertThat(first(co, co.member("CHEF_CHANTIER"))).isEmpty();
        TestCompany other = new TestCompany(jdbc, encoder, port);
        assertThat(first(other, other.member("CHEF_PROJET"))).doesNotContain("CHECK");
    }
}
