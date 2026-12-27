package tn.hydra.subcontract;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.TestCompany;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T168 (docs/modules/field/feuille-du-jour.md FJ17, docs/modules/subcontract/qui-apporte-quoi.md QA-8 to QA-11): ours, lent to him. Invented data only. */
class LentToHimTest extends WebCompany {

    private UUID st;
    private String contract, chef;

    @BeforeEach
    void contract() {
        st = party("SUB", "ST-1");
        contract = text(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"ST-A-1\",\"title\":\"Pose\",\"projectId\":\"" + site + "\",\"partyId\":\"" + st
                + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":0,\"advanceCapRate\":10,\"supplyRule\":\"DEDUCT\",\"note\":null,"
                + "\"lines\":[{\"designation\":\"Pose\",\"unit\":\"ML\",\"quantity\":1000,\"unitPrice\":100}]}")), "$.id");
        chef = member("CHEF_CHANTIER", site);
    }

    /** « Done »: 20 h of excavator at 90 = 1 800, proposed once, with its day and its author; offered instead, it is not deducted. */
    @Test
    void twentyHoursAt90_areProposedOnce_andCountEverywhereTheSame() {
        terms("MACHINE:DEDUCT:90:heure");
        ok(sheet(UUID.randomUUID(), today, null, lent("MACHINE", "Pelle 1", 2, "10", null)));
        String page = page();
        assertThat(num(page, "$.handed.length()")).isEqualByComparingTo("1");
        assertThat(num(page, "$.handed[0].amount")).isEqualByComparingTo("1800");
        assertThat(text(page, "$.handed[0].date")).isEqualTo(today.toString());
        assertThat(text(page, "$.handed[0].who")).isNotBlank();
        assertThat(num(page, "$.account.supplied")).as("proposed is not deducted").isEqualByComparingTo("0");
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, "/api/home")), "$.lines[?(@.code == 'SUB_DECIDE')].target")).containsExactly(contract);

        refused(link(ref(), "80"), 409, "SUB_CHARGE_PRICE_FIXED");
        String id = text(ok(link(ref(), "90")), "$.id");
        assertThat(num(page(), "$.handed.length()")).isEqualByComparingTo("0");
        assertThat(num(page(), "$.account.supplied")).isEqualByComparingTo("1800");
        assertThat(num(page(), "$.account.left")).isEqualByComparingTo("-1800");
        assertThat(jdbc.queryForObject("select hydra_sub_left(?::uuid, null)", java.math.BigDecimal.class, contract)).as("what the payment form reads").isEqualByComparingTo("-1800");
        assertThat(jdbc.queryForObject("select sum(ht) from sub_cost where contract_id = ?::uuid", java.math.BigDecimal.class, contract)).as("what « Coûts » reads").isEqualByComparingTo("-1800");
        assertThat(get(gerant, "/api/subcontracts/" + contract + "/statement.pdf").statusCode()).isEqualTo(200);

        refused(decide(id, "OFFERED", null, 0), 409, "SUB_CHARGE_REASON");
        ok(decide(id, "OFFERED", "Accord du chef de projet", 0));
        assertThat(num(page(), "$.account.supplied")).isEqualByComparingTo("0");
        assertThat(num(page(), "$.account.offered")).isEqualByComparingTo("1800");
    }

    /** The trap: written again, a sheet makes new lines. The deduction stays, once, with the hours it was made with, and the page says that the sheet changed. */
    @Test
    void aSheetWrittenAgain_neverCountsTwice_andNeverChangesMoneyBySilence() {
        terms("MACHINE:DEDUCT:90:h");
        UUID id = UUID.randomUUID();
        ok(sheet(id, today, null, lent("MACHINE", "Pelle 1", 1, "8", null)));
        ok(link(ref(), "90"));
        ok(sheet(id, today, 0, lent("MACHINE", "Pelle 1", 1, "8", null)));
        assertThat(num(page(), "$.handed.length()")).isEqualByComparingTo("0");
        assertThat(JsonPath.<Object>read(page(), "$.charges[0].sheetNow")).isNull();
        ok(sheet(id, today, 1, lent("MACHINE", "Pelle 1", 1, "6", null)));
        assertThat(num(page(), "$.account.supplied")).isEqualByComparingTo("720");
        assertThat(num(page(), "$.charges[0].sheetNow")).isEqualByComparingTo("6");
        String charge = text(page(), "$.charges[0].id");
        ok(delete(gerant, "/api/subcontracts/charges/" + charge + "?version=0"));
        assertThat(num(page(), "$.handed[0].amount")).as("taken off, the sheet of today is proposed").isEqualByComparingTo("540");
        ok(link(ref(), "90"));
        ok(sheet(id, today, 2, "{\"kind\":\"PEOPLE\",\"name\":\"Maçon\",\"quantity\":1,\"hours\":8}"));
        assertThat(num(page(), "$.charges[0].sheetNow")).isEqualByComparingTo("0");
    }

    /** Machine, driver, fuel, other people: each follows its own row of the contract. */
    @Test
    void eachThingFollowsItsRow_andOnePressLinksWhatNeedsNoQuestion() {
        terms("MACHINE:DEDUCT:90:heure", "DRIVER:FREE", "FUEL:DEDUCT:2.205:litre");
        ok(sheet(UUID.randomUUID(), today, null, lent("MACHINE", "Pelle 1", 1, "8", "33.333") + "," + lent("PEOPLE", "Chauffeur", 1, "8", null) + "," + lent("PEOPLE", "Manœuvre", 3, "8", null)
                + ",{\"kind\":\"MACHINE\",\"name\":\"Camion\",\"quantity\":1,\"hours\":8}"));
        String page = page();
        assertThat(JsonPath.<List<String>>read(page, "$.handed[?(@.unit == 'L')].label")).containsExactly("Carburant de Pelle 1");
        assertThat(JsonPath.<List<String>>read(page, "$.handed[?(@.label == 'Chauffeur')].decision")).containsExactly("OFFERED");
        assertThat(JsonPath.<List<String>>read(page, "$.handed[?(@.label == 'Manœuvre')].decision")).as("the contract says nothing").containsExactly("ASK");
        assertThat(num(page, "$.handed.length()")).as("our lorry worked for us").isEqualByComparingTo("4");
        assertThat(num(ok(post(gerant, "/api/subcontracts/" + contract + "/charges/ready", "{}")), "$.linked")).isEqualByComparingTo("3");
        assertThat(num(page(), "$.account.supplied")).as("8 × 90 + 33,333 × 2,205").isEqualByComparingTo("793.499");
        assertThat(JsonPath.<List<String>>read(page(), "$.handed[*].label")).containsExactly("Manœuvre");
        refused(link(ref(), "null"), 400, "SUB_CHARGE_PRICE_INVALID");
        String id = text(ok(link(ref(), "7.5")), "$.id");
        assertThat(num(page(), "$.account.toDecide")).isEqualByComparingTo("180");
        ok(decide(id, "DEDUCT", null, 0));
        assertThat(num(page(), "$.account.supplied")).isEqualByComparingTo("973.499");
        String driver = JsonPath.<List<String>>read(page(), "$.charges[?(@.label == 'Chauffeur')].id").getFirst();
        refused(decide(driver, "DEDUCT", "Il l'a demandé", 0), 400, "SUB_CHARGE_PRICE_INVALID");
    }

    /** QA-11: the same litres, or the same hired machine, may come by two ways. HYDRA says it and one press leaves them for a person. */
    @Test
    void whatMayBeCountedTwice_isSaid_andLeftToAPerson() {
        terms("FUEL:DEDUCT:2:L", "MACHINE:DEDUCT:90:h");
        UUID fuel = id("insert into stock_item (org_id, name, uom, created_by) values (?, 'Gasoil 50', 'L', ?) returning id", org, gerantId);
        UUID store = id("insert into stock_location (org_id, project_id, name, type, created_by) values (?, ?, 'Dépôt', 'SITE', ?) returning id", org, site, gerantId);
        id("insert into stock_move (org_id, move_type, qty, uom, item_id, to_location_id, project_id, created_by) values (?, 'IN', 100, 'L', ?, ?, ?, ?) returning id", org, fuel, store, site, gerantId);
        id("insert into stock_move (org_id, move_type, qty, uom, item_id, from_location_id, project_id, party_id, created_by) values (?, 'OUT', 50, 'L', ?, ?, ?, ?, ?) returning id", org, fuel, store, site, st, gerantId);
        UUID renter = party("SUPPLIER", "LOUEUR-1");
        ok(sheet(UUID.randomUUID(), today, null, lent("MACHINE", "Pelle louée", 1, "8", "50")));
        jdbc.update("update site_resource set origin = 'HIRED', supplier_id = ? where org_id = ? and name = 'Pelle louée'", renter, org);
        id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, party_id, for_party_id, status, created_by)
                values (?, 'OUT', 500, 'TND', current_date, ?, ?, ?, ?, 'POSTED', ?) returning id
                """, org, bank, site, renter, st, gerantId);
        String page = page();
        assertThat(JsonPath.<List<String>>read(page, "$.handed[?(@.unit == 'L' && @.source == 'LENT')].doubt").getFirst()).contains("sorti du stock");
        assertThat(JsonPath.<List<String>>read(page, "$.handed[?(@.unit == 'h')].doubt").getFirst()).contains("LOUEUR-1");
        assertThat(num(ok(post(gerant, "/api/subcontracts/" + contract + "/charges/ready", "{}")), "$.linked")).as("the stock exit only").isEqualByComparingTo("1");
    }

    /** His people (FJ14) and ours lent (FJ17) are two different things; no price is ever on the sheet; the money needs the right to write the account. */
    @Test
    void hisPeople_orOursLent_neverBoth_andTheSheetSaysNoPrice() {
        terms("MACHINE:DEDUCT:90:h");
        refused(sheet(UUID.randomUUID(), today, null, "{\"kind\":\"PEOPLE\",\"name\":\"Poseur\",\"quantity\":1,\"hours\":8,\"contractId\":\"" + contract + "\",\"lentTo\":\"" + contract + "\"}"), 400, "LINE_LENT");
        refused(sheet(UUID.randomUUID(), today, null, "{\"kind\":\"PEOPLE\",\"name\":\"Poseur\",\"quantity\":1,\"hours\":8,\"lentTo\":\"" + UUID.randomUUID() + "\"}"), 400, "CONTRACT_UNKNOWN");
        UUID id = UUID.randomUUID();
        ok(sheet(id, today, null, "{\"kind\":\"PEOPLE\",\"name\":\"Poseur\",\"quantity\":1,\"hours\":8,\"contractId\":\"" + contract + "\"}," + lent("MACHINE", "Pelle 1", 1, "8", null)));
        String read = ok(get(chef, "/api/site-days/" + id));
        assertThat(JsonPath.<List<String>>read(read, "$.lines[?(@.name == 'Pelle 1')].lentTo")).containsExactly("ST-1");
        assertThat(TestCompany.withoutMarks(read)).doesNotContain("720").doesNotContain("price");
        assertThat(num(page(), "$.handed.length()")).as("his own people are his").isEqualByComparingTo("1");
        assertThat(post(chef, "/api/subcontracts/" + contract + "/charges/ready", "{}").statusCode()).isEqualTo(403);
        assertThat(post(member("SOUS_TRAITANT", site), "/api/subcontracts/" + contract + "/charges/ready", "{}").statusCode()).isEqualTo(403);
        assertThat(post(member("CHEF_PROJET", otherSite), "/api/subcontracts/" + contract + "/charges/ready", "{}").statusCode()).isEqualTo(404);
        assertThat(post(stranger(), "/api/subcontracts/" + contract + "/charges/ready", "{}").statusCode()).isEqualTo(404);
        assertThat(delete(gerant, "/api/subcontracts/" + contract + "?version=0").statusCode()).as("a sheet names it").isEqualTo(409);
    }

    private void terms(String... rows) {
        String t = String.join(",", java.util.stream.Stream.of(rows).map(r -> r.split(":")).map(p -> "{\"kind\":\"" + p[0] + "\",\"who\":\"" + p[1] + "\",\"itemId\":null,\"price\":" + (p.length > 2 ? p[2] : "null")
                + ",\"unit\":" + (p.length > 3 ? "\"" + p[3] + "\"" : "null") + "}").toList());
        String place = "/api/subcontracts/supply?contractId=" + contract;
        ok(put(gerant, place, "{\"rev\":\"" + text(ok(get(gerant, place)), "$.rev") + "\",\"terms\":[" + t + "]}"));
    }

    private String lent(String kind, String name, int quantity, String hours, String fuel) {
        return "{\"kind\":\"" + kind + "\",\"name\":\"" + name + "\",\"quantity\":" + quantity + ",\"hours\":" + hours + ",\"fuel\":" + fuel + ",\"lentTo\":\"" + contract + "\"}";
    }

    private HttpResponse<String> sheet(UUID id, LocalDate day, Integer version, String lines) {
        return form(chef, "/api/site-days", "sheet", "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"day\":\"" + day + "\",\"version\":" + version + ",\"lines\":[" + lines + "],\"works\":[]}", "files", "image/png", 0);
    }

    private String page() { return ok(get(gerant, "/api/subcontracts/" + contract)); }

    private String ref() { return text(page(), "$.handed[0].refId"); }

    private HttpResponse<String> link(String ref, String price) {
        return post(gerant, "/api/subcontracts/" + contract + "/charges", "{\"source\":\"LENT\",\"refId\":\"" + ref + "\",\"unitPrice\":" + price + "}");
    }

    private HttpResponse<String> decide(String charge, String decision, String note, int version) {
        return put(gerant, "/api/subcontracts/charges/" + charge, "{\"decision\":\"" + decision + "\",\"unitPrice\":null,\"note\":" + (note == null ? "null" : "\"" + note + "\"") + ",\"version\":" + version + "}");
    }
}
