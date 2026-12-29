package tn.hydra.field.crew;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T215, T216 (docs/modules/field/pointage.md PT-5 to PT-12, D313): the names of our own employees. Invented names only. */
class CrewNamesTest extends WebCompany {

    private final LocalDate day = LocalDate.now(ZoneId.of("Africa/Tunis"));
    private String chef;

    @BeforeEach
    void people() { chef = member("CHEF_CHANTIER", site); }

    private void on() { ok(put(gerant, "/api/crew/names", "{\"on\":true,\"told\":true}")); }

    private static String worker(String name, String trade, String mark) { return "{\"name\":\"" + name + "\",\"trade\":\"" + trade + "\",\"mark\":\"" + mark + "\"}"; }

    private HttpResponse<String> sheet(String who, UUID id, UUID project, LocalDate on, Integer version, String lines, String workers) {
        return form(who, "/api/site-days", "sheet", "{\"id\":\"" + id + "\",\"projectId\":\"" + project + "\",\"day\":\"" + on + "\",\"version\":" + version + ",\"works\":[],\"note\":\"Jour\",\"lines\":[" + lines + "]"
                + (workers == null ? "" : ",\"workers\":[" + workers + "]") + "}", "files", "image/png", 0);
    }

    private static String line(String trade, int n) { return "{\"kind\":\"PEOPLE\",\"name\":\"" + trade + "\",\"quantity\":" + n + ",\"hours\":8}"; }

    @Test
    void namesAreOff_untilTheGerantSwitchesThemOn_andSaysThatPeopleWereTold() {
        refused(sheet(chef, UUID.randomUUID(), site, day, null, "", worker("Ali Un", "Poseur", "PRESENT")), 409, "NAMES_OFF");
        assertThat(JsonPath.<Boolean>read(ok(get(chef, "/api/crew/people")), "$.on")).isFalse();
        refused(put(chef, "/api/crew/names", "{\"on\":true,\"told\":true}"), 409, "OWNER_ONLY");
        refused(put(gerant, "/api/crew/names", "{\"on\":true}"), 400, "NOT_TOLD");
        on();
        assertThat(JsonPath.<Boolean>read(ok(get(chef, "/api/crew/people")), "$.on")).isTrue();
    }

    @Test
    void aListFromExcel_isReadFirst_thenWrittenOnce_andOneBadLineStopsOnlyItself() {
        String lines = "{\"lines\":[{\"name\":\"Ali Un\",\"trade\":\"Poseur\"},{\"name\":\"ALI UN\",\"trade\":\"Poseur\"},{\"name\":\"Sami Deux\"},{\"name\":\"Nour 12345678\",\"trade\":\"Maçon\"},{\"name\":\"Adel Quatre\",\"trade\":\"Maçon\"}],\"save\":%s}";
        String boss = member("CHEF_PROJET", site);
        refused(post(boss, "/api/crew/people/many", lines.formatted(true)), 409, "NAMES_OFF");
        on();
        assertThat(post(chef, "/api/crew/people/many", lines.formatted(true)).statusCode()).isEqualTo(403);
        String r = ok(post(boss, "/api/crew/people/many", lines.formatted(false)));
        assertThat(num(r, "$.added")).isEqualByComparingTo("2");
        assertThat(num(r, "$.known")).isEqualByComparingTo("1");
        assertThat(JsonPath.<List<Integer>>read(r, "$.wrong[*].line")).containsExactly(3, 4);
        assertThat(num(ok(get(boss, "/api/crew/people")), "$.total")).as("only read").isEqualByComparingTo("0");
        ok(post(boss, "/api/crew/people/many", lines.formatted(true)));
        assertThat(num(ok(post(boss, "/api/crew/people/many", lines.formatted(true))), "$.added")).as("pasted twice").isEqualByComparingTo("0");
        assertThat(num(ok(get(boss, "/api/crew/people")), "$.total")).isEqualByComparingTo("2");
    }

