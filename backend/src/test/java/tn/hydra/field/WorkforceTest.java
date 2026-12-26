package tn.hydra.field;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.TestCompany;
import tn.hydra.support.WebCompany;

/** T170 (docs/modules/field/heures-par-metier.md HM1 to HM6, D289): the sheets of a month by trade and by article. Invented data only. */
class WorkforceTest extends WebCompany {

    private UUID article;
    private String chef, contract;
    private LocalDate first;

    @BeforeEach
    void sheets() {
        chef = member("CHEF_CHANTIER", site);
        article = id("insert into project_article (org_id, project_id) values (?, ?) returning id", org, site);
        UUID version = id("insert into bordereau_version (org_id, project_id, label, version_no, status, created_by) values (?, ?, 'V1', 1, 'ACTIVE', ?) returning id", org, site, gerantId);
        jdbc.update("insert into bordereau_line (org_id, version_id, article_id, article_no, sort_order, designation, unit, quantity) values (?, ?, ?, '1', 1, 'Pose de tube DE 110', 'ML', 1000)", org, version, article);
        contract = text(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"CT-1\",\"title\":\"Pose\",\"projectId\":\"" + site + "\",\"partyId\":\"" + party("SUB", "ST-A")
                + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":0,\"advanceCapRate\":10,\"supplyRule\":\"DEDUCT\",\"note\":null,"
                + "\"lines\":[{\"designation\":\"Pose\",\"unit\":\"ML\",\"quantity\":1000,\"unitPrice\":10}]}")), "$.id");
        first = today.withDayOfMonth(1).minusMonths(1);
        sheet(first, line("Poseur", 4, 8, article, "") + "," + line("Chauffeur", 1, 8, null, "") + "," + machine("Pelle 1"));
        sheet(first.plusDays(1), line("Poseur", 4, 8, article, "") + "," + line("Poseur", 2, 8, null, ",\"lentTo\":\"" + contract + "\"") + "," + line("Poseur", 6, 8, article, ",\"contractId\":\"" + contract + "\""));
        sheet(first.minusMonths(1), line("Poseur", 4, 8, article, ""));
        laid(first, 60);
        laid(first.plusDays(1), 36);
        laid(first.minusMonths(1), 40);
        rate("Poseur", "5");
    }

    /** « 4 poseurs, 64 h, 96 ml »: ours alone; lent and the subcontractor's people are apart; the driver is a trade, his machine is not here (OM4, AS9). */
    @Test
    void hours_byTradeAndByArticle_neverMixWhoWorked() {
        String p = month(gerant);
        assertThat(num(p, "$.totals.hours")).isEqualByComparingTo("72");
        assertThat(num(p, "$.totals.lent")).isEqualByComparingTo("16");
        assertThat(num(p, "$.totals.team")).isEqualByComparingTo("48");
        assertThat(JsonPath.<List<String>>read(p, "$.trades[*].name")).containsExactlyInAnyOrder("Poseur", "Chauffeur");
        String work = "$.works[?(@.articleId == '" + article + "')]";
        assertThat(one(p, work + ".hours")).isEqualTo(64);
        assertThat(one(p, work + ".trades[0].people")).isEqualTo(4);
        assertThat(one(p, work + ".quantity")).isEqualTo(96);
        assertThat(one(p, work + ".perDay")).as("96 ml in 2 days").isEqualTo(48);
        assertThat(one(p, work + ".before")).as("40 ml in 1 day, the month before").isEqualTo(40);
        laid(first.plusDays(5), 900);
        assertThat(one(month(gerant), work + ".quantity")).isEqualTo(996);
        assertThat(one(month(gerant), work + ".perDay")).as("laid on a day without a sheet: not divided by our two days").isEqualTo(48);
        assertThat(JsonPath.<List<Number>>read(p, "$.works[*].hours").stream().mapToDouble(Number::doubleValue).sum()).as("the articles add up to the total").isEqualTo(72);
        assertThat(get(gerant, "/api/workforce/export?projectId=" + site + "&month=" + first.toString().substring(0, 7)).statusCode()).isEqualTo(200);
    }

    /** « Done »: what was paid is the figure of « Coûts »; the hours priced stand beside it, and an unknown cost is said, never invented. */
    @Test
    void money_isTheFigureOfCouts_andOnlyForWhoSeesTheCosts() {
        UUID bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        UUID paid = id("insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, label, status, posted_at, created_by) values (?, 'OUT', 500, ?::date, ?, ?, 'Paie', 'POSTED', now(), ?) returning id",
                org, first.toString(), bank, site, gerantId);
        jdbc.update("insert into cost_key (org_id, movement_id, project_id, place, nature, percent, created_by) values (?, ?, ?, 'OUT', 'MAIN_OEUVRE', 100, ?)", org, paid, site, gerantId);
        String p = month(gerant);
        assertThat(num(p, "$.totals.paid")).isEqualByComparingTo("500").isEqualByComparingTo(num(ok(get(gerant, "/api/costs/parts?projectId=" + site + "&nature=MAIN_OEUVRE")), "$.totalCost"));
        assertThat(num(p, "$.totals.lentAmount")).isEqualByComparingTo("80");
        assertThat(num(p, "$.totals.unpriced")).as("8 h of driver without a cost").isEqualByComparingTo("8");
        assertThat(JsonPath.<Object>read(p, "$.totals.amount")).as("a part is unknown: no total is said").isNull();
        rate("Chauffeur", "6");
        assertThat(num(month(gerant), "$.totals.amount")).isEqualByComparingTo("368");

        String seen = month(chef);
        assertThat(JsonPath.<Boolean>read(seen, "$.seesCost")).isFalse();
        assertThat(TestCompany.withoutMarks(seen)).doesNotContain("368").doesNotContain("500");
        assertThat(JsonPath.<Object>read(seen, "$.totals.paid")).isNull();
        refused(get(member("CHEF_CHANTIER", otherSite), "/api/workforce?projectId=" + site), 404, "PROJECT_NOT_FOUND");
        refused(get(stranger(), "/api/workforce?projectId=" + site), 404, "PROJECT_NOT_FOUND");
        refused(get(gerant, "/api/workforce?month=hier"), 400, "MONTH_INVALID");
    }

    private String month(String who) { return ok(get(who, "/api/workforce?projectId=" + site + "&month=" + first.toString().substring(0, 7))); }

    private static double one(String json, String path) { return JsonPath.<List<Number>>read(json, path).getFirst().doubleValue(); }

    private void rate(String trade, String cost) {
        jdbc.update("insert into site_resource_rate (org_id, resource_id, starts_on, hour_cost, created_by) select org_id, id, ?::date, ?::numeric, ? from site_resource where org_id = ? and name = ?",
                first.minusMonths(2).toString(), cost, gerantId, org, trade);
    }

    private void laid(LocalDate day, int quantity) {
        id("insert into site_entry (id, org_id, project_id, kind, source, status, captured_at, author_id, decided_by, decided_at, quantity, uom, article_key, article_label, done_quantity, done_uom) "
                + "values (gen_random_uuid(), ?, ?, 'WORK', 'web', 'ACCEPTED', (?::date + time '10:00') at time zone 'Africa/Tunis', ?, ?, now(), ?, 'ML', ?, 'Pose', ?, 'ML') returning id",
                org, site, day.toString(), gerantId, gerantId, quantity, article.toString(), quantity);
    }

    private String line(String trade, int people, int hours, UUID onArticle, String more) {
        return "{\"kind\":\"PEOPLE\",\"name\":\"" + trade + "\",\"quantity\":" + people + ",\"hours\":" + hours + (onArticle == null ? "" : ",\"articleId\":\"" + onArticle + "\"") + more + "}";
    }

    private String machine(String name) { return "{\"kind\":\"MACHINE\",\"name\":\"" + name + "\",\"quantity\":1,\"hours\":8}"; }

    private HttpResponse<String> sheet(LocalDate day, String lines) {
        HttpResponse<String> r = form(chef, "/api/site-days", "sheet", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"day\":\"" + day + "\",\"version\":null,\"lines\":[" + lines + "],\"works\":[]}", "files", "image/png", 0);
        ok(r);
        return r;
    }
}
