package tn.hydra.field;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.guard.ServerTest;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T315 (docs/modules/saisies-terrain.md R12): the work of the site waits for one person with a name, and every page says the same number. */
class WorkCheckerTest extends ServerTest {

    private UUID runs, measures;
    private String asRuns, asMeasures;

    @BeforeEach
    void people() {
        company("SOC-A");
        measures = user("METREUR");
        runs = user("CONDUCTEUR");
        asRuns = signIn(runs);
        asMeasures = signIn(measures);
        for (int i = 0; i < 3; i++) laid();
    }

    /** Nobody chosen: who runs the works, not everybody who may check. The others keep the right. */
    @Test
    void theWork_waitsForOnePerson_andEveryPageSaysTheSameNumber() {
        assertThat(List.of(count(asRuns), count(asMeasures))).containsExactly(3, 0);
        assertThat(bell(asRuns)).isEqualTo(3);
        assertThat(home(asRuns)).containsExactly(3);
        assertThat(List.of(count(owner), bell(owner), home(owner).getFirst())).as("the gérant sees all, as for the approvals").containsOnly(3);
        assertThat(JsonPath.<List<String>>read(ok(get(owner, "/api/blockers")), "$..name")).as("« Qui bloque quoi » names one person").contains("CONDUCTEUR").doesNotContain("METREUR");
        String letter = ok(get(asRuns, "/api/notices/example"));
        assertThat(JsonPath.<List<Integer>>read(letter, "$.lines[?(@.text=='Saisies de terrain à vérifier')].count")).containsExactly(3);
        assertThat(JsonPath.<String>read(ok(get(asRuns, "/api/my-actions?family=ENTRY")), "$.items[0].subjectLabel")).as("each line can be told apart").startsWith("5 ML");

        UUID one = laid();
        String page = ok(get(asMeasures, "/api/field-entries/" + one));
        assertThat(JsonPath.<Boolean>read(page, "$.entry.canCheck")).as("the others may still help").isTrue();
        assertThat(JsonPath.<Boolean>read(page, "$.checker.me")).isFalse();
        assertThat(JsonPath.<Boolean>read(page, "$.checker.named")).isFalse();
        ok(post(asMeasures, "/api/field-entries/" + one + "/refuse", "{\"reason\":\"Photo floue\"}"));
        assertThat(count(asRuns)).isEqualTo(3);
    }

    @Test
    void theCompanyChooses_andTheReplacementTakesOver() {
        name(measures, runs);
        assertThat(List.of(count(asRuns), count(asMeasures))).containsExactly(0, 3);
        assertThat(JsonPath.<Boolean>read(ok(get(owner, "/api/field-entries/work-checker?projectId=" + site)), "$.named")).isTrue();
        jdbc.update("update app_user set absent_until = current_date + 3 where id = ?", measures);
        assertThat(List.of(count(asRuns), count(asMeasures))).as("away: the replacement").containsExactly(3, 0);
        jdbc.update("update app_user set is_active = false where id = ?", runs);
        assertThat(count(owner)).as("nobody else: the gérant, never nobody").isEqualTo(3);
    }

    @Test
    void whoMayNotCheck_isNotChosen() {
        UUID chief = user("CHEF_CHANTIER");
        refused(put(owner, "/api/projects/" + site + "/process-role-assignees", "{\"items\":[{\"roleCode\":\"WORK_CHECK\",\"userId\":\"" + chief + "\"}]}"), 400, "MAY_NOT_CHECK");
        UUID his = site;
        company("SOC-B");
        assertThat(get(owner, "/api/field-entries/work-checker?projectId=" + his).body()).as("another company reads nothing").isEmpty();
    }

    private UUID laid() {
        return id("insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, quantity, uom, status) values (gen_random_uuid(), ?, ?, 'WORK', 'web', ?, now(), 5, 'ML', 'PENDING') returning id", org, site, gerant);
    }

    private void name(UUID who, UUID replaces) {
        ok(put(owner, "/api/projects/" + site + "/process-role-assignees", "{\"items\":[{\"roleCode\":\"WORK_CHECK\",\"userId\":\"" + who + "\",\"substituteUserId\":\"" + replaces + "\"}]}"));
    }

    private int count(String who) { return JsonPath.read(ok(get(who, "/api/my-actions?family=ENTRY")), "$.todo"); }
    private int bell(String who) { return JsonPath.read(ok(get(who, "/api/my-actions/count")), "$.todo"); }
    private List<Integer> home(String who) { return JsonPath.read(ok(get(who, "/api/home")), "$.lines[?(@.code=='SITE_ENTRY')].count"); }
}