    @Test
    void theNames_makeTheNumbers_andAnOldPhoneErasesNone() {
        on();
        UUID id = UUID.randomUUID();
        ok(sheet(chef, id, site, day.minusDays(1), null, line("Gardien", 1), worker("Ali Un", "Poseur", "PRESENT") + "," + worker("Sami Deux", "Poseur", "PRESENT") + "," + worker("Nour Trois", "Poseur", "HALF") + "," + worker("Adel Quatre", "Maçon", "ABSENT")));
        String s = ok(get(chef, "/api/site-days/" + id));
        assertThat(num(s, "$.day.people")).as("2 present, 1 half a day, 1 watchman without a name; the absent one is not there").isEqualByComparingTo("4");
        assertThat(num(s, "$.day.peopleHours")).isEqualByComparingTo("28");
        assertThat(JsonPath.<List<String>>read(s, "$.workers[*].mark")).containsExactly("ABSENT", "PRESENT", "HALF", "PRESENT");

        // the next day: everybody of the last sheet is proposed present
        String start = ok(get(chef, "/api/site-days/start?projectId=" + site + "&day=" + day));
        assertThat(JsonPath.<List<String>>read(start, "$.names.people[*].name")).containsExactly("Adel Quatre", "Ali Un", "Nour Trois", "Sami Deux");
        assertThat(JsonPath.<List<String>>read(start, "$.names.people[*].mark")).containsOnly("PRESENT");

        // a sender that does not know the names sends back the numbers it read: nothing twice, no name lost
        ok(sheet(chef, id, site, day.minusDays(1), 0, line("Poseur", 2) + "," + line("Gardien", 1), null));
        String after = ok(get(chef, "/api/site-days/" + id));
        assertThat(JsonPath.<List<Object>>read(after, "$.workers")).hasSize(4);
        assertThat(num(after, "$.day.people")).isEqualByComparingTo("3");
    }

    /** T364 (PT-4b): it rained. They came, nobody worked, nobody was absent. */
    @Test
    void aRainDay_ourPeopleAreThere_withZeroHours_andTheReason() {
        on();
        UUID id = UUID.randomUUID();
        String none = "{\"name\":\"%s\",\"trade\":\"Poseur\",\"mark\":\"PRESENT\",\"hours\":0%s}", rain = ",\"idleReason\":\"RAIN\"";
        refused(sheet(chef, id, site, day, null, "", none.formatted("Ali Un", "")), 400, "LINE_REASON");
        refused(sheet(chef, id, site, day, null, "", none.formatted("Ali Un", ",\"idleReason\":\"HOLIDAY\"")), 400, "LINE_REASON");
        ok(sheet(chef, id, site, day, null, "", none.formatted("Ali Un", rain) + "," + none.formatted("Sami Deux", rain) + "," + worker("Adel Quatre", "Maçon", "ABSENT")));
        String s = ok(get(chef, "/api/site-days/" + id));
        assertThat(JsonPath.<List<String>>read(s, "$.workers[?(@.mark == 'PRESENT')].idleReason")).containsExactly("RAIN", "RAIN");
        assertThat(JsonPath.<List<String>>read(s, "$.lines[*].idleReason")).as("one line for the two, with its reason").containsExactly("RAIN");
        assertThat(num(s, "$.day.peopleHours")).isEqualByComparingTo("0");
        String month = "?projectId=" + site + "&month=" + day.toString().substring(0, 7), persons = ok(get(chef, "/api/crew/month/people" + month));
        assertThat(JsonPath.<List<Number>>read(persons, "$.items[*].absences").stream().map(Number::intValue)).as("only who did not come").containsExactly(1, 0, 0);
        assertThat(JsonPath.<List<Number>>read(persons, "$.items[*].came").stream().map(Number::intValue)).containsExactly(0, 1, 1);
        assertThat(num(persons, "$.days")).as("no day worked, like the page by trade").isEqualByComparingTo(num(ok(get(chef, "/api/crew/month" + month)), "$.personDays"));
    }

