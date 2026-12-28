package tn.hydra.process;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import tn.hydra.support.WebCompany;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** D351: the step of the gérant goes to the gérant or to a person the gérant named; nobody names themselves, on any chantier. */
class GerantStepTest extends WebCompany {

    private UUID chefId, financeId, directionId;
    private String chef, finance, direction;

    @BeforeEach
    void people() {
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A')", org);
        chefId = on("CHEF_PROJET", "ADMIN");
        financeId = on("FINANCE", "ENGINEER");
        directionId = on("DIRECTION", "MANAGER");
        chef = signIn(chefId);
        finance = signIn(financeId);
        direction = signIn(directionId);
        ok(put(gerant, "/api/cash/pay-circuit", "{\"model\":\"STRICTE\"}"));
    }

    // ── a running step ──

    @Test
    void theStepOfTheGerant_isGivenByTheGerantOnly() {
        String p = waitsForTheGerant();
        String step = step(p);
        for (UUID who : List.of(chefId, directionId, gerantId)) refused(post(chef, step + "/reassign", to(who)), 409, "GERANT_ONLY");
        refused(post(chef, step + "/complete", "{}"), 409, "NOT_ALLOWED");
        ok(post(gerant, step + "/reassign", to(directionId)));
        ok(post(direction, step + "/complete", "{}"));
        ok(post(finance, step(p) + "/complete", "{}"));
        assertThat(status(p)).isEqualTo("POSTED");
    }

    @Test
    void anotherStep_isGivenToSomebodyOfThisRole_neverToOneself() {
        String p = ask(finance, 4000);
        ok(post(chef, step(p) + "/complete", "{}"));
        String step = step(p);                                                           // « Contrôler le dossier de paiement »: FINANCE
        refused(post(chef, step + "/reassign", to(chefId)), 409, "NOT_ONESELF");
        refused(post(chef, step + "/reassign", to(directionId)), 409, "NOT_THIS_ROLE");
        UUID other = on("FINANCE", "ENGINEER");
        ok(post(chef, step + "/reassign", to(other)));
        ok(post(signIn(other), step + "/complete", "{}"));
    }

    // ── who approves on a chantier ──

    @Test
    void theRoleOfTheGerant_isNamedByTheGerantOnly_personAndReplacement() {
        UUID admin = settings("ADMIN");
        String s = signIn(admin);
        refused(put(s, named(), names("OWNER", directionId, null)), 409, "GERANT_ONLY");
        refused(put(s, named(), names("owner", gerantId, directionId)), 409, "GERANT_ONLY");
        refused(put(s, named(), names("FINANCE", admin, null)), 409, "NOT_ONESELF");
        refused(put(s, named(), names("FINANCE", financeId, admin)), 409, "NOT_ONESELF");
        ok(put(gerant, named(), names("OWNER", gerantId, directionId)));
        refused(delete(s, named() + "/OWNER"), 409, "GERANT_ONLY");
        ok(put(s, named(), names("FINANCE", financeId, null)));
        assertThat(jdbc.queryForObject("select substitute_user_id from project_role_assignee where project_id = ? and role_code = 'OWNER'", UUID.class, site)).isEqualTo(directionId);
    }

    @Test
    void theGerantIsAway_theReplacementHeNamedAnswers() {
        ok(put(gerant, named(), names("OWNER", gerantId, directionId)));
        String before = waitsForTheGerant();
        refused(post(direction, step(before) + "/complete", "{}"), 409, "NOT_ALLOWED");   // he is there: it is his
        ok(put(gerant, "/api/users/" + gerantId + "/absence", "{\"absentUntil\":\"" + today.plusDays(3) + "\"}"));
        ok(post(direction, step(before) + "/complete", "{}"));
        String during = waitsForTheGerant();
        ok(post(direction, step(during) + "/complete", "{}"));
        ok(post(finance, step(during) + "/complete", "{}"));
        assertThat(status(during)).isEqualTo("POSTED");
        refused(put(finance, "/api/users/" + gerantId + "/absence", "{\"absentUntil\":\"" + today.plusDays(9) + "\"}"), 409, "NOT_ALLOWED");
    }

    // ── on any chantier ──

