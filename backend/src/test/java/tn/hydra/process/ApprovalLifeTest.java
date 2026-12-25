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

/**
 * T46 (D184): what the approvals do today: change the person of a step, stop a request, say who approves on a chantier, build
 * a model. Page addresses only. Written before ProcessService is split: must stay green, unchanged, during the whole split.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class ApprovalLifeTest {

    private static final String MODELS = "/api/processes/templates";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private UUID author;
    private String asAuthor;
    private String asGerant;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        author = co.member("FINANCE");
        asAuthor = co.signIn(author);
        asGerant = co.signIn(co.gerant);
    }

    // ── a running request ───────────────────────────────────────────────────────────────────────────────────────

    @Test
    void nobodyElse_andNotTheAuthor_approves() {
        String model = ok(co.post(asGerant, MODELS, "{\"key\":\"VISA_FINANCE\",\"name\":\"Visa finance\",\"subjectType\":\"CASH_PAYMENT\",\"priority\":1}"));
        ok(co.post(asGerant, MODELS + "/" + JsonPath.<String>read(model, "$.id") + "/steps", newStep(1, "VISA", "FINANCE")));
        UUID instance = co.instanceOf(co.sendPayment(asAuthor, "5000"));
        UUID visa = co.openStep(instance);
        String asHse = co.signIn(co.member("HSE"));
        refused(co.post(asHse, step(instance, visa, "complete"), "{}"), 409, "NOT_ALLOWED");
        refused(co.post(asHse, step(instance, visa, "reject"), "{\"comment\":\"non\"}"), 409, "NOT_ALLOWED");
        refused(co.post(asAuthor, step(instance, visa, "complete"), "{}"), 409, "OWN_REQUEST");
        assertThat(state(instance)).isEqualTo("RUNNING");
        assertThat(co.openStep(instance)).isEqualTo(visa);
    }

    @Test
    void aStep_isGivenToSomeoneElse_whoCanThenApprove() {
        UUID instance = co.instanceOf(co.sendPayment(asAuthor, "5000"));
        UUID visa = co.openStep(instance);
        UUID helper = co.member("HSE");
        String path = step(instance, visa, "reassign");
        refused(co.post(asGerant, path, "{}"), 400, "USER_ID_REQUIRED");
        refused(co.post(asGerant, path, to(UUID.randomUUID())), 400, "UNKNOWN_USER");
        refused(co.post(asGerant, path, to(co.stranger())), 400, "USER_NOT_PROJECT_MEMBER");
        refused(co.post(asAuthor, path, to(helper)), 409, "FORBIDDEN");

        ok(co.post(asGerant, path, to(helper)));
        assertThat(co.events(visa)).contains("PROCESS_STEP_REASSIGNED");
        ok(co.post(co.signIn(helper), step(instance, visa, "complete"), "{}"));
        refused(co.post(asGerant, path, to(helper)), 409, "STEP_NOT_PENDING");
    }

    @Test
    void aStoppedRequest_hasNoOpenStep_andNoPaymentLeaves() {
        UUID payment = co.sendPayment(asAuthor, "5000");
        UUID instance = co.instanceOf(payment);
        UUID visa = co.openStep(instance);
        ok(co.post(asGerant, "/api/processes/" + instance + "/cancel", "{\"reason\":\"Erreur\"}"));
        assertThat(state(instance)).isEqualTo("CANCELLED");
        assertThat(co.text("select status from process_step_instance where id = ?", visa)).isEqualTo("SKIPPED");
        assertThat(co.text("select status from cash_movement where id = ?", payment)).isEqualTo("DRAFT");
        assertThat(co.bankBalance()).isEqualByComparingTo("50000");
        refused(co.post(asGerant, step(instance, visa, "complete"), "{}"), 409, "INSTANCE_NOT_RUNNING");
        refused(co.post(asGerant, step(instance, visa, "reassign"), to(author)), 409, "INSTANCE_NOT_RUNNING");
        refused(co.post(asGerant, "/api/processes/" + instance + "/cancel", "{}"), 409, "INSTANCE_NOT_RUNNING");
    }

    // ── who approves on this chantier ───────────────────────────────────────────────────────────────────────────

    @Test
    void whoApproves_isChosenPerChantier_andRemoved() {
        String path = "/api/projects/" + co.site + "/process-role-assignees";
        UUID chosen = co.member("FINANCE");
        assertThat(co.put(asAuthor, path, assign("finance", chosen, null)).statusCode()).isEqualTo(403);
        refused(co.put(asGerant, path, assign("FINANCE", co.stranger(), null)), 400, "USER_NOT_PROJECT_MEMBER");
        refused(co.put(asGerant, path, assign("FINANCE", UUID.randomUUID(), null)), 400, "UNKNOWN_USER");
        refused(co.put(asGerant, path, assign("FINANCE", chosen, co.stranger())), 400, "USER_NOT_PROJECT_MEMBER");

        String saved = ok(co.put(asGerant, path, assign("finance", chosen, null)));
        assertThat(JsonPath.<List<String>>read(saved, "$[*].roleCode")).containsExactly("FINANCE");
        assertThat(JsonPath.<String>read(saved, "$[0].userId")).isEqualTo(chosen.toString());
        UUID instance = co.instanceOf(co.sendPayment(asAuthor, "5000"));
        assertThat(co.text("select assignee_user_id::text from process_step_instance where id = ?", co.openStep(instance))).isEqualTo(chosen.toString());

        ok(co.delete(asGerant, path + "/finance"));
        assertThat(JsonPath.<List<Object>>read(ok(co.get(asGerant, path)), "$")).isEmpty();
    }

    @Test
    void theSubstitute_approves_onlyWhileThePersonIsAway() {
        UUID chosen = co.member("FINANCE");
        UUID substitute = co.member("HSE");
        ok(co.put(asGerant, "/api/projects/" + co.site + "/process-role-assignees", assign("FINANCE", chosen, substitute)));
        UUID instance = co.instanceOf(co.sendPayment(asAuthor, "5000"));
        UUID visa = co.openStep(instance);
        jdbc.update("update process_step_instance set assignee_user_id = ? where id = ?", chosen, visa);
        String asSubstitute = co.signIn(substitute);
        refused(co.post(asSubstitute, step(instance, visa, "complete"), "{}"), 409, "NOT_ALLOWED");
        jdbc.update("update app_user set absent_until = current_date + 2 where id = ?", chosen);
        ok(co.post(asSubstitute, step(instance, visa, "complete"), "{}"));
    }

    // ── the models ──────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    void aModel_isBuilt_ordered_andUsed_thenProtectedWhileItRuns() {
        String model = ok(co.post(asGerant, MODELS, "{\"key\":\"gros\",\"name\":\"Gros paiements\",\"subjectType\":\"CASH_PAYMENT\","
                + "\"conditions\":{\"amount_min\":3000},\"priority\":1}"));
        String path = MODELS + "/" + JsonPath.<String>read(model, "$.id");
        refused(co.post(asGerant, MODELS, "{\"key\":\"GROS\",\"name\":\"Encore\",\"subjectType\":\"CASH_PAYMENT\"}"), 409, "TEMPLATE_KEY_EXISTS");
        ok(co.post(asGerant, path + "/steps", newStep(1, "CONTROLE", "FINANCE")));
        String two = ok(co.post(asGerant, path + "/steps", newStep(2, "VISA", "OWNER")));
        refused(co.post(asGerant, path + "/steps", newStep(2, "AUTRE", "OWNER")), 409, "STEP_EXISTS");
        String first = JsonPath.read(two, "$.steps[0].id");
        String second = JsonPath.read(two, "$.steps[1].id");

        refused(co.put(asGerant, path + "/steps/reorder", "[{\"stepId\":\"" + first + "\",\"stepOrder\":2}]"), 400, "REORDER_INCOMPLETE");
        String turned = ok(co.put(asGerant, path + "/steps/reorder",
                "[{\"stepId\":\"" + first + "\",\"stepOrder\":2},{\"stepId\":\"" + second + "\",\"stepOrder\":1}]"));
        assertThat(JsonPath.<List<String>>read(turned, "$.steps[*].stepKey")).containsExactly("VISA", "CONTROLE");
        String edited = ok(co.put(asGerant, path + "/steps/" + first, "{\"name\":\"Contrôle final\",\"requiresAttachment\":false,\"dueDays\":2}"));
        assertThat(JsonPath.<String>read(edited, "$.steps[1].name")).isEqualTo("Contrôle final");
        assertThat(JsonPath.<Integer>read(edited, "$.steps[1].dueDays")).isEqualTo(2);

        // 2 000 TND keeps the common one; 5 000 TND takes this model. In this order: the total of 30 days to the same person counts since T156 (D138).
        UUID small = co.instanceOf(co.sendPayment(asAuthor, "2000"));
        assertThat(co.text("select t.key from process_instance i join process_template t on t.id = i.template_id where i.id = ?", small))
                .isEqualTo("PAYMENT_APPROVAL");
        UUID instance = co.instanceOf(co.sendPayment(asAuthor, "5000"));
        assertThat(co.text("select template_id::text from process_instance where id = ?", instance)).isEqualTo(JsonPath.<String>read(model, "$.id"));

        refused(co.put(asGerant, path, "{\"active\":false}"), 409, "RUNNING_INSTANCES_EXIST");
        refused(co.delete(asGerant, path + "/steps/" + first), 409, "RUNNING_INSTANCES_EXIST");
        refused(co.delete(asGerant, path), 409, "RUNNING_INSTANCES_EXIST");
        ok(co.post(asGerant, "/api/processes/" + instance + "/cancel", "{}"));
        ok(co.delete(asGerant, path + "/steps/" + first));
        assertThat(JsonPath.<Boolean>read(ok(co.put(asGerant, path, "{\"active\":false}")), "$.active")).isFalse();
    }

    @Test
    void theCommonModels_areCopied_neverChanged() {
        UUID common = co.id("select id from process_template where org_id is null and key = 'PAYMENT_APPROVAL'");
        String path = MODELS + "/" + common;
        refused(co.put(asGerant, path, "{\"name\":\"x\"}"), 404, "TEMPLATE_NOT_FOUND");
        refused(co.delete(asGerant, path), 404, "TEMPLATE_NOT_FOUND");
        refused(co.post(asGerant, path + "/steps", newStep(9, "X", "OWNER")), 404, "TEMPLATE_NOT_FOUND");
        assertThat(co.post(asAuthor, path + "/copy", "{}").statusCode()).isEqualTo(403);

        String copy = ok(co.post(asGerant, path + "/copy", "{}"));
        assertThat(JsonPath.<Boolean>read(copy, "$.active")).isFalse();
        assertThat(JsonPath.<List<String>>read(copy, "$.steps[*].assigneeRole")).containsExactly("FINANCE", "OWNER", "FINANCE");
        String mine = MODELS + "/" + JsonPath.<String>read(copy, "$.id");
        TestCompany other = new TestCompany(jdbc, encoder, port);
        assertThat(other.put(other.signIn(other.gerant), mine, "{\"name\":\"x\"}").statusCode()).isEqualTo(404);
        ok(co.delete(asGerant, mine));
        assertThat(co.get(asGerant, mine).statusCode()).isEqualTo(404);
    }

    private String state(UUID instance) { return co.text("select status from process_instance where id = ?", instance); }

    private static String to(UUID user) { return "{\"userId\":\"" + user + "\",\"comment\":\"Absent\"}"; }

    private static String assign(String role, UUID user, UUID substitute) {
        return "{\"items\":[{\"roleCode\":\"" + role + "\",\"userId\":\"" + user + "\",\"substituteUserId\":"
                + (substitute == null ? "null" : "\"" + substitute + "\"") + "}]}";
    }

    private static String newStep(int order, String key, String role) {
        return "{\"stepOrder\":" + order + ",\"stepKey\":\"" + key + "\",\"name\":\"" + key + "\",\"assigneeRole\":\"" + role + "\",\"requiresAttachment\":false}";
    }
}
