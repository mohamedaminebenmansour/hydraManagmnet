package tn.hydra.project.start;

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
import static tn.hydra.support.TestCompany.refused;

/** T62 (docs/modules/project/dossier-de-depart.md, DD1 to DD5): what is still missing on a chantier. Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class SiteStartTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final LocalDate today = LocalDate.now();
    private TestCompany co;
    private String gerant;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        gerant = co.signIn(co.gerant);
    }

    @Test
    void aNewChantier_missesEverything_thenNothing() {
        assertThat(missing(read(gerant))).as("in the order of the work; no « OPENING » line on a new chantier")
                .containsExactly("IDENTITY", "TEAM", "VISAS", "BORDEREAU", "MARKET", "CASH");
        assertThat(names(read(gerant), "IDENTITY")).containsExactly("CLIENT", "START", "END", "AMOUNT");
        assertThat(names(read(gerant), "VISAS")).as("nobody has these roles yet").contains("Chef de projet", "Finance").doesNotContain("Gérant");

        identity(today.minusDays(5));
        co.member("CHEF_PROJET");
        for (String role : List.of("FINANCE", "DIRECTION")) co.member(role);
        bordereau("DRAFT");
        assertThat(names(read(gerant), "BORDEREAU")).as("a draft is not enough, and is named").containsExactly("V1");
        jdbc.update("update bordereau_version set status = 'ACTIVE' where project_id = ?", co.site);
        market();
        UUID box = co.id("insert into cash_pot (org_id, type, project_id, name) values (?, 'PROJECT', ?, 'Caisse PRJ-A') returning id", co.org, co.site);
        String almost = read(gerant);
        assertThat(missing(almost)).containsExactly("CASH");
        assertThat(JsonPath.<String>read(almost, "$.missing[0].target")).isEqualTo(box.toString());
        jdbc.update("update cash_pot set holder_id = ? where id = ?", co.gerant, box);
        String full = read(gerant);
        assertThat(missing(full)).isEmpty();
        assertThat(JsonPath.<List<String>>read(full, "$.done")).containsExactly("IDENTITY", "TEAM", "VISAS", "BORDEREAU", "MARKET", "CASH");
    }

    @Test
    void aPersonWhoLeft_leavesTheChantierWithoutSomeoneToLeadIt() {
        UUID chief = co.member("CHEF_PROJET");
        assertThat(missing(read(gerant))).doesNotContain("TEAM");
        assertThat(names(read(gerant), "VISAS")).doesNotContain("Chef de projet");
        jdbc.update("update app_user set is_active = false where id = ?", chief);
        assertThat(missing(read(gerant))).contains("TEAM");
        assertThat(names(read(gerant), "VISAS")).contains("Chef de projet");
    }

    @Test
    void workDoneBeforeHydra_asksForTheStartingPosition() {
        identity(today.minusDays(200));
        bordereau("ACTIVE");
        UUID market = market();
        UUID contract = contract("CT-1", today.minusDays(120));
        contract("CT-2", today.minusDays(3));                                        // signed now: nothing before HYDRA
        String s = read(gerant);
        assertThat(missing(s)).contains("OPENING_MARKET", "OPENING_SUB");
        assertThat(names(s, "OPENING_MARKET")).containsExactly("M-1");
        assertThat(names(s, "OPENING_SUB")).containsExactly("CT-1");
        assertThat(JsonPath.<List<String>>read(s, "$.missing[?(@.code == 'OPENING_SUB')].target")).containsExactly(contract.toString());

        ok(co.put(gerant, "/api/markets/" + market + "/opening", "{\"asOf\":\"" + today.minusDays(10) + "\",\"number\":1,\"lines\":[{\"key\":\""
                + co.text("select article_key from bordereau_article where project_id = ?", co.site) + "\",\"quantity\":2}],\"received\":0,\"reason\":\"Travaux avant HYDRA\"}"));
        jdbc.update("""
                insert into sub_attachment (org_id, contract_id, number, period_end, status, validated_by, validated_at, created_by, opening, opening_paid, opening_supplied, opening_paid_for, opening_reason)
                values (?, ?, 1, ?, 'VALIDATED', ?, now(), ?, true, 0, 0, 0, 'Avant HYDRA')
                """, co.org, contract, today.minusDays(10), co.gerant, co.gerant);
        assertThat(JsonPath.<List<String>>read(read(gerant), "$.done")).contains("OPENING_MARKET", "OPENING_SUB");
    }

    @Test
    void notNeeded_keepsItsReasonAndItsName_andComesBack() {
        String cash = path(co.site) + "/CASH/skip";
        refused(co.put(gerant, cash, "{\"reason\":\" \"}"), 400, "START_REASON");
        String s = ok(co.put(gerant, cash, "{\"reason\":\"Tout est payé par la banque\"}"));
        assertThat(missing(s)).doesNotContain("CASH");
        assertThat(JsonPath.<String>read(s, "$.skipped[0].reason")).isEqualTo("Tout est payé par la banque");
        assertThat(JsonPath.<String>read(s, "$.skipped[0].by")).isEqualTo("MO-A");
        assertThat(ok(co.get(gerant, "/api/history/PROJECT?id=" + co.site))).contains("Tout est payé par la banque");

        assertThat(missing(ok(co.delete(gerant, cash)))).contains("CASH");
        assertThat(co.events(co.site)).contains("SITE_START_SKIPPED", "SITE_START_RESTORED");

        identity(today);
        refused(co.put(gerant, path(co.site) + "/IDENTITY/skip", "{\"reason\":\"Pas utile\"}"), 409, "START_NOT_MISSING");
    }

    @Test
    void eachPersonSeesOnlyWhatTheyMayComplete() {
        String chief = co.signIn(co.member("CHEF_PROJET"));
        assertThat(missing(read(chief))).contains("IDENTITY", "BORDEREAU", "MARKET").doesNotContain("CASH");
        assertThat(co.put(chief, path(co.site) + "/CASH/skip", "{\"reason\":\"Pas de caisse\"}").statusCode()).isEqualTo(403);

        String team = co.signIn(co.member("CHEF_CHANTIER"));
        assertThat(missing(read(team))).as("this person can complete nothing").isEmpty();
        assertThat(co.put(team, path(co.site) + "/IDENTITY/skip", "{\"reason\":\"Pas utile\"}").statusCode()).isEqualTo(403);

        assertThat(co.get(co.signIn(co.stranger()), path(co.site)).statusCode()).isEqualTo(403);
        TestCompany other = new TestCompany(jdbc, encoder, port);
        String foreign = other.signIn(other.gerant);
        assertThat(other.get(foreign, path(co.site)).statusCode()).isEqualTo(404);
        assertThat(other.put(foreign, path(co.site) + "/CASH/skip", "{\"reason\":\"Pas utile\"}").statusCode()).isEqualTo(404);
    }

    @Test
    void aClosedChantier_hasNoStartFile() {
        jdbc.update("update project set status = 'CLOTURE' where id = ?", co.site);
        String s = read(gerant);
        assertThat(missing(s)).isEmpty();
        assertThat(JsonPath.<List<String>>read(s, "$.done")).isEmpty();
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private void identity(LocalDate start) {
        jdbc.update("update project set client_name = 'MO-A', start_date = ?, end_date = ?, contract_value = 1000 where id = ?", start, today.plusDays(300), co.site);
    }

    private void bordereau(String status) {
        UUID v = co.id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'V1', ?) returning id", co.org, co.site, status);
        jdbc.update("insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit, quantity, unit_price) values (?, ?, array['Lot 1'], '1', 1, 'Fouille', 'M3', 10, 5)",
                co.org, v);
    }

    private UUID market() {
        UUID client = co.id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", co.org);
        return UUID.fromString(JsonPath.read(ok(co.post(gerant, "/api/markets", "{\"projectId\":\"" + co.site + "\",\"partyId\":\"" + client + "\",\"reference\":\"M-1\",\"vatRate\":19,"
                + "\"retentionRate\":10,\"retentionBase\":\"TTC\",\"rsRate\":1.5,\"vatWithholdingRate\":25,\"advanceAmount\":0,\"advanceRecoveryRate\":0}")), "$.id"));
    }

    private UUID contract(String reference, LocalDate signed) {
        UUID party = co.id("insert into party (org_id, type, name) values (?, 'SUB', ?) returning id", co.org, "ST " + reference);
        return co.id("insert into sub_contract (org_id, reference, title, project_id, party_id, signed_on, created_by) values (?, ?, 'Pose', ?, ?, ?, ?) returning id",
                co.org, reference, co.site, party, signed, co.gerant);
    }

    private static String path(UUID site) { return "/api/projects/" + site + "/start"; }

    private String read(String session) { return ok(co.get(session, path(co.site))); }

    private static List<String> missing(String json) { return JsonPath.read(json, "$.missing[*].code"); }

    private static List<String> names(String json, String code) { return JsonPath.<List<List<String>>>read(json, "$.missing[?(@.code == '" + code + "')].names").getFirst(); }
}
