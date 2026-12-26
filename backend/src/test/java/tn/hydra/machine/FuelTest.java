package tn.hydra.machine;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

/** T41 (docs/modules/stock/donne-et-pose.md GL5 to GL9, D309): the litres against the hours, and the store against the sheets. Invented data only. */
class FuelTest extends WebCompany {

    private String chef, works;
    private LocalDate month;

    /** Pelle 1: 12 L an hour the month before, then 340 L for 20 h: 240 expected, 100 to explain. */
    @BeforeEach
    void sheets() {
        chef = member("CHEF_CHANTIER", site);
        works = member("CONDUCTEUR", site);
        month = today.withDayOfMonth(1).minusMonths(1);
        sheet(site, month.minusMonths(1), dig("Pelle 1", 10, 120));
        sheet(site, month, dig("Pelle 1", 10, 170) + "," + dig("Camion 1", 10, null));
        sheet(site, month.plusDays(1), dig("Pelle 1", 10, 170) + "," + dig("Compacteur 1", 8, 40));
    }

    /** GL5: the machine is compared with its own other months, the page says so, and what cannot be compared is said too. */
    @Test
    void litres_areReadAgainstTheHours() {
        String page = page(works, "");
        assertThat(this.<String>of(page, "Pelle 1", "state")).isEqualTo("LEFT");
        assertThat(this.<String>of(page, "Pelle 1", "from")).isEqualTo("MONTHS");
        assertThat(figure(page, "Pelle 1", "expected")).isEqualTo(240);
        assertThat(figure(page, "Pelle 1", "gap")).isEqualTo(100);
        assertThat(this.<String>of(page, "Camion 1", "state")).as("hours and no litre: nothing is suspected").isEqualTo("NO_LITRES");
        assertThat(this.<String>of(page, "Compacteur 1", "state")).as("its first month").isEqualTo("NO_REF");
        assertThat(num(page, "$.open")).isEqualByComparingTo("1");
        assertThat(num(page, "$.toExplain")).isEqualByComparingTo("100");
        assertThat(num(page, "$.hours")).isEqualByComparingTo("38");
        assertThat(num(page, "$.litres")).isEqualByComparingTo("380");
        assertThat(num(page(works, "&status=LEFT"), "$.total")).isEqualByComparingTo("1");
        assertThat(get(works, "/api/machines/fuel/export?month=" + month).statusCode()).isEqualTo(200);

        ok(put(gerant, "/api/controls/FUEL_GAP", "{\"mode\":\"WARN\",\"fromAmount\":null,\"limit\":50}"));
        assertThat(this.<String>of(page(works, ""), "Pelle 1", "state")).as("the company accepts 50 %").isEqualTo("OK");
    }

    /** GL6: a figure typed by a person counts before the other months; it can be taken away again. */
    @Test
    void theFigureOfAPerson_comesFirst() {
        String machine = machine("Compacteur 1");
        ok(put(works, "/api/machines/" + machine + "/burns", "{\"litresPerHour\":4}"));
        assertThat(this.<String>of(page(works, ""), "Compacteur 1", "from")).isEqualTo("SAID");
        assertThat(this.<String>of(page(works, ""), "Compacteur 1", "state")).as("40 L, 32 expected: 25 % more").isEqualTo("LEFT");
        ok(put(works, "/api/machines/" + machine + "/burns", "{\"litresPerHour\":5}"));
        assertThat(this.<String>of(page(works, ""), "Compacteur 1", "state")).isEqualTo("OK");
        ok(put(works, "/api/machines/" + machine + "/burns", "{\"litresPerHour\":10}"));
        assertThat(this.<String>of(page(works, ""), "Compacteur 1", "state")).isEqualTo("LESS");
        assertThat(num(ok(get(works, "/api/machines/" + machine)), "$.machine.litresPerHour")).isEqualByComparingTo("10");
        ok(put(works, "/api/machines/" + machine + "/burns", "{\"litresPerHour\":null}"));
        assertThat(this.<String>of(page(works, ""), "Compacteur 1", "state")).isEqualTo("NO_REF");
        refused(put(works, "/api/machines/" + machine + "/burns", "{\"litresPerHour\":-1}"), 400, "MACHINE_BURNS");
        refused(put(member("MAGASIN", site), "/api/machines/" + machine + "/burns", "{\"litresPerHour\":5}"), 403, "");
        refused(put(stranger(), "/api/machines/" + machine + "/burns", "{\"litresPerHour\":5}"), 404, "MACHINE_NOT_FOUND");
    }

