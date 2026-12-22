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

/** T73 (docs/modules/project/page-du-chantier.md, PC7): the list of the chantiers. Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class SiteListTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany company;
    private UUID late;

    /** PRJ-A: nothing. PRJ-B: end passed, one article over its quantity, a ticket, an entry, 30 000 paid. PRJ-C: closed, with an old date. */
    @BeforeEach
    void threeChantiers() {
        company = new TestCompany(jdbc, encoder, port);
        late = company.id("insert into project (org_id, name, client_name, end_date, created_by) values (?, 'PRJ-B', 'MO-B', current_date - 20, ?) returning id", company.org, company.gerant);
        company.id("insert into project (org_id, name, status, end_date, created_by) values (?, 'PRJ-C', 'CLOTURE', current_date - 200, ?) returning id", company.org, company.gerant);
        UUID v = company.id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'V1', 'ACTIVE') returning id", company.org, late);
        jdbc.update("insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values (?, ?, '1', 1, 'Pose', 'ML', 10, 20)", company.org, v);
        String key = company.text("select article_key from bordereau_article where project_id = ?", late);
        jdbc.update("""
                insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, status, decided_by, decided_at, article_key, done_quantity)
                values (gen_random_uuid(), ?, ?, 'WORK', 'web', ?, now(), 'ACCEPTED', ?, now(), ?, 11)
                """, company.org, late, company.gerant, company.gerant, key);
        jdbc.update("insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at) values (gen_random_uuid(), ?, ?, 'WORK', 'web', ?, now())",
                company.org, late, company.gerant);
        jdbc.update("insert into ticket (org_id, title, status, priority, project_id, created_by, type) values (?, 'Fuite', 'OPEN', 'MEDIUM', ?, ?, 'PROBLEME')", company.org, late, company.gerant);
        jdbc.update("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, party_id, status, created_by)
                values (?, 'OUT', 30000, 'TND', ?, ?, ?, ?, 'POSTED', ?)
                """, company.org, LocalDate.now(), company.bank, late, company.supplier, company.gerant);
    }

    @Test
    void theChantierWithAProblemComesFirst_andTheListSaysTheSameAsItsPage() {
        String s = company.signIn(company.gerant);
        String list = ok(company.get(s, "/api/sites"));
        assertThat(names(list)).as("problems first, closed last").containsExactly("PRJ-B", "PRJ-A", "PRJ-C");
        String page = ok(company.get(s, "/api/cash/insight/dashboard/projects/" + late));
        assertThat(JsonPath.<List<String>>read(list, "$.items[0].problems")).containsExactly("DELAY", "MONEY", "OVER", "TICKETS", "ENTRIES")
                .isEqualTo(JsonPath.<List<String>>read(page, "$.state.problems[*].code"));
        assertThat(JsonPath.<List<Object>>read(list, "$.items[2].problems")).as("a closed chantier is not late").isEmpty();
    }

    @Test
    void theFilters_theCounts_theExport() {
        String s = company.signIn(company.gerant);
        assertThat(names(ok(company.get(s, "/api/sites?problem=ANY")))).containsExactly("PRJ-B");
        assertThat(names(ok(company.get(s, "/api/sites?problem=OVER")))).containsExactly("PRJ-B");
        assertThat(names(ok(company.get(s, "/api/sites?q=mo-b")))).containsExactly("PRJ-B");
        String closed = ok(company.get(s, "/api/sites?status=CLOTURE"));
        assertThat(names(closed)).containsExactly("PRJ-C");
        assertThat(JsonPath.<Integer>read(closed, "$.statuses.ACTIF")).as("the other state keeps its number").isEqualTo(2);
        String second = ok(company.get(s, "/api/sites?size=2&page=1"));
        assertThat(names(second)).containsExactly("PRJ-C");
        assertThat(JsonPath.<Integer>read(second, "$.total")).isEqualTo(3);
        assertThat(company.get(s, "/api/sites/export?status=ACTIF").statusCode()).isEqualTo(200);
    }

    @Test
    void eachOneSeesTheirChantiers_andOnlyTheProblemsOfTheirRights() {
        UUID quality = company.member("QA");                                             // member of PRJ-A only; TICKET_READ, no money
        String s = company.signIn(quality);
        assertThat(names(ok(company.get(s, "/api/sites")))).containsExactly("PRJ-A");
        jdbc.update("insert into project_member (project_id, user_id, project_role) values (?, ?, 'VIEWER')", late, quality);
        String list = ok(company.get(s, "/api/sites"));
        assertThat(JsonPath.<List<String>>read(list, "$.items[0].problems")).containsExactly("DELAY", "TICKETS");
        assertThat(names(ok(company.get(s, "/api/sites?problem=MONEY")))).as("a filter does not reveal what is hidden").isEmpty();
        assertThat(company.get(company.signIn(company.stranger()), "/api/sites").statusCode()).isEqualTo(403);
        TestCompany foreign = new TestCompany(jdbc, encoder, port);
        assertThat(names(ok(foreign.get(foreign.signIn(foreign.gerant), "/api/sites")))).containsExactly("PRJ-A");
    }

    private static List<String> names(String json) { return JsonPath.read(json, "$.items[*].name"); }
}
