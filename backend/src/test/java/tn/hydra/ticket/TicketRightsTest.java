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

    /** The rule of « Annuler » and « Rouvrir »: who created it, the gérant, or a manager of the chantier. */
    @Test
    void aTicketIsChangedByItsCreatorTheGerantOrTheManager_notByEveryReader() {
        UUID gerant = company("SOC-A"), site = project("PRJ-A", gerant);
        UUID creator = user("CHEF_CHANTIER", false), manager = user("CONDUCTEUR", false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, creator);
        jdbc.update("insert into project_member (project_id, user_id, project_role) values (?, ?, 'MANAGER')", site, manager);
        String page = "/api/tickets/" + problem(site, creator), reader = member("CHEF_CHANTIER", site);
        assertThat(get(reader, page).statusCode()).isEqualTo(200);
        for (String body : new String[] {"{\"title\":\"Autre\"}", "{\"dueAt\":\"2027-01-31\"}", "{\"assignedToId\":\"" + manager + "\"}"}) {
            assertThat(put(reader, page, body).statusCode()).as(body).isEqualTo(403);
        }
        assertThat(jdbc.queryForObject("select title from ticket where id = ?", String.class, UUID.fromString(page.substring(13)))).isEqualTo("Fuite");
        ok(put(signIn(creator), page, "{\"title\":\"Fuite au PK 1\"}"));
        ok(put(signIn(manager), page, "{\"assignedToId\":\"" + manager + "\"}"));
        ok(put(signIn(gerant), page, "{\"priority\":\"HIGH\"}"));
    }

    @Test
    void aTicketGoesOnlyToAChantierThatThePersonSees() {
        UUID gerant = company("SOC-A"), site = project("PRJ-A", gerant), other = project("PRJ-B", gerant), creator = user("CHEF_CHANTIER", false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, creator);
        UUID ticket = problem(site, creator);
        String page = "/api/tickets/" + ticket, me = signIn(creator), move = "{\"projectId\":\"" + other + "\"}";
        assertThat(put(me, page, move).statusCode()).isEqualTo(403);
        assertThat(id("select project_id from ticket where id = ?", ticket)).isEqualTo(site);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", other, creator);
        ok(put(me, page, move));
        assertThat(id("select project_id from ticket where id = ?", ticket)).isEqualTo(other);
    }

    private UUID problem(UUID site, UUID by) {
        return id("insert into ticket (org_id, title, project_id, created_by, status, type, category) values (?, 'Fuite', ?, ?, 'OPEN', 'PROBLEME', 'AUTRE') returning id", org, site, by);
    }
}
