package tn.hydra.process.chain;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T163 (docs/modules/process/circuit-par-taille.md): who decides of an order, by the size of the company. Invented data only. */
class SizeCircuitTest extends WebCompany {

    private static final String PATH = "/api/size-circuit";
    private static final String GERANT_ASKED = "OWNER PENDING";

    @Autowired private LateSteps late;

    private UUID chefId;
    private String chef, direction, buyer;

    @BeforeEach
    void people() {
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A')", org);
        buyer = signIn(user("ACHAT", false));
    }

    private void chef() { chefId = on("CHEF_PROJET"); chef = signIn(chefId); }

    private void direction() { direction = signIn(user("DIRECTION", false)); }

    private UUID on(String role) {
        UUID who = user(role, false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, who);
        return who;
    }

    // ── ROAD « Done »: the same request of 600 m of pipe (36 000 TND) in the three sizes ──

    @Test
    void small_600mOfPipe_theGerantDecides() {
        choose("PETITE");
        String o = order(buyer, 600, "60");
        assertThat(steps(o)).containsExactly(GERANT_ASKED);
        yes(gerant, o);
        assertThat(status(o)).isEqualTo("CONFIRMED");
    }

    @Test
    void middle_600mOfPipe_theChefDeProjet_thenTheGerant() {
        chef();
        choose("MOYENNE");
        String o = order(buyer, 600, "60");
        assertThat(steps(o)).containsExactly("CHEF_PROJET PENDING");
        yes(chef, o);
        assertThat(status(o)).isEqualTo("PENDING_APPROVAL");
        assertThat(steps(o)).containsExactly("CHEF_PROJET DONE", GERANT_ASKED);
        assertThat(note(o, "OWNER")).isEqualTo("Au-dessus de 10 000 TND, la limite de « Chef de projet ».");
        yes(gerant, o);
        assertThat(status(o)).isEqualTo("CONFIRMED");
    }

    @Test
    void structured_600mOfPipe_theChefDeProjet_thenTheDirection_whoMayDecide() {
        chef();
        direction();
        choose("STRUCTUREE");
        String o = order(buyer, 600, "60");
        yes(chef, o);
        assertThat(steps(o)).containsExactly("CHEF_PROJET DONE", "DIRECTION PENDING");
        yes(direction, o);
        assertThat(status(o)).isEqualTo("CONFIRMED");                                    // up to 50 000: the gérant is not asked
        assertThat(steps(o)).containsExactly("CHEF_PROJET DONE", "DIRECTION DONE");
        assertThat(note(o, "DIRECTION")).isEqualTo("« Direction / DG adjoint » décide jusqu'à 50 000 TND.");
    }

    // ── ROAD « Done »: the only approver is the asker; nobody holds the last visa ──

    @Test
    void theOnlyApproverIsTheAsker_theRequestGoesAbove_andSaysWhy() {
        UUID both = on("CHEF_PROJET");
        jdbc.update("insert into user_role (user_id, role_id) select ?, id from role where org_id is null and code = 'ACHAT'", both);
        String asker = signIn(both);
        choose("MOYENNE");
        String o = order(asker, 10, "600");
        assertThat(steps(o)).containsExactly("CHEF_PROJET SKIPPED", GERANT_ASKED);
        assertThat(note(o, "CHEF_PROJET")).isEqualTo("Passé : c'est la personne qui demande.");
        yes(gerant, o);
        // Two chefs de projet: the colleague decides, whoever comes first in the alphabet.
        chef();
        String second = order(asker, 10, "600");
        assertThat(steps(second)).containsExactly("CHEF_PROJET PENDING");
        yes(chef, second);
        assertThat(status(second)).isEqualTo("CONFIRMED");
    }

