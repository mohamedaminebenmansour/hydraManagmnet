package tn.hydra.process;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.guard.ServerTest;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T289: « Mes actions » is the one inbox. The problems wait there with the voices, the requests and the money. */
class InboxTest extends ServerTest {

    private UUID worker, lead;
    private String asWorker, asLead;

    @BeforeEach
    void people() {
        company("SOC-A");
        worker = user("QA");
        lead = user("CONDUCTEUR");
        asWorker = signIn(worker);
        asLead = signIn(lead);
    }

    /** A problem waits for the one who has it; without anybody, for who may give it; repaired, for who reported it. */
    @Test
    void aProblem_waitsForOnePersonAtATime() {
        UUID p = problem("Fuite au regard R3", "OPEN", null, worker, 0);
        assertThat(todo(asWorker)).doesNotContain("Fuite au regard R3");
        assertThat(todo(owner)).contains("Fuite au regard R3");
        assertThat(JsonPath.<List<String>>read(list(owner, "family=PROBLEM"), "$.items[*].stepName")).containsExactly("À confier à quelqu'un");

        jdbc.update("update ticket set assigned_to = ?, status = 'IN_PROGRESS', due_at = current_date - 1 where id = ?", lead, p);
        assertThat(todo(asLead)).contains("Fuite au regard R3");
        assertThat(todo(owner)).as("somebody has it").doesNotContain("Fuite au regard R3");
        assertThat(JsonPath.<List<Boolean>>read(list(asLead, "family=PROBLEM"), "$.items[*].late")).containsExactly(true);
        assertThat(JsonPath.<List<String>>read(list(asLead, "tab=LATE"), "$.items[*].subjectLabel")).containsExactly("Fuite au regard R3");

        jdbc.update("update ticket set status = 'RESOLVED' where id = ?", p);
        assertThat(todo(asLead)).doesNotContain("Fuite au regard R3");
        assertThat(JsonPath.<List<String>>read(list(asWorker, "family=PROBLEM"), "$.items[*].stepName")).containsExactly("Réparé, à vérifier");
        jdbc.update("update ticket set status = 'CLOSED' where id = ?", p);
        for (String who : List.of(owner, asWorker, asLead)) assertThat(todo(who)).doesNotContain("Fuite au regard R3");
    }

    /** The numbers of the words above the list do not move when one is pressed; their sum is the number of the bell. */
    @Test
    void theFamilies_addUpToTheBell() {
        problem("Barrière cassée", "OPEN", null, worker, 0);
        problem("Rocher", "IN_PROGRESS", gerant, worker, -3);
        jdbc.update("insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, quantity, uom, status) values (gen_random_uuid(), ?, ?, 'WORK', 'web', ?, now(), 5, 'ML', 'PENDING')", org, site, worker);
        String all = list(owner, "");
        List<Integer> counts = JsonPath.read(all, "$.families[*].count");
        assertThat(counts.stream().mapToInt(Integer::intValue).sum()).isEqualTo(JsonPath.<Integer>read(ok(get(owner, "/api/my-actions/count")), "$.todo"));
        assertThat(JsonPath.<List<Integer>>read(all, "$.families[?(@.code=='PROBLEM')].count")).containsExactly(2);
        assertThat(JsonPath.<List<Integer>>read(all, "$.families[?(@.code=='PROBLEM')].late")).containsExactly(1);
        String entries = list(owner, "family=ENTRY");
        assertThat(JsonPath.<List<String>>read(entries, "$.items[*].subjectType")).containsOnly("SITE_ENTRY");
        assertThat(JsonPath.<Object>read(entries, "$.families").toString()).isEqualTo(JsonPath.<Object>read(all, "$.families").toString());
        assertThat(get(owner, "/api/my-actions?family=AUTRE").statusCode()).isEqualTo(400);
        assertThat(get(owner, "/api/my-actions/export?family=PROBLEM").statusCode()).isEqualTo(200);
    }

    /** The home page keeps its two lines about problems: nothing is said twice there. Another company sees nothing. */
    @Test
    void theHomePage_saysAProblemOnce_andAnotherCompanySeesNothing() {
        problem("Rocher", "IN_PROGRESS", gerant, worker, 0);
        List<String> lines = JsonPath.read(ok(get(owner, "/api/home")), "$.lines[*].code");
        assertThat(lines).contains("MY_TICKETS").doesNotContain("PROBLEM");
        company("SOC-B");
        assertThat(todo(owner)).doesNotContain("Rocher");
    }

    private UUID problem(String title, String status, UUID to, UUID by, int due) {
        return id("insert into ticket (org_id, project_id, title, type, status, priority, assigned_to, created_by, due_at) values (?, ?, ?, 'PROBLEME', ?, 'MEDIUM', ?, ?, case when ? < 0 then current_date + ? end) returning id",
                org, site, title, status, to, by, due, due);
    }

    private String list(String who, String params) { return ok(get(who, "/api/my-actions?" + params)); }

    private List<String> todo(String who) { return JsonPath.read(list(who, "size=200"), "$.items[*].subjectLabel"); }
}
