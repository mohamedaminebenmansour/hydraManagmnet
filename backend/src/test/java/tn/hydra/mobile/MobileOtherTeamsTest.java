package tn.hydra.mobile;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;

import com.jayway.jsonpath.JsonPath;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import tn.hydra.support.TestCompany;

/** T354, T355 (docs/modules/subcontract/sur-le-chantier.md SC6, SC7): his people and the machines, said on the phone. Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MobileOtherTeamsTest {

    private static final String START = "/api/mobile/start", ENTRIES = "/api/mobile/entries", EXAMPLE = "00000000-0000-4000-8000-0000000000";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private UUID contract;
    private UUID otherSite;
    private String token;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        UUID chef = co.member("CHEF_CHANTIER");
        jdbc.update("update project set kind = 'CHANTIER' where id = ?", co.site);
        jdbc.update("update project_member set can_upload = true where user_id = ?", chef);
        otherSite = co.id("insert into project (org_id, name, created_by, kind) values (?, 'PRJ-B', ?, 'CHANTIER') returning id", co.org, co.gerant);
        contract = contract(co.site, "CT-1", "Sous-traitant Exemple");
        token = co.phone(chef);
    }

    /** The two examples are the files that the phone app reads and writes too. */
    @Test
    void theExamples_areReceivedAndGiven() throws Exception {
        String sent = example("team-entries-request").replace(EXAMPLE + "a1", co.site.toString()).replace(EXAMPLE + "d1", contract.toString()).replace(EXAMPLE, UUID.randomUUID().toString().substring(0, 34));
        assertThat(ok(app("POST", ENTRIES, sent))).contains("created");
        assertThat(lines()).containsExactly("Maçon 4x8", "Manœuvre 6x8", "Coffreur 3x8 ST", "Compacteur 1x8", "Grue 1x0 RAIN", "Pelle Exemple 1x8 ST");
        String start = ok(app("GET", START, null));
        assertThat(keys(start, "companies")).isEqualTo(keys(example("team-start-response"), "companies"));
        assertThat(keys(start, "machines")).isEqualTo(keys(example("team-start-response"), "machines"));
        assertThat(JsonPath.<List<String>>read(start, "$.sites[0].companies[0].trades")).containsExactly("Coffreur");
        assertThat(JsonPath.<List<String>>read(start, "$.sites[0].companies[0].machines")).containsExactly("Pelle Exemple");
        assertThat(JsonPath.<List<String>>read(start, "$.machines")).containsExactly("Compacteur", "Grue", "Pelle Exemple");
    }

    /** SC6: his name, his trades, his machines. Never an amount, never a contract of another chantier or one that is finished. */
    @Test
    void thePhone_receivesOnlyTheContractsOfItsChantiers() {
        contract(otherSite, "CT-2", "ST-Ailleurs");
        jdbc.update("update sub_contract set received_on = current_date, retention_release_basis = 'RECEPTION_DEFINITIVE', retention_release_ref = 'PV-1' where id = ?", contract(co.site, "CT-3", "ST-Fini"));
        String start = ok(app("GET", START, null));
        assertThat(JsonPath.<List<String>>read(start, "$.sites[*].companies[*].company")).containsExactly("Sous-traitant Exemple");
        assertThat(start).doesNotContain("ST-Ailleurs", "98765", "CT-1");
    }

    /** PT-12: an app of before sends no machine: those of the sheet stay, with their fuel. */
    @Test
    void anOlderPhone_leavesTheMachinesOfTheSheet() {
        send("\"team\":[" + MASON + "],\"machines\":[{\"name\":\"Compacteur\",\"hours\":8}]");
        jdbc.update("update site_day_line set fuel_litres = 40 where org_id = ? and resource_id = (select id from site_resource where org_id = ? and name = 'Compacteur')", co.org, co.org);
        send("\"team\":[" + MASON.replace(":4", ":5") + "]");
        assertThat(lines()).containsExactly("Maçon 5x8", "Compacteur 1x8 40L");
        send("\"team\":[" + MASON + "],\"machines\":[{\"name\":\"compacteur\",\"hours\":6},{\"name\":\"Grue\",\"idle\":\"BREAKDOWN\"}]");
        assertThat(lines()).as("said again: one line, its fuel kept").containsExactly("Maçon 4x8", "Compacteur 1x6 40L", "Grue 1x0 BREAKDOWN");
        send("\"machines\":[{\"name\":\"Grue\",\"hours\":4}]");
        assertThat(lines()).as("only a machine: the people stay").containsExactlyInAnyOrder("Maçon 4x8", "Compacteur 1x6 40L", "Grue 1x4");
    }

    /** SC7: a loan is money. It is never proposed again, and our machine is not counted a second time. */
    @Test
    void aMachineLentToHim_isNotOurs_theSameDay() {
        send("\"machines\":[{\"name\":\"Compacteur\",\"hours\":8}]");
        jdbc.update("update site_day_line set lent_contract_id = ? where org_id = ?", contract, co.org);
        assertThat(JsonPath.<List<Object>>read(ok(app("GET", START, null)), "$.sites[0]..machines[?(@.count)]")).isEmpty();
        send("\"team\":[" + MASON + "],\"machines\":[{\"name\":\"Compacteur\",\"hours\":8}]");
        assertThat(lines()).containsExactly("Maçon 4x8", "Compacteur 1x8 LENT");
    }

    @Test
    void aContractOfAnotherChantier_orAWordNobodyKnows_isRefused() {
        UUID other = contract(otherSite, "CT-2", "ST-Ailleurs");
        assertThat(state("\"team\":[{\"trade\":\"Maçon\",\"count\":4,\"hours\":8,\"contractId\":\"" + other + "\"}]")).isEqualTo("rejected");
        assertThat(state("\"machines\":[{\"name\":\"Grue\",\"idle\":\"FATIGUE\"}]")).isEqualTo("rejected");
        assertThat(state("\"machines\":[{\"name\":\"Grue\"}]")).as("worked, but how long?").isEqualTo("rejected");
        assertThat(state("\"machines\":[]")).isEqualTo("rejected");
        assertThat(lines()).isEmpty();
    }

    private static final String MASON = "{\"trade\":\"Maçon\",\"count\":4,\"hours\":8}";

    private void send(String more) { assertThat(state(more)).isEqualTo("created"); }

    private String state(String more) {
        return JsonPath.read(ok(app("POST", ENTRIES, "{\"entries\":[{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"TEAM\"," + more + "}]}")), "$.results[0].state");
    }

    private List<String> lines() {
        return jdbc.queryForList("""
                select r.name || ' ' || trim(to_char(l.quantity, 'FM999')) || 'x' || trim(to_char(l.hours, 'FM990')) || coalesce(' ' || l.idle_reason, '') || coalesce(' ' || to_char(l.fuel_litres, 'FM999') || 'L', '')
                       || case when l.contract_id is not null then ' ST' else '' end || case when l.lent_contract_id is not null then ' LENT' else '' end
                  from site_day_line l join site_resource r on r.id = l.resource_id where l.org_id = ? order by l.position
                """, String.class, co.org);
    }

    private UUID contract(UUID site, String reference, String party) {
        UUID who = co.id("insert into party (org_id, type, name) values (?, 'SUB', ?) returning id", co.org, party);
        UUID id = co.id("insert into sub_contract (org_id, project_id, party_id, reference, title, price_basis, vat_rate, retention_rate, supply_rule, created_by) values (?, ?, ?, ?, 'Pose', 'HT', 19, 10, 'DEDUCT', ?) returning id",
                co.org, site, who, reference, co.gerant);
        jdbc.update("insert into sub_contract_line (org_id, contract_id, position, designation, unit, quantity, unit_price, created_by) values (?, ?, 1, 'Pose', 'ML', 10, 98765, ?)", co.org, id, co.gerant);
        return id;
    }

    private HttpResponse<String> app(String method, String path, String body) { return co.phone(token, method, path, body); }

    private static String example(String name) throws Exception { return Files.readString(Path.of("../contract/mobile/examples/" + name + ".json")); }

    private static Set<String> keys(String json, String list) {
        Set<String> out = new TreeSet<>();
        for (Map<String, Object> m : JsonPath.<List<Map<String, Object>>>read(json, "$.sites[0]." + list)) out.addAll(m.keySet());
        return out;
    }
}
