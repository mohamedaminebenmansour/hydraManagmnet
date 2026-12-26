package tn.hydra.field.crew;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T217, T218 (docs/modules/field/pointage.md PT-14 to PT-16): the month of each person, and the week that somebody checked. Invented names only. */
class CrewWeekTest extends WebCompany {

    /** The first Monday of last month: the whole week is over, whatever today is. */
    private final LocalDate monday = LocalDate.now(ZoneId.of("Africa/Tunis")).withDayOfMonth(1).minusMonths(1).with(TemporalAdjusters.firstInMonth(DayOfWeek.MONDAY));
    private final UUID first = UUID.randomUUID();
    private String month;

    private void sheet(UUID id, LocalDate day, Integer version, String workers) {
        ok(form(gerant, "/api/site-days", "sheet", "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"day\":\"" + day + "\",\"version\":" + version + ",\"works\":[],\"lines\":[],\"workers\":[" + workers + "]}", "files", "image/png", 0));
    }

    private static String worker(String name, String mark) { return "{\"name\":\"" + name + "\",\"trade\":\"Poseur\",\"mark\":\"" + mark + "\"}"; }

    @BeforeEach
    void twoSheets() {
        month = "projectId=" + site + "&month=" + monday.toString().substring(0, 7);
        ok(put(gerant, "/api/crew/names", "{\"on\":true,\"told\":true}"));
        sheet(first, monday, null, worker("Ali Un", "PRESENT") + "," + worker("Sami Deux", "HALF"));
        sheet(UUID.randomUUID(), monday.plusDays(1), null, worker("Ali Un", "PRESENT") + "," + worker("Sami Deux", "ABSENT"));
    }

    @Test
    void theMonthOfEachPerson_saysDaysHalvesAndAbsences_andAgreesWithTheTrades() {
        String p = ok(get(gerant, "/api/crew/month/people?" + month));
        assertThat(JsonPath.<List<String>>read(p, "$.items[*].name")).containsExactly("Ali Un", "Sami Deux");
        assertThat(num(p, "$.items[0].days")).isEqualByComparingTo("2");
        assertThat(num(p, "$.items[1].days")).isEqualByComparingTo("0.5");
        assertThat(num(p, "$.items[1].halves")).isEqualByComparingTo("1");
        assertThat(num(p, "$.items[1].absences")).isEqualByComparingTo("1");
        assertThat(num(p, "$.items[1].hours")).isEqualByComparingTo("4");
        assertThat(num(p, "$.days")).isEqualByComparingTo("2.5");
        assertThat(num(ok(get(gerant, "/api/crew/month?" + month)), "$.personDays")).as("the page by trade says the same").isEqualByComparingTo("2.5");
        assertThat(JsonPath.<List<Object>>read(ok(get(gerant, "/api/crew/month/people?q=sami&" + month)), "$.items")).hasSize(1);
        assertThat(get(gerant, "/api/crew/month/people/export?" + month).statusCode()).isEqualTo(200);
        refused(get(member("CHEF_CHANTIER", otherSite), "/api/crew/month/people?" + month), 404, "PROJECT_NOT_FOUND");
        ok(put(gerant, "/api/crew/names", "{\"on\":false}"));
        assertThat(JsonPath.<List<Object>>read(ok(get(gerant, "/api/crew/month/people?" + month)), "$.items")).isEmpty();
    }

    @Test
    void aWeekIsChecked_byWhoChecksTheChantier_andSaysWhatChangedAfter() {
        String body = "{\"projectId\":\"" + site + "\",\"week\":\"" + monday + "\"}", mine = "$[?(@.from == '" + monday + "')]";
        assertThat(get(member("CHEF_CHANTIER", site), "/api/crew/weeks?" + month).statusCode()).isEqualTo(200);
        assertThat(post(member("CHEF_CHANTIER", site), "/api/crew/weeks", body).statusCode()).isEqualTo(403);
        refused(post(member("CHEF_PROJET", otherSite), "/api/crew/weeks", body), 404, "PROJECT_NOT_FOUND");
        refused(post(gerant, "/api/crew/weeks", body.replace(monday.toString(), monday.plusDays(1).toString())), 400, "WEEK_INVALID");
        refused(post(gerant, "/api/crew/weeks", body.replace(monday.toString(), monday.plusWeeks(8).toString())), 409, "WEEK_NOT_OVER");
        refused(post(gerant, "/api/crew/weeks", body.replace(monday.toString(), monday.minusWeeks(1).toString())), 409, "WEEK_EMPTY");

        assertThat(JsonPath.<List<Boolean>>read(ok(get(member("CHEF_CHANTIER", site), "/api/crew/weeks?" + month)), mine + ".mayCheck")).as("no button that the server refuses").containsExactly(false);
        ok(post(member("CHEF_PROJET", site), "/api/crew/weeks", body));
        String w = ok(get(gerant, "/api/crew/weeks?" + month));
        assertThat(JsonPath.<List<Integer>>read(w, mine + ".sheets")).containsExactly(2);
        assertThat(JsonPath.<List<Integer>>read(w, mine + ".missing")).as("Wednesday to Saturday").containsExactly(4);
        assertThat(JsonPath.<List<String>>read(w, mine + ".checkedBy").getFirst()).isNotBlank();
        assertThat(JsonPath.<List<List<String>>>read(w, mine + ".changed").getFirst()).isEmpty();

        sheet(first, monday, 0, worker("Ali Un", "PRESENT"));
        assertThat(JsonPath.<List<List<String>>>read(ok(get(gerant, "/api/crew/weeks?" + month)), mine + ".changed").getFirst()).containsExactly(monday.toString());
        ok(post(gerant, "/api/crew/weeks", body));
        assertThat(JsonPath.<List<List<String>>>read(ok(get(gerant, "/api/crew/weeks?" + month)), mine + ".changed").getFirst()).isEmpty();
    }
}
