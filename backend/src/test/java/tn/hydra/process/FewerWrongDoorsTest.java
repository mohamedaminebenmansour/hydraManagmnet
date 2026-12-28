package tn.hydra.process;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import tn.hydra.support.WebCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T337: a request about nothing is closed with a reason; two types of signalement leave the choice, and stay readable. Invented data only. */
class FewerWrongDoorsTest extends WebCompany {

    @Test
    void aRequestAboutNothing_isClosedWithAReason_theOthersStay() {
        UUID nothing = request("RECEPTION", UUID.randomUUID()), ticket = ticket(), real = request("OTHER", ticket), over = request("CONTRACT", UUID.randomUUID());
        jdbc.update("update process_instance set status = 'COMPLETED' where id = ?", over);
        closeEmptyOnes();
        assertThat(status(nothing)).isEqualTo("CANCELLED");
        assertThat(status(real)).as("a paper exists").isEqualTo("RUNNING");
        assertThat(status(over)).as("already finished").isEqualTo("COMPLETED");
        assertThat(jdbc.queryForObject("select status || ' ' || comment from process_step_instance where instance_id = ?", String.class, nothing))
                .startsWith("SKIPPED").contains("Demande vide");
        closeEmptyOnes();
        assertThat(jdbc.queryForObject("select count(*) from event_log where org_id = ? and entity_id = ? and action = 'PROCESS_CANCELLED'", Integer.class, org, nothing))
                .as("written once").isEqualTo(1);
        assertThat(ok(get(gerant, "/api/processes/" + nothing + "/timeline"))).contains("CANCELLED");
    }

    @Test
    void twoTypesLeaveTheChoice_theOldOnesStayReadable() {
        String catalog = ok(get(gerant, "/api/tickets/catalog"));
        assertThat(JsonPath.<List<String>>read(catalog, "$[?(@.offered == true)].code")).containsExactly("PROBLEME", "RESERVE", "TACHE");
        assertThat(JsonPath.<List<String>>read(catalog, "$[*].code")).contains("DEMANDE", "VISA_DOCUMENT");
        UUID old = ticket();
        assertThat(JsonPath.<String>read(ok(get(gerant, "/api/tickets/" + old)), "$.type")).isEqualTo("DEMANDE");
        ok(post(gerant, "/api/tickets", "{\"title\":\"Une demande par une ancienne application\",\"projectId\":\"" + site + "\",\"type\":\"DEMANDE\",\"category\":\"AUTRE\"}"));
    }

    private void closeEmptyOnes() {
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V198__close_empty_requests.sql")).execute(jdbc.getDataSource());
    }

    private String status(UUID request) { return jdbc.queryForObject("select status from process_instance where id = ?", String.class, request); }

    private UUID ticket() {
        return id("insert into ticket (org_id, title, project_id, created_by, status, type, category) values (?, 'Plan de recolement', ?, ?, 'OPEN', 'DEMANDE', 'AUTRE') returning id", org, site, gerantId);
    }

    private UUID request(String kind, UUID subject) {
        UUID circuit = id("insert into process_template (key, name, org_id) values (?, 'Un circuit', ?) returning id", "C-" + UUID.randomUUID(), org);
        jdbc.update("insert into process_template_step (template_id, step_order, step_key, name, assignee_role) values (?, 1, 'VISA', 'Visa', 'OWNER')", circuit);
        UUID request = id("insert into process_instance (org_id, project_id, template_id, status, subject_type, subject_id, created_by) values (?, ?, ?, 'RUNNING', ?, ?, ?) returning id",
                org, site, circuit, kind, subject, gerantId);
        jdbc.update("insert into process_step_instance (instance_id, step_order, step_key, name, assignee_role, assignee_user_id, status) values (?, 1, 'VISA', 'Visa', 'OWNER', ?, 'PENDING')", request, gerantId);
        return request;
    }
}