    @Test
    void nobodyEntersAChantierAlone_norRaisesTheirOwnRole() {
        String there = "/api/projects/" + otherSite + "/members", here = "/api/projects/" + site + "/members/";
        UUID office = user("BUREAU", false);                                              // sees every chantier, member of none
        refused(post(signIn(office), there, "{\"userId\":\"" + office + "\",\"projectRole\":\"ADMIN\"}"), 409, "NOT_ONESELF");
        ok(post(signIn(office), there, "{\"userId\":\"" + financeId + "\",\"projectRole\":\"ENGINEER\"}"));
        assertThat(post(chef, there, "{\"userId\":\"" + chefId + "\",\"projectRole\":\"ADMIN\"}").statusCode()).isEqualTo(404);
        UUID second = on("CHEF_PROJET", "MANAGER");
        refused(put(signIn(second), here + second, "{\"projectRole\":\"ADMIN\"}"), 409, "NOT_ONESELF");
        assertThat(put(finance, here + financeId, "{\"projectRole\":\"ADMIN\"}").statusCode()).isBetween(400, 499);
        ok(put(signIn(second), here + second, "{\"projectRole\":\"ENGINEER\"}"));         // less, by oneself, stays possible
        ok(put(chef, here + second, "{\"projectRole\":\"ADMIN\"}"));                // a colleague may
        ok(post(gerant, there, "{\"userId\":\"" + chefId + "\",\"projectRole\":\"MANAGER\"}"));
    }

    @Test
    void anotherCompany_changesNothing() {
        String p = waitsForTheGerant(), stranger = stranger();
        assertThat(post(stranger, step(p) + "/reassign", to(directionId)).statusCode()).isEqualTo(404);
        assertThat(put(stranger, named(), names("OWNER", directionId, null)).statusCode()).isEqualTo(404);
        assertThat(delete(stranger, named() + "/OWNER").statusCode()).isEqualTo(404);
        assertThat(jdbc.queryForObject("select count(*) from project_role_assignee where project_id = ?", Integer.class, site)).isZero();
    }

    // ── what was already there (V196) ──

    @Test
    void anOldNameTheGerantDidNotGive_stops_andTheGerantSeesIt() {
        String p = waitsForTheGerant();
        UUID running = UUID.fromString(step(p).replaceAll(".*/", ""));
        old("OWNER", directionId, null, chefId);
        jdbc.update("update process_step_instance set assignee_user_id = ? where id = ?", directionId, running);
        migrate();

        refused(post(direction, "/api/processes/" + instance(p) + "/steps/" + running + "/complete", "{}"), 409, "NOT_ALLOWED");
        assertThat(jdbc.queryForObject("select assignee_user_id from process_step_instance where id = ?", UUID.class, running)).isEqualTo(gerantId);
        assertThat(jdbc.queryForObject("select user_id from project_role_assignee where project_id = ?", UUID.class, site)).isEqualTo(directionId);   // kept
        assertThat(jdbc.queryForObject("select assignee_user_id from process_step_instance where id = ?::uuid", UUID.class, step(waitsForTheGerant()).replaceAll(".*/", ""))).isEqualTo(gerantId);

        List<Map<String, Object>> asked = JsonPath.read(ok(get(gerant, "/api/my-actions?size=100")), "$.items[?(@.subjectType == 'ROLE_TO_NAME')]");
        assertThat(asked).hasSize(1);
        assertThat(asked.getFirst().get("subjectId")).isEqualTo(site.toString());
        assertThat(ok(get(chef, "/api/my-actions?size=100"))).doesNotContain("ROLE_TO_NAME");
        List<Object> stopped = JsonPath.read(ok(get(gerant, "/api/projects/" + site + "/process-roles-needed")), "$[?(@.roleCode == 'OWNER')].toConfirm.userId");
        assertThat(stopped).containsExactly(directionId.toString());

        ok(put(gerant, named(), names("OWNER", directionId, null)));                       // he says yes: it works again
        assertThat(ok(get(gerant, "/api/my-actions?size=100"))).doesNotContain("ROLE_TO_NAME");
        String after = waitsForTheGerant();
        ok(post(direction, step(after) + "/complete", "{}"));
    }

