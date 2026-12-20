package tn.hydra.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import tn.hydra.cash.CashController;
import tn.hydra.cash.CashService;
import tn.hydra.cash.PartyController;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.process.ProcessController;
import tn.hydra.project.ProjectController;
import tn.hydra.project.ProjectService;
import tn.hydra.tenant.TenantContext;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * F5 (SEC-02 / SEC-03, D133): table role × action → expected answer, through the real controllers
 * (so {@code @PreAuthorize} runs) with the authorities the real login builds. One company, chantiers A and B.
 * A role « Toute la société » (ALL) sees every chantier; a role « Chantiers affectés » (ASSIGNED) only its own.
 * Runs as hydra_app like ChangeHistoryTest (CI only, skipped elsewhere).
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + RoleMatrixTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class RoleMatrixTest {

    static final String URL = "jdbc:postgresql://127.0.0.1:5432/hydra_test";
    static final String APP_USER = "hydra_app";

    @Autowired @Qualifier("system") private JdbcTemplate owner;   // table owner, for the set-up
    @Autowired private HydraUserDetailsService logins;
    @Autowired private ProjectController projects;
    @Autowired private CashController cash;
    @Autowired private PartyController parties;
    @Autowired private ProcessController processes;

    @BeforeAll
    static void appRoleCanLogIn() {
        String password = System.getenv("HYDRA_APP_TEST_PASSWORD");
        assumeTrue(password != null && !password.isBlank() && System.getenv("DB_PASSWORD") != null,
                "HYDRA_APP_TEST_PASSWORD / DB_PASSWORD not set (CI only): skipped");
        boolean ok;
        try (Connection c = DriverManager.getConnection(URL, APP_USER, password)) {
            ok = c.isValid(2);
        } catch (SQLException e) {
            ok = false;
        }
        assumeTrue(ok, "hydra_app cannot log in on this database (created by CI only): skipped");
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private UUID org;
    private UUID projectA;
    private UUID projectB;
    private UUID potB;

    private record Person(UUID id, String email) {}

    private Person person(String role, boolean isOwner, UUID memberOf) {
        String email = "f5." + role.toLowerCase() + "." + UUID.randomUUID() + "@hydra.test";
        UUID id = owner.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active)
                values (?, ?, 'x', ?, ?, true) returning id
                """, UUID.class, org, email, "Personne " + role, isOwner);
        if (role != null && !isOwner) {
            owner.update("""
                    insert into user_role (user_id, role_id)
                    select ?, r.id from role r where r.org_id is null and r.code = ?
                    """, id, role);
        }
        if (memberOf != null) {
            owner.update("insert into project_member (project_id, user_id, project_role) values (?, ?, 'VIEWER')",
                    memberOf, id);
        }
        return new Person(id, email);
    }

    private void company() {
        org = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "F5 SOC-A " + UUID.randomUUID());
        UUID creator = owner.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active)
                values (?, ?, 'x', 'Créateur', false, true) returning id
                """, UUID.class, org, "f5.creator." + UUID.randomUUID() + "@hydra.test");
        projectA = owner.queryForObject("insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                UUID.class, org, "PRJ-A " + UUID.randomUUID(), creator);
        projectB = owner.queryForObject("insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                UUID.class, org, "PRJ-B " + UUID.randomUUID(), creator);
        owner.update("""
                insert into cash_pot (org_id, type, project_id, name) values (?, 'PROJECT', ?, 'Caisse PRJ-B')
                on conflict do nothing
                """, org, projectB);
        potB = owner.queryForObject(
                "select id from cash_pot where org_id = ? and project_id = ? and type = 'PROJECT' and active",
                UUID.class, org, projectB);
    }

    /** Runs a call as this person, with the authorities the real login gives: "OK", "403" or "404". */
    private String as(Person p, Supplier<Object> call) {
        UserDetails login = logins.loadUserByUsername(p.email());
        Authentication auth = new UsernamePasswordAuthenticationToken(p.email(), null, login.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
        try {
            Object result = TenantContext.callAs(org, p.id(), call);
            if (result instanceof ResponseEntity<?> r && r.getStatusCode().value() == 404) return "404";
            return "OK";
        } catch (AccessDeniedException e) {
            return "403";
        } catch (ResourceNotFoundException e) {
            return "404";
        } catch (BusinessRuleException e) {
            return switch (e.getCode()) {
                case "PROJECT_NOT_FOUND" -> "404";
                case "OWNER_ONLY", "FORBIDDEN" -> "403";
                default -> "ERR " + e.getCode();
            };
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private Authentication current() {
        return SecurityContextHolder.getContext().getAuthentication();
    }

    private Map<String, String> row(Person p) {
        Map<String, String> r = new LinkedHashMap<>();
        r.put("voir chantier A", as(p, () -> projects.get(projectA, current())));
        r.put("voir chantier B", as(p, () -> projects.get(projectB, current())));
        r.put("B dans la liste des chantiers", as(p, () -> {
            List<ProjectService.ProjectResponse> list = projects.list(current());
            return list.stream().anyMatch(x -> x.id().equals(projectB)) ? "OK" : forbidden();
        }));
        r.put("caisse de B dans la liste", as(p, () -> {
            List<CashService.PotResponse> pots = cash.listPots(current()).getBody();
            return pots != null && pots.stream().anyMatch(x -> x.id().equals(potB)) ? "OK" : forbidden();
        }));
        r.put("doublons de tiers", as(p, () -> parties.duplicateReport(current())));
        r.put("circuits (admin)", as(p, () -> processes.listAllTemplates()));
        return r;
    }

    private static Object forbidden() {
        throw new ResourceNotFoundException("NOT_LISTED", "absent de la liste");
    }

    private static Map<String, String> expected(String... pairs) {
        String[] keys = {"voir chantier A", "voir chantier B", "B dans la liste des chantiers",
                "caisse de B dans la liste", "doublons de tiers", "circuits (admin)"};
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < keys.length; i++) m.put(keys[i], pairs[i]);
        return m;
    }

    @Test
    void eachRole_getsTheExpectedAnswer_onChantiersAandB() {
        company();
        Person gerant = person("OWNER", true, null);
        Person direction = person("DIRECTION", false, null);         // ALL since V63
        Person finance = person("FINANCE", false, null);             // ALL
        Person chefChantierA = person("CHEF_CHANTIER", false, projectA); // ASSIGNED, member of A only
        Person conducteurA = person("CONDUCTEUR", false, projectA);  // ASSIGNED, member of A only
        Person comptable = person("COMPTABLE_EXT", false, null);     // ALL, read only

        // 403 = no permission for the tool; 404 = the tool is allowed but not on this chantier.
        // Columns: voir A, voir B, B listé, caisse B listée, doublons de tiers, circuits admin
        assertThat(row(gerant)).isEqualTo(expected("OK", "OK", "OK", "OK", "OK", "OK"));
        assertThat(row(direction)).isEqualTo(expected("OK", "OK", "OK", "OK", "403", "403")); // CASH_READ since V78 (D151)
        assertThat(row(finance)).isEqualTo(expected("OK", "OK", "OK", "OK", "403", "403"));
        assertThat(row(chefChantierA)).isEqualTo(expected("OK", "404", "404", "403", "403", "403"));
        assertThat(row(conducteurA)).isEqualTo(expected("OK", "404", "404", "404", "403", "403"));
        assertThat(row(comptable)).isEqualTo(expected("OK", "OK", "OK", "OK", "403", "403"));
    }

    @Test
    void theScopeRule_isOneSqlFunction() {
        company();
        Person chefChantierA = person("CHEF_CHANTIER", false, projectA);
        Person finance = person("FINANCE", false, null);
        Boolean chefSeesB = TenantContext.callAs(org, chefChantierA.id(), () -> owner.queryForObject(
                "select hydra_sees_project(?, ?, 'PROJECT_READ')", Boolean.class, projectB, chefChantierA.id()));
        Boolean financeSeesBCash = TenantContext.callAs(org, finance.id(), () -> owner.queryForObject(
                "select hydra_sees_project(?, ?, 'CASH_READ')", Boolean.class, projectB, finance.id()));
        Boolean financeSeesBTickets = TenantContext.callAs(org, finance.id(), () -> owner.queryForObject(
                "select hydra_sees_project(?, ?, 'ROLE_MANAGE')", Boolean.class, projectB, finance.id()));
        assertThat(chefSeesB).isFalse();
        assertThat(financeSeesBCash).isTrue();
        assertThat(financeSeesBTickets).as("ALL gives only the permissions the role holds").isFalse();
    }
}