    @Test
    void nobodyHoldsTheLastVisa_itWaits_saysSo_andTheGerantHasIt() {
        chooseWith("STRUCTUREE", "HYBRID", "1000", "[{\"role\":\"CHEF_PROJET\",\"upTo\":10000},{\"role\":\"DIRECTION\",\"upTo\":null}]");
        String o = order(buyer, 600, "60");
        assertThat(steps(o)).containsExactly("CHEF_PROJET SKIPPED", "DIRECTION PENDING");
        assertThat(note(o, "CHEF_PROJET")).isEqualTo("Passé : personne n'a le rôle « Chef de projet » sur ce chantier.");
        assertThat(note(o, "DIRECTION")).isEqualTo("Personne n'a le rôle « Direction / DG adjoint » sur ce chantier : le gérant décide.");
        assertThat(status(o)).isEqualTo("PENDING_APPROVAL");
        late.turn(Instant.now().plus(Duration.ofDays(30)));
        assertThat(status(o)).isEqualTo("PENDING_APPROVAL");                             // the last visa is never passed over, however long it waits
        String seen = ok(get(gerant, "/api/my-actions/decisions"));
        assertThat(JsonPath.<List<Object>>read(seen, "$.items[?(@.subjectId == '" + o + "')].insteadOf")).containsExactly((Object) null);
        yes(gerant, o);
        assertThat(status(o)).isEqualTo("CONFIRMED");
    }

    // ── the limits, the doubt, the way ──

    @Test
    void theLimitIsExactToTheMillime() {
        chef();
        choose("MOYENNE");
        assertThat(status(order(buyer, 1, "1000"))).isEqualTo("CONFIRMED");              // without visa up to 1 000, included
        assertThat(status(order(buyer, 1, "1000.001"))).isEqualTo("PENDING_APPROVAL");
        String at = order(buyer, 1, "10000"), over = order(buyer, 1, "10000.001");
        yes(chef, at);
        yes(chef, over);
        assertThat(status(at)).isEqualTo("CONFIRMED");
        assertThat(status(over)).isEqualTo("PENDING_APPROVAL");
    }

    @Test
    void aDoubt_goesToTheNextLevel_withItsWords() {
        chef();
        choose("MOYENNE");
        UUID pipe = item("Tuyau DN 200"), one = party("SUPPLIER", "F-1");
        yes(chef, order(buyer, one, pipe, 10, "500"));
        String twice = order(buyer, party("SUPPLIER", "F-2"), pipe, 10, "500");          // same quantity of the same article: « Commande en double »
        yes(chef, twice);
        assertThat(status(twice)).isEqualTo("PENDING_APPROVAL");
        assertThat(note(twice, "OWNER")).startsWith("À regarder : Déjà commandé");
    }

    @Test
    void severalOrdersToOneSupplier_areOneAmount() {
        chef();
        choose("MOYENNE");
        UUID supplier = party("SUPPLIER", "F-1");
        yes(chef, order(buyer, supplier, item("A"), 1, "9000"));
        String second = order(buyer, supplier, item("B"), 1, "2000");
        yes(chef, second);
        assertThat(steps(second)).containsExactly("CHEF_PROJET DONE", GERANT_ASKED);
    }

    @Test
    void manual_everyLevelSigns() {
        chef();
        chooseWith("MOYENNE", "MANUAL", "0", "null");
        String o = order(buyer, 1, "5");
        yes(chef, o);
        assertThat(steps(o)).containsExactly("CHEF_PROJET DONE", GERANT_ASKED);
    }

    /** « Automatique » is for what spends nothing: here a ticket. An order and a payment refuse it, also in the database. */
    @Test
    void automatic_neverForMoney() {
        refused(put(gerant, PATH, "{\"size\":\"PETITE\",\"way\":\"AUTOMATIC\"}"), 400, "WAY_NOT_FOR_MONEY");
        assertThatThrownBy(() -> jdbc.update(
                "insert into process_template (key, name, org_id, subject_type, way) values ('X', 'X', ?, 'CASH_PAYMENT', 'AUTOMATIC')", org)).hasMessageContaining("money_way");
        UUID circuit = id("insert into process_template (key, name, org_id, subject_type, way) values ('AUTO', 'Automatique', ?, 'TICKET', 'AUTOMATIC') returning id", org);
        jdbc.update("insert into process_template_step (template_id, step_order, step_key, name, assignee_role) values (?, 1, 'VISA', 'Visa', 'OWNER')", circuit);
        UUID ticket = id("insert into ticket (org_id, project_id, type, status, title, created_by) values (?, ?, 'VISA_DOCUMENT', 'IN_REVIEW', 'T-1', ?) returning id", org, site, gerantId);
        String answer = ok(post(gerant, "/api/processes/start", "{\"templateKey\":\"AUTO\",\"projectId\":\"" + site + "\",\"subjectType\":\"TICKET\",\"subjectId\":\"" + ticket + "\"}"));
        assertThat(text(answer, "$.status")).isEqualTo("COMPLETED");
        assertThat(jdbc.queryForObject("select status from ticket where id = ?", String.class, ticket)).isEqualTo("APPROVED");
    }