    @Test
    void anOldNameGivenByTheGerant_orForAColleague_stays() {
        old("OWNER", gerantId, directionId, gerantId);
        old("FINANCE", financeId, null, chefId);
        migrate();
        assertThat(jdbc.queryForObject("select count(*) from project_role_assignee where project_id = ? and stopped_at is null", Integer.class, site)).isEqualTo(2);
        old("CHEF_PROJET", chefId, null, chefId);                                          // named by oneself
        migrate();
        assertThat(jdbc.queryForList("select role_code from project_role_assignee where project_id = ? and stopped_at is not null", String.class, site)).containsExactly("CHEF_PROJET");
    }

    // ── helpers ──

    private void migrate() {
        try {
            jdbc.execute(new ClassPathResource("db/migration/V196__who_names_the_approver.sql").getContentAsString(StandardCharsets.UTF_8));
        } catch (java.io.IOException e) {
            throw new AssertionError("V196 is missing", e);
        }
    }

    private void old(String role, UUID person, UUID replacement, UUID by) {
        jdbc.update("insert into project_role_assignee (project_id, role_code, user_id, substitute_user_id) values (?, ?, ?, ?)", site, role, person, replacement);
        jdbc.update("insert into event_log (org_id, user_id, action, entity_type, entity_id, details) values (?, ?, 'PROJECT_ROLE_ASSIGNED', 'project_role_assignee', ?, ?::jsonb)",
                org, by, site, "{\"roleCode\":\"" + role + "\",\"userId\":\"" + person + "\"}");
    }

    private UUID on(String role, String projectRole) {
        UUID who = user(role, false);
        jdbc.update("insert into project_member (project_id, user_id, project_role) values (?, ?, ?)", site, who, projectRole);
        return who;
    }

    /** Somebody the gérant trusts with the settings of the circuits. */
    private UUID settings(String projectRole) {
        UUID role = id("insert into role (org_id, code, label) values (?, 'REGLAGES', 'Réglages') returning id", org);
        jdbc.update("insert into role_permission (role_id, permission_id) values (?, 'PROCESS_ADMIN'), (?, 'PROJECT_READ')", role, role);
        UUID who = on("HSE", projectRole);
        jdbc.update("insert into user_role (user_id, role_id) values (?, ?)", who, role);
        return who;
    }

    private String named() { return "/api/projects/" + site + "/process-role-assignees"; }

    private static String to(UUID who) { return "{\"userId\":\"" + who + "\"}"; }

    private static String names(String role, UUID who, UUID replacement) {
        return "{\"items\":[{\"roleCode\":\"" + role + "\",\"userId\":\"" + who + "\"" + (replacement == null ? "" : ",\"substituteUserId\":\"" + replacement + "\"") + "}]}";
    }

    /** A payment whose next step is « Approuver le paiement ». */
    private String waitsForTheGerant() {
        String p = ask(finance, 4000);
        ok(post(chef, step(p) + "/complete", "{}"));
        ok(post(finance, step(p) + "/complete", "{}"));
        return p;
    }

    private String ask(String session, double amount) {
        return text(ok(post(session, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":" + amount + ",\"date\":\"" + today + "\",\"fromPotId\":\"" + bank
                + "\",\"projectId\":\"" + site + "\",\"partyId\":\"" + party("SUPPLIER", "F-" + UUID.randomUUID()) + "\",\"label\":\"Tuyaux\",\"paymentMode\":\"VIREMENT\",\"paymentRef\":\"V-" + UUID.randomUUID()
                + "\",\"noInvoiceReason\":\"Facture à venir\"}")), "$.id");
    }

    private UUID instance(String payment) { return jdbc.queryForObject("select id from process_instance where subject_id = ?::uuid", UUID.class, payment); }

    private String step(String payment) {
        return "/api/processes/" + instance(payment) + "/steps/" + jdbc.queryForObject("select id from process_step_instance where instance_id = ? and status = 'PENDING'", UUID.class, instance(payment));
    }

    private String status(String payment) { return jdbc.queryForObject("select status from cash_movement where id = ?::uuid", String.class, payment); }
}
