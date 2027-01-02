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

/** T171 (docs/modules/field/engins.md EN1 to EN9, D290): breakdowns, the mechanic, the renter's invoice. Invented data only. */
class MachineTest extends WebCompany {

    private String chef, mechanic, machine;
    private UUID renter;
    private LocalDate first;

    /** Pelle 1, hired from FRN-L: 52 h on the sheets of last month, 5 days of 8 h, then 12 h, of which 8 h lent. */
    @BeforeEach
    void sheets() {
        chef = member("CHEF_CHANTIER", site);
        mechanic = member("MECHANIC", site);
        renter = party("SUPPLIER", "FRN-L");
        first = today.withDayOfMonth(1).minusMonths(1);
        for (int i = 0; i < 5; i++) sheet(site, chef, first.plusDays(i), dig("8", "") + (i == 0 ? ",{\"kind\":\"PEOPLE\",\"name\":\"Conducteur d'engin\",\"quantity\":1,\"hours\":8}" : ""));
        sheet(site, chef, first.plusDays(5), dig("12", ",\"fuel\":60"));
        machine = jdbc.queryForObject("select id::text from site_resource where org_id = ? and kind = 'MACHINE'", String.class, org);
        jdbc.update("update site_resource set origin = 'HIRED', supplier_id = ? where id = ?::uuid", renter, machine);
    }

    /** « Done » of the road: 60 h against 52 h says « 8 h à expliquer » before the validation, and a reason is kept. */
    @Test
    void theRentersInvoice_isReadAgainstTheSheets() {
        String f = invoice("FA-1", 6000);
        assertThat(ok(get(gerant, "/api/factures/" + f + "/match"))).contains("Ce fournisseur vous loue Pelle 1");
        ok(down(chef, UUID.randomUUID(), site, first.plusDays(6), "Fuite d'huile"));
        String breakdown = text(ok(get(chef, "/api/machines/" + machine + "?year=" + first.getYear())), "$.breakdowns[0].id");
        ok(repaired(mechanic, breakdown, first.plusDays(8), "Flexible changé"));
        String card = ok(name(f, named("60", "")));
        assertThat(num(card, "$.lines[0].sheets")).isEqualByComparingTo("52");
        assertThat(num(card, "$.lines[0].gap")).isEqualByComparingTo("8");
        assertThat(ok(get(gerant, "/api/factures/" + f + "/match"))).contains("60 h facturées, 52 h sur les fiches").contains("8 h à expliquer").contains("en panne 2 jours");
        assertThat(post(gerant, "/api/factures/" + f + "/validate", "{}").statusCode()).as("a reason is asked").isEqualTo(409);
        ok(post(gerant, "/api/factures/" + f + "/validate", "{\"reason\":\"Transport compté 8 h\"}"));
        refused(name(f, named("52", "")), 409, "MACHINE_HOURS_FROZEN");
        String again = ok(name(invoice("FA-2", 500), named("10", "")));
        assertThat(num(again, "$.lines[0].gap")).as("the 52 h are already on FA-1").isEqualByComparingTo("10");
        assertThat(num(ok(get(gerant, "/api/machines/" + machine + "?year=" + first.getYear())), "$.money.rent")).as("the draft does not count").isEqualByComparingTo("6000");
    }

