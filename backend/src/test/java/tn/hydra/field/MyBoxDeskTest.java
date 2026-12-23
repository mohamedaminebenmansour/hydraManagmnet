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
import static tn.hydra.support.TestCompany.refused;

/** T95 (D224): the holder without CASH_READ receives, counts, signs and explains, for his own box only. Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class MyBoxDeskTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany company;
    private UUID chef;
    private String session;
    private UUID box;
    private UUID other;

    @BeforeEach
    void twoBoxes_oneIsMine() {
        company = new TestCompany(jdbc, encoder, port);
        chef = company.member("CHEF_CHANTIER");
        box = box("PROJECT", company.site, "Caisse PRJ-A", chef);
        other = box("COMPANY", null, "Caisse centrale", company.member("CHEF_CHANTIER"));
        move(1000, box, "POSTED");
        session = company.signIn(chef);
    }

    @Test
    void receivesAllOrAPart_andExplainsWhatIsMissing() {
        UUID all = move(300, box, "IN_TRANSIT");
        UUID part = move(200, box, "IN_TRANSIT");
        assertThat(JsonPath.<List<Object>>read(todo(), "$.arrivals")).hasSize(2);
        assertThat(company.post(session, path(box) + "/arrivals/" + all + "/receive", "{}").statusCode()).isEqualTo(204);
        refused(company.post(session, path(box) + "/arrivals/" + all + "/receive", "{}"), 409, "NOT_IN_TRANSIT");
        assertThat(company.post(session, path(box) + "/arrivals/" + part + "/receive", "{\"receivedAmount\":150}").statusCode()).isEqualTo(204);
        assertThat(left()).isEqualTo(1450.0);
        assertThat(company.events(all)).contains("CASH_TRANSIT_CONFIRMED");

        String gap = JsonPath.read(todo(), "$.gaps[0].id");
        assertThat(company.post(session, path(box) + "/gaps/" + gap + "/explain", "{\"explanation\":\"Billet manquant\"}").statusCode()).isEqualTo(204);
        assertThat(JsonPath.<String>read(todo(), "$.gaps[0].explanation")).isEqualTo("Billet manquant");
        assertThat(company.post(session, "/api/cash/gaps/" + gap + "/decide", "{\"decision\":\"COMPANY\"}").statusCode()).as("he never decides").isEqualTo(403);
    }

    @Test
    void countsHisBox_andTheAmountsComeBack() {
        jdbc.update("update cash_pot set count_every_days = 7, count_since = now() - interval '30 days' where id = ?", box);
        move(300, box, "IN_TRANSIT");
        String before = todo();
        assertThat(JsonPath.<Object>read(before, "$.arrivals[0].amount")).as("count first: no amount").isNull();
        String result = ok(company.post(session, path(box) + "/counts", "{\"countedAmount\":990}"));
        assertThat(JsonPath.<Number>read(result, "$.gap").doubleValue()).isEqualTo(-10.0);
        assertThat(JsonPath.<Number>read(todo(), "$.arrivals[0].amount").doubleValue()).isEqualTo(300.0);
    }

    @Test
    void signsTheCountOfSomebodyElse_orSaysWhyNot() {
        UUID count = counted(box, chef);
        assertThat(JsonPath.<String>read(todo(), "$.toSign[0].id")).isEqualTo(count.toString());
        refused(company.post(session, path(box) + "/counts/" + count + "/sign", "{\"agreed\":false}"), 400, "REASON_REQUIRED");
        assertThat(company.post(session, path(box) + "/counts/" + count + "/sign", "{\"agreed\":true}").statusCode()).isEqualTo(204);
        assertThat(JsonPath.<List<Object>>read(todo(), "$.toSign")).isEmpty();
    }

    @Test
    void nothingOnAnotherBox_whateverTheId() {
        UUID arrival = move(300, other, "IN_TRANSIT");
        UUID count = counted(other, jdbc.queryForObject("select holder_id from cash_pot where id = ?", UUID.class, other));
        UUID mine = move(50, box, "IN_TRANSIT");
        // The other box, then the thing of the other box asked through mine.
        for (UUID through : List.of(other, box)) {
            assertThat(company.post(session, path(through) + "/arrivals/" + arrival + "/receive", "{}").statusCode()).isEqualTo(404);
            assertThat(company.post(session, path(through) + "/counts/" + count + "/sign", "{\"agreed\":true}").statusCode()).isEqualTo(404);
        }
        assertThat(company.post(session, path(other) + "/counts", "{\"countedAmount\":1}").statusCode()).isEqualTo(404);
        assertThat(company.get(session, path(other) + "/todo").statusCode()).isEqualTo(404);
        String gerant = company.signIn(company.gerant);
        assertThat(company.post(gerant, path(box) + "/arrivals/" + mine + "/receive", "{}").statusCode()).as("the gérant has his own page for that").isEqualTo(404);
        TestCompany foreign = new TestCompany(jdbc, encoder, port);
        assertThat(foreign.post(foreign.signIn(foreign.gerant), path(box) + "/arrivals/" + mine + "/receive", "{}").statusCode()).isEqualTo(404);
        String hse = company.signIn(company.member("HSE"));
        assertThat(company.post(hse, path(box) + "/counts", "{\"countedAmount\":1}").statusCode()).as("without the right").isEqualTo(403);

        // Given to somebody else: he can do nothing more.
        jdbc.update("update cash_pot set holder_id = ? where id = ?", company.gerant, box);
        assertThat(company.post(session, path(box) + "/arrivals/" + mine + "/receive", "{}").statusCode()).isEqualTo(404);
        assertThat(jdbc.queryForObject("select count(*) from cash_movement where id in (?, ?) and status = 'IN_TRANSIT'", Integer.class, arrival, mine)).isEqualTo(2);
    }

    private static String path(UUID box) { return "/api/my-cash-boxes/" + box; }

    private String todo() { return ok(company.get(session, path(box) + "/todo")); }

    private double left() { return JsonPath.<Number>read(ok(company.get(session, "/api/my-cash-boxes")), "$[0].left").doubleValue(); }

    private UUID box(String type, UUID site, String name, UUID holder) {
        return company.id("insert into cash_pot (org_id, type, project_id, name, holder_id) values (?, ?, ?, ?, ?) returning id",
                company.org, type, site, name, holder);
    }

    private UUID counted(UUID pot, UUID holder) {
        return company.id("""
                insert into cash_count (org_id, pot_id, kind, status, number, holder_id, counted_by, counted_amount, expected_amount, counted_at)
                values (?, ?, 'SURPRISE', 'COUNTED', 'PV-' || left(gen_random_uuid()::text, 6), ?, ?, 1000, 1000, now()) returning id
                """, company.org, pot, holder, company.gerant);
    }

    private UUID move(int amount, UUID to, String status) {
        return company.id("""
                insert into cash_movement (org_id, movement_type, money_kind, amount, currency, movement_date, from_pot_id, to_pot_id, project_id, status, label, created_by, posted_at)
                values (?, 'TRANSFER', 'INTERNAL', ?, 'TND', current_date, ?, ?, ?, ?, 'Recharge', ?, now()) returning id
                """, company.org, amount, company.bank, to, company.site, status, company.gerant);
    }
}