    /** GL7: one answer, written once; two people at once: the second is told; when the gap grows, the question comes back. */
    @Test
    void aPersonAnswers_andTheQuestionComesBackWhenTheGapGrows() {
        String machine = machine("Pelle 1");
        assertThat(ok(get(gerant, "/api/periods/review?month=" + month.toString().substring(0, 7)))).contains("Gasoil : 100 L à expliquer sur 1 ligne ce mois.");
        UUID once = UUID.randomUUID();
        refused(tell(works, UUID.randomUUID(), site, machine, 100, null, "x"), 400, "FUEL_REASON");
        refused(tell(works, UUID.randomUUID(), site, machine, 90, null, "Terrain dur"), 409, "FUEL_CHANGED");
        refused(tell(member("MAGASIN", site), UUID.randomUUID(), site, machine, 100, null, "Terrain dur"), 403, "");
        ok(tell(works, once, site, machine, 100, null, "Terrain dur, rocher"));
        ok(tell(works, once, site, machine, 100, null, "Terrain dur, rocher"));
        assertThat(jdbc.queryForObject("select count(*) from fuel_word where org_id = ?", Integer.class, org)).isEqualTo(1);
        refused(tell(chef, UUID.randomUUID(), site, machine, 100, null, "Je ne sais pas"), 409, "FUEL_ALREADY_TOLD");
        String page = page(works, "");
        assertThat(this.<String>of(page, "Pelle 1", "state")).isEqualTo("TOLD");
        assertThat(this.<String>of(page, "Pelle 1", "reason")).isEqualTo("Terrain dur, rocher");
        assertThat(ok(get(gerant, "/api/periods/review?month=" + month.toString().substring(0, 7)))).doesNotContain("Gasoil :");
        ok(tell(chef, UUID.randomUUID(), site, machine, 100, once.toString(), "Terrain dur, et une fuite"));
        assertThat(this.<String>of(page(works, ""), "Pelle 1", "reason")).as("a correction is a new line").isEqualTo("Terrain dur, et une fuite");

        sheet(site, month.plusDays(2), dig("Pelle 1", 5, 200));
        assertThat(this.<String>of(page(works, ""), "Pelle 1", "state")).as("240 L now").isEqualTo("LEFT");
        refused(tell(works, UUID.randomUUID(), site, machine("Camion 1"), 0, null, "Rien"), 409, "FUEL_NOTHING_LEFT");
    }

