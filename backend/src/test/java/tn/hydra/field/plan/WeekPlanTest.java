package tn.hydra.field.plan;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T228, T234, T235 (docs/modules/field/semaine.md): the week promised, what stops it, what was kept. Invented data only. */
class WeekPlanTest extends WebCompany {

    private final LocalDate monday = LocalDate.now(ZoneId.of("Africa/Tunis")).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));

    private String task(UUID id, LocalDate week, String what, String more) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"week\":\"" + week + "\",\"what\":\"" + what + "\",\"days\":127" + more + "}";
    }

    private String week(String who, LocalDate w) { return ok(get(who, "/api/site-week?projectId=" + site + "&week=" + w)); }

    @Test
    void whoChecksTheChantier_writesItsWeek_andWhoReadsIt_onlyReads() {
        UUID id = UUID.randomUUID();
        String boss = member("CHEF_PROJET", site), chief = member("CHEF_CHANTIER", site);
        ok(put(boss, "/api/site-week/tasks", task(id, monday, "Pose de conduite", ",\"quantity\":120,\"uom\":\"ml\"")));
        ok(put(boss, "/api/site-week/tasks", task(id, monday, "Pose de conduite", ",\"quantity\":120,\"uom\":\"ml\"")));
        String p = week(chief, monday.plusDays(3));
        assertThat(JsonPath.<List<Object>>read(p, "$.tasks")).as("sent twice, written once").hasSize(1);
        assertThat(num(p, "$.tasks[0].quantity")).isEqualByComparingTo("120");
        assertThat(JsonPath.<Boolean>read(p, "$.mayWrite")).isFalse();
        assertThat(put(chief, "/api/site-week/tasks", task(UUID.randomUUID(), monday, "Autre", "")).statusCode()).isEqualTo(403);
        refused(put(member("CHEF_PROJET", otherSite), "/api/site-week/tasks", task(UUID.randomUUID(), monday, "Autre", "")), 404, "PROJECT_NOT_FOUND");
        refused(get(member("CHEF_CHANTIER", otherSite), "/api/site-week?projectId=" + site), 404, "PROJECT_NOT_FOUND");
        refused(put(boss, "/api/site-week/tasks", task(UUID.randomUUID(), monday.plusDays(1), "Pose", "")), 400, "WEEK_INVALID");
        refused(put(boss, "/api/site-week/tasks", task(UUID.randomUUID(), monday, "", "")), 400, "WEEK_WHAT");
        refused(put(boss, "/api/site-week/tasks", task(id, monday, "Pose", ",\"version\":7")), 409, "WEEK_CHANGED");
        assertThat(get(chief, "/api/site-week/export?projectId=" + site + "&week=" + monday).statusCode()).isEqualTo(200);
    }

    @Test
    void theOneWhoLeadsTheTeam_saysWhatWasDone_andACauseIsAsked() {
        UUID chiefId = user("CHEF_CHANTIER", false), id = UUID.randomUUID();
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, chiefId);
        UUID team = id("insert into site_team (org_id, project_id, name, chief_id, created_by) values (?, ?, 'Équipe 1', ?, ?) returning id", org, site, chiefId, gerantId);
        ok(put(gerant, "/api/site-week/tasks", task(id, monday, "Pose de conduite", ",\"teamId\":\"" + team + "\"")));
        String chief = signIn(chiefId), url = "/api/site-week/tasks/" + id + "/answer";
        assertThat(post(member("CHEF_CHANTIER", site), url, "{\"result\":\"DONE\",\"version\":0}").statusCode()).as("not his team").isEqualTo(403);
        refused(post(chief, url, "{\"result\":\"NOT\",\"version\":0}"), 400, "WEEK_CAUSE");
        ok(post(chief, url, "{\"result\":\"NOT\",\"cause\":\"Pluie\",\"version\":0}"));
        refused(post(chief, url, "{\"result\":\"DONE\",\"version\":0}"), 409, "WEEK_CHANGED");
        String p = week(gerant, monday);
        assertThat(text(p, "$.tasks[0].cause")).isEqualTo("Pluie");
        assertThat(num(p, "$.kept[0].promised")).isEqualByComparingTo("1");
        assertThat(num(p, "$.kept[0].kept")).isEqualByComparingTo("0");
        assertThat(text(p, "$.causes[0].label")).isEqualTo("Pluie");
        refused(delete(gerant, "/api/site-week/tasks/" + id), 409, "WEEK_ANSWERED");
        ok(post(chief, url, "{\"result\":null,\"version\":1}"));
        ok(delete(gerant, "/api/site-week/tasks/" + id));
        assertThat(JsonPath.<List<Object>>read(week(gerant, monday), "$.tasks")).isEmpty();
    }

    @Test
    void whatWasNotFinished_isTakenAgainOnce() {
        UUID done = UUID.randomUUID(), not = UUID.randomUUID();
        LocalDate before = monday.minusWeeks(1);
        ok(put(gerant, "/api/site-week/tasks", task(done, before, "Terrassement", "")));
        ok(put(gerant, "/api/site-week/tasks", task(not, before, "Regards", ",\"missing\":\"Tampons fonte\"")));
        ok(post(gerant, "/api/site-week/tasks/" + done + "/answer", "{\"result\":\"DONE\",\"version\":0}"));
        assertThat(num(week(gerant, monday), "$.left")).isEqualByComparingTo("1");
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, "/api/site-week/today")), "$.empty[*].name")).as("the other chantier never wrote a week: nothing is asked").containsExactly("PRJ-A");
        assertThat(JsonPath.<List<Object>>read(ok(get(member("CHEF_CHANTIER", site), "/api/site-week/today")), "$.empty")).isEmpty();
        String body = "{\"projectId\":\"" + site + "\",\"week\":\"" + monday + "\"}";
        assertThat(num(ok(post(gerant, "/api/site-week/copy", body)), "$.tasks")).isEqualByComparingTo("1");
        assertThat(num(ok(post(gerant, "/api/site-week/copy", body)), "$.tasks")).as("pressed twice").isEqualByComparingTo("0");
        String p = week(gerant, monday);
        assertThat(JsonPath.<List<String>>read(p, "$.tasks[*].what")).containsExactly("Regards");
        assertThat(text(p, "$.tasks[0].missing")).isEqualTo("Tampons fonte");
        assertThat(num(p, "$.left")).isEqualByComparingTo("0");
    }

    @Test
    void whatHydraKnows_isSaidBeforeTheWork_onlyToWhoMaySeeIt() {
        UUID machine = id("insert into site_resource (org_id, kind, name, created_by) values (?, 'MACHINE', 'Pelle 1', ?) returning id", org, gerantId);
        jdbc.update("insert into machine_breakdown (id, org_id, resource_id, project_id, started_on, what, reported_by) values (gen_random_uuid(), ?, ?, ?, current_date, 'Flexible', ?)", org, machine, site, gerantId);
        jdbc.update("insert into site_request (id, org_id, project_id, kind, what, needed_on, asked_by, captured_at) values (gen_random_uuid(), ?, ?, 'MATERIAL', 'Tube DN 110', ?, ?, now())", org, site, java.sql.Date.valueOf(monday), gerantId);
        assertThat(JsonPath.<List<String>>read(week(gerant, monday), "$.sees[*].kind")).containsExactly("MACHINE", "REQUEST");
        assertThat(JsonPath.<List<String>>read(week(member("CHEF_CHANTIER", site), monday), "$.sees[*].kind")).as("a request of somebody else").doesNotContain("REQUEST");
        assertThat(JsonPath.<List<Object>>read(week(gerant, monday.minusWeeks(1)), "$.sees")).as("a week that is over").isEmpty();
    }

    @Test
    void today_saysOnlyTheDaysChosen() {
        int bit = 1 << (LocalDate.now(ZoneId.of("Africa/Tunis")).getDayOfWeek().getValue() - 1);
        ok(put(gerant, "/api/site-week/tasks", task(UUID.randomUUID(), monday, "Aujourd'hui", "").replace("\"days\":127", "\"days\":" + bit)));
        ok(put(gerant, "/api/site-week/tasks", task(UUID.randomUUID(), monday, "Un autre jour", "").replace("\"days\":127", "\"days\":" + (127 - bit))));
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, "/api/site-week/today")), "$.tasks[*].what")).containsExactly("Aujourd'hui");
        assertThat(JsonPath.<List<Object>>read(ok(get(stranger(), "/api/site-week/today")), "$.tasks")).isEmpty();
    }
}
