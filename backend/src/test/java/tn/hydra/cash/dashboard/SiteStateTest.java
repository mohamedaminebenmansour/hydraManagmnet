package tn.hydra.cash.dashboard;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import tn.hydra.support.TestCompany;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;

/** T72 (docs/modules/project/page-du-chantier.md, PC1 to PC5): progress and problems of a chantier. Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class SiteStateTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final LocalDate today = LocalDate.now(CompanyDashboardQuery.TUNIS);
    private TestCompany company;

    @BeforeEach
    void aChantier() {
        company = new TestCompany(jdbc, encoder, port);
    }

    @Test
    void anEmptyChantier_saysWhatItLookedAt_andInventsNothing() {
        String s = read(company.gerant);
        assertThat(problems(s)).isEmpty();
        assertThat(looked(s)).as("no planned end, no bordereau: not looked at").containsExactly("MONEY", "TICKETS", "ENTRIES");
        for (String field : List.of("timePercent", "worksPercent", "articles", "started", "lastWork")) {
            assertThat(JsonPath.<Object>read(s, "$.state.progress." + field)).as(field + ": absent, never 0").isNull();
        }
    }

    @Test
    void theProblems_withTheirNumberTheLateOnesAndTheirNames() {
        dates(today.minusDays(110), today.minusDays(10));
        bordereau();
        work("2.1", 300);
        work("2.1", 260);                                                              // 560 of 500
        work("2.2", 10);
        entry("PENDING", null, null);
        ticket("Fuite", "PROBLEME", "OPEN", today.minusDays(3));
        ticket("Joint à refaire", "RESERVE", "RESOLVED", null);
        ticket("Ancien", "PROBLEME", "CLOSED", today.minusDays(30));
        ticket("Appeler le bureau", "DEMANDE", "OPEN", today.minusDays(30));             // a question is not a problem

        String s = read(company.gerant);
        assertThat(problems(s)).containsExactly("DELAY", "OVER", "TICKETS", "ENTRIES");
        assertThat(number(s, "$.state.problems[0].count")).isEqualTo(10);
        assertThat(JsonPath.<List<String>>read(s, "$.state.problems[1].names")).containsExactly("2.1 — Tube PEHD");
        assertThat(number(s, "$.state.problems[2].count")).isEqualTo(2);
        assertThat(number(s, "$.state.problems[2].late")).isEqualTo(1);
        assertThat(JsonPath.<List<String>>read(s, "$.state.problems[2].names")).as("the late one first").containsExactly("Fuite", "Joint à refaire");
        assertThat(number(s, "$.state.problems[3].count")).isEqualTo(1);
        assertThat(number(s, "$.state.progress.timePercent")).isEqualTo(100);
        assertThat(number(s, "$.state.progress.articles")).isEqualTo(3);
        assertThat(number(s, "$.state.progress.started")).isEqualTo(2);
        assertThat(JsonPath.<String>read(s, "$.state.progress.lastWork")).isEqualTo(today.toString());

        jdbc.update("update project set status = 'CLOTURE' where id = ?", company.site);
        assertThat(problems(read(company.gerant))).as("a closed chantier is not late").doesNotContain("DELAY");
    }

    @Test
    void eachPartNeedsItsOwnRight_beingAMemberIsNotEnough() {
        bordereau();
        work("2.1", 560);
        entry("PENDING", null, null);
        ticket("Fuite", "PROBLEME", "OPEN", null);

        String chief = read(company.member("CONDUCTEUR"));
        assertThat(problems(chief)).containsExactly("OVER", "TICKETS", "ENTRIES");
        String quality = read(company.member("QA"));                                     // TICKET_READ only: no FIELD_CHECK, no MARKET_READ, no CASH_READ
        assertThat(looked(quality)).containsExactly("TICKETS");
        assertThat(problems(quality)).containsExactly("TICKETS");
        assertThat(JsonPath.<Object>read(quality, "$.state.progress.articles")).isNull();
        assertThat(quality).doesNotContain("Tube PEHD");

        TestCompany foreign = new TestCompany(jdbc, encoder, port);
        assertThat(foreign.get(foreign.signIn(foreign.gerant), path(company.site)).statusCode()).isEqualTo(404);
        assertThat(company.get(company.signIn(company.stranger()), path(company.site)).statusCode()).isEqualTo(403);
    }

    @Test
    void theShareOfTheTime() {
        LocalDate day = LocalDate.of(2026, 1, 1);
        assertThat(SiteStateQuery.time(day, day.plusDays(200), day.plusDays(50))).isEqualTo(25);
        assertThat(SiteStateQuery.time(day, day.plusDays(200), day.minusDays(5))).as("not started").isZero();
        assertThat(SiteStateQuery.time(day, day.plusDays(200), day.plusDays(900))).isEqualTo(100);
        assertThat(SiteStateQuery.time(day, day, day)).isNull();
        assertThat(SiteStateQuery.time(null, day, day)).isNull();
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private void dates(LocalDate start, LocalDate end) {
        jdbc.update("update project set start_date = ?, end_date = ? where id = ?", start, end, company.site);
    }

    private void bordereau() {
        UUID v = company.id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'V1', 'ACTIVE') returning id", company.org, company.site);
        for (String[] a : new String[][] {{"2.1", "Tube PEHD", "500"}, {"2.2", "Fouille", "80"}, {"2.3", "Vanne", "4"}}) {
            jdbc.update("""
                    insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit, quantity, unit_price)
                    values (?, ?, array['Lot 2'], ?, ?, ?, 'ML', ?::numeric, 10)
                    """, company.org, v, a[0], a[0].charAt(2) - '0', a[1], a[2]);
        }
    }

    private void work(String article, int quantity) {
        entry("ACCEPTED", jdbc.queryForObject("select article_key from bordereau_article where project_id = ? and article_label like ?", String.class,
                company.site, article + "%"), quantity);
    }

    private void entry(String status, String article, Integer quantity) {
        boolean decided = "ACCEPTED".equals(status);
        jdbc.update("""
                insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, status, decided_by, decided_at, article_key, done_quantity)
                values (gen_random_uuid(), ?, ?, 'WORK', 'web', ?, now(), ?, ?, case when ? then now() end, ?, ?)
                """, company.org, company.site, company.gerant, status, decided ? company.gerant : null, decided, article, quantity);
    }

    private void ticket(String title, String type, String status, LocalDate due) {
        jdbc.update("insert into ticket (org_id, title, status, priority, project_id, due_at, created_by, type) values (?, ?, ?, 'MEDIUM', ?, ?, ?, ?)",
                company.org, title, status, company.site, due, company.gerant, type);
    }

    private static String path(UUID site) { return "/api/cash/insight/dashboard/projects/" + site; }

    private String read(UUID person) { return ok(company.get(company.signIn(person), path(company.site))); }

    private static List<String> problems(String json) { return JsonPath.read(json, "$.state.problems[*].code"); }

    private static List<String> looked(String json) { return JsonPath.read(json, "$.state.looked"); }

    private static int number(String json, String path) { return JsonPath.<Number>read(json, path).intValue(); }
}
