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

/** T68 « Ma caisse » (docs/modules/field/ma-caisse.md MC1 to MC6), through the page addresses. Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class MyBoxTest {

    private static final String BOXES = "/api/my-cash-boxes";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany company;
    private UUID chef;
    private UUID box;
    private UUID other;

    @BeforeEach
    void twoBoxes_oneIsMine() {
        company = new TestCompany(jdbc, encoder, port);
        chef = company.member("CHEF_CHANTIER");
        box = company.id("insert into cash_pot (org_id, type, project_id, name, holder_id) values (?, 'PROJECT', ?, 'Caisse PRJ-A', ?) returning id",
                company.org, company.site, chef);
        other = company.id("insert into cash_pot (org_id, type, name, holder_id) values (?, 'COMPANY', 'Caisse centrale', ?) returning id",
                company.org, company.member("CONDUCTEUR"));
        move("TRANSFER", 1000, company.bank, box, "POSTED", "Depuis BQ-1");
        move("OUT", 80, box, null, "POSTED", "Gasoil");
        move("OUT", 40, box, null, "DRAFT", "Pas encore validé");
        move("TRANSFER", 300, company.bank, box, "IN_TRANSIT", "Recharge");
        move("OUT", 7, other, null, "POSTED", "Autre caisse");
    }

    @Test
    void theHolderReadsHisBox_andTheLinesGiveTheBalance() {
        String s = company.signIn(chef);
        String boxes = ok(company.get(s, BOXES));
        assertThat(JsonPath.<List<String>>read(boxes, "$[*].name")).containsExactly("Caisse PRJ-A");
        assertThat(number(boxes, "$[0].left")).isEqualTo(920.0);
        assertThat(number(boxes, "$[0].toReceive")).isEqualTo(300.0);
        assertThat(number(ok(company.get(s, "/api/home")), "$.tickets.boxes[0].left")).as("the home page says the same").isEqualTo(920.0);

        String lines = ok(company.get(s, BOXES + "/" + box + "/lines"));
        List<Number> amounts = JsonPath.read(lines, "$.items[*].amount");
        assertThat(amounts.stream().mapToDouble(Number::doubleValue).sum()).as("the lines added up are the balance").isEqualTo(920.0);
        assertThat(lines).as("a transfer does not name the other account").doesNotContain("BQ-1").contains("Gasoil").doesNotContain("Pas encore validé");
        assertThat(JsonPath.<Integer>read(lines, "$.total")).isEqualTo(2);
    }

    @Test
    void anotherBoxDoesNotExist_alsoForWhoMayReadIt() {
        for (UUID person : List.of(chef, company.gerant)) {
            String s = company.signIn(person);
            assertThat(company.get(s, BOXES + "/" + other + "/lines").statusCode()).isEqualTo(404);
            assertThat(company.get(s, BOXES + "/" + company.bank + "/lines").statusCode()).as("a bank is not a box").isEqualTo(404);
        }
        assertThat(JsonPath.<List<Object>>read(ok(company.get(company.signIn(company.gerant), BOXES)), "$")).as("the gérant holds none").isEmpty();
        TestCompany foreign = new TestCompany(jdbc, encoder, port);
        assertThat(foreign.get(foreign.signIn(foreign.gerant), BOXES + "/" + box + "/lines").statusCode()).isEqualTo(404);

        // The page gives no other door: the cash pages stay closed to the holder without CASH_READ.
        String s = company.signIn(chef);
        for (String path : List.of("/api/cash/pots", "/api/cash/pots/" + box + "/statement", "/api/cash/pots/" + other + "/balance")) {
            assertThat(company.get(s, path).statusCode()).as(path).isEqualTo(403);
        }
        // Given to somebody else: it leaves the page at once.
        jdbc.update("update cash_pot set holder_id = ? where id = ?", company.gerant, box);
        assertThat(JsonPath.<List<Object>>read(ok(company.get(s, BOXES)), "$")).isEmpty();
        assertThat(company.get(s, BOXES + "/" + box + "/lines").statusCode()).isEqualTo(404);
    }

    @Test
    void withoutTheRight_403() {
        String hse = company.signIn(company.member("HSE"));
        assertThat(company.get(hse, BOXES).statusCode()).isEqualTo(403);
        assertThat(company.get(hse, BOXES + "/" + box + "/lines").statusCode()).isEqualTo(403);
    }

    @Test
    void aBoxToCountFirst_givesNoAmountAndNoLine() {
        jdbc.update("update cash_pot set count_every_days = 7, count_since = now() - interval '30 days' where id = ?", box);
        String s = company.signIn(chef);
        String boxes = ok(company.get(s, BOXES));
        assertThat(JsonPath.<Boolean>read(boxes, "$[0].countFirst")).isTrue();
        for (String amount : List.of("left", "waiting", "toReceive")) assertThat(JsonPath.<Object>read(boxes, "$[0]." + amount)).as(amount).isNull();
        String lines = ok(company.get(s, BOXES + "/" + box + "/lines"));
        assertThat(JsonPath.<List<Object>>read(lines, "$.items")).isEmpty();
        assertThat(JsonPath.<Integer>read(lines, "$.total")).as("not even how many").isZero();
    }

    @Test
    void theMenuKnowsWhoHoldsABox() {
        assertThat(JsonPath.<Boolean>read(ok(company.get(company.signIn(chef), "/api/auth/me")), "$.holdsCashBox")).isTrue();
        assertThat(JsonPath.<Boolean>read(ok(company.get(company.signIn(company.gerant), "/api/auth/me")), "$.holdsCashBox")).isFalse();
    }

    private void move(String type, int amount, UUID from, UUID to, String status, String label) {
        jdbc.update("""
                insert into cash_movement (org_id, movement_type, money_kind, amount, currency, movement_date, from_pot_id, to_pot_id, project_id, status, label, created_by)
                values (?, ?, ?, ?, 'TND', current_date, ?, ?, ?, ?, ?, ?)
                """, company.org, type, "TRANSFER".equals(type) ? "INTERNAL" : "REAL", amount, from, to, company.site, status, label, company.gerant);
    }

    private static double number(String body, String path) { return JsonPath.<Number>read(body, path).doubleValue(); }
}
