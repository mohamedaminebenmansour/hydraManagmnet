package tn.hydra.warning;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.guard.Control;
import tn.hydra.support.WebCompany;

/** T385 (docs/modules/platform/trois-alertes.md WA1 to WA9): three warnings at most, each with its reason; « Pas utile » hides one and is counted. Invented data only. */
class WarningTest extends WebCompany {

    private UUID store, tube;
    private String works;

    /** 100 ML came; 90 left the store on three days, the first ten days ago. */
    @BeforeEach
    void store() {
        works = member("CONDUCTEUR", site);
        store = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt PRJ-A', ?) returning id", org, site, gerantId);
        tube = item("Tube DN 200");
        in(tube, 100, 20);
        out(tube, 30, 9);
        out(tube, 30, 5);
        out(tube, 30, 1);
    }

    @Test
    void stock_isSaid_withTheFactsItIsMadeFrom() {
        String p = page(works);
        assertThat(kinds(p)).containsExactly("STOCK_LOW");
        assertThat(text(p, "$.items[0].what")).isEqualTo("Tube DN 200");
        assertThat(num(p, "$.items[0].left")).isEqualByComparingTo("10");
        assertThat(num(p, "$.items[0].perDay")).as("90 in 10 days").isEqualByComparingTo("9");
        assertThat(text(p, "$.items[0].reason")).isEqualTo("Reste 10 ML : un jour environ. Il en sort 9 ML par jour depuis 10 jours.");

        ok(put(gerant, "/api/controls/STOCK_LOW", "{\"mode\":\"WARN\",\"fromAmount\":null,\"limit\":1}"));
        assertThat(kinds(page(works))).as("the company asks one day only").isEmpty();
        ok(put(gerant, "/api/controls/STOCK_LOW", "{\"mode\":\"WARN\",\"fromAmount\":null,\"limit\":5}"));
        ok(put(gerant, "/api/controls/STOCK_LOW", "{\"mode\":\"OFF\",\"fromAmount\":null,\"limit\":5}"));
        assertThat(kinds(page(works))).as("the company does not want it").isEmpty();
        refused(put(gerant, "/api/controls/STOCK_LOW", "{\"mode\":\"BLOCK\",\"fromAmount\":null,\"limit\":5}"), 400, "CONTROL_WARN_ONLY");
    }

    /** WA3: two exits say no rhythm, an old one neither, a move taken back never left, and what is already asked for is known. */
    @Test
    void stock_isSilent_whenNobodyCanSay_orSomebodyAlreadyAsked() {
        UUID valve = item("Vanne DN 200");
        in(valve, 10, 20);
        out(valve, 4, 5);
        UUID back = out(valve, 4, 2);
        out(valve, 1, 2);
        id("insert into stock_move (org_id, move_type, qty, uom, move_date, to_location_id, item_id, project_id, created_by, reverses_id) values (?, 'IN', 4, 'U', current_date, ?, ?, ?, ?, ?) returning id", org, store, valve, site, gerantId, back);
        assertThat(JsonPath.<List<String>>read(page(works), "$.items[*].what")).containsExactly("Tube DN 200");

        id("insert into site_request (id, org_id, project_id, kind, what, item_id, quantity, unit, asked_by, captured_at) values (gen_random_uuid(), ?, ?, 'MATERIAL', 'Tube DN 200', ?, 50, 'ML', ?, now()) returning id", org, site, tube, gerantId);
        assertThat(kinds(page(works))).as("already asked for").isEmpty();
    }

    @Test
    void fuelAndMachines_eachWithItsReason_andThreeAtMost() {
        LocalDate month = today.getDayOfMonth() > 7 ? today.withDayOfMonth(1) : today.withDayOfMonth(1).minusMonths(1);
        UUID digger = machine("Pelle 1"), truck = machine("Camion 1"), roller = machine("Compacteur 1"), down = machine("Grue 1");
        sheet(month.minusMonths(1), digger, 10, 120);
        sheet(month, digger, 20, 340);
        broken(digger);
        sheet(today.minusDays(12), truck, 8, null);
        sheet(today.minusDays(11), down, 8, null);
        assertThat(kinds(page(works))).as("the chantier wrote one other day only: nobody can say").doesNotContain("MACHINE_SILENT");
        sheet(today.minusDays(9), roller, 8, null);
        sheet(today.minusDays(1), machine("Niveleuse 1"), 8, null);
        sheet(today, machine("Niveleuse 1"), 8, null);
        broken(down);

        String p = page(works);
        assertThat(kinds(p)).as("one of each kind first").containsExactly("STOCK_LOW", "FUEL_GAP", "MACHINE_SILENT");
        assertThat(num(p, "$.more")).as("Compacteur 1 waits behind; Grue 1 is stopped and declared").isEqualByComparingTo("1");
        assertThat(text(p, "$.items[1].reason")).isEqualTo("340 L pour 20 h : d'habitude 240 L.");
        assertThat(text(p, "$.items[2].what")).as("the longest silence first").isEqualTo("Camion 1");
        assertThat(num(p, "$.items[2].days")).isEqualByComparingTo("12");

        useless(works, p, 2, 204);
        p = page(works);
        assertThat(text(p, "$.items[2].what")).as("the next one takes its place").isEqualTo("Compacteur 1");
        sheet(today.minusDays(8), truck, 8, null);
        assertThat(num(page(works), "$.more")).as("a new sheet, then silent again: it comes back").isEqualByComparingTo("1");
    }