    /** D244: what runs keeps its circuit; the next request takes the new one. Without a choice, HYDRA's own circuit answers as before. */
    @Test
    void aRunningOrderKeepsItsCircuit_andNothingChangesBeforeTheChoice() {
        chef();
        String before = order(buyer, 600, "60");
        assertThat(steps(before)).containsExactly("CHEF_PROJET PENDING");
        assertThat(status(order(buyer, 1, "4000"))).isEqualTo("CONFIRMED");              // 5 000 by default
        choose("PETITE");
        yes(chef, before);
        assertThat(steps(before)).containsExactly("CHEF_PROJET DONE", "DIRECTION PENDING");
        assertThat(steps(order(buyer, 1, "4000"))).containsExactly(GERANT_ASKED);
        chooseWith("PETITE", "HYBRID", "8000", "null");
        assertThat(status(order(buyer, 1, "7000"))).isEqualTo("CONFIRMED");              // HYDRA's own circuit (5 000) does not come back below
        ok(put(gerant, PATH, "{\"size\":null}"));
        assertThat(text(ok(get(gerant, PATH)), "$.size")).isNull();
        assertThat(steps(order(buyer, 1, "7000"))).containsExactly("CHEF_PROJET PENDING");
    }

    // ── DM6: silence is never a yes ──

    @Test
    void nobodyAnswers_reminded_thenTheReplacement_thenTheLevelAbove() {
        chef();
        direction();
        UUID other = on("CHEF_PROJET");
        jdbc.update("insert into project_role_assignee (project_id, role_code, user_id, substitute_user_id) values (?, 'CHEF_PROJET', ?, ?)", site, chefId, other);
        choose("STRUCTUREE");
        String o = order(buyer, 1, "5000");
        Instant asked = Instant.now();
        late.turn(asked.plus(Duration.ofDays(1)));
        assertThat(stage(o)).isZero();
        late.turn(asked.plus(Duration.ofDays(2)).plusSeconds(60));
        late.turn(asked.plus(Duration.ofDays(2)).plusSeconds(120));                      // the clock comes back: the same delay moves it once
        assertThat(stage(o)).isEqualTo(1);
        assertThat(note(o, "CHEF_PROJET")).isEqualTo("Relancé : sans réponse depuis 2 jours.");
        late.turn(asked.plus(Duration.ofDays(4)).plusSeconds(60));
        assertThat(jdbc.queryForObject("select s.assignee_user_id from process_step_instance s join process_instance i on i.id = s.instance_id where i.subject_id = ?::uuid", UUID.class, o)).isEqualTo(other);
        late.turn(asked.plus(Duration.ofDays(6)).plusSeconds(60));
        assertThat(steps(o)).containsExactly("CHEF_PROJET SKIPPED", "DIRECTION PENDING");
        assertThat(note(o, "DIRECTION")).startsWith("Sans réponse de « Chef de projet » depuis 6 jours.");
        assertThat(status(o)).isEqualTo("PENDING_APPROVAL");
        assertThat(jdbc.queryForList("select action from event_log where org_id = ? and action in ('STEP_REMINDED', 'STEP_TO_REPLACEMENT', 'STEP_CLIMBED') order by id", String.class, org))
                .containsExactly("STEP_REMINDED", "STEP_TO_REPLACEMENT", "STEP_CLIMBED");
        yes(direction, o);
        assertThat(status(o)).isEqualTo("CONFIRMED");
    }

    @Test
    void aPayment_isReminded_andNeverLeavesItsLevel() {
        String finance = signIn(user("FINANCE", false));
        ok(put(gerant, "/api/cash/pay-circuit", "{\"model\":\"SOUPLE\"}"));
        UUID supplier = party("SUPPLIER", "F-1");
        ok(post(finance, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":9000,\"date\":\"" + LocalDate.now()
                + "\",\"fromPotId\":\"" + bank + "\",\"projectId\":\"" + site + "\",\"partyId\":\"" + supplier
                + "\",\"label\":\"Tuyaux\",\"paymentMode\":\"VIREMENT\",\"paymentRef\":\"V-1\",\"noInvoiceReason\":\"Facture à venir\"}"));
        List<String> before = jdbc.queryForList("select s.step_key || s.status from process_step_instance s join process_instance i on i.id = s.instance_id where i.org_id = ? order by s.step_order", String.class, org);
        assertThat(before).isNotEmpty();
        for (int day = 3; day < 40; day += 3) late.turn(Instant.now().plus(Duration.ofDays(day)));
        assertThat(jdbc.queryForList("select s.step_key || s.status from process_step_instance s join process_instance i on i.id = s.instance_id where i.org_id = ? order by s.step_order", String.class, org))
                .isEqualTo(before);
        assertThat(jdbc.queryForObject("select count(*) from cash_movement where org_id = ? and party_id = ? and status = 'POSTED'", Integer.class, org, supplier)).isZero();
    }

