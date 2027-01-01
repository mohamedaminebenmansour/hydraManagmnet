package tn.hydra.field;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import tn.hydra.support.TestCompany;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;

/** T437: the office does not choose again what the last ticket of the same payee already says. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class TicketAgainTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;
    @Value("${local.server.port}") private int port;
    private TestCompany company;
    private UUID box;

    @Test
    void theBoxOfTheChantier_andTheNatureOfTheLastTicketOfTheSamePayee() {
        company = new TestCompany(jdbc, encoder, port);
        box = company.id("insert into cash_pot (org_id, type, project_id, name) values (?, 'PROJECT', ?, 'Caisse PRJ-A') returning id", company.org, company.site);
        company.id("insert into cash_pot (org_id, type, name) values (?, 'COMPANY', 'Caisse du siège') returning id", company.org);
        String s = company.signIn(company.gerant);

        String first = options(s, ticket("Quincaillerie Un", null, null, 3));
        assertThat(JsonPath.<String>read(first, "$.ticket.potId")).as("the only box of the chantier").isEqualTo(box.toString());
        assertThat(JsonPath.<Object>read(first, "$.ticket.nature")).as("never seen: nothing is guessed").isNull();

        ticket("Quincaillerie Un", "CARBURANT", "POSTED", 2);
        ticket("quincaillerie un ", "MATERIEL", "POSTED", 1);
        ticket("Quincaillerie Un", "DIVERS", "VOID", 0);
        ticket("Station", "CARBURANT", "POSTED", 0);
        assertThat(JsonPath.<String>read(options(s, ticket("Quincaillerie Un", null, null, 0)), "$.ticket.nature")).as("the last one that still counts").isEqualTo("MATERIEL");
        assertThat(JsonPath.<Object>read(options(s, ticket(null, null, null, 0)), "$.ticket.nature")).as("no payee written").isNull();

        TestCompany other = new TestCompany(jdbc, encoder, port);
        company = other;
        assertThat(JsonPath.<Object>read(options(other.signIn(other.gerant), ticket("Quincaillerie Un", null, null, 0)), "$.ticket.nature")).as("another company").isNull();
    }

    /** nature null: it waits. Else accepted so many days ago, with its payment. */
    private UUID ticket(String payee, String nature, String payment, int daysAgo) {
        UUID id = UUID.randomUUID(), paid = nature == null ? null : company.id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, status, nature, created_by)
                values (?, 'OUT', 10, 'TND', current_date, ?, ?, ?, ?, ?) returning id""", company.org, box, company.site, payment, nature, company.gerant);
        jdbc.update("""
                insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, amount, party_name, status, decided_by, decided_at, movement_id)
                values (?, ?, ?, 'CASH', 'web', ?, now(), 10, ?, ?, ?, case when ? then now() - make_interval(days => ?) end, ?)""",
                id, company.org, company.site, company.gerant, payee, nature == null ? "PENDING" : "ACCEPTED", nature == null ? null : company.gerant, nature != null, daysAgo, paid);
        return id;
    }

    private String options(String session, UUID entry) { return ok(company.get(session, "/api/field-entries/" + entry + "/options")); }
}
