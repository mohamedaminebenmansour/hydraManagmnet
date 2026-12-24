package tn.hydra.field;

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

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;

/** T56 (docs/modules/field/mes-tickets.md MA1 to MA6), through the page addresses. Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class MyTicketsTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany company;
    private UUID chef;
    private UUID box;

    @BeforeEach
    void aBoxWithAThousand() {
        company = new TestCompany(jdbc, encoder, port);
        chef = company.member("CHEF_CHANTIER");
        box = company.id("insert into cash_pot (org_id, type, project_id, name, holder_id) values (?, 'PROJECT', ?, 'Caisse PRJ-A', ?) returning id",
                company.org, company.site, chef);
        move("IN", 1000, null, box, "POSTED");
    }

    @Test
    void myTicketsByState_andWhatIsLeftToJustify() {
        accepted(chef, 80, "POSTED", "now()");
        accepted(chef, 150, "POSTED", "now() - interval '40 days'");
        accepted(chef, 40, "DRAFT", "now()");                              // accepted, its payment still waits for a visa
        pending(chef, 620, null);
        refused(chef, 30);
        UUID corrected = refused(chef, 25);
        pending(chef, 20, corrected);

        String s = company.signIn(chef);
        String home = home(s);
        assertThat(count(home, "toFix")).as("the corrected one is no longer to do").isEqualTo(1);
        assertThat(count(home, "waiting")).isEqualTo(2);
        assertThat(count(home, "accepted")).as("this month only").isEqualTo(2);
        assertThat(number(home, "$.tickets.waiting.amount")).isEqualTo(640.0);
        assertThat(number(home, "$.tickets.boxes[0].left")).as("1000 − 80 − 150").isEqualTo(770.0);
        assertThat(number(home, "$.tickets.boxes[0].waiting")).as("620 + 20 + 40").isEqualTo(680.0);

        // Each number is the total of the list it opens.
        assertThat(total(s, "TO_FIX")).isEqualTo(1);
        assertThat(total(s, "PENDING")).isEqualTo(2);
        assertThat(total(s, "ACCEPTED_MONTH")).isEqualTo(2);
    }

    @Test
    void aBoxToCountFirst_saysNoAmount() {
        pending(chef, 620, null);
        jdbc.update("update cash_pot set count_every_days = 7, count_since = now() - interval '30 days' where id = ?", box);
        String home = home(company.signIn(chef));
        assertThat(JsonPath.<Boolean>read(home, "$.tickets.boxes[0].countFirst")).isTrue();
        assertThat(JsonPath.<Object>read(home, "$.tickets.boxes[0].left")).isNull();
        assertThat(JsonPath.<Object>read(home, "$.tickets.boxes[0].waiting")).isNull();
        assertThat(count(home, "waiting")).as("my own tickets are still counted").isEqualTo(1);
    }

    @Test
    void nobodyElse_isMixedIn() {
        pending(chef, 620, null);
        UUID colleague = company.member("CHEF_CHANTIER");
        assertThat(JsonPath.<Object>read(home(company.signIn(colleague)), "$.tickets")).as("no box, no ticket: no card").isNull();
        pending(colleague, 15, null);
        String home = home(company.signIn(colleague));
        assertThat(count(home, "waiting")).isEqualTo(1);
        assertThat(JsonPath.<List<Object>>read(home, "$.tickets.boxes")).isEmpty();

        // The gérant sees every entry of the list, but « mine » is empty.
        String gerant = company.signIn(company.gerant);
        assertThat(total(gerant, "PENDING")).isZero();
        assertThat(JsonPath.<Object>read(home(gerant), "$.tickets")).isNull();

        // No FIELD_CREATE: no card, and nobody's ticket in the list (T148: it holds their own papers only). Another company: nothing.
        String hse = company.signIn(company.member("HSE"));
        assertThat(JsonPath.<Object>read(home(hse), "$.tickets")).isNull();
        assertThat(total(hse, "PENDING")).isZero();
        TestCompany other = new TestCompany(jdbc, encoder, port);
        assertThat(JsonPath.<Object>read(home(other.signIn(other.gerant)), "$.tickets")).isNull();
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private void accepted(UUID author, int amount, String payment, String decidedAt) {
        UUID paid = move("OUT", amount, box, null, payment);
        jdbc.update("""
                insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, amount, status, decided_by, decided_at, movement_id)
                values (?, ?, ?, 'CASH', 'web', ?, now(), ?, 'ACCEPTED', ?, %s, ?)
                """.formatted(decidedAt), UUID.randomUUID(), company.org, company.site, author, amount, company.gerant, paid);
    }

    private void pending(UUID author, int amount, UUID corrects) {
        jdbc.update("""
                insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, amount, corrects_id)
                values (?, ?, ?, 'CASH', 'web', ?, now(), ?, ?)
                """, UUID.randomUUID(), company.org, company.site, author, amount, corrects);
    }

    private UUID refused(UUID author, int amount) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, amount, status, decided_by, decided_at, refuse_reason)
                values (?, ?, ?, 'CASH', 'web', ?, now(), ?, 'REFUSED', ?, now(), 'Photo illisible')
                """, id, company.org, company.site, author, amount, company.gerant);
        return id;
    }

    private UUID move(String type, int amount, UUID from, UUID to, String status) {
        return company.id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, to_pot_id, project_id, status, created_by)
                values (?, ?, ?, 'TND', current_date, ?, ?, ?, ?, ?) returning id
                """, company.org, type, amount, from, to, company.site, status, company.gerant);
    }

    private String home(String session) { return ok(company.get(session, "/api/home")); }

    private static int count(String home, String state) { return JsonPath.<Number>read(home, "$.tickets." + state + ".count").intValue(); }

    private static double number(String body, String path) { return JsonPath.<Number>read(body, path).doubleValue(); }

    private int total(String session, String status) {
        return JsonPath.<Number>read(ok(company.get(session, "/api/field-entries?kind=CASH&source=mine&status=" + status)), "$.total").intValue();
    }
}
