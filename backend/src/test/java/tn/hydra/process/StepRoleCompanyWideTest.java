package tn.hydra.process;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.annotation.Rollback;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.BusinessRuleException;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V74: a step of a role that covers the whole company (FINANCE, F5) reaches its holders without adding them to each
 * chantier. A role « assigned chantiers » still needs the membership, and another company never matches.
 */
@SpringBootTest
@Transactional
@Rollback
class StepRoleCompanyWideTest {

    @Autowired private ProcessService processes;
    @Autowired private JdbcTemplate jdbc;

    private final UUID org = UUID.randomUUID();
    private final UUID project = UUID.randomUUID();
    private UUID owner;

    @BeforeEach
    void world() {
        jdbc.update("insert into organization (id, name) values (?, ?)", org, "SOC-A " + org);
        owner = user(org, true, null);
        jdbc.update("insert into project (id, org_id, name, status, created_by) values (?, ?, 'PRJ-B', 'ACTIF', ?)", project, org, owner);
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void companyWideRoleActsWithoutMembership() {
        UUID treasurer = user(org, false, "FINANCE");
        ProcessService.StartProcessResponse started = start("FINANCE");

        assertThat(started.warnings()).noneMatch(w -> w.contains("Aucun utilisateur"));
        assertThat(processes.listMyTasks(as(treasurer))).extracting(ProcessService.MyTaskSummary::instanceId).containsExactly(started.id());
        UUID step = step(started.id());
        processes.completeStep(as(treasurer), started.id(), step, new ProcessService.CompleteStepRequest("ok", null));
        assertThat(jdbc.queryForObject("select status from process_step_instance where id = ?", String.class, step)).isEqualTo("DONE");
    }

    @Test
    void assignedRoleStillNeedsTheChantier() {
        UUID chef = user(org, false, "CHEF_PROJET");
        ProcessService.StartProcessResponse started = start("CHEF_PROJET");

        assertThat(started.warnings()).anyMatch(w -> w.contains("Aucun utilisateur"));
        assertThat(processes.listMyTasks(as(chef))).isEmpty();
        assertThatThrownBy(() -> processes.completeStep(as(chef), started.id(), step(started.id()),
                new ProcessService.CompleteStepRequest("ok", null))).isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void anotherCompanyNeverMatches() {
        UUID other = UUID.randomUUID();
        jdbc.update("insert into organization (id, name) values (?, ?)", other, "SOC-B " + other);
        assertThat(holds(user(other, false, "FINANCE"), "FINANCE")).isFalse();
        assertThat(holds(user(org, false, "FINANCE"), "FINANCE")).isTrue();
    }

    private boolean holds(UUID user, String role) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select hydra_holds_role(?, ?, ?)", Boolean.class, project, user, role));
    }

    private UUID user(UUID company, boolean isOwner, String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into app_user (id, org_id, email, password_hash, full_name, is_owner, is_active) values (?, ?, ?, 'x', 'MO-A', ?, true)",
                id, company, id + "@hydra.test", isOwner);
        if (role != null) {
            jdbc.update("insert into user_role (user_id, role_id) select ?, id from role where org_id is null and code = ?", id, role);
        }
        return id;
    }

    private ProcessService.StartProcessResponse start(String role) {
        UUID template = UUID.randomUUID();
        jdbc.update("insert into process_template (id, key, name, org_id, subject_type, conditions, priority, active) values (?, ?, 'Visa', ?, 'CASH_PAYMENT', '{}', 100, true)",
                template, "WIDE_" + template, org);
        jdbc.update("insert into process_template_step (template_id, step_order, step_key, name, assignee_role, requires_attachment) values (?, 1, 'REVIEW', 'Revue', ?, false)",
                template, role);
        return processes.startByTemplateId(as(owner), project, template, "WIDE_TEST", UUID.randomUUID());
    }

    private UUID step(UUID instance) {
        return jdbc.queryForObject("select id from process_step_instance where instance_id = ? and status = 'PENDING'", UUID.class, instance);
    }

    private Authentication as(UUID user) {
        Authentication auth = new UsernamePasswordAuthenticationToken(user + "@hydra.test", null, List.of());
        SecurityContextHolder.getContext().setAuthentication(auth);
        return auth;
    }
}
