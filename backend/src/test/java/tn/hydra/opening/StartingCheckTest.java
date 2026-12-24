package tn.hydra.opening;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.ServerTest;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T118 (docs/modules/platform/soldes-de-depart.md SV1 to SV6): a balance from before HYDRA stays « non vérifié » until another person compared it with a paper. Fake data only. */
class StartingCheckTest extends ServerTest {

    private static final String API = "/api/starting-balances", PROOF = "{\"version\":%d,\"proof\":\"Attachement n°4 signé\"}";
    private UUID gerant, manager, site, contract, attachment;
    private String owner, manages;

    @BeforeEach
    void data() {
        gerant = company("SOC-A");
        site = project("PRJ-A", gerant);
        manager = user("CHEF_PROJET", false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, manager);
        UUID st = id("insert into party (org_id, type, name) values (?, 'SUB', 'ST-1') returning id", org);
        contract = id("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, 'CT-1', 'Pose', ?, ?, ?) returning id", org, site, st, gerant);
        attachment = opening(contract, manager);
        owner = signIn(gerant);
        manages = signIn(manager);
    }

    private UUID opening(UUID contract, UUID by) {
        return id("""
                insert into sub_attachment (org_id, contract_id, number, period_end, created_by, opening, opening_paid, opening_supplied, opening_paid_for, status, validated_by, validated_at)
                values (?, ?, 4, current_date - 20, ?, true, 20000, 3000, 1000, 'VALIDATED', ?, now()) returning id
                """, org, contract, by, by);
    }

    private HttpResponse<String> check(String who, UUID ref, int version) { return post(who, API + "/SUB/" + ref + "/check", PROOF.formatted(version)); }

    private static String first(String body, String path) { return String.valueOf(JsonPath.<Object>read(body, "$.items[0]." + path)); }

    @Test
    void anotherPersonVerifiesIt_andTheMarkGoesAway() {
        String list = ok(get(manages, API + "?target=" + contract));
        assertThat(first(list, "checked")).isEqualTo("false");
        assertThat(first(list, "facts[0].amount")).startsWith("20000");
        assertThat(first(list, "mayCheck")).as("he typed it himself").isEqualTo("false");
        assertThat(check(manages, attachment, 0).body()).contains("START_OTHER_PERSON");
        assertThat(ok(get(owner, "/api/home"))).contains("START_CHECK");
        refused(post(owner, API + "/SUB/" + attachment + "/check", "{\"version\":0,\"proof\":\" \"}"), 400, "START_PROOF");

        ok(check(owner, attachment, 0));
        ok(check(owner, attachment, 0));
        list = ok(get(manages, API));
        assertThat(first(list, "checked")).isEqualTo("true");
        assertThat(first(list, "proof")).isEqualTo("Attachement n°4 signé");
        assertThat(JsonPath.<Integer>read(list, "$.unchecked")).isZero();
        assertThat(ok(get(owner, "/api/home"))).doesNotContain("START_CHECK");
        assertThat(JsonPath.<List<Object>>read(ok(get(owner, API + "?state=TODO")), "$.items")).isEmpty();
        assertThat(get(owner, API + "/export").statusCode()).isEqualTo(200);
    }

    @Test
    void aCorrectedBalance_isNotVerifiedAnyMore() {
        ok(check(owner, attachment, 0));
        jdbc.update("update sub_attachment set opening_paid = 21000, opening_reason = 'Un bon oublié', version = version + 1 where id = ?", attachment);
        assertThat(first(ok(get(owner, API)), "checked")).isEqualTo("false");
        assertThat(check(owner, attachment, 0).body()).as("the amount read is the old one").contains("START_CHANGED");
        ok(check(owner, attachment, 1));
        assertThat(jdbc.queryForObject("select count(*) from starting_check where org_id = ?", Integer.class, org)).as("the first one stays in the history").isEqualTo(2);
    }

    @Test
    void theMarkComesBack_withAReason() {
        ok(check(owner, attachment, 0));
        String undo = API + "/SUB/" + attachment + "/undo";
        refused(post(owner, undo, "{\"reason\":\"\"}"), 400, "START_REASON");
        ok(post(owner, undo, "{\"reason\":\"Mauvais papier\"}"));
        assertThat(first(ok(get(owner, API)), "checked")).isEqualTo("false");
        assertThat(post(owner, undo, "{\"reason\":\"Encore\"}").body()).contains("START_NOT_CHECKED");
    }

    @Test
    void theFourKinds_areInOneList_eachWithItsOwnRight() {
        UUID client = id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", org);
        UUID market = id("insert into mkt_market (org_id, project_id, party_id, reference, created_by) values (?, ?, ?, 'M-1', ?) returning id", org, site, client, gerant);
        id("""
                insert into mkt_decompte (org_id, market_id, number, period_end, created_by, opening, opening_received, works_ht, net, status, issued_by, issued_at)
                values (?, ?, 3, current_date - 20, ?, true, 9000, 9000, 9000, 'ISSUED', ?, now()) returning id
                """, org, market, gerant, gerant);
        UUID box = id("insert into cash_pot (org_id, type, project_id, name) values (?, 'PROJECT', ?, 'Caisse PRJ-A') returning id", org, site);
        UUID bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'Compte A', 'Banque A') returning id", org);
        UUID count = id("insert into cash_count (org_id, pot_id, number, kind, status, expected_amount, counted_amount, counted_by, counted_at) values (?, ?, 'CC-1', 'REGULAR', 'COUNTED', 0, 500, ?, now()) returning id", org, box, gerant);
        id("insert into cash_gap (org_id, pot_id, source, count_id, amount, status, decision, decided_by, decided_at) values (?, ?, 'COUNT', ?, 500, 'DECIDED', 'OPENING', ?, now()) returning id",
                org, box, count, gerant);
        id("insert into bank_statement (org_id, pot_id, file_name, file_sha256, first_date, opening_balance, imported_by) values (?, ?, 'a.xlsx', repeat('a', 64), current_date, 7000, ?) returning id", org, bank, gerant);

        assertThat(JsonPath.<List<String>>read(ok(get(owner, API)), "$.items[*].kind")).containsExactlyInAnyOrder("SUB", "MARKET", "BOX", "BANK");
        assertThat(JsonPath.<List<String>>read(ok(get(member("CONDUCTEUR", site), API)), "$.items[*].kind")).as("reads the contracts and the box of the site, no bank").contains("SUB", "MARKET").doesNotContain("BANK");
        assertThat(JsonPath.<Integer>read(ok(get(owner, API + "?kind=BANK")), "$.total")).isEqualTo(1);
    }

    @Test
    void anotherCompany_andWhoSeesNoMoney_getNothing() {
        assertThat(get(member("QA", site), API).statusCode()).isEqualTo(403);
        UUID mine = attachment;
        String stranger = signIn(company("SOC-B"));
        assertThat(JsonPath.<Integer>read(ok(get(stranger, API)), "$.all")).isZero();
        assertThat(check(stranger, mine, 0).statusCode()).isEqualTo(404);
    }
}
