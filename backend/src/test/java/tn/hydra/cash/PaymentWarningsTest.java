package tn.hydra.cash;

import com.jayway.jsonpath.JsonPath;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;

/** T453 (docs/modules/cash/avertissements.md): the server says what each warning of the money form may lose, so the screen can show the worst one first. Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class PaymentWarningsTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    @Test
    void theSameMoneyTwice_weighsMoreThanAMissingPaper() {
        TestCompany c = new TestCompany(jdbc, encoder, port);
        c.id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, party_id, label, status, created_by) values (?, 'OUT', 500, 'TND', current_date - 1, ?, ?, ?, 'Sable', 'POSTED', ?) returning id",
                c.org, c.bank, c.site, c.supplier, c.gerant);
        String said = ok(c.get(c.signIn(c.gerant), "/api/cash/operations/check?kind=OUT&amount=500&date=" + LocalDate.now() + "&fromPotId=" + c.bank + "&projectId=" + c.site + "&partyId=" + c.supplier));
        List<Map<String, Object>> lines = JsonPath.read(said, "$.lines[*]");
        assertThat(loss(lines, "Même bénéficiaire")).isEqualTo(3);
        assertThat(loss(lines, "payé sans facture")).isEqualTo(1);
        assertThat(lines.stream().filter(l -> "INFO".equals(l.get("level")))).allMatch(l -> Integer.valueOf(0).equals(l.get("loss")));
        assertThat(lines.stream().filter(l -> "WARN".equals(l.get("level")))).as("a warning always weighs something").allMatch(l -> (Integer) l.get("loss") > 0);
    }

    private static int loss(List<Map<String, Object>> lines, String words) {
        return lines.stream().filter(l -> l.get("text").toString().contains(words)).map(l -> (Integer) l.get("loss")).findFirst().orElseThrow(() -> new AssertionError("« " + words + " » is not said: " + lines));
    }
}
