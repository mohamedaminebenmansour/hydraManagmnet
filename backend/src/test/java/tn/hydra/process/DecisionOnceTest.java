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
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;
import static tn.hydra.support.TestCompany.step;

/** A step is decided once, even by several people in the same second; a request taken back gives its document back. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class DecisionOnceTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany c;
    private String owner;
    private String finance;

    @BeforeEach
    void company() {
        c = new TestCompany(jdbc, encoder, port);
        owner = c.signIn(c.gerant);
        finance = c.signIn(c.member("FINANCE"));
    }

    /** Four clicks at once on the last step: one decision, one line in the history, the money leaves once. */
    @Test
    void severalClicks_oneDecision() {
        UUID payment = c.sendPayment(finance, "5000");
        UUID instance = c.instanceOf(payment);
        ok(c.post(finance, step(instance, c.openStep(instance), "complete"), "{}"));
        ok(c.post(owner, step(instance, c.openStep(instance), "complete"), "{}"));
        UUID last = c.openStep(instance);
        assertThat(together(4, i -> c.post(i % 2 == 0 ? finance : owner, step(instance, last, "complete"), "{}").statusCode()))
                .containsExactlyInAnyOrder(200, 409, 409, 409);
        assertThat(count("STEP_COMPLETED", last)).isEqualTo(1);
        assertThat(c.bankBalance()).isEqualByComparingTo("45000");
    }

    /** « Valider » and « Refuser » in the same second: never a paid payment whose request is refused. */
    @Test
    void approvedAndRefusedTogether_onlyOneWins() {
        for (int round = 0; round < 5; round++) {
            UUID payment = c.sendPayment(finance, "10" + round);
            UUID instance = c.instanceOf(payment);
            UUID open = c.openStep(instance);
            assertThat(together(2, i -> i == 0 ? c.post(owner, step(instance, open, "complete"), "{}").statusCode()
                    : c.post(finance, step(instance, open, "reject"), "{\"comment\":\"Non\"}").statusCode())).containsExactlyInAnyOrder(200, 409);
            assertThat(count("STEP_COMPLETED", open) + count("STEP_REJECTED", open)).isEqualTo(1);
        }
    }

    @Test
    void aRequestTakenBack_isADraftAgain_andGoesOut() {
        UUID payment = c.sendPayment(finance, "700");
        UUID instance = c.instanceOf(payment);
        String stranger = c.signIn(c.member("FINANCE"));
        assertThat(takeBack(finance, payment)).isTrue();
        assertThat(takeBack(stranger, payment)).isFalse();
        ok(c.post(finance, "/api/processes/" + instance + "/cancel", "{}"));
        assertThat(c.text("select status || coalesce(process_instance_id::text, '') from cash_movement where id = ?", payment)).isEqualTo("DRAFT");
        String mine = ok(c.get(finance, "/api/cash/operations/" + payment));
        assertThat(JsonPath.<Boolean>read(mine, "$.canCancel")).isTrue();
        assertThat(JsonPath.<String>read(mine, "$.refusal")).isNull();                               // taken back, not refused
        assertThat(JsonPath.<Integer>read(ok(c.get(owner, "/api/my-actions/decisions")), "$.total")).isZero();
        ok(c.post(finance, "/api/cash/operations/" + payment + "/cancel", "{}"));
    }

    /** After the visa of the gérant the money may be on its way: the author no longer takes it back. */
    @Test
    void afterTheApproval_theAuthorNoLongerTakesItBack() {
        UUID payment = c.sendPayment(finance, "800");
        UUID instance = c.instanceOf(payment);
        ok(c.post(finance, step(instance, c.openStep(instance), "complete"), "{}"));
        ok(c.post(owner, step(instance, c.openStep(instance), "complete"), "{}"));
        assertThat(takeBack(finance, payment)).isFalse();
        refused(c.post(finance, "/api/processes/" + instance + "/cancel", "{}"), 409, "ALREADY_APPROVED");
        ok(c.post(owner, "/api/processes/" + instance + "/cancel", "{}"));
    }

    /** A salary or a day of work has no beneficiary: one such payment stopped « À décider » for everybody. */
    @Test
    void aPaymentWithoutBeneficiary_isInTheList() {
        UUID payment = c.sendPayment(finance, "350");
        jdbc.update("update cash_movement set party_id = null where id = ?", payment);
        String list = ok(c.get(owner, "/api/my-actions/decisions"));
        assertThat(JsonPath.<List<String>>read(list, "$.items[*].subjectId")).containsExactly(payment.toString());
    }

    /** Whoever asks has the ticket in hand: they add it to their own request. The Finance folder stays closed, and a paper is never replaced. */
    @Test
    void theAuthorAddsTheFirstPaper_nobodyElse_andNotAfterTheVisa() {
        String colleague = c.signIn(c.member("FINANCE"));
        UUID payment = c.sendPayment(finance, "360");
        assertThat(attach(colleague, payment)).isEqualTo(403);
        assertThat(attach(finance, payment)).isEqualTo(201);
        assertThat(attach(finance, payment)).isEqualTo(403);

        UUID judged = c.sendPayment(finance, "370");
        UUID instance = c.instanceOf(judged);
        ok(c.post(finance, step(instance, c.openStep(instance), "complete"), "{}"));
        ok(c.post(owner, step(instance, c.openStep(instance), "complete"), "{}"));
        assertThat(attach(finance, judged)).isEqualTo(403);
    }

    private int attach(String session, UUID payment) {
        return c.postFile(session, "/api/cash/movements/" + payment + "/attachment", "Ticket", "AUTRE").statusCode();
    }

    /** DL8: the gérant sees every step, his own first; the step of the finance says so. For the finance it is simply hers. */
    @Test
    void theStepsOfOthers_comeAfterMine_andSayWhose() {
        UUID early = c.sendPayment(finance, "380");                                                  // waits for the finance
        UUID mine = c.sendPayment(finance, "390");
        UUID instance = c.instanceOf(mine);
        ok(c.post(finance, step(instance, c.openStep(instance), "complete"), "{}"));                 // now waits for the gérant
        String list = ok(c.get(owner, "/api/my-actions/decisions"));
        assertThat(JsonPath.<List<String>>read(list, "$.items[*].subjectId")).containsExactly(mine.toString(), early.toString());
        assertThat(JsonPath.<List<String>>read(list, "$.items[*].insteadOf")).containsExactly(null, "MO-A");   // this step was given to a person: the name
        assertThat(JsonPath.<Integer>read(list, "$.others")).isEqualTo(1);
        String hers = ok(c.get(finance, "/api/my-actions/decisions"));
        assertThat(JsonPath.<List<String>>read(hers, "$.items[*].subjectId")).containsExactly(early.toString());
        assertThat(JsonPath.<List<String>>read(hers, "$.items[*].insteadOf")).containsOnlyNulls();
        assertThat(JsonPath.<Integer>read(hers, "$.others")).isZero();
    }

    private boolean takeBack(String session, UUID payment) {
        return JsonPath.<Boolean>read(ok(c.get(session, "/api/cash/operations/" + payment)), "$.canTakeBack");
    }

    private int count(String action, UUID step) {
        return jdbc.queryForObject("select count(*) from event_log where action = ? and entity_id = ?", Integer.class, action, step);
    }

    private static List<Integer> together(int n, java.util.function.IntFunction<Integer> call) {
        List<CompletableFuture<Integer>> all = Stream.iterate(0, i -> i + 1).limit(n).map(i -> CompletableFuture.supplyAsync(() -> call.apply(i))).toList();
        return all.stream().map(CompletableFuture::join).toList();
    }
}
