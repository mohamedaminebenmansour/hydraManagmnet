package tn.hydra.cash.payable;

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

/** T75 (docs/modules/cash/tiers.md, TI1 to TI4): the list « Tiers ». Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class PartyListTest {

    private static final String API = "/api/parties/list";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany company;
    private UUID second;
    private UUID otherSite;

    /** ST-1: 1 000 late and 500 on the chantier, a draft of 9 000 that is not a debt. « Société B »: 4 000 on another chantier. « Société C »: nothing. */
    @BeforeEach
    void parties() {
        company = new TestCompany(jdbc, encoder, port);
        otherSite = company.id("insert into project (org_id, name, created_by) values (?, 'PRJ-B', ?) returning id", company.org, company.gerant);
        second = company.id("insert into party (org_id, type, name, phone) values (?, 'SUPPLIER', 'Société B', '+216 00 000 000') returning id", company.org);
        company.id("insert into party (org_id, type, name, active) values (?, 'SUB', 'Société C', false) returning id", company.org);
        invoice(company.site, company.supplier, "F-1", 1000, "VALIDATED", -5);
        invoice(company.site, company.supplier, "F-2", 500, "VALIDATED", 20);
        invoice(company.site, company.supplier, "F-3", 9000, "DRAFT", 0);
        invoice(otherSite, second, "F-4", 4000, "VALIDATED", 30);
    }

    @Test
    void whoWeOweMostFirst_andTheTotalIsTheOneOfAPayer() {
        String s = company.signIn(company.gerant);
        String list = ok(company.get(s, API));
        assertThat(names(list)).containsExactly("Société B", "Fournisseur ST-1", "Société C");
        assertThat(number(list, "$.items[1].owed")).isEqualTo(1500.0);
        assertThat(JsonPath.<Boolean>read(list, "$.items[1].late")).isTrue();
        assertThat(JsonPath.<String>read(list, "$.items[1].oldest")).isEqualTo(LocalDate.now().minusDays(5).toString());
        assertThat(JsonPath.<Boolean>read(list, "$.items[0].late")).isFalse();
        assertThat(number(list, "$.items[2].owed")).as("this person sees it: nothing owed is 0").isZero();
        assertThat(number(list, "$.totalOwed")).isEqualTo(number(ok(company.get(s, "/api/payables")), "$.totalLeft")).isEqualTo(5500.0);
        assertThat(number(ok(company.get(s, "/api/payables?supplierId=" + company.supplier)), "$.totalLeft")).as("one click gives the same amount").isEqualTo(1500.0);
    }

    @Test
    void theFilters_theCounts_theExport() {
        String s = company.signIn(company.gerant);
        assertThat(names(ok(company.get(s, API + "?owed=true")))).containsExactly("Société B", "Fournisseur ST-1");
        assertThat(names(ok(company.get(s, API + "?q=%2B216")))).containsExactly("Société B");
        assertThat(names(ok(company.get(s, API + "?type=SUB")))).containsExactly("Société C");
        String active = ok(company.get(s, API + "?state=ACTIVE&size=1&page=1"));
        assertThat(names(active)).containsExactly("Fournisseur ST-1");
        assertThat(JsonPath.<Integer>read(active, "$.total")).isEqualTo(2);
        assertThat(number(active, "$.totalOwed")).as("all the filtered lines, not the page").isEqualTo(5500.0);
        assertThat(JsonPath.<Integer>read(active, "$.states.INACTIVE")).isEqualTo(1);
        assertThat(company.get(s, API + "/export?owed=true").statusCode()).isEqualTo(200);
    }

    @Test
    void theAmountsNeedTheRightOfAPayer_onTheSameChantiers() {
        String lead = ok(company.get(company.signIn(company.member("CHEF_PROJET")), API));  // CASH_SUBMIT, member of PRJ-A only
        assertThat(JsonPath.<Boolean>read(lead, "$.seesOwed")).isTrue();
        assertThat(number(lead, "$.totalOwed")).as("not the debts of a chantier they do not see").isEqualTo(1500.0);

        String reader = ok(company.get(company.signIn(company.member("COMPTABLE_EXT")), API)); // CASH_READ without CASH_SUBMIT
        assertThat(JsonPath.<Boolean>read(reader, "$.seesOwed")).isFalse();
        assertThat(JsonPath.<Object>read(reader, "$.totalOwed")).isNull();
        assertThat(JsonPath.<List<Object>>read(reader, "$.items[*].owed")).as("absent, never 0").containsOnlyNulls();
        assertThat(names(reader)).as("the order does not tell who we owe").containsExactly("Fournisseur ST-1", "Société B", "Société C");

        assertThat(company.get(company.signIn(company.member("CHEF_CHANTIER")), API).statusCode()).isEqualTo(403);
        TestCompany foreign = new TestCompany(jdbc, encoder, port);
        assertThat(names(ok(foreign.get(foreign.signIn(foreign.gerant), API)))).containsExactly("Fournisseur ST-1");
    }

    private void invoice(UUID site, UUID party, String reference, int amount, String status, int dueIn) {
        company.id("""
                insert into facture (org_id, project_id, supplier_party_id, status, reference, invoice_date, due_date, amount_ht, amount_tva, amount_ttc, created_by)
                values (?, ?, ?, ?, ?, current_date - 40, current_date + ?::int, ?, 0, ?, ?) returning id
                """, company.org, site, party, status, reference, dueIn, amount, amount, company.gerant);
    }

    private static List<String> names(String json) { return JsonPath.read(json, "$.items[*].name"); }

    private static double number(String json, String path) { return JsonPath.<Number>read(json, path).doubleValue(); }
}
