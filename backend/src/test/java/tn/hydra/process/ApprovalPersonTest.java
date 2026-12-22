package tn.hydra.process;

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
import static tn.hydra.support.TestCompany.step;

/** T52: who may act on a request for approval, and the clear answer the others receive. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class ApprovalPersonTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private String asAuthor;
    private UUID instance;

    @BeforeEach
    void request() {
        co = new TestCompany(jdbc, encoder, port);
        asAuthor = co.signIn(co.member("FINANCE"));
        instance = co.instanceOf(co.sendPayment(asAuthor, "5000"));
    }

    @Test
    void aRequest_isStoppedByItsAuthor() {
        ok(co.post(asAuthor, stop(), "{\"reason\":\"Erreur\"}"));
        assertThat(state()).isEqualTo("CANCELLED");
    }

    @Test
    void aRequest_isStoppedByTheAdminOfTheChantier_notByEveryMember() {
        UUID other = co.member("HSE");
        String asOther = co.signIn(other);
        refused(co.post(asOther, stop(), "{}"), 409, "FORBIDDEN");
        assertThat(state()).isEqualTo("RUNNING");
        jdbc.update("update project_member set project_role = 'ADMIN' where user_id = ?", other);
        ok(co.post(asOther, stop(), "{}"));
        assertThat(state()).isEqualTo("CANCELLED");
    }

    @Test
    void someoneOutsideTheChantier_receivesAClearAnswer_notAnError() {
        UUID away = co.member("FINANCE");
        jdbc.update("delete from project_member where user_id = ?", away);
        refused(co.post(co.signIn(away), step(instance, co.openStep(instance), "reassign"), "{\"userId\":\"" + away + "\"}"), 409, "FORBIDDEN");
    }

    @Test
    void eachCompany_worksOnItsOwnRequests() {
        TestCompany other = new TestCompany(jdbc, encoder, port);
        String s = other.signIn(other.gerant);
        UUID visa = co.openStep(instance);
        assertThat(other.get(s, "/api/processes/" + instance + "/timeline").statusCode()).isEqualTo(404);
        assertThat(other.get(s, "/api/process/steps/" + visa + "/approval-desk").statusCode()).isEqualTo(404);
        assertThat(other.post(s, step(instance, visa, "complete"), "{}").statusCode()).isEqualTo(404);
        assertThat(other.post(s, step(instance, visa, "reject"), "{\"comment\":\"x\"}").statusCode()).isEqualTo(404);
        assertThat(other.post(s, step(instance, visa, "reassign"), "{\"userId\":\"" + other.gerant + "\"}").statusCode()).isEqualTo(404);
        assertThat(other.post(s, stop(), "{}").statusCode()).isEqualTo(404);
        for (String list : List.of("processes", "process-role-assignees", "pending-approvals", "process-roles-needed", "process-templates")) {
            assertThat(other.get(s, "/api/projects/" + co.site + "/" + list).statusCode()).as(list).isEqualTo(404);
        }
        assertThat(state()).isEqualTo("RUNNING");
        assertThat(co.openStep(instance)).isEqualTo(visa);
    }

    @Test
    void twoCompanies_mayGiveTheSameKeyToTheirModel() {
        TestCompany other = new TestCompany(jdbc, encoder, port);
        String key = "K" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String mine = model(co, key);
        model(other, key);
        ok(co.put(co.signIn(co.gerant), "/api/projects/" + co.site + "/process-templates", "{\"templateKey\":\"" + key + "\",\"enabled\":false}"));
        assertThat(co.text("select template_id::text from project_process_template where project_id = ?", co.site)).isEqualTo(mine);
        refused(co.put(co.signIn(co.gerant), "/api/projects/" + co.site + "/process-templates", "{\"templateKey\":\"RIEN\",\"enabled\":false}"), 400, "TEMPLATE_NOT_FOUND");
    }

    private static String model(TestCompany c, String key) {
        return JsonPath.read(ok(c.post(c.signIn(c.gerant), "/api/processes/templates", "{\"key\":\"" + key + "\",\"name\":\"Modèle\",\"subjectType\":\"CASH_PAYMENT\","
                + "\"conditions\":{\"amount_min\":90000}}")), "$.id");
    }

    private String stop() { return "/api/processes/" + instance + "/cancel"; }

    private String state() { return co.text("select status from process_instance where id = ?", instance); }
}
