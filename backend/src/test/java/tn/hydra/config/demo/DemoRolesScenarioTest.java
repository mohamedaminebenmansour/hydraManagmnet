package tn.hydra.config.demo;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T205: each person of the demo holds exactly the role of their name, with its rights and nothing more. Rolled back. */
@SpringBootTest(properties = {
        "HYDRA_DEMO_PASSWORD=TestDemo2026x",
        "DB_URL=jdbc:postgresql://127.0.0.1:5432/hydra_test",
        "DB_USER=postgres",
        "DB_PASSWORD=hydra"
})
@ActiveProfiles("demo")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DemoRolesScenarioTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private DemoScenarioRunner runner;
    @Autowired private DemoRolesScenario roles;

    @Test
    @Transactional
    void onePersonForEachRole_andTwiceNothingTwice() {
        UUID org = DemoScenarioRunner.DEMO_ORG_ID;
        UUID project = jdbc.queryForObject("select id from project where org_id = ? and code = 'DEMO-01'", UUID.class, org);
        var ctx = new DemoScenario.DemoContext(org, project, LocalDate.now(), runner::authFor, runner::userIdByEmail);
        roles.seed(ctx);
        roles.seed(ctx);
        for (var p : DemoRolesScenario.PEOPLE) {
            UUID id = runner.userIdByEmail(p.email());
            assertThat(jdbc.queryForList("select r.code from user_role u join role r on r.id = u.role_id where u.user_id = ?", String.class, id)).containsExactly(p.role());
            assertThat(jdbc.queryForObject("select is_owner or must_change_password from app_user where id = ?", Boolean.class, id)).isFalse();
            assertThat(jdbc.queryForObject("select count(*) from project_member where user_id = ?", Integer.class, id)).isEqualTo(1);
        }
        assertThat(runner.authFor("magasin.demo@demo.hydra.tn").getAuthorities()).extracting(a -> a.getAuthority()).contains("PERM_STOCK_ADMIN").noneMatch(a -> a.startsWith("PERM_CASH"));
    }
}
