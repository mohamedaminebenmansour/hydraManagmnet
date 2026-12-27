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

/** ROAD-7 (T266 to T271): what the demo adds on the line of « terrain », once only. Rolled back. */
@SpringBootTest(properties = {
        "HYDRA_DEMO_PASSWORD=TestDemo2026x",
        "DB_URL=jdbc:postgresql://127.0.0.1:5432/hydra_test",
        "DB_USER=postgres",
        "DB_PASSWORD=hydra"
})
@ActiveProfiles("demo")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DemoTerrainSuiviScenarioTest {

    private static final UUID ORG = DemoScenarioRunner.DEMO_ORG_ID;

    @Autowired private JdbcTemplate jdbc;
    @Autowired private DemoScenarioRunner runner;
    @Autowired private DemoArgentScenario money;
    @Autowired private DemoMarcheScenario market;
    @Autowired private DemoRolesScenario roles;
    @Autowired private DemoStockScenario stock;
    @Autowired private DemoTerrainScenario site;
    @Autowired private DemoTerrainSuiviScenario next;

    @Test
    @Transactional
    void theLineHasItsProblems_itsHoleAndItsDifficultPlaces_once() {
        UUID project = jdbc.queryForObject("select id from project where org_id = ? and code = 'DEMO-01'", UUID.class, ORG);
        var ctx = new DemoScenario.DemoContext(ORG, project, LocalDate.now(), runner::authFor, runner::userIdByEmail);
        money.seed(ctx);
        market.seed(ctx);
        roles.seed(ctx);
        for (int i = 0; i < 2; i++) {
            stock.seed(ctx);
            site.seed(ctx);
            next.apply(ctx);
        }

        assertThat(count("lin_seen where")).as("the six of road 6, and the jump").isEqualTo(7);
        assertThat(count("lin_special where")).isEqualTo(2);
        assertThat(count("lin_special_need where")).isEqualTo(5);
        assertThat(count("plc_problem where")).isEqualTo(6);
        assertThat(count("plc_problem where solved_at is not null and")).isEqualTo(5);
    }

    private int count(String fromWhere) { return jdbc.queryForObject("select count(*) from " + fromWhere + " org_id = ?", Integer.class, ORG); }
}
