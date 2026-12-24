package tn.hydra.ticket;

import org.junit.jupiter.api.Test;
import tn.hydra.support.ServerTest;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Who cannot read a ticket cannot change it: one rule for all its addresses. Fake data only. */
class TicketRightsTest extends ServerTest {

    @Test
    void aPrivateTask_isClosedToTheOthers_forWritingToo() {
        UUID gerant = company("SOC-A"), site = project("PRJ-A", gerant);
        UUID task = id("insert into ticket (org_id, title, project_id, assigned_to, created_by, status, type, category, is_private) values (?, 'Privé', ?, ?, ?, 'OPEN', 'TACHE', 'AUTRE', true) returning id",
                org, site, gerant, gerant);
        String other = member("CONDUCTEUR", site), page = "/api/tickets/" + task;
        assertThat(get(other, page).statusCode()).isEqualTo(404);
        assertThat(put(other, page, "{\"priority\":\"HIGH\"}").statusCode()).isEqualTo(403);
        assertThat(post(other, page + "/close", "{}").statusCode()).isEqualTo(403);
        for (String p : new String[] {"/transitions", "/documents", "/actions", "/timeline"}) assertThat(get(other, page + p).statusCode()).as(p).isEqualTo(403);
        ok(put(signIn(gerant), page, "{\"priority\":\"HIGH\"}"));
        refused(post(signIn(gerant), page + "/close", "{}"), 409, "USE_ACTIONS");
    }

}
