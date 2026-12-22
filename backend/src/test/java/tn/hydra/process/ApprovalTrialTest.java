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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;
import static tn.hydra.support.TestCompany.step;

/**
 * T48 (D184): two changes an owner may ask. One more approval above an amount is a setting: no code.
 * The page where one approves says no on one's own request, before the click (D135).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class ApprovalTrialTest {

    private static final String MODELS = "/api/processes/templates";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private String asAuthor;
    private String asGerant;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        asAuthor = co.signIn(co.member("FINANCE"));
        asGerant = co.signIn(co.gerant);
    }

    @Test
    void oneMoreApproval_above10000_isASetting() {
        String model = ok(co.post(asGerant, MODELS, "{\"key\":\"GROS\",\"name\":\"Plus de 10 000\",\"subjectType\":\"CASH_PAYMENT\","
                + "\"conditions\":{\"amount_min\":10000},\"priority\":1}"));
        String steps = MODELS + "/" + JsonPath.<String>read(model, "$.id") + "/steps";
        ok(co.post(asGerant, steps, newStep(1, "CONTROLE", "FINANCE")));
        ok(co.post(asGerant, steps, newStep(2, "VISA_PROJET", "CHEF_PROJET")));
        ok(co.post(asGerant, steps, newStep(3, "VISA_GERANT", "OWNER")));

        UUID small = co.instanceOf(co.sendPayment(asAuthor, "9999"));
        assertThat(co.text("select t.key from process_instance i join process_template t on t.id = i.template_id where i.id = ?", small))
                .isEqualTo("PAYMENT_APPROVAL");

        UUID payment = co.sendPayment(asAuthor, "10000");
        UUID big = co.instanceOf(payment);
        ok(co.post(co.signIn(co.member("FINANCE")), step(big, co.openStep(big), "complete"), "{}"));
        ok(co.post(co.signIn(co.member("CHEF_PROJET")), step(big, co.openStep(big), "complete"), "{}"));
        assertThat(co.text("select status from cash_movement where id = ?", payment)).isEqualTo("DRAFT");
        assertThat(co.bankBalance()).isEqualByComparingTo("50000");
        ok(co.post(asGerant, step(big, co.openStep(big), "complete"), "{}"));
        assertThat(co.bankBalance()).isEqualByComparingTo("40000");
    }

    @Test
    void thePage_offersNoApproval_onOnesOwnRequest() {
        String model = ok(co.post(asGerant, MODELS, "{\"key\":\"VISA\",\"name\":\"Visa finance\",\"subjectType\":\"CASH_PAYMENT\",\"priority\":1}"));
        ok(co.post(asGerant, MODELS + "/" + JsonPath.<String>read(model, "$.id") + "/steps", newStep(1, "VISA", "FINANCE")));
        UUID instance = co.instanceOf(co.sendPayment(asAuthor, "5000"));
        UUID visa = co.openStep(instance);

        assertThat(may(asAuthor, visa, "canComplete")).isFalse();
        assertThat(may(asAuthor, visa, "canReject")).isTrue();
        refused(co.post(asAuthor, step(instance, visa, "complete"), "{}"), 409, "OWN_REQUEST");
        assertThat(may(co.signIn(co.member("FINANCE")), visa, "canComplete")).isTrue();

        // The gérant may approve what they asked themselves (D135).
        UUID theirs = co.openStep(co.instanceOf(co.sendPayment(asGerant, "5000")));
        assertThat(may(asGerant, theirs, "canComplete")).isTrue();
    }

    private boolean may(String session, UUID visa, String flag) {
        return JsonPath.<Boolean>read(ok(co.get(session, "/api/process/steps/" + visa + "/approval-desk")), "$." + flag);
    }

    private static String newStep(int order, String key, String role) {
        return "{\"stepOrder\":" + order + ",\"stepKey\":\"" + key + "\",\"name\":\"" + key + "\",\"assigneeRole\":\"" + role + "\",\"requiresAttachment\":false}";
    }
}
