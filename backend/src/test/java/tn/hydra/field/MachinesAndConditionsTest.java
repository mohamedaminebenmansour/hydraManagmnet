package tn.hydra.field;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.ServerTest;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T116 (docs/modules/field/feuille-du-jour.md FJ12 to FJ16): machines ours or hired, litres, whose people, conditions of the day. Fake data only. */
class MachinesAndConditionsTest extends ServerTest {

    private final LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis"));
    private UUID site, article, supplier, contract;
    private String chef, owner;

    @BeforeEach
    void data() {
        UUID gerant = company("SOC-A");
        site = project("PRJ-A", gerant);
        article = id("insert into project_article (org_id, project_id) values (?, ?) returning id", org, site);
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'V1', 'ACTIVE') returning id", org, site);
        jdbc.update("""
                insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit_raw, unit, quantity, unit_price, article_id)
                values (?, ?, array['Lot 1'], '101', 1, 'Pose PEHD', 'ML', 'ML', 400, 20, ?)
                """, org, v, article);
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'Loueur A') returning id", org);
        UUID st = id("insert into party (org_id, type, name) values (?, 'SUB', 'ST-1') returning id", org);
        contract = contract("CT-1", site, st, gerant);
        chef = member("CHEF_CHANTIER", site);
        owner = signIn(gerant);
    }

    private UUID contract(String reference, UUID project, UUID party, UUID by) {
        return id("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, ?, 'Pose', ?, ?, ?) returning id", org, reference, project, party, by);
    }

    private String sheet(UUID id, Integer version, String conditions, String... lines) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"day\":\"" + today + "\",\"version\":" + version + ",\"lines\":[" + String.join(",", lines) + "],\"works\":[]"
                + (conditions == null ? "" : ",\"conditions\":" + conditions) + "}";
    }

    private String worked(String kind, String name, int quantity, int hours, String fuel, UUID team) {
        return "{\"kind\":\"" + kind + "\",\"name\":\"" + name + "\",\"quantity\":" + quantity + ",\"hours\":" + hours + ",\"articleId\":\"" + article + "\",\"fuel\":" + fuel
                + ",\"contractId\":" + (team == null ? null : "\"" + team + "\"") + "}";
    }

    private HttpResponse<String> send(String json) { return form(chef, "/api/site-days", "sheet", json, "files", "image/png", 0); }

    private String start() { return ok(get(chef, "/api/site-days/start?projectId=" + site + "&day=" + today)); }

    private static String condition(String start, String label) { return JsonPath.<List<String>>read(start, "$.conditions[?(@.label == '" + label + "')].id").getFirst(); }

    @Test
    void theHoursOfASubcontractor_areCounted_neverPricedWithOurCost() {
        ok(send(sheet(UUID.randomUUID(), null, null, worked("PEOPLE", "Poseur", 2, 8, null, null), worked("PEOPLE", "Poseur", 3, 8, null, contract), worked("MACHINE", "Pelle 1", 1, 6, "85.5", null))));
        String poseur = JsonPath.<List<String>>read(ok(get(owner, "/api/site-days/resources")), "$[?(@.name == 'Poseur')].id").getFirst();
        ok(put(owner, "/api/site-days/resources/" + poseur, "{\"name\":\"Poseur\",\"hourCost\":10,\"archived\":false}"));

        String page = ok(get(owner, "/api/projects/" + site + "/articles/" + article));
        assertThat(JsonPath.<Number>read(page, "$.time.peopleHours").doubleValue()).isEqualTo(40);
        assertThat(JsonPath.<Number>read(page, "$.time.teamHours").doubleValue()).isEqualTo(24);
        assertThat(JsonPath.<Number>read(page, "$.time.amount").doubleValue()).as("2 people of ours × 8 h × 10").isEqualTo(160);
        assertThat(JsonPath.<Number>read(page, "$.time.withoutCost").intValue()).as("only our machine").isEqualTo(1);
        assertThat(JsonPath.<Number>read(page, "$.time.fuel").doubleValue()).isEqualTo(85.5);
    }

    @Test
    void litres_areForAMachine_andATeam_hasAContractOnThisChantier() {
        assertThat(JsonPath.<List<String>>read(start(), "$.teams[*].label")).containsExactly("ST-1");
        assertThat(start()).as("no amount of a contract").doesNotContain("unitPrice");
        refused(send(sheet(UUID.randomUUID(), null, null, worked("PEOPLE", "Poseur", 2, 8, "10", null))), 400, "LINE_FUEL");
        refused(send(sheet(UUID.randomUUID(), null, null, worked("MACHINE", "Pelle 1", 1, 8, "6000", null))), 400, "LINE_FUEL");
        UUID by = jdbc.queryForObject("select created_by from sub_contract where id = ?", UUID.class, contract);
        UUID elsewhere = contract("CT-2", project("PRJ-B", by), jdbc.queryForObject("select party_id from sub_contract where id = ?", UUID.class, contract), by);
        refused(send(sheet(UUID.randomUUID(), null, null, worked("PEOPLE", "Poseur", 2, 8, null, elsewhere))), 400, "CONTRACT_UNKNOWN");
    }

    @Test
    void theConditions_areTheWordsOfTheCompany_andAnOldSheetKeepsItsWords() {
        String start = start();
        String rock = condition(start, "Roche"), rain = condition(start, "Pluie");
        UUID day = UUID.randomUUID();
        String line = worked("PEOPLE", "Poseur", 2, 8, null, null);
        ok(send(sheet(day, null, "[\"" + rock + "\",\"" + rain + "\"]", line)));
        ok(send(sheet(day, 0, null, line)));
        assertThat(JsonPath.<List<String>>read(start(), "$.today.conditions[*].label")).as("a phone that does not know them erases nothing").containsExactly("Roche", "Pluie");

        assertThat(delete(owner, "/api/site-days/conditions/" + rock).statusCode()).isEqualTo(204);
        ok(post(owner, "/api/site-days/conditions", "{\"family\":\"GROUND\",\"label\":\"Remblai\"}"));
        refused(post(owner, "/api/site-days/conditions", "{\"family\":\"GROUND\",\"label\":\"remblai\"}"), 409, "CONDITION_EXISTS");
        String after = start();
        assertThat(JsonPath.<List<String>>read(after, "$.conditions[*].label")).contains("Remblai").doesNotContain("Roche");
        assertThat(JsonPath.<List<String>>read(after, "$.today.conditions[*].label")).contains("Roche");
        ok(send(sheet(day, 1, "[]", line)));
        assertThat(JsonPath.<List<String>>read(start(), "$.today.conditions[*]")).isEmpty();
        refused(send(sheet(day, 2, "[\"" + UUID.randomUUID() + "\"]", line)), 400, "CONDITION_UNKNOWN");
    }

    @Test
    void aMachine_isWrittenBeforeAnySheet_oursOrHiredFromASupplier() {
        assertThat(post(owner, "/api/site-days/resources", "{\"kind\":\"MACHINE\",\"name\":\"Pelle 20 t\"}").statusCode()).isEqualTo(204);
        refused(post(owner, "/api/site-days/resources", "{\"kind\":\"MACHINE\",\"name\":\"pelle 20 t\"}"), 409, "RESOURCE_EXISTS");
        String id = JsonPath.<List<String>>read(ok(get(owner, "/api/site-days/resources")), "$[*].id").getFirst();
        String hired = "{\"name\":\"Pelle 20 t\",\"archived\":false,\"origin\":\"%s\",\"supplierId\":\"" + supplier + "\"}";
        refused(put(owner, "/api/site-days/resources/" + id, hired.formatted("OWN")), 400, "RESOURCE_ORIGIN");
        ok(put(owner, "/api/site-days/resources/" + id, hired.formatted("HIRED")));
        assertThat(JsonPath.<String>read(ok(get(owner, "/api/site-days/resources")), "$[0].supplier")).isEqualTo("Loueur A");
        refused(put(owner, "/api/site-days/resources/" + id, hired.formatted("HIRED").replace(supplier.toString(), UUID.randomUUID().toString())), 400, "RESOURCE_SUPPLIER");
        refused(get(chef, "/api/site-days/conditions"), 403, "");
        refused(post(chef, "/api/site-days/resources", "{\"kind\":\"MACHINE\",\"name\":\"Camion\"}"), 403, "");
    }

    @Test
    void anotherCompany_seesNoneOfIt() {
        String word = condition(start(), "Roche");
        String other = signIn(company("SOC-B"));
        assertThat(ok(get(other, "/api/site-days/conditions"))).doesNotContain(word);
        assertThat(delete(other, "/api/site-days/conditions/" + word).statusCode()).isEqualTo(404);
        assertThat(ok(get(other, "/api/site-days/resources"))).isEqualTo("[]");
    }
}
