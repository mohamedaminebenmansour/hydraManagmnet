package tn.hydra.config.demo;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T33: the demo company has invented money, written through the real services, so the money pages are full. Seeded twice →
 * nothing twice. The balances are the ones a person would compute from the scenario. Each test rolls back: posted money
 * can never be deleted, and the other demo tests remove the demo company after them.
 */
@SpringBootTest(properties = {
        "HYDRA_DEMO_PASSWORD=TestDemo2026x",
        "DB_URL=jdbc:postgresql://127.0.0.1:5432/hydra_test",
        "DB_USER=postgres",
        "DB_PASSWORD=hydra"
})
@ActiveProfiles("demo")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DemoArgentScenarioTest {

    private static final UUID ORG = DemoScenarioRunner.DEMO_ORG_ID;

    @Autowired private JdbcTemplate jdbc;
    @Autowired private DemoScenarioRunner runner;
    @Autowired private DemoArgentScenario money;

    @Test
    void offByDefault_noMoney() {
        runner.run();
        assertThat(count("select count(*) from cash_pot where org_id = ? and type = 'BANK'")).isZero();
    }

    @Test
    @Transactional
    void theBalances_areWhatTheScenarioSays() {
        seed();
        // 120 000 + 86 450,500 in, 30 000 + 3 000 to the other accounts, 15 000 and 26 000 (the second chantier, T30) paid; the 1 500 on its way is not counted.
        assertThat(balance(DemoArgentScenario.BANK_MAIN)).isEqualByComparingTo("132450.500");
        assertThat(balance(DemoArgentScenario.BANK_WORKS)).isEqualByComparingTo("12000.000");     // 30 000 − 18 000
        assertThat(balanceOfSiteBox()).isEqualByComparingTo("2550.000");                          // 3 000 − 450
    }

    @Test
    @Transactional
    void everyMoneyPage_hasSomethingToShow() {
        seed();
        assertThat(count("select count(*) from cash_movement where org_id = ? and status = 'IN_TRANSIT'")).isEqualTo(1);
        assertThat(count("select count(*) from process_instance where org_id = ? and status = 'RUNNING'")).isEqualTo(2);
        assertThat(count("select count(*) from process_instance where org_id = ? and status = 'REJECTED'")).isEqualTo(1);
        assertThat(count("select count(*) from facture where org_id = ? and status = 'VALIDATED'")).isEqualTo(3);
        assertThat(count("select count(*) from bank_line l join bank_statement s on s.id = l.statement_id"
                + " where s.org_id = ? and l.movement_id is null")).isEqualTo(2);                // the bank fees, to explain
        assertThat(count("select count(*) from cash_gap where org_id = ?")).isEqualTo(1);
        assertThat(count("select count(*) from cash_pot where org_id = ? and type = 'PROJECT' and holder_id is not null")).isEqualTo(1);
    }

    @Test
    @Transactional
    void seededTwice_nothingTwice() {
        seed();
        long movements = count("select count(*) from cash_movement where org_id = ?");
        long parties = count("select count(*) from party where org_id = ?");
        seed();
        assertThat(count("select count(*) from cash_movement where org_id = ?")).isEqualTo(movements);
        assertThat(count("select count(*) from party where org_id = ?")).isEqualTo(parties);
        assertThat(count("select count(*) from cash_pot where org_id = ? and type = 'BANK'")).isEqualTo(2);
    }

    private void seed() {
        UUID project = jdbc.queryForObject("select id from project where org_id = ? and code = 'DEMO-01'", UUID.class, ORG);
        money.seed(new DemoScenario.DemoContext(ORG, project, LocalDate.now(), runner::authFor, runner::userIdByEmail));
    }

    private BigDecimal balance(String name) {
        return potBalance("select id from cash_pot where org_id = ? and name = ?", ORG, name);
    }

    private BigDecimal balanceOfSiteBox() {
        return potBalance("select id from cash_pot where org_id = ? and type = 'PROJECT'", ORG);
    }

    private BigDecimal potBalance(String findPot, Object... args) {
        UUID pot = jdbc.queryForObject(findPot, UUID.class, args);
        return jdbc.queryForObject("""
                select coalesce(sum(case when to_pot_id = ? then amount else -amount end), 0) from cash_movement
                 where status = 'POSTED' and (to_pot_id = ? or from_pot_id = ?)
                """, BigDecimal.class, pot, pot, pot);
    }

    private long count(String sql) {
        Long n = jdbc.queryForObject(sql, Long.class, ORG);
        return n == null ? 0 : n;
    }
}
