package tn.hydra.stock;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

/** T444 (docs/modules/stock/gasoil-du-depot.md GD1 to GD7). 1 000 L in the store; the sheet says 170 L in our digger, 40 L in our roller lent to ST-A, 60 L in the digger of ST-A. Invented data only. */
class FuelFromStoreTest extends WebCompany {

    private static final String API = "/api/stock/fuel-exits";
    private String chef, keeper;
    private UUID gasoil, store, contract, hisParty;

    @BeforeEach
    void world() {
        chef = member("CHEF_CHANTIER", site);
        keeper = member("MAGASIN", site);
        UUID family = id("insert into item_family (org_id, prefix, name, unit, fuel) values (?, 'CAR', 'Carburant', 'L', true) returning id", org);
        gasoil = id("insert into stock_item (org_id, code, name, uom, family_id, identity_key, created_by) values (?, 'CAR-1', 'Gasoil', 'L', ?, 'g1', ?) returning id", org, family, gerantId);
        store = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt PRJ-A', ?) returning id", org, site, gerantId);
        id("insert into stock_move (org_id, move_type, qty, uom, item_id, to_location_id, project_id, move_date, created_by) values (?, 'IN', 1000, 'L', ?, ?, ?, ?::date, ?) returning id", org, gasoil, store, site, today.toString(), gerantId);
        hisParty = party("SUB", "ST-A");
        contract = id("insert into sub_contract (org_id, project_id, party_id, reference, title, price_basis, vat_rate, created_by) values (?, ?, ?, 'CT-1', 'Pose', 'TTC', 19, ?) returning id", org, site, hisParty, gerantId);
    }

    private static String machine(String name, int litres, String more) { return "{\"kind\":\"MACHINE\",\"name\":\"" + name + "\",\"quantity\":1,\"hours\":8,\"fuel\":" + litres + more + "}"; }

    private String ours() { return machine("Pelle 1", 170, ""); }

    private String all() { return ours() + "," + machine("Compacteur 1", 40, ",\"lentTo\":\"" + contract + "\"") + "," + machine("Pelle de ST-A", 60, ",\"contractId\":\"" + contract + "\""); }

    private UUID sheet(UUID id, Integer version, String lines, String from) {
        ok(form(chef, "/api/site-days", "sheet", "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"day\":\"" + today + "\",\"version\":" + version + ",\"lines\":[" + lines + "],\"works\":[]"
                + (from == null ? "" : ",\"fuelFrom\":\"" + from + "\"") + "}", "files", "image/png", 0));
        return id;
    }

    private HttpResponse<String> confirm(String who, UUID id, UUID day, UUID party, String more) {
        return post(who, API, "{\"id\":\"" + id + "\",\"dayId\":\"" + day + "\",\"partyId\":" + (party == null ? "null" : "\"" + party + "\"") + more + "}");
    }

    private String fromStore() { return ",\"locationId\":\"" + store + "\",\"itemId\":\"" + gasoil + "\""; }

    private List<Object> waits() { return JsonPath.read(ok(get(keeper, API)), "$[*].litres"); }

    private BigDecimal stock() {
        return jdbc.queryForObject("select sum(case when to_location_id = ? then qty else -qty end) from stock_move where item_id = ? and ? in (to_location_id, from_location_id)", BigDecimal.class, store, gasoil, store);
    }

    /** GD1 to GD4: said once on the sheet, proposed the next time, confirmed by the storekeeper; pressed twice, it leaves once. */
    @Test
    void theStorekeeperConfirms_once() {
        assertThat(text(ok(get(chef, "/api/site-days/start?projectId=" + site + "&day=" + today)), "$.fuelFrom")).isNull();
        UUID day = sheet(UUID.randomUUID(), null, ours(), "STORE");
        assertThat(text(ok(get(chef, "/api/site-days/start?projectId=" + site + "&day=" + today)), "$.fuelFrom")).isEqualTo("STORE");
        assertThat(num(ok(get(chef, "/api/site-days/" + day)), "$.fuel.toConfirm")).isEqualByComparingTo("170");
        assertThat(JsonPath.<List<Integer>>read(ok(get(keeper, "/api/home")), "$.lines[?(@.code == 'FUEL_EXIT')].count")).containsExactly(1);
        assertThat(stock()).as("nothing leaves before the storekeeper says so").isEqualByComparingTo("1000");
        String start = ok(get(keeper, API + "/start?dayId=" + day));
        assertThat(text(start, "$.stores[0].locationId")).isEqualTo(store.toString());
        assertThat(num(start, "$.stores[0].inStock")).isEqualByComparingTo("1000");
        UUID once = UUID.randomUUID();
        refused(confirm(keeper, once, day, null, ",\"expected\":150" + fromStore()), 409, "FUEL_EXIT_CHANGED");
        ok(confirm(keeper, once, day, null, ",\"expected\":170" + fromStore()));
        ok(confirm(keeper, once, day, null, ",\"expected\":170" + fromStore()));
        refused(confirm(keeper, UUID.randomUUID(), day, null, fromStore()), 404, "FUEL_EXIT_NOT_FOUND");
        assertThat(stock()).isEqualByComparingTo("830");
        assertThat(waits()).isEmpty();

        sheet(day, 0, machine("Pelle 1", 200, ""), null);
        assertThat(waits()).as("30 more on the sheet, by a sender who does not ask: only the 30").hasSize(1);
        assertThat(num(ok(get(keeper, API)), "$[0].litres")).isEqualByComparingTo("30");
        ok(confirm(keeper, UUID.randomUUID(), day, null, ",\"litres\":30,\"another\":true" + fromStore()));
        assertThat(stock()).isEqualByComparingTo("800");

        String move = jdbc.queryForObject("select stock_move_id::text from fuel_exit where litres = 30 and org_id = ?", String.class, org);
        ok(post(keeper, "/api/stock/moves/" + move + "/reverse", "{\"reason\":\"Erreur de dépôt\"}"));
        assertThat(num(ok(get(keeper, API)), "$[0].litres")).as("taken back: the question is open again").isEqualByComparingTo("30");
    }

