package tn.hydra.subcontract;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.TestCompany;
import tn.hydra.support.WebCompany;

/** T352 (docs/modules/subcontract/sur-le-chantier.md SC1 to SC4): the month of a subcontractor, read in the sheets. Invented data only. */
class ContractSiteTest extends WebCompany {

    private UUID article;
    private String chef, his, other;
    private LocalDate first;

    @BeforeEach
    void month() {
        chef = member("CHEF_CHANTIER", site);
        article = id("insert into project_article (org_id, project_id) values (?, ?) returning id", org, site);
        his = contract("CT-1", "ST-A");
        other = contract("CT-2", "ST-B");
        first = today.withDayOfMonth(1).minusMonths(1);
        sheet(first, line("PEOPLE", "Poseur", 4, 8, his, null) + "," + line("PEOPLE", "Maçon", 2, 8, null, null) + "," + line("MACHINE", "Pelle 1", 1, 6, his, null) + "," + line("PEOPLE", "Poseur", 9, 8, other, null));
        sheet(first.plusDays(1), line("PEOPLE", "Poseur", 6, 8, his, null) + "," + line("MACHINE", "Pelle 1", 1, 0, his, "BREAKDOWN"));
        sheet(first.plusDays(4), line("PEOPLE", "Maçon", 2, 8, null, null));
        laid(first, 60, his);
        laid(first.plusDays(1), 120, his);
        laid(first.plusDays(1), 500, other);
        laid(first.plusDays(1), 77, null);
    }

    /** SC1, SC3: read in the sheets already written; ours and the other subcontractor stay out. */
    @Test
    void theMonth_isWhatTheSheetsSayAboutHim() {
        String p = read(gerant, "");
        assertThat(text(p, "$.month")).as("the last month that says something about him").isEqualTo(first.toString().substring(0, 7));
        assertThat(text(p, "$.summary")).isEqualTo("2 jours, 10 présences, 80 h, 180 ml acceptés");
        assertThat(JsonPath.<List<String>>read(p, "$.people[*].name")).containsExactly("Poseur");
        assertThat(num(p, "$.people[0].worked")).isEqualByComparingTo("2");
        assertThat(JsonPath.<List<String>>read(p, "$.machines[*].name")).containsExactly("Pelle 1");
        assertThat(num(p, "$.machines[0].hours")).isEqualByComparingTo("6");
        assertThat(JsonPath.<List<String>>read(p, "$.machines[0].stops")).containsExactly("En panne : 1 jour");
        assertThat(num(p, "$.works[0].quantity")).isEqualByComparingTo("180");
        String empty = read(gerant, "?month=" + first.minusMonths(1).toString().substring(0, 7));
        assertThat(JsonPath.<Object>read(empty, "$.summary")).isNull();
    }

    /** SC4: a day without a sheet is « pas de fiche »; a sheet without him is another thing. Never « absent ». */
    @Test
    void aDayWithoutASheet_isNeverAnAbsence() {
        String p = read(gerant, "");
        assertThat(what(p, first)).isEqualTo("HIM");
        assertThat(what(p, first.plusDays(4))).isEqualTo("NOT_HIM");
        assertThat(what(p, first.plusDays(2))).isEqualTo("NO_SHEET");
        String gap = "$.days[?(@.first == '" + first.plusDays(2) + "')].last";
        assertThat(JsonPath.<List<String>>read(p, gap)).as("the days in a row are one line").containsExactly(first.plusDays(3).toString());
        assertThat(TestCompany.withoutMarks(p).toLowerCase()).doesNotContain("absent");
        int now = today.getDayOfMonth();
        String thisMonth = read(gerant, "?month=" + today.toString().substring(0, 7));
        assertThat(JsonPath.<List<String>>read(thisMonth, "$.days[*].last").getFirst()).as("never a day to come, " + now).isEqualTo(today.toString());
    }

    /** SC2: no amount leaves, whoever asks; another chantier or another company reads nothing. */
    @Test
    void noCost_andOnlyForWhoFollowsTheContract() {
        jdbc.update("insert into site_resource_rate (org_id, resource_id, starts_on, hour_cost, created_by) select org_id, id, ?::date, 987, ? from site_resource where org_id = ? and name = 'Poseur'", first.toString(), gerantId, org);
        assertThat(TestCompany.withoutMarks(read(gerant, ""))).doesNotContain("987").doesNotContain("cost").doesNotContain("amount");
        refused(get(stranger(), "/api/subcontracts/" + his + "/site"), 404, "SUBCONTRACT_NOT_FOUND");
        assertThat(get(chef, "/api/subcontracts/" + his + "/site").statusCode()).as("he writes the sheets, he does not read the contracts").isEqualTo(403);
        refused(get(gerant, "/api/subcontracts/" + his + "/site?month=2026-13"), 400, "MONTH_INVALID");
    }

    private String read(String who, String more) { return ok(get(who, "/api/subcontracts/" + his + "/site" + more)); }

    private static String what(String p, LocalDate day) { return JsonPath.<List<String>>read(p, "$.days[?(@.first == '" + day + "')].what").getFirst(); }

    private String contract(String reference, String party) {
        return text(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"" + reference + "\",\"title\":\"Pose\",\"projectId\":\"" + site + "\",\"partyId\":\"" + party("SUB", party)
                + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":0,\"advanceCapRate\":10,\"supplyRule\":\"DEDUCT\",\"note\":null,"
                + "\"lines\":[{\"designation\":\"Pose\",\"unit\":\"ML\",\"quantity\":1000,\"unitPrice\":10}]}")), "$.id");
    }

    private static String line(String kind, String name, int quantity, int hours, String contract, String idle) {
        return "{\"kind\":\"" + kind + "\",\"name\":\"" + name + "\",\"quantity\":" + quantity + ",\"hours\":" + hours + (contract == null ? "" : ",\"contractId\":\"" + contract + "\"")
                + (idle == null ? "" : ",\"idleReason\":\"" + idle + "\"") + "}";
    }

    private void sheet(LocalDate day, String lines) {
        ok(form(chef, "/api/site-days", "sheet", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"day\":\"" + day + "\",\"version\":null,\"lines\":[" + lines + "],\"works\":[]}", "files", "image/png", 0));
    }

    private void laid(LocalDate day, int quantity, String contract) {
        id("insert into site_entry (id, org_id, project_id, kind, source, status, captured_at, author_id, decided_by, decided_at, quantity, uom, article_key, article_label, done_quantity, done_uom, contract_id) "
                + "values (gen_random_uuid(), ?, ?, 'WORK', 'web', 'ACCEPTED', (?::date + time '10:00') at time zone 'Africa/Tunis', ?, ?, now(), ?, 'ML', ?, 'Pose', ?, 'ML', ?::uuid) returning id",
                org, site, day.toString(), gerantId, gerantId, quantity, article.toString(), quantity, contract);
    }
}
