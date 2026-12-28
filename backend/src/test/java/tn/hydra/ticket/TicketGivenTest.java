package tn.hydra.ticket;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T336: « Confier à… », on a ticket already made. Through the real server, invented data only. */
class TicketGivenTest extends WebCompany {

    private UUID chefId;
    private UUID readerId;
    private String page;

    @BeforeEach
    void aLeakWithoutAPerson() {
        chefId = on("CHEF_CHANTIER");
        readerId = on("CONDUCTEUR");
        page = "/api/tickets/" + id("insert into ticket (org_id, title, project_id, created_by, status, type, category) values (?, 'Fuite', ?, ?, 'OPEN', 'PROBLEME', 'AUTRE') returning id", org, site, chefId);
    }

    @Test
    void theGerant_seesWhoMayTakeIt_andGivesIt_andThePersonHasIt() {
        user("CONDUCTEUR", false);                                                       // on no chantier
        UUID gone = on("CONDUCTEUR");
        jdbc.update("update app_user set is_active = false where id = ?", gone);
        assertThat(actions(gerant)).contains("ASSIGN");
        List<String> people = JsonPath.read(ok(get(gerant, page + "/people")), "$[*].id");
        assertThat(people).contains(chefId.toString(), readerId.toString(), gerantId.toString()).doesNotContain(gone.toString()).hasSize(3);

        ok(put(gerant, page, "{\"assignedToId\":\"" + readerId + "\"}"));
        assertThat(actions(signIn(readerId))).contains("START");
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, page + "/timeline")), "$[*].body")).last().asString().startsWith("Confié à ");
        assertThat(JsonPath.<Integer>read(ok(get(signIn(readerId), "/api/tickets/summary")), "$.mine")).isEqualTo(1);
    }

    /** Who made it may give it; who only reads it may not, and does not get the list of the people. */
    @Test
    void whoMayGiveIt() {
        assertThat(actions(signIn(chefId))).contains("ASSIGN");
        String reader = signIn(readerId);
        assertThat(actions(reader)).doesNotContain("ASSIGN");
        assertThat(get(reader, page + "/people").statusCode()).isEqualTo(403);
        assertThat(put(reader, page, "{\"assignedToId\":\"" + readerId + "\"}").statusCode()).isEqualTo(403);
        assertThat(get(stranger(), page + "/people").statusCode()).isEqualTo(404);
    }

    @Test
    void neverToSomebodyWhoLeft_norToSomebodyWhoDoesNotSeeTheChantier_norWhenItIsOver() {
        UUID outside = user("CONDUCTEUR", false), gone = on("CONDUCTEUR");
        jdbc.update("update app_user set is_active = false where id = ?", gone);
        for (UUID wrong : List.of(outside, gone)) refused(put(gerant, page, "{\"assignedToId\":\"" + wrong + "\"}"), 409, "NOT_FOR_THIS_PERSON");
        jdbc.update("update ticket set status = 'CLOSED' where id = ?::uuid", page.substring(13));
        assertThat(actions(gerant)).doesNotContain("ASSIGN");
        refused(put(gerant, page, "{\"assignedToId\":\"" + readerId + "\"}"), 409, "TICKET_OVER");
    }

    private List<String> actions(String who) { return JsonPath.read(ok(get(who, page + "/actions")), "$"); }

    private UUID on(String role) {
        UUID who = user(role, false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, who);
        return who;
    }
}
