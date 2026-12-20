package tn.hydra.process;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.annotation.Rollback;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T34: « Processus » for someone who may not manage models. The list holds the active models of my company
 * and the shared ones, with their steps in order; never an inactive model, never another company's.
 */
@SpringBootTest
@Transactional
@Rollback
class ProcessTemplateReaderTest {

    @Autowired private ProcessTemplateReader reader;
    @Autowired private JdbcTemplate jdbc;

    private UUID orgId;
    private Authentication me;

    @BeforeEach
    void world() {
        orgId = org("SOC-A");
        UUID userId = UUID.randomUUID();
        String email = "reader." + userId + "@hydra.test";
        jdbc.update("""
                insert into app_user (id, org_id, email, password_hash, full_name, is_owner, is_active)
                values (?, ?, ?, 'hash', 'ST-1', false, true)
                """, userId, orgId, email);
        me = new UsernamePasswordAuthenticationToken(email, null, List.of());
    }

    private UUID org(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into organization (id, name) values (?, ?)", id, name + " " + id);
        return id;
    }

    private UUID model(UUID org, String key, boolean active) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into process_template (id, key, name, org_id, subject_type, conditions, priority, active)
                values (?, ?, ?, ?, 'CASH_PAYMENT', '{}', 100, ?)
                """, id, key + "_" + id, key, org, active);
        return id;
    }

    private void step(UUID model, int order, String name, String role) {
        jdbc.update("""
                insert into process_template_step (template_id, step_order, step_key, name, assignee_role, requires_attachment)
                values (?, ?, ?, ?, ?, false)
                """, model, order, "S" + order, name, role);
    }

    private List<ProcessService.AdminTemplateOption> mine() {
        return reader.active(me).stream().filter(t -> t.key().startsWith("T34_")).toList();
    }

    @Test
    void activeModelsOfMyCompanyWithTheirStepsInOrder() {
        UUID pay = model(orgId, "T34_PAY", true);
        step(pay, 2, "Payer", "FINANCE");
        step(pay, 1, "Vérifier", "CHEF_PROJET");

        List<ProcessService.AdminTemplateOption> list = mine();

        assertThat(list).singleElement().satisfies(t -> {
            assertThat(t.id()).isEqualTo(pay);
            assertThat(t.active()).isTrue();
            assertThat(t.steps()).extracting(ProcessService.TemplateStepView::name).containsExactly("Vérifier", "Payer");
        });
    }

    @Test
    void neverAnInactiveModelNorAnotherCompanys() {
        model(orgId, "T34_OFF", false);
        model(org("SOC-B"), "T34_OTHER", true);

        assertThat(mine()).isEmpty();
    }

    @Test
    void sharedModelsAreListedForEveryCompany() {
        UUID shared = model(null, "T34_SHARED", true);

        assertThat(mine()).extracting(ProcessService.AdminTemplateOption::id).containsExactly(shared);
    }

    @Test
    void theAddressIsOpenToWhoeverIsSignedInNotOnlyToAdmins() throws NoSuchMethodException {
        PreAuthorize rule = ProcessController.class.getMethod("activeTemplates").getAnnotation(PreAuthorize.class);

        assertThat(rule.value()).isEqualTo("isAuthenticated()");
    }
}
