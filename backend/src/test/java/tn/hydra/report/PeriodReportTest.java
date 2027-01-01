package tn.hydra.report;

import com.jayway.jsonpath.JsonPath;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import tn.hydra.support.WebCompany;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T377 (docs/modules/field/rapport-du-mois.md RM14 to RM17): the week and the month add their days, say the rain and the breakdowns, and follow the columns of the company. Invented data only. */
class PeriodReportTest extends WebCompany {

    private static final LocalDate DAY = LocalDate.of(2026, 3, 10);

    private String url(String what, String period) { return "/api/site-days/report" + what + "?projectId=" + site + "&period=" + period; }

    private void work(LocalDate day, String quantity, UUID corrects) {
        id("""
                insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, article_label, quantity, uom, done_quantity, status, corrects_id, decided_by, decided_at)
                values (gen_random_uuid(), ?, ?, 'WORK', 'web', ?, ?::date + time '10:00', 'Pose DN 110', ?, 'ml', ?, 'ACCEPTED', ?, ?, now()) returning id""", org, site, gerantId, day, new BigDecimal(quantity), new BigDecimal(quantity), corrects, gerantId);
    }

    /** A sheet of the day: hours of people, hours of a machine or why it did not work, and what is said of the day. */
    private void sheet(LocalDate day, int hours, String idle, String condition) {
        UUID sheet = id("insert into site_day (id, org_id, project_id, day, created_by) values (gen_random_uuid(), ?, ?, ?, ?) returning id", org, site, day, gerantId);
        for (String[] r : new String[][] {{"PEOPLE", "Manœuvre"}, {"MACHINE", "Pelle 1"}}) {
            UUID resource = jdbc.queryForList("select id from site_resource where org_id = ? and name = ?", UUID.class, org, r[1]).stream().findFirst()
                    .orElseGet(() -> id("insert into site_resource (org_id, kind, name, created_by) values (?, ?, ?, ?) returning id", org, r[0], r[1], gerantId));
            boolean stopped = r[0].equals("MACHINE") && idle != null;
            jdbc.update("insert into site_day_line (org_id, day_id, position, resource_id, quantity, hours, idle_reason) values (?, ?, ?, ?, 1, ?, ?)", org, sheet, r[0].equals("PEOPLE") ? 1 : 2, resource, stopped ? 0 : hours, stopped ? idle : null);
        }
        if (condition == null) return;
        UUID said = jdbc.queryForList("select id from site_condition where org_id = ? and label = ?", UUID.class, org, condition).stream().findFirst()
                .orElseGet(() -> id("insert into site_condition (org_id, family, label) values (?, 'WEATHER', ?) returning id", org, condition));
        jdbc.update("insert into site_day_condition (day_id, condition_id, org_id) values (?, ?, ?)", sheet, said, org);
    }

    private void march() {
        work(DAY.minusMonths(1), "100", null);
        work(DAY, "12.345", null);
        work(DAY, "7.655", null);
        work(DAY.plusDays(1), "30", null);
        work(DAY.plusDays(6), "40.5", null);
        work(LocalDate.of(2026, 3, 31), "9.5", null);
        work(LocalDate.of(2026, 4, 1), "500", null);
        sheet(DAY, 8, null, "Pluie");
        sheet(DAY.plusDays(1), 4, "BREAKDOWN", "Pluie");
        sheet(DAY.plusDays(6), 9, "BREAKDOWN", null);
    }

    private BigDecimal sum(String page, String path) { return JsonPath.<List<Object>>read(page, path).stream().map(x -> new BigDecimal(x.toString())).reduce(BigDecimal.ZERO, BigDecimal::add); }

