package tn.hydra.process;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** D351: HYDRA alone chooses the circuit of a payment, an order or a request of the chantier. No address, no phone and no person starts one by its name. */
class CircuitChosenByHydraTest extends WebCompany {

    @BeforeEach
    void profile() {
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A')", org);
    }

    @Test
    void noAddressStartsTheCircuitOfAPayment_anOrderOrASiteRequest() {
        ok(put(gerant, "/api/cash/pay-circuit", "{\"model\":\"EQUILIBREE\"}"));
        UUID draft = draft();
        String finance = member("FINANCE", site), chef = member("CHEF_PROJET", site);
        for (String type : List.of("CASH_MOVEMENT", "cash_movement", " CASH_MOVEMENT ", "CASH_PAYMENT", "PURCHASE_ORDER", "SITE_REQUEST", "AUTRE")) {
            for (String who : List.of(finance, chef, gerant)) refused(start(who, "PAY_SMALL", type, draft), 409, "CIRCUIT_CHOSEN_BY_HYDRA");
        }
        assertThat(jdbc.queryForObject("select count(*) from process_instance where org_id = ?", Integer.class, org)).isZero();
        assertThat(jdbc.queryForObject("select status from cash_movement where id = ?", String.class, draft)).isEqualTo("DRAFT");
    }

    @Test
    void aTicket_mustBeATicketOfThisChantier() {
        UUID circuit = id("insert into process_template (key, name, org_id, subject_type) values ('VISA_T', 'Visa', ?, 'TICKET') returning id", org);
        jdbc.update("insert into process_template_step (template_id, step_order, step_key, name, assignee_role) values (?, 1, 'VISA', 'Visa', 'OWNER')", circuit);
        id("insert into process_template (key, name, org_id, subject_type) values ('VISA_P', 'Visa', ?, 'CASH_PAYMENT') returning id", org);
        UUID elsewhere = ticket(otherSite), here = ticket(site);
        assertThat(start(gerant, "VISA_T", "TICKET", draft()).statusCode()).isEqualTo(404);
        assertThat(start(gerant, "VISA_T", "TICKET", elsewhere).statusCode()).isEqualTo(404);
        refused(start(gerant, "VISA_P", "TICKET", here), 409, "CIRCUIT_CHOSEN_BY_HYDRA");
        assertThat(start(stranger(), "VISA_T", "TICKET", here).statusCode()).isBetween(400, 499);
        ok(start(gerant, "VISA_T", "TICKET", here));
    }

    /** A payment sent in the normal way: the same rule for the small, the middle and the large one, in every circuit. */
    @Test
    void thePayment_takesItsCircuitFromItsAmount() {
        String finance = member("FINANCE", site);
        member("CHEF_PROJET", site);
        ok(put(gerant, "/api/cash/pay-circuit", "{\"model\":\"SOUPLE\"}"));
        assertThat(rolesOf(finance, 800)).containsExactly("FINANCE");
        assertThat(rolesOf(finance, 9000)).containsExactly("FINANCE", "OWNER", "FINANCE");
        ok(put(gerant, "/api/cash/pay-circuit", "{\"model\":\"EQUILIBREE\"}"));
        assertThat(rolesOf(finance, 4000)).containsExactly("CHEF_PROJET", "FINANCE");
        ok(put(gerant, "/api/cash/pay-circuit", "{\"model\":\"STRICTE\"}"));
        assertThat(rolesOf(finance, 4000)).containsExactly("CHEF_PROJET", "FINANCE", "OWNER", "FINANCE");
    }

    @Test
    void thePhone_opensNoneOfTheseAddresses() {
        UUID who = user("FINANCE", false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, who);
        String phone = phoneOf(who);
        UUID draft = draft();
        for (String path : List.of("/api/processes/start", "/api/cash/movements", "/api/cash/movements/" + draft + "/post", "/api/cash/movements/submit-payment", "/api/cash/operations"))
            assertThat(app(phone, "POST", path, "{\"templateKey\":\"PAY_SMALL\",\"projectId\":\"" + site + "\",\"subjectType\":\"CASH_MOVEMENT\",\"subjectId\":\"" + draft + "\"}").statusCode()).as(path).isIn(401, 403);
        assertThat(app(phone, "PUT", "/api/projects/" + site + "/process-role-assignees", "{\"items\":[]}").statusCode()).isIn(401, 403);
    }

    private java.net.http.HttpResponse<String> start(String who, String key, String type, UUID subject) {
        return post(who, "/api/processes/start", "{\"templateKey\":\"" + key + "\",\"projectId\":\"" + site + "\",\"subjectType\":\"" + type + "\",\"subjectId\":\"" + subject + "\"}");
    }

    private UUID draft() {
        return id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, status, created_by) values (?, 'OUT', 60000, 'TND', current_date, ?, ?, 'DRAFT', ?) returning id",
                org, bank, site, gerantId);
    }

    private UUID ticket(UUID project) {
        return id("insert into ticket (org_id, project_id, type, status, title, created_by) values (?, ?, 'VISA_DOCUMENT', 'IN_REVIEW', 'T-1', ?) returning id", org, project, gerantId);
    }

    private List<String> rolesOf(String who, double amount) {
        String p = text(ok(post(who, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":" + amount + ",\"date\":\"" + today + "\",\"fromPotId\":\"" + bank
                + "\",\"projectId\":\"" + site + "\",\"partyId\":\"" + party("SUPPLIER", "F-" + UUID.randomUUID()) + "\",\"label\":\"Tuyaux\",\"paymentMode\":\"VIREMENT\",\"paymentRef\":\"V-" + UUID.randomUUID()
                + "\",\"noInvoiceReason\":\"Facture à venir\"}")), "$.id");
        return jdbc.queryForList("select s.assignee_role from process_instance i join process_version_step s on s.version_id = i.version_id where i.subject_id = ?::uuid order by s.step_order", String.class, p);
    }
}