    // ── « Essayer », the effect, the rights ──

    @Test
    void trying_saysTheSameAsTheEngine_withRealNames_andWritesNothing() {
        chef();
        direction();
        jdbc.update("update app_user set full_name = 'P-CHEF' where id = ?", chefId);
        String body = "{\"circuit\":{\"size\":\"STRUCTUREE\"},\"projectId\":\"" + site + "\",\"amount\":36000,\"doubt\":false}";
        int before = jdbc.queryForObject("select count(*) from process_instance", Integer.class);
        String a = ok(post(gerant, PATH + "/try", body));
        assertThat(JsonPath.<List<String>>read(a, "$.stops[*].state")).containsExactly("WAITS", "DECIDES", "NOT_ASKED");
        assertThat(JsonPath.<List<String>>read(a, "$.stops[0].people")).containsExactly("P-CHEF");
        String doubt = ok(post(gerant, PATH + "/try", body.replace("36000", "5000").replace("false", "true")));
        assertThat(JsonPath.<List<String>>read(doubt, "$.stops[*].state")).containsExactly("WAITS", "WAITS", "DECIDES");
        String asker = ok(post(gerant, PATH + "/try", body.replace("\"amount\"", "\"askerId\":\"" + chefId + "\",\"amount\"")));
        assertThat(JsonPath.<List<String>>read(asker, "$.stops[*].state")).containsExactly("PASSED", "DECIDES", "NOT_ASKED");
        assertThat(JsonPath.<Boolean>read(ok(post(gerant, PATH + "/try", body.replace("36000", "1000"))), "$.direct")).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from process_instance", Integer.class)).isEqualTo(before);
        assertThat(ok(get(gerant, PATH + "/people?projectId=" + site))).contains("ACHAT");
    }

    @Test
    void theEffect_isSaidBeforeSaving() {
        chef();
        for (String price : List.of("500", "4000", "20000")) order(buyer, 1, price);
        String e = ok(post(gerant, PATH + "/effect", "{\"size\":\"MOYENNE\"}"));
        assertThat(List.of(num(e, "$.orders").intValue(), num(e, "$.direct").intValue(), num(e, "$.owner").intValue())).containsExactly(3, 1, 1);
        assertThat(num(e, "$.empty[0].sites").intValue()).isEqualTo(1);                  // the other chantier has no chef de projet
        assertThat(text(ok(get(gerant, PATH)), "$.size")).isNull();
    }

    @Test
    void onlyWhoConfiguresTheCircuits_andOnlyHisCompany() {
        chef();
        for (String who : List.of(chef, buyer, member("SOUS_TRAITANT", site))) {
            assertThat(get(who, PATH).statusCode()).isEqualTo(403);
            assertThat(put(who, PATH, "{\"size\":\"PETITE\"}").statusCode()).isEqualTo(403);
            assertThat(post(who, PATH + "/try", "{}").statusCode()).isEqualTo(403);
        }
        String other = stranger();
        refused(post(other, PATH + "/try", "{\"circuit\":{\"size\":\"PETITE\"},\"projectId\":\"" + site + "\",\"amount\":1}"), 404, "PROJECT_NOT_FOUND");
        assertThat(get(other, PATH + "/people?projectId=" + site).statusCode()).isEqualTo(404);
        choose("PETITE");
        assertThat(text(ok(get(other, PATH)), "$.size")).isNull();
    }