    /** WA6, WA7: for this person only, as long as nothing changed; counted; taken back. */
    @Test
    void useless_hidesIt_andIsCounted() {
        String p = page(works);
        useless(works, p, 0, 204);
        useless(works, p, 0, 204);
        assertThat(kinds(page(works))).isEmpty();
        assertThat(kinds(page(gerant))).as("another person still reads it").containsExactly("STOCK_LOW");
        assertThat(counted()).isEqualTo(1);
        refused(post(works, "/api/warnings/useless", said(p, 0).replace(site.toString(), otherSite.toString())), 404, "WARNING_GONE");
        refused(post(works, "/api/warnings/useless", "{\"kind\":\"STOCK_LOW\"}"), 400, "WARNING_INCOMPLETE");

        assertThat(post(works, "/api/warnings/back", said(p, 0)).statusCode()).isEqualTo(204);
        assertThat(kinds(page(works))).containsExactly("STOCK_LOW");
        assertThat(counted()).isZero();
        refused(post(works, "/api/warnings/back", said(p, 0)), 404, "WARNING_GONE");

        useless(works, p, 0, 204);
        in(tube, 20, 0);
        out(tube, 25, 0);
        assertThat(kinds(page(works))).as("a delivery came, and it is low again").containsExactly("STOCK_LOW");
    }

    @Test
    void eachPerson_readsTheirChantiers_byTheirRight() {
        assertThat(kinds(page(member("CONDUCTEUR", otherSite)))).as("not their chantier").isEmpty();
        assertThat(kinds(page(stranger()))).isEmpty();
        refused(post(stranger(), "/api/warnings/useless", said(page(works), 0)), 404, "WARNING_GONE");
        refused(get(member("COMPTABLE_EXT", site), "/api/warnings"), 403, "");
    }

    /** WA1: never one kind alone when another one has something to say. */
    @Test
    void three_areTakenInTurn() {
        var a = one(Control.STOCK_LOW);
        var b = one(Control.MACHINE_SILENT);
        assertThat(WarningQuery.three(List.of(List.of(a, a, a, a), List.of(b)))).isEqualTo(new WarningQuery.Page(List.of(a, b, a), 2));
        assertThat(WarningQuery.three(List.of(List.of(), List.of(b)))).isEqualTo(new WarningQuery.Page(List.of(b), 0));
        assertThat(WarningQuery.three(List.of())).isEqualTo(new WarningQuery.Page(List.of(), 0));
    }

    private WarningQuery.Warning one(Control c) { return new WarningQuery.Warning(c, site, "PRJ-A", tube, "x", "m", "r", null, null, null, null, null, null, null); }

    private String page(String person) { return ok(get(person, "/api/warnings")); }

    private static List<String> kinds(String page) { return JsonPath.read(page, "$.items[*].kind"); }

    private int counted() { return JsonPath.<List<Integer>>read(ok(get(gerant, "/api/controls")), "$..[?(@.code == 'STOCK_LOW')].useless").getFirst(); }

    private void useless(String person, String page, int at, int status) { assertThat(post(person, "/api/warnings/useless", said(page, at)).statusCode()).isEqualTo(status); }

    private static String said(String page, int at) {
        String one = "$.items[" + at + "].";
        return "{\"kind\":\"%s\",\"projectId\":\"%s\",\"subjectId\":\"%s\",\"mark\":\"%s\"}".formatted(text(page, one + "kind"), text(page, one + "projectId"), text(page, one + "subjectId"), text(page, one + "mark"));
    }

    private UUID item(String name) { return id("insert into stock_item (org_id, code, name, uom, created_by) values (?, ?, ?, 'ML', ?) returning id", org, name, name, gerantId); }

    private void in(UUID item, int qty, int daysAgo) {
        id("insert into stock_move (org_id, move_type, qty, uom, move_date, to_location_id, item_id, project_id, created_by) values (?, 'IN', ?, 'ML', ?, ?, ?, ?, ?) returning id", org, qty, Date.valueOf(today.minusDays(daysAgo)), store, item, site, gerantId);
    }

    private UUID out(UUID item, int qty, int daysAgo) {
        return id("insert into stock_move (org_id, move_type, qty, uom, move_date, from_location_id, item_id, project_id, created_by) values (?, 'OUT', ?, 'ML', ?, ?, ?, ?, ?) returning id", org, qty, Date.valueOf(today.minusDays(daysAgo)), store, item, site, gerantId);
    }

    private void broken(UUID machine) {
        id("insert into machine_breakdown (id, org_id, resource_id, project_id, started_on, what, reported_by) values (gen_random_uuid(), ?, ?, ?, current_date - 10, 'Flexible', ?) returning id", org, machine, site, gerantId);
    }

    private UUID machine(String name) {
        return jdbc.queryForList("select id from site_resource where org_id = ? and name = ?", UUID.class, org, name).stream().findFirst()
                .orElseGet(() -> id("insert into site_resource (org_id, kind, name, created_by) values (?, 'MACHINE', ?, ?) returning id", org, name, gerantId));
    }

    private void sheet(LocalDate day, UUID machine, int hours, Integer litres) {
        UUID d = jdbc.queryForList("select id from site_day where project_id = ? and day = ?", UUID.class, site, Date.valueOf(day)).stream().findFirst()
                .orElseGet(() -> id("insert into site_day (id, org_id, project_id, day, created_by) values (gen_random_uuid(), ?, ?, ?, ?) returning id", org, site, Date.valueOf(day), gerantId));
        id("insert into site_day_line (org_id, day_id, position, resource_id, quantity, hours, fuel_litres) values (?, ?, (select count(*) + 1 from site_day_line where day_id = ?), ?, 1, ?, ?) returning id", org, d, d, machine, hours, litres);
    }
}
