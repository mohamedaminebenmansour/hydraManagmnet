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

import java.net.http.HttpResponse;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;
import static tn.hydra.support.TestCompany.step;

/**
 * T69 (docs/modules/process/decider-dans-la-ligne.md DL1 to DL6): deciding in the line and several at once changes no check of the approval:
 * rights, own request, limits, double click. Page addresses only, invented data.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class DecisionTest {

    private static final String MODELS = "/api/processes/templates";
    private static final String LIST = "/api/my-actions/decisions";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private String asAuthor;
    private String asGerant;

    /** One visa of the gérant is enough, so a decision posts the money at once. */
    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        asAuthor = co.signIn(co.member("FINANCE"));
        asGerant = co.signIn(co.gerant);
        model("UN_VISA", 0, "OWNER");
    }

    @Test
    void aLineHasWhatIsNeededToDecide() {
        UUID visa = clean("300");
        String page = ok(co.get(asGerant, LIST));
        assertThat(JsonPath.<Integer>read(page, "$.total")).isEqualTo(1);
        String d = "$.items[0].";
        assertThat(JsonPath.<String>read(page, d + "stepInstanceId")).isEqualTo(visa.toString());
        assertThat(JsonPath.<String>read(page, d + "who")).isEqualTo("Fournisseur ST-1");
        assertThat(JsonPath.<Number>read(page, d + "amount").doubleValue()).isEqualTo(300.0);
        assertThat(JsonPath.<String>read(page, d + "projectName")).isEqualTo("PRJ-A");
        assertThat(JsonPath.<String>read(page, d + "askedBy")).isNotBlank();
        assertThat(JsonPath.<String>read(page, d + "act")).isEqualTo("APPROVE");
        assertThat(JsonPath.<Boolean>read(page, d + "paper.image")).isTrue();
        assertThat(looks(page)).isEmpty();
        assertThat(JsonPath.<Boolean>read(page, d + "bulk")).isTrue();

        ok(co.post(asGerant, step(instance(visa), visa, "complete"), "{}"));
        assertThat(JsonPath.<Integer>read(ok(co.get(asGerant, LIST)), "$.total")).isZero();
        assertThat(co.bankBalance()).isEqualByComparingTo("49700");
    }

    @Test
    void rights_whoMayNotApprove_seesNothing_andSendingTheNumberChangesNothing() {
        UUID visa = clean("300");
        TestCompany other = new TestCompany(jdbc, encoder, port);
        for (String who : List.of(co.signIn(co.member("HSE")), co.signIn(co.stranger()), other.signIn(other.gerant), asAuthor)) {
            assertThat(JsonPath.<Integer>read(ok(co.get(who, LIST)), "$.total")).isZero();
            String r = ok(co.post(who, LIST + "/approve", steps(visa)));
            assertThat(JsonPath.<Integer>read(r, "$.done")).isZero();
            assertThat(JsonPath.<String>read(r, "$.items[0].message")).isEqualTo("Ce paiement ne vous attend plus.");
        }
        assertThat(co.get("", LIST).statusCode()).isIn(401, 403);
        assertThat(co.post("", LIST + "/approve", steps(visa)).statusCode()).isIn(401, 403);
        assertThat(state(visa)).isEqualTo("PENDING");
        assertThat(co.bankBalance()).isEqualByComparingTo("50000");
    }

    @Test
    void ownRequest_isNotInTheListOfItsAuthor_andTheGerantDecidesHisAlone() {
        model("VISA_FINANCE", 0, "FINANCE");
        UUID mine = clean("300");
        assertThat(JsonPath.<Integer>read(ok(co.get(asAuthor, LIST)), "$.total")).isZero();
        assertThat(JsonPath.<Integer>read(ok(co.post(asAuthor, LIST + "/approve", steps(mine))), "$.done")).isZero();
        refused(co.post(asAuthor, step(instance(mine), mine, "complete"), "{}"), 409, "OWN_REQUEST");
        jdbc.update("update process_step_instance set assignee_user_id = null where id = ?", mine);   // asked to the role, not to its author
        String colleague = co.signIn(co.member("FINANCE"));
        assertThat(JsonPath.<List<Boolean>>read(ok(co.get(colleague, LIST)), "$.items[*].bulk")).containsExactly(true);

        UUID his = withPaper(asGerant, co.payment("310"));
        String page = ok(co.get(asGerant, LIST));
        assertThat(looksOf(page, his)).containsExactly("OWN");
        assertThat(JsonPath.<Integer>read(ok(co.post(asGerant, LIST + "/approve", steps(his))), "$.done")).isZero();
        assertThat(state(his)).isEqualTo("PENDING");
        ok(co.post(asGerant, step(instance(his), his, "complete"), "{}"));                      // alone, as before (D135), and recorded
        assertThat(co.events(his)).contains("STEP_OWNER_OVERRIDE");
    }

    @Test
    void limits_whatMustBeOpened_isLeftOut_evenWhenItIsSent() {
        UUID clean = clean("300");
        UUID noPaper = send(co.payment("410"));
        UUID big = clean("1001");                                                               // above the second-person limit of the company (1 000)
        UUID transfer = withPaper(asAuthor, co.payment("420").replace("\"CHEQUE\"", "\"VIREMENT\""));
        UUID first = clean("430");
        UUID again = clean("430");
        model("DEUX_VISAS", 500, "OWNER", "OWNER");
        UUID two = clean("600");

        String page = ok(co.get(asGerant, LIST));
        assertThat(looksOf(page, noPaper)).contains("PROOF", "SOURCE");
        assertThat(looksOf(page, big)).containsExactly("LIMIT");
        assertThat(looksOf(page, transfer)).containsExactly("RIB");
        assertThat(looksOf(page, first)).containsExactly("TWICE");
        assertThat(looksOf(page, again)).containsExactly("TWICE");
        assertThat(looksOf(page, two)).containsExactly("VISAS");
        assertThat(JsonPath.<List<Object>>read(page, "$.items[?(@.bulk == true)]")).hasSize(1);

        String r = ok(co.post(asGerant, LIST + "/approve", steps(clean, noPaper, big, transfer, first, again, two)));
        assertThat(JsonPath.<Integer>read(r, "$.done")).isEqualTo(1);
        assertThat(JsonPath.<Number>read(r, "$.amount").doubleValue()).isEqualTo(300.0);
        assertThat(state(clean)).isEqualTo("DONE");
        for (UUID left : List.of(noPaper, big, transfer, first, again, two)) assertThat(state(left)).isEqualTo("PENDING");
        assertThat(co.bankBalance()).isEqualByComparingTo("49700");

        refused(co.post(asGerant, LIST + "/approve", "{\"steps\":[]}"), 400, "NOTHING_CHOSEN");
        refused(co.post(asGerant, LIST + "/approve", steps(java.util.stream.Stream.generate(UUID::randomUUID).limit(51).toArray(UUID[]::new))), 400, "TOO_MANY");
    }

    @Test
    void aPaymentRefusedByTheServer_doesNotStopTheOthers() {
        UUID one = clean("300");
        UUID late = clean("310");
        jdbc.update("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, status, created_by) values (?, 'OUT', 49690, 'TND', current_date, ?, 'POSTED', ?)",
                co.org, co.bank, co.gerant);                                                    // 310 left: enough for the first only
        String r = ok(co.post(asGerant, LIST + "/approve", steps(one, late)));
        assertThat(JsonPath.<Integer>read(r, "$.done")).isEqualTo(1);
        assertThat(JsonPath.<String>read(r, "$.items[1].message")).as("the words of the server").isNotBlank();
        assertThat(state(late)).as("nothing half done").isEqualTo("PENDING");
        assertThat(co.bankBalance()).isEqualByComparingTo("10");
    }

    @Test
    void aStepThatWantsAPaper_isNotApprovedWithoutIt() {
        String wanted = MODELS + "/" + model("PAPIER", 0) + "/steps";
        ok(co.post(asGerant, wanted, newStep(1, "VISA", "OWNER", true)));
        UUID visa = send(co.payment("300"));
        String page = ok(co.get(asGerant, LIST));
        assertThat(JsonPath.<Boolean>read(page, "$.items[0].canApprove")).isFalse();
        assertThat(JsonPath.<Integer>read(ok(co.post(asGerant, LIST + "/approve", steps(visa))), "$.done")).isZero();
        refused(co.post(asGerant, step(instance(visa), visa, "complete"), "{}"), 400, "ATTACHMENT_REQUIRED");
    }

    @Test
    void doubleClick_paysOnce_inTheLine_andForSeveral() throws Exception {
        UUID line = clean("300");
        UUID group = clean("310");
        List<HttpResponse<String>> two = together(() -> co.post(asGerant, step(instance(line), line, "complete"), "{}"),
                () -> co.post(asGerant, step(instance(line), line, "complete"), "{}"));
        assertThat(two.stream().filter(x -> x.statusCode() == 200).count()).as(bodies(two)).isEqualTo(1);
        together(() -> co.post(asGerant, LIST + "/approve", steps(group, group)), () -> co.post(asGerant, LIST + "/approve", steps(group)));
        assertThat(co.bankBalance()).as("each payment left once").isEqualByComparingTo("49390");
        assertThat(jdbc.queryForObject("select count(distinct number) from cash_movement where org_id = ? and movement_type = 'OUT'", Long.class, co.org)).isEqualTo(2);

        // After the first one, the same click is refused.
        refused(co.post(asGerant, step(instance(line), line, "complete"), "{}"), 409, "INSTANCE_NOT_RUNNING");
        assertThat(JsonPath.<Integer>read(ok(co.post(asGerant, LIST + "/approve", steps(group))), "$.done")).isZero();
    }

    @Test
    void doubleClick_onACircuitOfTwoVisas_opensTheNextOneOnce() throws Exception {
        model("DEUX_VISAS", 0, "OWNER", "OWNER");
        UUID visa = clean("300");
        UUID instance = instance(visa);
        for (int i = 0; i < 5 && "PENDING".equals(state(visa)); i++) {
            together(() -> co.post(asGerant, step(instance, visa, "complete"), "{}"), () -> co.post(asGerant, step(instance, visa, "complete"), "{}"));
        }
        assertThat(jdbc.queryForObject("select count(*) from process_step_instance where instance_id = ?", Long.class, instance)).isEqualTo(2);
        assertThat(co.bankBalance()).isEqualByComparingTo("50000");
    }

    @Test
    void yesAndNo_atTheSameMoment_onlyOneCounts() throws Exception {
        UUID visa = clean("300");
        List<HttpResponse<String>> two = together(() -> co.post(asGerant, step(instance(visa), visa, "complete"), "{}"),
                () -> co.post(asGerant, step(instance(visa), visa, "reject"), "{\"comment\":\"Papier manquant\"}"));
        assertThat(two.stream().filter(x -> x.statusCode() == 200).count()).as(bodies(two)).isEqualTo(1);
        boolean paid = "DONE".equals(state(visa));
        assertThat(co.bankBalance()).isEqualByComparingTo(paid ? "49700" : "50000");
        assertThat(co.text("select status from process_instance where id = ?", instance(visa))).isEqualTo(paid ? "COMPLETED" : "REJECTED");
    }

    @Test
    void theRestOfTheList_hasNoDecision_andWhatIDidStays() {
        UUID visa = clean("300");
        String all = ok(co.get(asGerant, "/api/my-actions"));
        String rest = ok(co.get(asGerant, "/api/my-actions?others=true"));
        assertThat(JsonPath.<Integer>read(all, "$.total")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(rest, "$.total")).isZero();
        assertThat(JsonPath.<Integer>read(ok(co.get(asGerant, LIST + "?type=PURCHASE_ORDER")), "$.total")).isZero();
        refused(co.get(asGerant, LIST + "?type=TICKET"), 400, "TYPE_UNKNOWN");
        ok(co.post(asGerant, step(instance(visa), visa, "complete"), "{}"));
        assertThat(JsonPath.<Integer>read(ok(co.get(asGerant, "/api/my-actions?tab=DONE&others=true")), "$.total")).as("what I did stays").isEqualTo(1);
    }

    @Test
    void anOrder_isDecidedInTheLine_neverWithOthers() {
        String asBuyer = co.signIn(co.member("ACHAT"));
        UUID item = co.id("insert into stock_item (org_id, name, uom, created_by) values (?, 'Tube', 'ml', ?) returning id", co.org, co.gerant);
        String order = JsonPath.read(ok(co.post(asBuyer, "/api/purchase-orders", "{\"projectId\":\"" + co.site + "\",\"supplierPartyId\":\"" + co.supplier + "\",\"orderedAt\":\""
                + java.time.LocalDate.now() + "\",\"lines\":[{\"itemId\":\"" + item + "\",\"qtyOrdered\":100,\"uom\":\"ml\",\"unitPrice\":80}]}")), "$.id");
        ok(co.post(asBuyer, "/api/purchase-orders/" + order + "/confirm", "{}"));
        UUID visa = co.openStep(co.instanceOf(UUID.fromString(order)));

        assertThat(JsonPath.<Integer>read(ok(co.get(asBuyer, LIST)), "$.total")).as("not its author").isZero();
        String page = ok(co.get(asGerant, LIST + "?type=PURCHASE_ORDER"));
        assertThat(JsonPath.<String>read(page, "$.items[0].who")).isEqualTo("Fournisseur ST-1");
        assertThat(JsonPath.<Number>read(page, "$.items[0].amount").doubleValue()).isEqualTo(8000.0);
        assertThat(JsonPath.<Boolean>read(page, "$.items[0].bulk")).isFalse();
        assertThat(JsonPath.<Integer>read(ok(co.post(asGerant, LIST + "/approve", steps(visa))), "$.done")).isZero();
        ok(co.post(asGerant, step(instance(visa), visa, "complete"), "{}"));
        assertThat(state(visa)).isEqualTo("DONE");
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    /** A payment by cheque with its paper: nothing to look at. The step that waits. */
    private UUID clean(String amount) { return withPaper(asAuthor, co.payment(amount)); }

    private UUID withPaper(String session, String body) {
        UUID visa = send(session, body);
        UUID movement = co.id("select subject_id from process_instance where id = ?", instance(visa));
        ok(co.postFile(asGerant, "/api/cash/movements/" + movement + "/attachment", "Bon", "AUTRE"));
        return visa;
    }

    private UUID send(String body) { return send(asAuthor, body); }

    private UUID send(String session, String body) {
        String sent = ok(co.post(session, "/api/cash/movements/submit-payment", body));
        return co.openStep(UUID.fromString(JsonPath.read(sent, "$.processInstanceId")));
    }

    /** The range is wide: since T156 a rule compares the total of 30 days to the same person (D138), and these tests always pay the same one. */
    private String model(String key, int from, String... roles) {
        String id = JsonPath.read(ok(co.post(asGerant, MODELS, "{\"key\":\"" + key + "\",\"name\":\"" + key + "\",\"subjectType\":\"CASH_PAYMENT\","
                + (from > 0 ? "\"conditions\":{\"amount_min\":" + from + ",\"amount_max\":" + (from + 5000) + "}," : "") + "\"priority\":" + priority-- + "}")), "$.id");
        for (int i = 0; i < roles.length; i++) ok(co.post(asGerant, MODELS + "/" + id + "/steps", newStep(i + 1, "VISA_" + i, roles[i], false)));
        return id;
    }

    /** The model made last wins. */
    private int priority = 100;

    private static String newStep(int order, String key, String role, boolean paper) {
        return "{\"stepOrder\":" + order + ",\"stepKey\":\"" + key + "\",\"name\":\"" + key + "\",\"assigneeRole\":\"" + role + "\",\"requiresAttachment\":" + paper + "}";
    }

    private UUID instance(UUID step) { return co.id("select instance_id from process_step_instance where id = ?", step); }

    private String state(UUID step) { return co.text("select status from process_step_instance where id = ?", step); }

    private static List<String> looks(String page) { return JsonPath.read(page, "$.items[0].looks"); }

    private static List<String> looksOf(String page, UUID step) {
        return JsonPath.<List<List<String>>>read(page, "$.items[?(@.stepInstanceId == '" + step + "')].looks").getFirst();
    }

    private static String steps(UUID... ids) {
        return "{\"steps\":[" + Arrays.stream(ids).map(x -> "\"" + x + "\"").collect(Collectors.joining(",")) + "]}";
    }

    private static List<HttpResponse<String>> together(Callable<HttpResponse<String>> a, Callable<HttpResponse<String>> b) throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Future<HttpResponse<String>>> f = pool.invokeAll(List.of(a, b));
            return List.of(f.get(0).get(), f.get(1).get());
        }
    }

    private static String bodies(List<HttpResponse<String>> r) { return r.stream().map(HttpResponse::body).collect(Collectors.joining(" | ")); }
}
