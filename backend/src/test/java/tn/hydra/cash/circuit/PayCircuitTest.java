package tn.hydra.cash.circuit;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** T156 (docs/modules/cash/demander-un-paiement.md): who approves a payment, by amount, in the three ready circuits. Invented data only. */
class PayCircuitTest extends WebCompany {

    private static final String PATH = "/api/cash/pay-circuit";

    private String chef;
    private String finance;

    @BeforeEach
    void people() {
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A')", org);
        chef = member("CHEF_PROJET", site);
        finance = signIn(user("FINANCE", false));
    }

    /** ROAD « Done »: 800, 4 000 and 40 000 go to the right people in the three circuits. */
    @Test
    void eachAmount_goesToTheRightPeople_inEachCircuit() {
        choose("SOUPLE", null, null);
        assertThat(roles(800)).containsExactly("FINANCE");
        assertThat(roles(4000)).containsExactly("FINANCE");
        assertThat(roles(40000)).containsExactly("FINANCE", "OWNER", "FINANCE");
        choose("EQUILIBREE", null, null);
        assertThat(roles(800)).containsExactly("FINANCE");
        assertThat(roles(4000)).containsExactly("CHEF_PROJET", "FINANCE");
        assertThat(roles(40000)).containsExactly("CHEF_PROJET", "FINANCE", "OWNER", "FINANCE");
        choose("STRICTE", null, null);
        assertThat(roles(800)).containsExactly("CHEF_PROJET", "FINANCE");
        assertThat(roles(4000)).containsExactly("CHEF_PROJET", "FINANCE", "OWNER", "FINANCE");
        assertThat(roles(40000)).containsExactly("CHEF_PROJET", "FINANCE", "OWNER", "FINANCE");
    }

    /** Exact to the millime: the limit itself is still inside. */
    @Test
    void theLimitIsInside_andOneMillimeMoreIsNot() {
        choose("EQUILIBREE", null, null);
        assertThat(roles(1000)).containsExactly("FINANCE");
        assertThat(roles(1000.001)).containsExactly("CHEF_PROJET", "FINANCE");
        assertThat(roles(10000)).containsExactly("CHEF_PROJET", "FINANCE");
        assertThat(roles(10000.001)).contains("OWNER");
        choose("EQUILIBREE", "2000", "3000");
        assertThat(roles(2000)).containsExactly("FINANCE");
        assertThat(roles(3000.001)).contains("OWNER");
    }

    /** Four acts, each with its person and its hour; the money leaves only at the last one. */
    @Test
    void aBigPayment_isSaidDone_checked_approved_paid() {
        choose("EQUILIBREE", null, null);
        String p = ask(chef, party("SUPPLIER", "F-1"), 40000);
        assertThat(steps(p)).containsExactly("SERVICE DONE", "DRAFT PENDING");          // asking said that the work is there
        next(finance, p);
        assertThat(status(p)).isEqualTo("DRAFT");
        refused(complete(finance, p), 409, "NOT_ALLOWED");                              // the last approval is never skipped
        next(gerant, p);
        assertThat(status(p)).isEqualTo("DRAFT");
        next(finance, p);
        assertThat(status(p)).isEqualTo("POSTED");
        assertThat(jdbc.queryForObject("select count(*) from process_step_instance s join process_instance i on i.id = s.instance_id where i.subject_id = ?::uuid and s.completed_by is not null and s.completed_at is not null",
                Integer.class, p)).isEqualTo(4);
    }

    /** Asked by finance: the chantier must say it, and nobody else says it in its place. */
    @Test
    void askedByTheOffice_theChantierSaysTheWorkIsDone() {
        choose("EQUILIBREE", null, null);
        String p = ask(finance, party("SUPPLIER", "F-1"), 4000);
        assertThat(steps(p)).containsExactly("SERVICE PENDING");
        refused(complete(finance, p), 409, "NOT_ALLOWED");
        refused(complete(member("CHEF_PROJET", otherSite), p), 409, "NOT_ALLOWED");
        String seen = ok(get(chef, "/api/my-actions/decisions"));
        assertThat(JsonPath.<List<String>>read(seen, "$.items[?(@.subjectId == '" + p + "')].act")).containsExactly("SERVICE");
        next(chef, p);
        next(finance, p);
        assertThat(status(p)).isEqualTo("POSTED");
    }

    /** ROAD « Done »: a refused request comes back to who asked, with the reason. */
    @Test
    void refused_itComesBackWithTheReason() {
        choose("EQUILIBREE", null, null);
        String p = ask(chef, party("SUPPLIER", "F-1"), 4000);
        ok(post(finance, step(p) + "/reject", "{\"comment\":\"Le bon de livraison manque\"}"));
        assertThat(status(p)).isEqualTo("DRAFT");
        assertThat(ok(get(chef, "/api/cash/operations/" + p))).contains("Le bon de livraison manque");
    }