    @Test
    void onePerson_isNeverCountedTwiceTheSameDay() {
        on();
        ok(sheet(chef, UUID.randomUUID(), site, day, null, "", worker("Ali Un", "Poseur", "PRESENT")));
        refused(sheet(gerant, UUID.randomUUID(), otherSite, day, null, "", worker("ali un", "Poseur", "HALF")), 409, "PERSON_ELSEWHERE");
        ok(sheet(gerant, UUID.randomUUID(), otherSite, day, null, "", worker("Ali Un", "Poseur", "ABSENT")));
        refused(sheet(chef, UUID.randomUUID(), site, day.minusDays(1), null, "", worker("Sami", "Poseur", "PRESENT") + "," + worker("SAMI", "Poseur", "HALF")), 400, "PERSON_TWICE");
        refused(sheet(chef, UUID.randomUUID(), site, day.minusDays(1), null, "", worker("Ali 98765432", "Poseur", "PRESENT")), 400, "PERSON_NAME");
        assertThat(jdbc.queryForObject("select count(*) from site_worker_name where org_id = ?", Integer.class, org)).isEqualTo(1);
    }

    @Test
    void aNameErased_isNowhere_andTheDaysStay() {
        on();
        UUID id = UUID.randomUUID();
        ok(sheet(chef, id, site, day, null, "", worker("Ali Un", "Poseur", "PRESENT") + "," + worker("Sami Deux", "Poseur", "PRESENT")));
        String list = ok(get(chef, "/api/crew/people?q=ali"));
        String person = JsonPath.read(list, "$.items[0].id");
        refused(post(chef, "/api/crew/people/" + person + "/erase", "{}"), 409, "OWNER_ONLY");
        ok(post(gerant, "/api/crew/people/" + person + "/erase", "{}"));

        String s = ok(get(chef, "/api/site-days/" + id));
        assertThat(JsonPath.<List<String>>read(s, "$.workers[*].name")).containsExactly("Sami Deux", "Nom effacé");
        assertThat(num(s, "$.day.people")).isEqualByComparingTo("2");
        assertThat(ok(get(gerant, "/api/history/SITE_DAY?id=" + id))).doesNotContain("Ali Un").contains("Sami Deux");
        for (String table : List.of("change_log", "event_log")) {
            assertThat(jdbc.queryForObject("select count(*) from " + table + " t where t.org_id = ? and to_jsonb(t)::text like '%Ali Un%'", Integer.class, org)).as(table).isZero();
        }
        // the sheet is changed later: the erased person stays counted, and cannot come back by the form
        ok(sheet(chef, id, site, day, 0, "", worker("Sami Deux", "Poseur", "HALF") + "," + worker("Nom effacé", "Poseur", "PRESENT")));
        assertThat(num(ok(get(chef, "/api/site-days/" + id)), "$.day.people")).isEqualByComparingTo("2");
    }

    @Test
    void whoDoesNotSeeTheChantier_doesNotSeeItsNames() {
        on();
        ok(sheet(chef, UUID.randomUUID(), site, day, null, "", worker("Ali Un", "Poseur", "PRESENT")));
        String person = JsonPath.read(ok(get(gerant, "/api/crew/people")), "$.items[0].id"), body = "{\"name\":\"Ali Un\",\"trade\":\"Maçon\",\"archived\":false,\"version\":0}";
        assertThat(JsonPath.<List<Object>>read(ok(get(member("CHEF_CHANTIER", otherSite), "/api/crew/people")), "$.items")).isEmpty();
        refused(put(member("CHEF_PROJET", otherSite), "/api/crew/people/" + person, body), 404, "PERSON_NOT_FOUND");
        assertThat(JsonPath.<List<Object>>read(ok(get(stranger(), "/api/crew/people")), "$.items")).isEmpty();
        String manager = member("CHEF_PROJET", site);
        ok(put(manager, "/api/crew/people/" + person, body));
        refused(put(manager, "/api/crew/people/" + person, body), 409, "PERSON_CHANGED");
        ok(post(manager, "/api/crew/people", "{\"name\":\"Nour Trois\",\"trade\":\"Maçon\"}"));
        refused(post(manager, "/api/crew/people", "{\"name\":\"nour trois\",\"trade\":\"Maçon\"}"), 409, "PERSON_EXISTS");
        ok(put(gerant, "/api/crew/names", "{\"on\":false}"));
        assertThat(JsonPath.<List<Object>>read(ok(get(gerant, "/api/crew/people")), "$.items")).as("switched off: hidden").isEmpty();
    }
}