    @Test
    void wrongLevels_areRefusedInWords() {
        String two = "{\"size\":\"MOYENNE\",\"levels\":[{\"role\":\"CHEF_PROJET\",\"upTo\":%s},{\"role\":\"%s\",\"upTo\":%s}]}";
        refused(put(gerant, PATH, two.formatted("900", "OWNER", "null")), 400, "LEVEL_ORDER");
        refused(put(gerant, PATH, two.formatted("5000", "OWNER", "9000")), 400, "LEVEL_LIMIT");
        refused(put(gerant, PATH, two.formatted("null", "OWNER", "null")), 400, "LEVEL_LIMIT");
        refused(put(gerant, PATH, two.formatted("5000", "CHEF_PROJET", "null")), 400, "LEVEL_TWICE");
        refused(put(gerant, PATH, two.formatted("5000", "SOUS_TRAITANT", "null")), 400, "LEVEL_ROLE");
        refused(put(gerant, PATH, two.formatted("5000.0001", "OWNER", "null")), 400, "LEVEL_LIMIT");
        refused(put(gerant, PATH, "{\"size\":\"X\"}"), 400, "SIZE_UNKNOWN");
    }

    @Test
    void twoPeopleSaveAtTheSameMoment_oneCircuitRemains() {
        List<HttpResponse<String>> both = Stream.of("PETITE", "STRUCTUREE").map(s -> CompletableFuture.supplyAsync(() -> put(gerant, PATH, "{\"size\":\"" + s + "\"}")))
                .toList().stream().map(CompletableFuture::join).toList();
        both.forEach(r -> ok(r));
        String size = text(ok(get(gerant, PATH)), "$.size");
        assertThat(jdbc.queryForObject("select count(*) from process_template_step s join process_template t on t.id = s.template_id where t.org_id = ? and t.key = 'SIZE_ORDER'", Integer.class, org))
                .isEqualTo("PETITE".equals(size) ? 1 : 3);
    }

    // ── data ──

    private void choose(String size) { ok(put(gerant, PATH, "{\"size\":\"" + size + "\"}")); }

    private void chooseWith(String size, String way, String free, String levels) {
        ok(put(gerant, PATH, "{\"size\":\"" + size + "\",\"way\":\"" + way + "\",\"freeUpTo\":" + free + ",\"levels\":" + levels + "}"));
    }

    private UUID item(String name) {
        return id("insert into stock_item (org_id, code, name, uom, created_by) values (?, ?, ?, 'ml', ?) returning id", org, UUID.randomUUID().toString().substring(0, 8), name, gerantId);
    }

    private String order(String who, int qty, String price) { return order(who, party("SUPPLIER", "F-" + UUID.randomUUID()), item("Article"), qty, price); }

    private String order(String who, UUID supplier, UUID item, int qty, String price) {
        String o = JsonPath.read(ok(post(who, "/api/purchase-orders", "{\"projectId\":\"" + site + "\",\"supplierPartyId\":\"" + supplier + "\",\"reference\":\"DEV-1\",\"orderedAt\":\"" + LocalDate.now()
                + "\",\"lines\":[{\"itemId\":\"" + item + "\",\"qtyOrdered\":" + qty + ",\"uom\":\"ml\",\"unitPrice\":" + price + "}]}")), "$.id");
        ok(post(who, "/api/purchase-orders/" + o + "/confirm", "{\"reason\":\"R\"}"));
        return o;
    }

    private void yes(String who, String order) {
        String path = jdbc.queryForObject("select '/api/processes/' || i.id || '/steps/' || s.id || '/complete' from process_step_instance s join process_instance i on i.id = s.instance_id"
                + " where i.subject_id = ?::uuid and s.status = 'PENDING'", String.class, order);
        ok(post(who, path, "{}"));
    }

    private String status(String order) { return jdbc.queryForObject("select status from purchase_order where id = ?::uuid", String.class, order); }

    private List<String> steps(String order) {
        return jdbc.queryForList("select s.assignee_role || ' ' || s.status from process_step_instance s join process_instance i on i.id = s.instance_id where i.subject_id = ?::uuid order by s.step_order, s.created_at",
                String.class, order);
    }

    private String note(String order, String role) {
        return jdbc.queryForObject("select s.note from process_step_instance s join process_instance i on i.id = s.instance_id where i.subject_id = ?::uuid and s.assignee_role = ?", String.class, order, role);
    }

    private int stage(String order) {
        return jdbc.queryForObject("select s.late_stage from process_step_instance s join process_instance i on i.id = s.instance_id where i.subject_id = ?::uuid", Integer.class, order);
    }
}