    /** DP-B: one person may hold two acts, never the three of them. */
    @Test
    void whoAskedAndSaidDone_doesNotPayToo() {
        choose("EQUILIBREE", null, null);
        UUID both = user("CHEF_PROJET", false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, both);
        jdbc.update("insert into user_role (user_id, role_id) select ?, id from role where org_id is null and code = 'FINANCE'", both);
        String person = signIn(both);
        String p = ask(person, party("SUPPLIER", "F-1"), 4000);
        refused(complete(person, p), 409, "ALONE_ON_PAYMENT");
        assertThat(status(p)).isEqualTo("DRAFT");
        next(finance, p);
        assertThat(status(p)).isEqualTo("POSTED");
        String other = ask(finance, party("SUPPLIER", "F-2"), 4000);                     // said done and paid, but asked by somebody else: allowed
        next(person, other);
        next(person, other);
        assertThat(status(other)).isEqualTo("POSTED");
    }

    /** DP-E (D138): several small payments to the same person on the same chantier are one big one. Another chantier or person is not. */
    @Test
    void smallPayments_areAddedOver30Days() {
        choose("EQUILIBREE", null, null);
        UUID supplier = party("SUPPLIER", "F-1");
        String first = ask(chef, supplier, 900);
        assertThat(rolesOf(first)).containsExactly("FINANCE");
        assertThat(ok(preview(chef, supplier, 100))).doesNotContain("le total est");
        assertThat(ok(preview(chef, supplier, 900))).contains("le total est 1 800,000 TND").contains("vous, en envoyant");
        assertThat(rolesOf(ask(chef, supplier, 900))).containsExactly("CHEF_PROJET", "FINANCE");
        assertThat(rolesOf(ask(chef, party("SUPPLIER", "F-2"), 900))).containsExactly("FINANCE");
        jdbc.update("update cash_movement set movement_date = current_date - 31 where party_id = ?", supplier);
        assertThat(rolesOf(ask(chef, supplier, 900))).containsExactly("FINANCE");
    }

    /** A payment may leave without a name (wages of a day, small costs). Ten of them are not ten payments of nobody: they are added too, by kind of cost. */
    @Test
    void smallPaymentsWithoutAName_areAddedToo() {
        choose("EQUILIBREE", null, null);
        assertThat(rolesOf(ask(chef, null, 900))).containsExactly("FINANCE");
        assertThat(ok(preview(chef, null, 900))).contains("sans nom").contains("le total est 1 800,000 TND");
        assertThat(rolesOf(ask(chef, null, 900))).containsExactly("CHEF_PROJET", "FINANCE");
        assertThat(rolesOf(ask(chef, party("SUPPLIER", "F-1"), 900))).containsExactly("FINANCE");
        String e = ok(post(gerant, PATH + "/effect", "{\"model\":\"EQUILIBREE\"}"));
        assertThat(num(e, "$.siteAndFinance").intValue()).isEqualTo(1);                  // said before saving, with the same total
        String transport = body(null, 900).replace("\"label\"", "\"nature\":\"TRANSPORT\",\"label\"");
        assertThat(rolesOf(text(ok(post(chef, "/api/cash/operations", transport)), "$.id"))).containsExactly("FINANCE");            // another kind of cost
    }

    /** A request withdrawn or refused does not count any more. */
    @Test
    void whatWasWithdrawn_isNotCounted() {
        choose("EQUILIBREE", null, null);
        UUID supplier = party("SUPPLIER", "F-1");
        String first = ask(chef, supplier, 900);
        ok(post(chef, step(first).replaceAll("/steps/.*", "/cancel"), "{\"reason\":\"Erreur\"}"));
        assertThat(rolesOf(ask(chef, supplier, 900))).containsExactly("FINANCE");
    }

    @Test
    void twoRequestsAtTheSameMoment_areCountedTogether() {
        choose("EQUILIBREE", null, null);
        UUID supplier = party("SUPPLIER", "F-1");
        List<String> both = Stream.of(chef, finance).map(who -> CompletableFuture.supplyAsync(() -> ask(who, supplier, 900))).toList().stream().map(CompletableFuture::join).toList();
        assertThat(both.stream().map(p -> rolesOf(p).size())).containsExactlyInAnyOrder(1, 2);
    }

    /** DP-F: a running request keeps the circuit it started with. */
    @Test
    void aRunningRequest_keepsItsCircuit() {
        choose("STRICTE", null, null);
        String p = ask(chef, party("SUPPLIER", "F-1"), 4000);
        choose("SOUPLE", null, null);
        assertThat(rolesOf(p)).contains("OWNER");
        next(finance, p);
        next(gerant, p);
        next(finance, p);
        assertThat(status(p)).isEqualTo("POSTED");
    }

