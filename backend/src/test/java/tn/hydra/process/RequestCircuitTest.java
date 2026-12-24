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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.step;

/** T106 step 1 (CV1, D244): the gérant changes a circuit while a request runs; the request ends with the circuit it started with. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class RequestCircuitTest {

    private static final String MODELS = "/api/processes/templates";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private String asAuthor, asChecker, asGerant, path;

    @BeforeEach
    void circuitOfTwoVisas() {
        co = new TestCompany(jdbc, encoder, port);
        asAuthor = co.signIn(co.member("FINANCE"));
        asChecker = co.signIn(co.member("FINANCE"));
        asGerant = co.signIn(co.gerant);
        path = MODELS + "/" + JsonPath.<String>read(ok(co.post(asGerant, MODELS, "{\"key\":\"VISA\",\"name\":\"Deux visas\",\"subjectType\":\"CASH_PAYMENT\",\"priority\":1}")), "$.id");
        ok(co.post(asGerant, path + "/steps", newStep(1, "CONTROLE", "FINANCE")));
        ok(co.post(asGerant, path + "/steps", newStep(2, "GERANT", "OWNER")));
    }

    private static String newStep(int order, String key, String role) {
        return "{\"stepOrder\":" + order + ",\"stepKey\":\"" + key + "\",\"name\":\"" + key + "\",\"assigneeRole\":\"" + role + "\",\"requiresAttachment\":false,\"dueDays\":2}";
    }

    private String approve(String who, UUID request) { return ok(co.post(who, step(request, co.openStep(request), "complete"), "{}")); }

    private List<String> keys(UUID request) {
        return jdbc.queryForList("select s.step_key from process_version_step s join process_instance i on i.version_id = s.version_id where i.id = ? order by s.step_order", String.class, request);
    }

    private String status(UUID payment) { return co.text("select status from cash_movement where id = ?", payment); }

    @Test
    void aStepAdded_countsOnlyForTheNextRequest() {
        UUID oldPayment = co.sendPayment(asAuthor, "5000"), old = co.instanceOf(oldPayment);
        assertThat(JsonPath.<Integer>read(ok(co.get(asGerant, path)), "$.running")).isEqualTo(1);
        ok(co.post(asGerant, path + "/steps", newStep(3, "SECOND", "OWNER")));
        UUID newPayment = co.sendPayment(asAuthor, "6000"), next = co.instanceOf(newPayment);
        assertThat(keys(old)).containsExactly("CONTROLE", "GERANT");
        assertThat(keys(next)).containsExactly("CONTROLE", "GERANT", "SECOND");

        String list = ok(co.get(asGerant, "/api/projects/" + co.site + "/processes"));
        assertThat(JsonPath.<List<Integer>>read(list, "$[?(@.id == '" + old + "')].totalSteps")).containsExactly(2);
        assertThat(JsonPath.<List<Integer>>read(list, "$[?(@.id == '" + next + "')].totalSteps")).containsExactly(3);

        approve(asChecker, old);
        approve(asGerant, old);
        assertThat(status(oldPayment)).isEqualTo("POSTED");
        approve(asChecker, next);
        approve(asGerant, next);
        assertThat(status(newPayment)).isEqualTo("DRAFT");
        approve(asGerant, next);
        assertThat(status(newPayment)).isEqualTo("POSTED");
    }

    @Test
    void turnedOver_orGivenToAnotherRole_theRequestSkipsNobody() {
        UUID payment = co.sendPayment(asAuthor, "5000"), request = co.instanceOf(payment);
        String model = ok(co.get(asGerant, path));
        String first = JsonPath.read(model, "$.steps[0].id"), second = JsonPath.read(model, "$.steps[1].id");
        ok(co.put(asGerant, path + "/steps/reorder", "[{\"stepId\":\"" + first + "\",\"stepOrder\":2},{\"stepId\":\"" + second + "\",\"stepOrder\":1}]"));
        ok(co.put(asGerant, path + "/steps/" + second, "{\"assigneeRole\":\"HSE\",\"requiresAttachment\":true,\"dueDays\":9}"));

        approve(asChecker, request);
        UUID visa = co.openStep(request);
        assertThat(co.text("select step_key || ' ' || assignee_role || ' ' || requires_attachment from process_step_instance where id = ?", visa)).isEqualTo("GERANT OWNER false");
        jdbc.update("update process_step_instance set started_at = now() - interval '3 days' where id = ?", visa);
        assertThat(JsonPath.<List<Boolean>>read(ok(co.get(asGerant, "/api/projects/" + co.site + "/pending-approvals")), "$[*].late")).containsExactly(true);
        approve(asGerant, request);
        assertThat(status(payment)).isEqualTo("POSTED");
    }

    @Test
    void sameSteps_sameVersion_andAVersionIsNeverMoved() {
        UUID one = co.instanceOf(co.sendPayment(asAuthor, "5000")), two = co.instanceOf(co.sendPayment(asAuthor, "6000"));
        assertThat(version(one)).isEqualTo(version(two));
        ok(co.put(asGerant, path, "{\"name\":\"Un autre nom\"}"));
        assertThat(version(co.instanceOf(co.sendPayment(asAuthor, "7000")))).isEqualTo(version(one));
        ok(co.post(asGerant, path + "/steps", newStep(3, "SECOND", "OWNER")));
        UUID other = version(co.instanceOf(co.sendPayment(asAuthor, "8000")));
        assertThat(other).isNotEqualTo(version(one));
        assertThatThrownBy(() -> jdbc.update("update process_instance set version_id = ? where id = ?", other, one)).hasMessageContaining("REQUEST_CIRCUIT_FROZEN");
        assertThat(jdbc.queryForObject("select has_table_privilege('hydra_app', 'process_version_step', 'UPDATE') or has_table_privilege('hydra_app', 'process_version', 'DELETE')", Boolean.class))
                .isFalse();
    }

    private UUID version(UUID request) { return co.id("select version_id from process_instance where id = ?", request); }
}