    /** GD5: the exit was already written by hand: it is tied, not written again. A reason when nothing left. */
    @Test
    void writtenByHand_isNotCountedTwice() {
        UUID day = sheet(UUID.randomUUID(), null, ours(), "STORE");
        ok(form(keeper, "/api/stock/exits", "exit", "{\"id\":\"" + UUID.randomUUID() + "\",\"kind\":\"WORK\",\"locationId\":\"" + store + "\",\"day\":\"" + today + "\",\"lines\":[{\"itemId\":\"" + gasoil
                + "\",\"quantity\":175}],\"wholeSite\":true,\"receiver\":\"Ali\"}", "files", "image/png", 0));
        refused(confirm(keeper, UUID.randomUUID(), day, null, fromStore()), 409, "FUEL_ALREADY_OUT");
        String move = text(ok(get(keeper, API + "/start?dayId=" + day)), "$.already[0].moveId");
        ok(confirm(keeper, UUID.randomUUID(), day, null, ",\"moveId\":\"" + move + "\""));
        assertThat(stock()).isEqualByComparingTo("825");
        assertThat(waits()).isEmpty();

        sheet(day, 0, machine("Pelle 1", 200, ""), "STORE");
        refused(confirm(keeper, UUID.randomUUID(), day, null, ",\"moveId\":\"" + move + "\""), 409, "FUEL_EXIT_MOVE");
        ok(confirm(keeper, UUID.randomUUID(), day, null, ",\"reason\":\"Réservoir déjà plein la veille\""));
        assertThat(waits()).isEmpty();
        assertThat(stock()).isEqualByComparingTo("825");
    }

    /** GD6: the litres of our machine lent to him are on his account by the loan; those of HIS machine by the exit. Each litre once. */
    @Test
    void theSubcontractor_seesEachLitreOnce() {
        UUID day = sheet(UUID.randomUUID(), null, all(), "STORE");
        assertThat(waits()).hasSize(2);
        assertThat(num(ok(get(keeper, API + "/start?dayId=" + day)), "$.ask.litres")).as("170 + 40 lent").isEqualByComparingTo("210");
        assertThat(text(ok(get(keeper, API + "/start?dayId=" + day)), "$.ask.lentTo")).isEqualTo("ST-A");
        ok(confirm(keeper, UUID.randomUUID(), day, null, fromStore()));
        ok(confirm(keeper, UUID.randomUUID(), day, hisParty, fromStore()));
        assertThat(stock()).isEqualByComparingTo("730");
        String page = ok(get(gerant, "/api/subcontracts/" + contract));
        List<Object> litres = JsonPath.read(page, "$.handed[?(@.unit == 'L')].quantity");
        assertThat(litres.stream().map(x -> new BigDecimal(x.toString()).intValue())).containsExactlyInAnyOrder(40, 60);
        assertThat(page).as("no false warning of a double").doesNotContain("ne comptez pas les mêmes litres");
    }

    /** GD7: a station empties no store; its ticket is a proof, three at most, seen with the sheet. */
    @Test
    void theStation_itsTicket() {
        UUID day = sheet(UUID.randomUUID(), null, ours(), "STATION");
        assertThat(waits()).isEmpty();
        String door = "/api/site-days/" + day + "/fuel-ticket";
        ok(form(chef, door, "x", null, "file", "image/png", 1));
        refused(form(keeper, door, "x", null, "file", "image/png", 1), 403, "");
        refused(form(stranger(), door, "x", null, "file", "image/png", 1), 404, "DAY_NOT_FOUND");
        String ticket = text(ok(get(chef, "/api/site-days/" + day)), "$.fuel.tickets[0]");
        assertThat(get(keeper, "/api/site-days/fuel-tickets/" + ticket).statusCode()).isEqualTo(200);
        refused(get(stranger(), "/api/site-days/fuel-tickets/" + ticket), 404, "FUEL_TICKET_NOT_FOUND");
        sheet(day, 0, ours(), "STORE");
        refused(form(chef, door, "x", null, "file", "image/png", 1), 400, "FUEL_TICKET");
    }

    @Test
    void wrongPeople_andWrongWords() {
        UUID day = sheet(UUID.randomUUID(), null, ours(), "STORE");
        refused(get(member("COMPTABLE", site), API), 403, "");
        refused(confirm(stranger(), UUID.randomUUID(), day, null, fromStore()), 404, "FUEL_EXIT_NOT_FOUND");
        refused(confirm(member("MAGASIN", otherSite), UUID.randomUUID(), day, null, fromStore()), 404, "FUEL_EXIT_NOT_FOUND");
        refused(confirm(keeper, UUID.randomUUID(), day, null, ",\"reason\":\"x\""), 400, "FUEL_EXIT_REASON");
        refused(form(chef, "/api/site-days", "sheet", "{\"id\":\"" + day + "\",\"projectId\":\"" + site + "\",\"day\":\"" + today + "\",\"version\":0,\"lines\":[" + ours() + "],\"works\":[],\"fuelFrom\":\"X\"}", "files", "image/png", 0), 400, "FUEL_FROM");
    }
}
