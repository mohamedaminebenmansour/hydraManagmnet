package tn.hydra.project;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import tn.hydra.support.TestCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** T308: who left the company leaves the chantier, and a new person keeps what was typed. Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class StoppedMemberTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private String gerant;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        gerant = co.signIn(co.gerant);
    }

    @Test
    void aStoppedAccount_isShownStopped_isRemoved_andItsWorkKeepsItsName() {
        UUID gone = co.member("CHEF_CHANTIER");
        jdbc.update("update app_user set full_name = 'MO-PARTI' where id = ?", gone);
        jdbc.update("update project_member set project_role = 'MANAGER' where user_id = ?", gone);
        UUID ticket = co.id("insert into ticket (org_id, project_id, title, type, status, created_by) values (?, ?, 'Fuite', 'PROBLEME', 'OPEN', ?) returning id", co.org, co.site, gone);
        jdbc.update("update app_user set is_active = false where id = ?", gone);

        String team = ok(co.get(gerant, members()));
        assertThat(JsonPath.<List<Boolean>>read(team, "$[?(@.fullName == 'MO-PARTI')].active")).containsExactly(false);
        var change = co.put(gerant, members() + "/" + gone, "{\"projectRole\":\"VIEWER\",\"canUpload\":false}");
        assertThat(change.statusCode()).isEqualTo(400);
        assertThat(change.body()).contains("arrêté");

        assertThat(co.delete(gerant, members() + "/" + gone).statusCode()).as("even the only chef de projet of the chantier: the account can lead nothing").isLessThan(300);
        assertThat(ok(co.get(gerant, members()))).doesNotContain("MO-PARTI");
        assertThat(ok(co.get(gerant, "/api/tickets/" + ticket))).contains("MO-PARTI");
    }

    @Test
    void aStoppedChef_isNotCountedAsTheOneWhoStays() {
        UUID stays = co.member("CHEF_PROJET"), gone = co.member("CHEF_PROJET");
        jdbc.update("update project_member set project_role = 'MANAGER' where user_id in (?, ?)", stays, gone);
        jdbc.update("update app_user set is_active = false where id = ?", gone);
        refused(co.delete(gerant, members() + "/" + stays), 409, "LAST_MANAGER");
    }

    @Test
    void thePhoneAndTheFunction_ofANewPerson_areKept() {
        String created = ok(co.post(gerant, "/api/users", person("nouveau", "+216 20 000 000", "Conducteur")));
        assertThat(JsonPath.<String>read(created, "$.phone")).isEqualTo("+216 20 000 000");
        String now = ok(co.get(gerant, "/api/users/" + JsonPath.<String>read(created, "$.id")));
        assertThat(JsonPath.<String>read(now, "$.phone")).isEqualTo("+216 20 000 000");
        assertThat(JsonPath.<String>read(now, "$.jobTitle")).isEqualTo("Conducteur");
        refused(co.post(gerant, "/api/users", person("autre", "abc", "")), 409, "INVALID_PHONE");
        assertThat(ok(co.get(gerant, "/api/users"))).as("nothing is created when the phone is wrong").doesNotContain("autre-" + co.org);
    }

    private String person(String who, String phone, String job) {
        return "{\"fullName\":\"MO-NOUVEAU\",\"email\":\"" + who + "-" + co.org + "@hydra.test\",\"password\":\"\",\"roleCodes\":[\"CONDUCTEUR\"],\"phone\":\"" + phone + "\",\"jobTitle\":\"" + job + "\"}";
    }

    private String members() { return "/api/projects/" + co.site + "/members"; }
}