    /** DP-D: the effect is said before saving, and nothing is written. */
    @Test
    void theEffectIsSaidBeforeSaving() {
        UUID supplier = party("SUPPLIER", "F-1");
        ask(chef, supplier, 800);
        ask(chef, party("SUPPLIER", "F-2"), 4000);
        ask(chef, party("SUPPLIER", "F-3"), 40000);
        String e = ok(post(gerant, PATH + "/effect", "{\"model\":\"EQUILIBREE\"}"));
        assertThat(List.of(num(e, "$.payments").intValue(), num(e, "$.finance").intValue(), num(e, "$.siteAndFinance").intValue(), num(e, "$.owner").intValue(), num(e, "$.ownerNow").intValue()))
                .containsExactly(3, 1, 1, 1, 3);
        assertThat(num(e, "$.nobody").intValue()).isEqualTo(1);                          // PRJ-B has no chef de projet
        assertThat(JsonPath.<Object>read(ok(get(gerant, PATH)), "$.chosen")).isNull();
        assertThat(roles(800)).contains("OWNER");                                       // nothing chosen: the gérant approves, as before
    }

    @Test
    void backToBefore_andSavedTwice() {
        choose("SOUPLE", null, null);
        choose("SOUPLE", null, null);
        assertThat(jdbc.queryForObject("select count(*) from process_template where org_id = ? and key like 'PAY\\_%'", Integer.class, org)).isEqualTo(2);
        ok(put(gerant, PATH, "{\"model\":null}"));
        assertThat(roles(800)).containsExactly("FINANCE", "OWNER", "FINANCE");
        refused(put(gerant, PATH, "{\"model\":\"EQUILIBREE\",\"financeUpTo\":5000,\"ownerAbove\":1000}"), 400, "PAY_CIRCUIT_LIMITS");
        refused(put(gerant, PATH, "{\"model\":\"AUTRE\"}"), 400, "PAY_CIRCUIT_UNKNOWN");
    }

    @Test
    void rights_andAnotherCompany() {
        choose("SOUPLE", null, null);
        for (String who : List.of(chef, finance, member("SOUS_TRAITANT", site))) {
            assertThat(get(who, PATH).statusCode()).isEqualTo(403);
            assertThat(put(who, PATH, "{\"model\":\"SOUPLE\"}").statusCode()).isEqualTo(403);
        }
        String stranger = stranger();
        assertThat(JsonPath.<Object>read(ok(get(stranger, PATH)), "$.chosen")).isNull();
        refused(put(stranger, PATH, "{\"model\":\"STRICTE\"}"), 409, "COMPANY_PROFILE_MISSING");
        assertThat(roles(800)).containsExactly("FINANCE");
    }

    // ── helpers ──

    private void choose(String model, String finance, String owner) {
        assertThat(text(ok(put(gerant, PATH, "{\"model\":\"" + model + "\",\"financeUpTo\":" + finance + ",\"ownerAbove\":" + owner + "}")), "$.chosen")).isEqualTo(model);
    }

    private String body(UUID who, double amount) {
        return "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":" + String.format(java.util.Locale.ROOT, "%.3f", amount) + ",\"date\":\"" + today
                + "\",\"fromPotId\":\"" + bank + "\",\"projectId\":\"" + site + "\",\"partyId\":" + (who == null ? null : "\"" + who + "\"") + ",\"label\":\"Tuyaux\",\"paymentMode\":\"VIREMENT\",\"paymentRef\":\"V-"
                + UUID.randomUUID() + "\",\"noInvoiceReason\":\"Facture à venir\"}";
    }

    private String ask(String session, UUID who, double amount) { return text(ok(post(session, "/api/cash/operations", body(who, amount))), "$.id"); }

    private HttpResponse<String> preview(String session, UUID who, double amount) { return get(session, "/api/cash/operations/check?kind=OUT&amount=" + amount + "&date=" + today
            + "&fromPotId=" + bank + "&projectId=" + site + (who == null ? "" : "&partyId=" + who) + "&paymentMode=VIREMENT"); }

    /** A new supplier each time, so that no other payment is added. */
    private List<String> roles(double amount) { return rolesOf(ask(chef, party("SUPPLIER", "F-" + UUID.randomUUID()), amount)); }

    private List<String> rolesOf(String payment) {
        return jdbc.queryForList("select s.assignee_role from process_instance i join process_version_step s on s.version_id = i.version_id where i.subject_id = ?::uuid order by s.step_order",
                String.class, payment);
    }

    private List<String> steps(String payment) {
        return jdbc.queryForList("select s.step_key || ' ' || s.status from process_instance i join process_step_instance s on s.instance_id = i.id where i.subject_id = ?::uuid order by s.step_order",
                String.class, payment);
    }

    private String status(String payment) { return jdbc.queryForObject("select status from cash_movement where id = ?::uuid", String.class, payment); }

    private String step(String payment) {
        Map<String, Object> s = jdbc.queryForMap("select s.id, s.instance_id from process_instance i join process_step_instance s on s.instance_id = i.id where i.subject_id = ?::uuid and s.status = 'PENDING'", payment);
        return "/api/processes/" + s.get("instance_id") + "/steps/" + s.get("id");
    }

    private HttpResponse<String> complete(String session, String payment) { return post(session, step(payment) + "/complete", "{}"); }

    private void next(String session, String payment) { ok(complete(session, payment)); }
}