    /** GL8: litres that left the store and are on no sheet. Another chantier, another company: nothing is seen. */
    @Test
    void theStore_isReadAgainstTheSheets() {
        UUID family = id("insert into item_family (org_id, prefix, name, unit, fuel) values (?, 'CAR', 'Carburant', 'L', true) returning id", org);
        UUID gasoil = id("insert into stock_item (org_id, code, name, uom, family_id, identity_key, created_by) values (?, 'CAR-1', 'Gasoil', 'L', ?, 'g1', ?) returning id", org, family, gerantId);
        UUID store = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt PRJ-A', ?) returning id", org, site, gerantId);
        id("insert into stock_move (org_id, move_type, qty, uom, item_id, to_location_id, project_id, move_date, created_by) values (?, 'IN', 1000, 'L', ?, ?, ?, ?::date, ?) returning id", org, gasoil, store, site, month.toString(), gerantId);
        id("insert into stock_move (org_id, move_type, qty, uom, item_id, from_location_id, project_id, move_date, created_by) values (?, 'OUT', 600, 'L', ?, ?, ?, ?::date, ?) returning id", org, gasoil, store, site, month.plusDays(3).toString(), gerantId);
        String page = page(works, "");
        assertThat(figure(page, "Sorti du dépôt", "litres")).isEqualTo(600);
        assertThat(figure(page, "Sorti du dépôt", "expected")).isEqualTo(380);
        assertThat(figure(page, "Sorti du dépôt", "gap")).isEqualTo(220);
        assertThat(this.<String>of(page, "Sorti du dépôt", "state")).isEqualTo("LEFT");
        assertThat(num(page, "$.litres")).as("the same fuel is not counted twice").isEqualByComparingTo("380");
        ok(tell(works, UUID.randomUUID(), site, null, 220, null, "Groupe électrogène, sans fiche"));
        assertThat(this.<String>of(page(works, ""), "Sorti du dépôt", "state")).isEqualTo("TOLD");

        String elsewhere = member("CONDUCTEUR", otherSite);
        assertThat(num(page(elsewhere, ""), "$.total")).isEqualByComparingTo("0");
        refused(tell(elsewhere, UUID.randomUUID(), site, machine("Pelle 1"), 100, null, "Terrain dur"), 404, "FUEL_NOT_FOUND");
        String other = stranger();
        assertThat(num(page(other, ""), "$.total")).isEqualByComparingTo("0");
        refused(tell(other, UUID.randomUUID(), site, machine("Pelle 1"), 100, null, "Terrain dur"), 404, "FUEL_NOT_FOUND");
        refused(get(member("SOUS_TRAITANT", site), "/api/machines/fuel"), 403, "");
    }

    /** What a subcontractor brings burns his fuel: it is not on our page. */
    @Test
    void hisOwnMachine_isNotOurs() {
        UUID contract = id("insert into sub_contract (org_id, project_id, party_id, reference, title, price_basis, vat_rate, created_by) values (?, ?, ?, 'CT-1', 'Pose', 'TTC', 19, ?) returning id", org, site, party("SUB", "ST-A"), gerantId);
        jdbc.update("update site_day_line set contract_id = ? where org_id = ? and resource_id = ?::uuid", contract, org, machine("Pelle 1"));
        assertThat(JsonPath.<List<Object>>read(page(works, ""), "$.items[?(@.machine == 'Pelle 1')]")).isEmpty();
    }

    private String page(String who, String more) { return ok(get(who, "/api/machines/fuel?month=" + month + more)); }

    private <T> T of(String page, String machine, String field) { return JsonPath.<List<T>>read(page, "$.items[?(@.machine == '" + machine + "')]." + field).getFirst(); }

    private double figure(String page, String machine, String field) { return this.<Number>of(page, machine, field).doubleValue(); }

    private String machine(String name) { return jdbc.queryForObject("select id::text from site_resource where org_id = ? and name = ?", String.class, org, name); }

    private HttpResponse<String> tell(String who, UUID id, UUID project, String machine, int litres, String after, String reason) {
        return post(who, "/api/machines/fuel/words", "{\"id\":\"" + id + "\",\"projectId\":\"" + project + "\",\"machineId\":" + quoted(machine) + ",\"month\":\"" + month + "\",\"litres\":" + litres + ",\"after\":" + quoted(after)
                + ",\"reason\":\"" + reason + "\"}");
    }

    private static String quoted(String v) { return v == null ? "null" : "\"" + v + "\""; }

    private static String dig(String name, int hours, Integer litres) {
        return "{\"kind\":\"MACHINE\",\"name\":\"" + name + "\",\"quantity\":1,\"hours\":" + hours + (litres == null ? "" : ",\"fuel\":" + litres) + "}";
    }

    private void sheet(UUID project, LocalDate day, String lines) {
        ok(form(chef, "/api/site-days", "sheet", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + project + "\",\"day\":\"" + day + "\",\"version\":null,\"lines\":[" + lines + "],\"works\":[]}", "files", "image/png", 0));
    }
}
