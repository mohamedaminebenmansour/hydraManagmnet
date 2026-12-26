package tn.hydra.field.crew;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T214 (docs/modules/field/pointage.md PT-1 to PT-4): the sheets of the day read by month. Fake data only. */
class CrewMonthTest extends WebCompany {

    private final LocalDate first = LocalDate.now(java.time.ZoneId.of("Africa/Tunis")).withDayOfMonth(1).minusMonths(1);

    private void sheet(LocalDate day, String lines) {
        ok(form(gerant, "/api/site-days", "sheet", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"day\":\"" + day + "\",\"version\":null,\"works\":[],\"lines\":[" + lines + "]}",
                "files", "image/png", 0));
    }

    private static String line(String trade, int n, int hours, String more) { return "{\"kind\":\"PEOPLE\",\"name\":\"" + trade + "\",\"quantity\":" + n + ",\"hours\":" + hours + more + "}"; }

    private String url(String more) { return "/api/crew/month?projectId=" + site + "&month=" + first.toString().substring(0, 7) + more; }

    @Test
    void theMonth_addsUpTheSheets_andSaysTheDaysWithoutOne() {
        LocalDate monday = first;
        while (monday.getDayOfWeek() != DayOfWeek.MONDAY) monday = monday.plusDays(1);
        sheet(monday, line("Poseur", 4, 8, "") + "," + line("Maçon", 2, 6, "") + ",{\"kind\":\"MACHINE\",\"name\":\"Pelle 1\",\"quantity\":1,\"hours\":8}");
        sheet(monday.plusDays(2), line("Poseur", 3, 8, "") + "," + line("Poseur", 1, 0, ",\"idleReason\":\"RAIN\""));

        String p = ok(get(gerant, url("")));
        assertThat(JsonPath.<List<String>>read(p, "$.rows[*].name")).as("a machine is not a person").containsExactly("Maçon", "Poseur");
        assertThat(num(p, "$.rows[1].personDays")).as("who did not work is not a day worked").isEqualByComparingTo("7");
        assertThat(num(p, "$.rows[1].hours")).isEqualByComparingTo("56");
        assertThat(num(p, "$.rows[1].cells[1].idle")).isEqualByComparingTo("1");
        assertThat(num(p, "$.personDays")).isEqualByComparingTo("9");
        assertThat(num(p, "$.hours")).isEqualByComparingTo("68");
        List<String> missing = JsonPath.read(p, "$.days[?(@.missing == true)].day");
        assertThat(missing).contains(monday.plusDays(1).toString()).doesNotContain(monday.toString(), monday.plusDays(6).toString());   // the last one is a Sunday
        assertThat(missing).as("before the first sheet nobody was asked").allSatisfy(d -> assertThat(LocalDate.parse(d)).isAfter(first.minusDays(1)));
        assertThat(num(p, "$.missing")).isEqualByComparingTo(String.valueOf(missing.size()));

        assertThat(num(ok(get(gerant, url("&q=ma%C3%A7"))), "$.personDays")).as("the total follows the filter").isEqualByComparingTo("2");
        assertThat(JsonPath.<List<Object>>read(ok(get(gerant, url("&who=TEAM"))), "$.rows")).isEmpty();
        assertThat(get(gerant, "/api/crew/month/export?projectId=" + site).statusCode()).isEqualTo(200);
    }

    @Test
    void whoDoesNotSeeTheChantier_seesNothing() {
        sheet(first, line("Poseur", 4, 8, ""));
        refused(get(member("CHEF_CHANTIER", otherSite), url("")), 404, "PROJECT_NOT_FOUND");
        refused(get(stranger(), url("")), 404, "PROJECT_NOT_FOUND");
        refused(get(gerant, "/api/crew/month?month=hier"), 400, "MONTH_INVALID");
        assertThat(JsonPath.<List<Object>>read(ok(get(member("CHEF_CHANTIER", site), url(""))), "$.rows")).hasSize(1);
    }
}
