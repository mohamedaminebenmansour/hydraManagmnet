package tn.hydra.cash.operation;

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
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.step;

/** T69: from the invoice to the bank, one operation says where it is. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class MoneyChainTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany c;
    private String owner;
    private String finance;

    @BeforeEach
    void company() {
        c = new TestCompany(jdbc, encoder, port);
        owner = c.signIn(c.gerant);
        finance = c.signIn(c.member("FINANCE"));
    }

    @Test
    void aPayment_waits_thenIsPaid_thenIsSeenByTheBank() {
        UUID pay = c.sendPayment(finance, "1000");
        assertThat(states(finance, pay)).containsEntry("INVOICE", "NONE").containsEntry("VISA", "NOW").containsEntry("PAYMENT", "TODO").containsEntry("BANK", "TODO");

        UUID instance = c.instanceOf(pay);
        ok(c.post(finance, step(instance, c.openStep(instance), "complete"), "{}"));
        ok(c.post(owner, step(instance, c.openStep(instance), "complete"), "{}"));
        ok(c.post(finance, step(instance, c.openStep(instance), "complete"), "{}"));
        assertThat(states(finance, pay)).containsEntry("VISA", "DONE").containsEntry("PAYMENT", "DONE").containsEntry("BANK", "NOW").containsEntry("SITE", "DONE");
    }

    @Test
    void aRefusal_isRead_withItsReason() {
        UUID pay = c.sendPayment(finance, "1000");
        UUID instance = c.instanceOf(pay);
        ok(c.post(owner, step(instance, c.openStep(instance), "reject"), "{\"comment\":\"Déjà payé\"}"));
        String chain = ok(c.get(finance, "/api/cash/movements/" + pay + "/chain"));
        assertThat(JsonPath.<List<String>>read(chain, "$[?(@.code == 'VISA')].text")).containsExactly("Refusé : Déjà payé");
    }

    @Test
    void anotherCompany_andSomeoneWithoutTheRight_readNothing() {
        UUID pay = c.sendPayment(finance, "1000");
        TestCompany other = new TestCompany(jdbc, encoder, port);
        assertThat(other.get(other.signIn(other.gerant), "/api/cash/movements/" + pay + "/chain").statusCode()).isEqualTo(404);
        assertThat(c.get(c.signIn(c.stranger()), "/api/cash/movements/" + pay + "/chain").statusCode()).isIn(403, 404);
    }

    private Map<String, String> states(String session, UUID payment) {
        List<Map<String, Object>> links = JsonPath.read(ok(c.get(session, "/api/cash/movements/" + payment + "/chain")), "$");
        return links.stream().collect(Collectors.toMap(l -> (String) l.get("code"), l -> (String) l.get("state")));
    }
}