    /** EN2 to EN5: said on site, read by the mechanic without any amount, repaired; the days lost are counted. */
    @Test
    void aBreakdown_goesToTheMechanic_andComesBackRepaired() {
        UUID id = UUID.randomUUID();
        LocalDate day = today.minusDays(3);
        refused(down(chef, id, otherSite, day, "Fuite"), 404, "PROJECT_NOT_FOUND");
        refused(down(chef, id, site, day, ""), 400, "MACHINE_WHAT");
        refused(down(chef, id, site, today.plusDays(1), "Fuite"), 400, "MACHINE_DAY");
        ok(down(chef, id, site, day, "Fuite d'huile"));
        ok(down(chef, id, site, day, "Fuite d'huile"));
        refused(down(chef, UUID.randomUUID(), site, day, "Encore"), 409, "MACHINE_ALREADY_DOWN");
        assertThat(jdbc.queryForObject("select count(*) from machine_breakdown where org_id = ?", Integer.class, org)).as("sent twice, written once").isEqualTo(1);
        assertThat(JsonPath.<List<Integer>>read(ok(get(mechanic, "/api/home")), "$.lines[?(@.code == 'MACHINE_DOWN')].count")).containsExactly(1);

        String page = ok(get(mechanic, "/api/machines"));
        assertThat(text(page, "$.machines[0].down.what")).isEqualTo("Fuite d'huile");
        assertThat(num(page, "$.machines[0].down.days")).isEqualByComparingTo("3");
        assertThat(JsonPath.<Object>read(ok(get(mechanic, "/api/machines/" + machine)), "$.money")).as("no amount for the mechanic").isNull();
        assertThat(JsonPath.<Boolean>read(page, "$.mayRepair")).isTrue();
        String seen = ok(get(member("TEAM_LEAD", site), "/api/machines"));
        assertThat(JsonPath.<Boolean>read(seen, "$.mayRepair")).as("no button that the server refuses").isFalse();
        assertThat(JsonPath.<List<Object>>read(seen, "$..[?(@.mayRepair == true || @.canRepair == true)]")).isEmpty();
        ok(post(mechanic, "/api/machines/breakdowns/" + id + "/missing", "{\"missing\":\"Flexible 1/2\"}"));
        assertThat(text(ok(get(chef, "/api/machines")), "$.machines[0].down.missing")).isEqualTo("Flexible 1/2");
        refused(repaired(mechanic, id.toString(), day.minusDays(1), "Flexible changé"), 400, "MACHINE_REPAIR_DAY");
        refused(repaired(member("TEAM_LEAD", site), id.toString(), today, "Flexible changé"), 403, "");
        ok(repaired(mechanic, id.toString(), today.minusDays(1), "Flexible changé"));
        refused(repaired(mechanic, id.toString(), today, "Encore"), 409, "MACHINE_ALREADY_REPAIRED");
        int lost = 0;                                                                    // the page is by year: in the first days of January the two days may be in two years
        for (int year = day.getYear(); year <= today.getYear(); year++) {
            lost += JsonPath.<Integer>read(ok(get(chef, "/api/machines/" + machine + "?year=" + year)), "$.daysDown");                     // the days of this year only; the line of the breakdown says its whole length on both pages
        }
        assertThat(lost).isEqualTo(2);
        assertThat(ok(get(gerant, "/api/history/MACHINE?id=" + machine))).contains("Flexible changé");
        refused(get(stranger(), "/api/machines/" + machine), 404, "MACHINE_NOT_FOUND");
        refused(get(member("SOUS_TRAITANT", site), "/api/machines"), 403, "");
    }

    /** EN3: the sheet says « panne », nobody declared it: said, and nothing is written alone. EN9: a driver is noted or not. */
    @Test
    void theSheet_isNotABreakdown() {
        sheet(site, chef, today.minusDays(1), "{\"kind\":\"MACHINE\",\"name\":\"Pelle 1\",\"quantity\":1,\"hours\":0,\"idleReason\":\"BREAKDOWN\"}");
        String page = ok(get(mechanic, "/api/machines"));
        assertThat(text(page, "$.machines[0].noted")).isEqualTo(today.minusDays(1).toString());
        assertThat(JsonPath.<Object>read(page, "$.machines[0].down")).isNull();
        ok(down(chef, UUID.randomUUID(), site, today.minusDays(1), "Ne démarre pas"));
        assertThat(JsonPath.<Object>read(ok(get(mechanic, "/api/machines")), "$.machines[0].noted")).as("said once").isNull();
        String one = ok(get(gerant, "/api/machines/" + machine + "?year=" + first.getYear()));
        assertThat(JsonPath.<List<String>>read(one, "$.days[?(@.day == '" + first + "')].drivers")).containsExactly("Conducteur d'engin");
        assertThat(JsonPath.<List<Object>>read(one, "$.days[?(@.day == '" + first.plusDays(1) + "')].drivers")).containsExactly((Object) null);
        assertThat(num(one, "$.litres")).isEqualByComparingTo("60");
    }

