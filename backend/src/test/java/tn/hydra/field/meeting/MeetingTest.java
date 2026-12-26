package tn.hydra.field.meeting;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T229 (docs/modules/field/reunion.md): one meeting a day, a decision becomes one task, what is not done comes back. Invented data only. */
class MeetingTest extends WebCompany {

    private final LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis")), before = today.minusDays(7);

    private String page(String who, LocalDate day) { return ok(get(who, "/api/site-meetings?projectId=" + site + "&day=" + day)); }

    private String decision(UUID id, LocalDate day, String what, String who) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"heldOn\":\"" + day + "\",\"what\":\"" + what + "\"," + who + "}";
    }

    @Test
    void aDecision_isOneTask_andItsStateIsReadFromIt() {
        UUID chief = user("CHEF_CHANTIER", false), id = UUID.randomUUID();
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, chief);
        String body = decision(id, before, "Commander les tampons", "\"userId\":\"" + chief + "\",\"dueOn\":\"" + before.plusDays(2) + "\"");
        ok(post(gerant, "/api/site-meetings/decisions", body));
        ok(post(gerant, "/api/site-meetings/decisions", body));
        assertThat(jdbc.queryForObject("select count(*) from ticket where project_id = ? and type = 'TACHE' and assigned_to = ?", Integer.class, site, chief)).as("pressed twice, one task").isOne();
        String p = page(signIn(chief), today);
        assertThat(JsonPath.<List<Object>>read(p, "$.before")).hasSize(1);
        assertThat(JsonPath.<Boolean>read(p, "$.before[0].late")).isTrue();
        assertThat(JsonPath.<Boolean>read(p, "$.mayWrite")).isFalse();
        refused(post(gerant, "/api/site-meetings/decisions/" + id + "/done", "{\"done\":true}"), 409, "MEETING_TASK");
        jdbc.update("update ticket set status = 'CLOSED', closed_at = now() where project_id = ?", site);
        assertThat(JsonPath.<List<Object>>read(page(gerant, today), "$.before")).as("done: it does not come back").isEmpty();
        assertThat(text(page(gerant, before), "$.decisions[0].state")).isEqualTo("Fait");
    }

    @Test
    void somebodyOutside_isClosedHere_andOnlyByWhoWrites() {
        UUID id = UUID.randomUUID();
        String chief = member("CHEF_CHANTIER", site), url = "/api/site-meetings/decisions/" + id + "/done";
        ok(post(member("CHEF_PROJET", site), "/api/site-meetings/decisions", decision(id, before, "Donner le plan du carrefour", "\"outside\":\"Bureau d'études\"")));
        assertThat(post(chief, url, "{\"done\":true}").statusCode()).isEqualTo(403);
        refused(post(member("CHEF_PROJET", otherSite), url, "{\"done\":true}"), 404, "MEETING_DECISION_NOT_FOUND");
        ok(post(gerant, url, "{\"done\":true}"));
        assertThat(JsonPath.<List<Object>>read(page(gerant, today), "$.before")).isEmpty();
        ok(post(gerant, url, "{\"done\":false}"));
        assertThat(JsonPath.<List<Object>>read(page(gerant, today), "$.before")).as("a wrong press is taken back").hasSize(1);
        assertThat(get(chief, "/api/site-meetings/export?projectId=" + site).statusCode()).isEqualTo(200);
    }

    @Test
    void theWordsOfTheMeeting_areNeverWrittenOverSomebodyElse() {
        String head = "{\"projectId\":\"" + site + "\",\"heldOn\":\"" + today + "\",\"present\":\"Chef, topographe\",\"notes\":\"Rue fermée lundi\"";
        ok(put(gerant, "/api/site-meetings", head + "}"));
        refused(put(gerant, "/api/site-meetings", head + "}"), 409, "MEETING_CHANGED");
        ok(put(gerant, "/api/site-meetings", head + ",\"version\":1}"));
        assertThat(text(page(gerant, today), "$.meeting.notes")).isEqualTo("Rue fermée lundi");
        assertThat(JsonPath.<List<Object>>read(page(gerant, today), "$.past")).hasSize(1);
        assertThat(put(member("CHEF_CHANTIER", site), "/api/site-meetings", head + "}").statusCode()).isEqualTo(403);
        refused(get(member("CHEF_CHANTIER", otherSite), "/api/site-meetings?projectId=" + site), 404, "PROJECT_NOT_FOUND");
        refused(put(gerant, "/api/site-meetings", head.replace(today.toString(), today.plusDays(1).toString()) + "}"), 400, "MEETING_DAY");
    }

    @Test
    void aDecision_hasOnePersonOfTheChantier() {
        String stranger = "\"userId\":\"" + user("CHEF_CHANTIER", false) + "\"";
        refused(post(gerant, "/api/site-meetings/decisions", decision(UUID.randomUUID(), today, "Faire le plan", stranger)), 400, "MEETING_WHO");
        refused(post(gerant, "/api/site-meetings/decisions", decision(UUID.randomUUID(), today, "Faire le plan", "\"outside\":\"\"")), 400, "MEETING_WHO");
        refused(post(gerant, "/api/site-meetings/decisions", decision(UUID.randomUUID(), today, " ", "\"outside\":\"Client\"")), 400, "MEETING_WHAT");
        refused(post(gerant, "/api/site-meetings/decisions", decision(UUID.randomUUID(), today, "Faire le plan", "\"outside\":\"Client\",\"dueOn\":\"" + before + "\"")), 400, "MEETING_DUE");
    }

    @Test
    void openReserves_areSaidToWhoReadsThem() {
        jdbc.update("insert into ticket (org_id, title, status, priority, project_id, created_by, type, category, origin) values (?, 'Regard R7 à reprendre', 'OPEN', 'MEDIUM', ?, ?, 'RESERVE', 'MALFACON', 'CLIENT')", org, site, gerantId);
        String p = page(gerant, today);
        assertThat(text(p, "$.problems[0].title")).isEqualTo("Regard R7 à reprendre");
        assertThat(num(p, "$.problemCount")).isEqualByComparingTo("1");
    }
}
