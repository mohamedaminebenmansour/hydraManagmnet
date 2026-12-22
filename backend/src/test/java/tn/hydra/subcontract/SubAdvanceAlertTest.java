package tn.hydra.subcontract;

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

/** T24d, first part (docs/modules/subcontract/spec.md ST10): the alert « Avance d'un sous-traitant au-dessus du plafond ». Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class SubAdvanceAlertTest {

    private static final String STATE = "/api/cash/insight/accounts", RULES = "/api/cash/insight/alert-rules";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany company;
    private String owner;
    private UUID st;
    private String contract;

    /** A contract of 100 000 TTC with a cap of 10 %: 10 000 ahead of the work at most. */
    @BeforeEach
    void aContract() {
        company = new TestCompany(jdbc, encoder, port);
        owner = company.signIn(company.gerant);
        st = company.id("insert into party (org_id, type, name) values (?, 'SUB', 'ST-1') returning id", company.org);
        contract = JsonPath.read(ok(company.post(owner, "/api/subcontracts", "{\"reference\":\"ST-C-1\",\"title\":\"Pose du réseau\",\"projectId\":\"" + company.site + "\",\"partyId\":\"" + st
                + "\",\"signedOn\":null,\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":0,\"advanceCapRate\":10,\"supplyRule\":\"ASK\",\"note\":null,\"version\":null,"
                + "\"lines\":[{\"code\":\"1\",\"designation\":\"Pose\",\"unit\":\"ml\",\"quantity\":5000,\"unitPrice\":20}]}")), "$.id");
    }

    @Test
    void aboveTheCap_theAmountAbove_untilTheWorkCoversIt() {
        pay(10000);
        assertThat(alerts(owner)).as("exactly the cap: allowed").isEmpty();
        pay(20000);
        String state = ok(company.get(owner, STATE));
        assertThat(JsonPath.<List<String>>read(state, "$.alerts[?(@.code == 'SUB_ADVANCE')].name")).containsExactly("ST-1 · ST-C-1");
        assertThat(JsonPath.<List<Number>>read(state, "$.alerts[?(@.code == 'SUB_ADVANCE')].amount").getFirst().doubleValue()).as("30 000 paid, 10 000 allowed").isEqualTo(20000.0);
        assertThat(JsonPath.<List<String>>read(state, "$.alerts[?(@.code == 'SUB_ADVANCE')].subject")).containsExactly(contract);
        assertThat(JsonPath.<List<Boolean>>read(state, "$.alerts[?(@.code == 'SUB_ADVANCE')].red")).containsExactly(false);
        assertThat(JsonPath.<Boolean>read(ok(company.get(owner, "/api/subcontracts")), "$.rows[0].aboveCap")).as("the list says the same").isTrue();
        assertThat(JsonPath.<List<String>>read(ok(company.get(owner, "/api/home")), "$.alerts[*].code")).contains("SUB_ADVANCE");

        String line = JsonPath.read(ok(company.get(owner, "/api/subcontracts/" + contract)), "$.lines[0].id");
        String work = JsonPath.read(ok(company.post(owner, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + LocalDate.now() + "\",\"note\":null,\"version\":null,\"lines\":[{\"contractLineId\":\""
                + line + "\",\"quantity\":1000}]}")), "$.id");
        assertThat(alerts(owner)).as("a draft is not work").hasSize(1);
        ok(company.post(owner, "/api/subcontracts/attachments/" + work + "/validate?version=0", ""));
        assertThat(alerts(owner)).as("20 000 of work done: 10 000 ahead").isEmpty();
    }

    @Test
    void whoSeesIt_andTheCompanyMaySwitchItOff() {
        pay(30000);
        assertThat(alerts(company.signIn(company.member("FINANCE")))).hasSize(1);
        assertThat(alerts(company.signIn(company.member("CHEF_PROJET")))).as("no BANK_READ: like the other advances").isEmpty();
        TestCompany foreign = new TestCompany(jdbc, encoder, port);
        assertThat(alerts(foreign.signIn(foreign.gerant), foreign)).isEmpty();

        String rules = ok(company.get(owner, RULES));
        assertThat(JsonPath.<List<Object>>read(rules, "$.rules[?(@.code == 'SUB_ADVANCE')].threshold")).as("the cap is in the contract").containsOnlyNulls();
        ok(company.put(owner, RULES, rules.replaceFirst("(\"code\":\"SUB_ADVANCE\",\"active\":)true", "$1false")));
        assertThat(alerts(owner)).isEmpty();
    }

    private void pay(int amount) {
        company.id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, party_id, money_kind, label, status, created_by)
                values (?, 'OUT', ?, current_date, ?, ?, ?, 'REAL', 'Avance', 'POSTED', ?) returning id
                """, company.org, amount, company.bank, company.site, st, company.gerant);
    }

    private List<Object> alerts(String session) { return alerts(session, company); }

    private static List<Object> alerts(String session, TestCompany c) { return JsonPath.read(ok(c.get(session, STATE)), "$.alerts[?(@.code == 'SUB_ADVANCE')]"); }
}
