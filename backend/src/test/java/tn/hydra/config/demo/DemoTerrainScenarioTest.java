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

/** T206: the buyer, the storekeeper, the chef de chantier and the métreur of the demo each do their work with their own rights only. Rolled back. */
@SpringBootTest(properties = {
        "HYDRA_DEMO_PASSWORD=TestDemo2026x",
        "DB_URL=jdbc:postgresql://127.0.0.1:5432/hydra_test",
        "DB_USER=postgres",
        "DB_PASSWORD=hydra"
})
@ActiveProfiles("demo")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DemoTerrainScenarioTest {

    private static final UUID ORG = DemoScenarioRunner.DEMO_ORG_ID;

    @Autowired private JdbcTemplate jdbc;
    @Autowired private DemoScenarioRunner runner;
    @Autowired private DemoArgentScenario money;
    @Autowired private DemoMarcheScenario market;
    @Autowired private DemoRolesScenario roles;
    @Autowired private DemoStockScenario stock;
    @Autowired private DemoTerrainScenario site;

    @Test
    @Transactional
    void theChantierIsFull_andTwiceNothingTwice() {
        UUID project = jdbc.queryForObject("select id from project where org_id = ? and code = 'DEMO-01'", UUID.class, ORG);
        var ctx = new DemoScenario.DemoContext(ORG, project, LocalDate.now(), runner::authFor, runner::userIdByEmail);
        money.seed(ctx);
        market.seed(ctx);
        roles.seed(ctx);
        for (int i = 0; i < 2; i++) {
            stock.seed(ctx);
            site.seed(ctx);
        }

        assertThat(count("purchase_order where status = 'CONFIRMED' and number is not null and")).isEqualTo(1);
        assertThat(count("purchase_order where status = 'DRAFT' and")).isEqualTo(1);
        assertThat(count("stock_exit where")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select sum(case when move_type = 'IN' then qty else -qty end) from stock_move m join stock_item i on i.id = m.item_id where m.org_id = ? and i.code = 'TPE110'",
                java.math.BigDecimal.class, ORG)).isEqualByComparingTo("280");                     // 400 received, 120 laid
        assertThat(jdbc.queryForList("select status from sub_attachment where org_id = ? order by number", String.class, ORG)).containsExactly("VALIDATED", "DRAFT");
        assertThat(jdbc.queryForObject("""
                select sum(l.quantity * c.unit_price) from sub_attachment_line l join sub_attachment a on a.id = l.attachment_id join sub_contract_line c on c.id = l.contract_line_id
                 where a.org_id = ? and a.status = 'VALIDATED'
                """, java.math.BigDecimal.class, ORG)).isEqualByComparingTo("26950");              // 900 × 22 + 1 100 × 6,500
        assertThat(count("site_day where")).isEqualTo(3);
        assertThat(count("machine_breakdown where repaired_on is null and")).isEqualTo(1);
        assertThat(count("site_request where")).isEqualTo(2);
        assertThat(count("extra_work where")).isEqualTo(1);
        assertThat(count("lin_line where")).isEqualTo(1);                                          // ROAD-6: a line half laid, a reservoir in 14 pieces, a message on the map
        assertThat(count("lin_seen where")).isEqualTo(6);
        assertThat(count("lin_measure where")).isEqualTo(1);
        assertThat(count("pce_piece where")).isEqualTo(14);
        assertThat(count("pce_step where")).isEqualTo(12);
        assertThat(count("ticket_spot where")).isEqualTo(1);
    }

    private int count(String fromWhere) { return jdbc.queryForObject("select count(*) from " + fromWhere + " org_id = ?", Integer.class, ORG); }
}