    /** EN6, EN7: the parts are never more than the paper, and the amounts belong to who sees the costs of that chantier. */
    @Test
    void theCost_isTheOneOfThePapers() {
        sheet(site, chef, first.plusDays(9), "{\"kind\":\"MACHINE\",\"name\":\"Camion 1\",\"quantity\":1,\"hours\":8}");
        String truck = jdbc.queryForObject("select id::text from site_resource where org_id = ? and name = 'Camion 1'", String.class, org);
        String f = invoice("FA-3", 1000);
        String pelle = "{\"machineId\":\"" + machine + "\",\"what\":\"REPAIR\",\"amount\":%s}", camion = "{\"machineId\":\"" + truck + "\",\"what\":\"REPAIR\",\"amount\":%s}";
        refused(name(f, "[" + pelle.formatted("700") + "," + camion.formatted("null") + "]"), 400, "MACHINE_PART");
        refused(name(f, "[" + pelle.formatted("700") + "," + camion.formatted("400") + "]"), 409, "MACHINE_PARTS");
        ok(name(f, "[" + pelle.formatted("700") + "," + camion.formatted("300") + "]"));
        ok(post(gerant, "/api/factures/" + f + "/validate", "{\"reason\":\"Vu avec le mécanicien\"}"));
        assertThat(num(ok(get(gerant, "/api/machines/" + machine + "?year=" + first.getYear())), "$.money.repair")).isEqualByComparingTo("700");
        String project = member("CHEF_PROJET", otherSite);
        String seen = ok(get(project, "/api/machines/" + machine + "?year=" + first.getYear()));
        assertThat(num(seen, "$.money.cost")).isEqualByComparingTo("0");
        assertThat(num(seen, "$.money.hidden")).as("said, not shown").isEqualByComparingTo("1");
        refused(put(member("CHEF_CHANTIER", site), "/api/machines/papers/FACTURE/" + f, "[]"), 403, "");
        refused(put(stranger(), "/api/machines/papers/FACTURE/" + f, "[]"), 404, "PAPER_NOT_FOUND");
    }

    private static String dig(String hours, String more) { return "{\"kind\":\"MACHINE\",\"name\":\"Pelle 1\",\"quantity\":1,\"hours\":" + hours + more + "}"; }

    private String named(String hours, String more) {
        return "[{\"machineId\":\"" + machine + "\",\"what\":\"RENT\",\"hours\":" + hours + ",\"from\":\"" + first + "\",\"to\":\"" + first.plusMonths(1).minusDays(1) + "\"" + more + "}]";
    }

    private HttpResponse<String> name(String facture, String lines) { return put(gerant, "/api/machines/papers/FACTURE/" + facture, lines); }

    private String invoice(String reference, int ht) {
        UUID f = id("insert into facture (org_id, project_id, supplier_party_id, status, reference, invoice_date, due_date, amount_ht, amount_tva, amount_ttc, created_by) values (?, ?, ?, 'DRAFT', ?, ?::date, ?::date, ?, 0, ?, ?) returning id",
                org, site, renter, reference, first.plusDays(20).toString(), today.toString(), ht, ht, gerantId);
        jdbc.update("insert into facture_line (org_id, facture_id, description, qty, uom, unit_price, line_ht, created_by) values (?, ?, 'Pelle', 1, 'U', ?, ?, ?)", org, f, ht, ht, gerantId);
        return f.toString();
    }

    private HttpResponse<String> down(String who, UUID id, UUID project, LocalDate day, String what) {
        return form(who, "/api/machines/breakdowns", "breakdown", "{\"id\":\"" + id + "\",\"machineId\":\"" + machine + "\",\"projectId\":\"" + project + "\",\"day\":\"" + day + "\",\"what\":\"" + what + "\"}", "photo", "image/png", 0);
    }

    private HttpResponse<String> repaired(String who, String id, LocalDate day, String repair) {
        return post(who, "/api/machines/breakdowns/" + id + "/repaired", "{\"day\":\"" + day + "\",\"repair\":\"" + repair + "\"}");
    }

    private void sheet(UUID project, String who, LocalDate day, String lines) {
        ok(form(who, "/api/site-days", "sheet", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + project + "\",\"day\":\"" + day + "\",\"version\":null,\"lines\":[" + lines + "],\"works\":[]}", "files", "image/png", 0));
    }
}