    @Test
    void theSumOfTheDays_isTheMonth_andTheWeek() {
        march();
        BigDecimal work = BigDecimal.ZERO, hours = BigDecimal.ZERO;
        for (LocalDate d = LocalDate.of(2026, 3, 1); d.getMonthValue() == 3; d = d.plusDays(1)) {
            String day = ok(get(gerant, url("", d.toString())));
            work = work.add(sum(day, "$.works[*].month"));
            hours = hours.add(num(day, "$.peopleHours"));
        }
        String month = ok(get(gerant, url("", "2026-03"))), same = ok(get(gerant, "/api/site-days/month?projectId=" + site + "&month=2026-03"));
        assertThat(num(month, "$.works[0].month")).isEqualByComparingTo("100").isEqualByComparingTo(work).isEqualByComparingTo(sum(month, "$.pieces[*].quantity"));
        assertThat(num(same, "$.works[0].month")).isEqualByComparingTo(work);
        assertThat(num(month, "$.works[0].since")).isEqualByComparingTo("200");
        assertThat(num(month, "$.peopleHours")).isEqualByComparingTo("21").isEqualByComparingTo(hours).isEqualByComparingTo(sum(month, "$.said.days[*].peopleHours"));

        String week = ok(get(gerant, url("", "semaine-2026-03-15")));
        assertThat(JsonPath.<String>read(week, "$.from")).as("a Sunday belongs to the week of the Monday before").isEqualTo("2026-03-09");
        assertThat(JsonPath.<String>read(week, "$.to")).isEqualTo("2026-03-15");
        assertThat(num(week, "$.works[0].month")).isEqualByComparingTo("50");
    }

    @Test
    void theRain_andTheBreakdowns_ofTheSheets_areSaid() throws Exception {
        march();
        String month = ok(get(gerant, url("", "2026-03")));
        assertThat(JsonPath.<List<String>>read(month, "$.said.conditions[?(@.label == 'Pluie')].days[*]")).containsExactly("2026-03-10", "2026-03-11");
        assertThat(JsonPath.<List<String>>read(month, "$.said.idle[?(@.name == 'Pelle 1' && @.reason == 'En panne')].days[*]")).containsExactly("2026-03-11", "2026-03-16");
        PdfReader r = new PdfReader(bytes(gerant, url("/pdf", "2026-03")));
        assertThat(new PdfTextExtractor(r).getTextFromPage(1).replaceAll("\\s+", " ")).contains("Rapport de mars 2026", "Pluie, pannes et conditions", "10/03, 11/03", "En panne", "11/03, 16/03");
    }

    @Test
    void theCompany_choosesItsColumns_forThePage_thePdf_andTheExcel() throws Exception {
        march();
        String columns = "/api/site-days/report/columns";
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, url("", "2026-03"))), "$.columns[*].key")).containsExactly("NUMBER", "ARTICLE", "UNIT", "PLANNED", "BEFORE", "DONE", "SINCE", "PART");
        ok(send(gerant, "[{\"key\":\"ARTICLE\",\"label\":\"Désignation\"},{\"key\":\"DONE\",\"label\":\"Quantité du mois\"},{\"key\":\"BEFORE\"},{\"key\":\"UNIT\",\"label\":\" \"}]"));
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, url("", "2026-03"))), "$.columns[*].label")).containsExactly("Désignation", "Quantité du mois", "Avant", "Unité");
        try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(bytes(gerant, url("/excel", "2026-03"))))) {
            assertThat(book.getSheet("Travaux").getRow(0).getCell(0).getStringCellValue()).isEqualTo("Désignation");
            assertThat(book.getSheet("Travaux").getRow(1).getCell(1).getNumericCellValue()).isEqualTo(100);
            assertThat(book.getSheet("Travaux").getRow(1).getCell(2).getNumericCellValue()).isEqualTo(100);
            assertThat(book.getSheet("Pluie, pannes, conditions").getLastRowNum()).isEqualTo(4);
        }
        assertThat(new PdfTextExtractor(new PdfReader(bytes(gerant, url("/pdf", "2026-03")))).getTextFromPage(1)).contains("Désignation");
        for (String bad : List.of("[]", "[{\"key\":\"ARTICLE\"}]", "[{\"key\":\"ARTICLE\"},{\"key\":\"DONE\"},{\"key\":\"DONE\"}]", "[{\"key\":\"ARTICLE\"},{\"key\":\"PRICE\"}]", "[{\"key\":\"ARTICLE\"},{\"key\":\"DONE\",\"label\":\"" + "x".repeat(31) + "\"}]"))
            assertThat(send(gerant, bad).statusCode()).as(bad).isEqualTo(400);
        String chief = member("CONDUCTEUR", site);
        assertThat(get(chief, columns).statusCode()).isEqualTo(403);
        assertThat(send(chief, "[{\"key\":\"ARTICLE\"},{\"key\":\"DONE\"}]").statusCode()).isEqualTo(403);
        assertThat(JsonPath.<Boolean>read(ok(get(stranger(), columns)), "$.own")).as("another company keeps its own").isFalse();
    }

    private java.net.http.HttpResponse<String> send(String who, String body) { return put(who, "/api/site-days/report/columns", body); }

}
