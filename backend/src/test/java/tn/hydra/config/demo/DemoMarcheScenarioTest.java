package tn.hydra.config.demo;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.market.MarketAccess;
import tn.hydra.market.MarketDetail;
import tn.hydra.market.MarketQuery;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T40: the demo market, through the real services, with the two controls that speak on purpose. Rolled back like DemoArgentScenarioTest. */
@SpringBootTest(properties = {
        "HYDRA_DEMO_PASSWORD=TestDemo2026x",
        "DB_URL=jdbc:postgresql://127.0.0.1:5432/hydra_test",
        "DB_USER=postgres",
        "DB_PASSWORD=hydra"
})
@ActiveProfiles("demo")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DemoMarcheScenarioTest {

    private static final UUID ORG = DemoScenarioRunner.DEMO_ORG_ID;

    @Autowired private JdbcTemplate jdbc;
    @Autowired private DemoScenarioRunner runner;
    @Autowired private DemoArgentScenario money;
    @Autowired private DemoMarcheScenario market;
    @Autowired private MarketQuery markets;
    @Autowired private MarketDetail detail;
    @Autowired private MarketAccess access;

    @Test
    @Transactional
    void theMarket_isFull_andTwoControlsSpeak() {
        UUID project = jdbc.queryForObject("select id from project where org_id = ? and code = 'DEMO-01'", UUID.class, ORG);
        var ctx = new DemoScenario.DemoContext(ORG, project, LocalDate.now(), runner::authFor, runner::userIdByEmail);
        money.seed(ctx);
        market.seed(ctx);
        market.seed(ctx);                                                             // twice, nothing twice

        var me = access.me(runner.authFor(DemoScenarioRunner.GERANT_EMAIL));
        var rows = markets.list(me);
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().marketHt()).isEqualByComparingTo("1200000");
        assertThat(rows.getFirst().worksHt()).isEqualByComparingTo("236800");        // 125 600 + 111 200
        assertThat(rows.getFirst().received()).isEqualByComparingTo("206450.500");
        var d = detail.read(me, rows.getFirst().id());
        assertThat(d.checks()).extracting(c -> c.code() + " " + c.level())
                .containsExactly("MARKET_ARTICLE URGENT", "SITE TODO", "SITE_NONE INFO");
        assertThat(rows.getFirst().toCheck()).isEqualTo(2);
    }
}
