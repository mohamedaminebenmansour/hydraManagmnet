package tn.hydra.process;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T336: when somebody leaves, their open tickets and the approvals that wait for them are counted, and the gérant gives them. Invented data only. */
class WorkLeftTest extends WebCompany {

    private UUID leaver;
    private UUID colleague;
    private String finance;
    private String work;

    @BeforeEach
    void somebodyWithWork() {
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A')", org);
        ok(put(gerant, "/api/cash/pay-circuit", "{\"model\":\"STRICTE\",\"financeUpTo\":null,\"ownerAbove\":null}"));
        leaver = on("CHEF_PROJET");
        finance = signIn(on("FINANCE"));
        payment();
        payment();
        ticket("OPEN");
        ticket("CLOSED");
        colleague = on("CHEF_PROJET");
        work = "/api/work-left/" + leaver;
    }

    @Test
    void theWindowCounts_andTheGerantGivesAll_toSomebodyOfTheSameRole() {
        UUID worker = on("CHEF_CHANTIER");
        String left = ok(get(gerant, work));
        assertThat(JsonPath.<Integer>read(left, "$.tickets")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(left, "$.steps")).isEqualTo(2);
        assertThat(takes(left, colleague)).isEqualTo(3);
        assertThat(takes(left, worker)).as("the ticket only: the approvals ask for a chef de projet").isEqualTo(1);
        assertThat(takes(left, gerantId)).isEqualTo(3);
        assertThat(JsonPath.<List<Object>>read(left, "$.people[?(@.id == '" + leaver + "')]")).isEmpty();

        String after = ok(post(gerant, work + "/give", "{\"toUserId\":\"" + worker + "\"}"));
        assertThat(JsonPath.<Integer>read(after, "$.tickets")).isZero();
        assertThat(JsonPath.<Integer>read(after, "$.steps")).isEqualTo(2);
        after = ok(post(gerant, work + "/give", "{\"toUserId\":\"" + colleague + "\"}"));
        assertThat(JsonPath.<Integer>read(after, "$.steps")).isZero();
        assertThat(jdbc.queryForObject("select count(*) from process_step_instance where status = 'PENDING' and assignee_user_id = ?", Integer.class, colleague)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from event_log where org_id = ? and action = 'PROCESS_STEP_REASSIGNED'", Integer.class, org)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from ticket where assigned_to = ? and status = 'CLOSED'", Integer.class, leaver)).as("what is over keeps its history").isEqualTo(1);
    }

    /** Nobody approves their own request: it does not go to them. */
    @Test
    void anApproval_isNotGivenToWhoAskedForIt() {
        UUID asker = on("CHEF_PROJET");
        jdbc.update("update process_instance set created_by = ? where org_id = ?", asker, org);
        jdbc.update("update process_step_instance s set step_key = 'VISA' from process_instance i where i.id = s.instance_id and i.org_id = ? and s.status = 'PENDING'", org);
        assertThat(takes(ok(get(gerant, work)), asker)).isEqualTo(1);
    }

    @Test
    void rights() {
        for (String who : new String[] {finance, signIn(colleague)}) {
            assertThat(get(who, work).statusCode()).isEqualTo(403);
            assertThat(post(who, work + "/give", "{\"toUserId\":\"" + colleague + "\"}").statusCode()).isEqualTo(403);
        }
        String other = stranger();
        assertThat(get(other, work).statusCode()).isEqualTo(404);
        assertThat(post(other, work + "/give", "{\"toUserId\":\"" + colleague + "\"}").statusCode()).isEqualTo(404);
        refused(post(gerant, work + "/give", "{\"toUserId\":\"" + leaver + "\"}"), 409, "NOT_FOR_THIS_PERSON");
    }

    private static int takes(String left, UUID who) { return JsonPath.<List<Integer>>read(left, "$.people[?(@.id == '" + who + "')].takes").getFirst(); }

    private void ticket(String status) {
        jdbc.update("insert into ticket (org_id, title, project_id, created_by, assigned_to, status, type, category) values (?, 'Fuite', ?, ?, ?, ?, 'PROBLEME', 'AUTRE')", org, site, gerantId, leaver, status);
    }

    private void payment() {
        ok(post(finance, "/api/cash/operations", ("{\"key\":\"%s\",\"kind\":\"OUT\",\"send\":true,\"amount\":500,\"date\":\"%s\",\"fromPotId\":\"%s\",\"projectId\":\"%s\",\"partyId\":\"%s\","
                + "\"label\":\"Tuyaux\",\"paymentMode\":\"VIREMENT\",\"paymentRef\":\"V-%s\",\"noInvoiceReason\":\"Facture à venir\"}")
                .formatted(UUID.randomUUID(), today, bank, site, party("SUPPLIER", "ST-" + UUID.randomUUID()), UUID.randomUUID())));
    }

    private UUID on(String role) {
        UUID who = user(role, false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, who);
        return who;
    }
}
