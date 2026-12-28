package tn.hydra.process;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T334: a new step never waits for a person who left the company. Payments, through the real server. Invented data only. */
class NobodyWhoLeftTest extends WebCompany {

    private UUID chef;
    private String finance;

    @BeforeEach
    void people() {
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A')", org);
        chef = on("CHEF_PROJET");
        finance = signIn(user("FINANCE", false));
    }

    @Test
    void thePayment_goesToTheColleagueWhoIsThere_notToTheClosedAccount() {
        UUID colleague = on("CHEF_PROJET");
        choose("STRICTE");
        for (UUID gone : List.of(chef, colleague)) {
            UUID here = gone.equals(chef) ? colleague : chef;
            jdbc.update("update app_user set is_active = (id = ?) where id in (?, ?)", here, chef, colleague);
            assertThat(steps(ask(500))).containsExactly("SERVICE PENDING " + here);
        }
    }

    @Test
    void somebodyAbsent_comesAfterSomebodyWhoIsThere_butIsNotForgotten() {
        UUID colleague = on("CHEF_PROJET");
        choose("STRICTE");
        for (UUID away : List.of(chef, colleague)) {
            UUID here = away.equals(chef) ? colleague : chef;
            jdbc.update("update app_user set absent_until = case when id = ? then current_date + 5 end where id in (?, ?)", away, chef, colleague);
            assertThat(steps(ask(500))).containsExactly("SERVICE PENDING " + here);
        }
        jdbc.update("update app_user set absent_until = current_date + 5 where id in (?, ?)", chef, colleague);
        assertThat(steps(ask(500))).singleElement().asString().startsWith("SERVICE PENDING ").doesNotEndWith("null");
    }

    @Test
    void nobodyIsLeft_aVisaComesLater_theStepIsPassed_andSaysWhy() {
        choose("STRICTE");
        ok(post(gerant, "/api/users/" + chef + "/deactivate", "{}"));
        String p = ask(5000);
        assertThat(steps(p)).hasSize(2).first().isEqualTo("SERVICE SKIPPED null");
        assertThat(steps(p).get(1)).startsWith("DRAFT PENDING");
        assertThat(note(p, "SERVICE")).isEqualTo("Passé : personne n'a le rôle « Chef de projet » sur ce chantier.");
    }

    /** Without a visa after it, « le travail est fait » is the only check: the gérant has it. Money never goes out unseen. */
    @Test
    void nobodyIsLeft_andNoVisaComesLater_theGerantSaysIt() {
        choose("STRICTE");
        ok(post(gerant, "/api/users/" + chef + "/deactivate", "{}"));
        String p = ask(500);
        assertThat(steps(p)).containsExactly("SERVICE PENDING " + gerantId);
        assertThat(note(p, "SERVICE")).isEqualTo("Personne n'a le rôle « Chef de projet » sur ce chantier : le gérant décide.");
        String seen = ok(get(gerant, "/api/my-actions/decisions"));
        assertThat(JsonPath.<List<Object>>read(seen, "$.items[?(@.subjectId == '" + p + "')]")).hasSize(1);
    }

    @Test
    void whoPaysHasLeft_theGerantHasTheLastStep() {
        choose("SOUPLE");
        String chefSession = signIn(chef);
        jdbc.update("update app_user set is_active = false where org_id = ? and id not in (?, ?)", org, gerantId, chef);
        String p = askAs(chefSession, 500);
        assertThat(steps(p)).containsExactly("POST PENDING " + gerantId);
        assertThat(note(p, "POST")).contains("le gérant décide");
    }

    // ── tools ──

    private UUID on(String role) {
        UUID who = user(role, false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, who);
        return who;
    }

    private void choose(String model) { ok(put(gerant, "/api/cash/pay-circuit", "{\"model\":\"" + model + "\",\"financeUpTo\":null,\"ownerAbove\":null}")); }

    private String ask(int amount) { return askAs(finance, amount); }

    private String askAs(String who, int amount) {
        return JsonPath.read(ok(post(who, "/api/cash/operations", ("{\"key\":\"%s\",\"kind\":\"OUT\",\"send\":true,\"amount\":%d,\"date\":\"%s\",\"fromPotId\":\"%s\",\"projectId\":\"%s\",\"partyId\":\"%s\","
                + "\"label\":\"Tuyaux\",\"paymentMode\":\"VIREMENT\",\"paymentRef\":\"V-%s\",\"noInvoiceReason\":\"Facture à venir\"}")
                .formatted(UUID.randomUUID(), amount, today, bank, site, party("SUPPLIER", "ST-" + UUID.randomUUID()), UUID.randomUUID()))), "$.id");
    }

    private List<String> steps(String payment) {
        return jdbc.queryForList("select s.step_key || ' ' || s.status || ' ' || coalesce(s.assignee_user_id::text, 'null') from process_step_instance s join process_instance i on i.id = s.instance_id"
                + " where i.subject_id = ?::uuid order by s.step_order", String.class, payment);
    }

    private String note(String payment, String key) {
        return jdbc.queryForObject("select s.note from process_step_instance s join process_instance i on i.id = s.instance_id where i.subject_id = ?::uuid and s.step_key = ?",
                String.class, payment, key);
    }
}
