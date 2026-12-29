package tn.hydra.project;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import tn.hydra.support.TestCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** T306 (docs/modules/project/fin-de-chantier.md FC1 to FC6): the end of a chantier. Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class SiteEndTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private String gerant;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        gerant = co.signIn(co.gerant);
    }

    @Test
    void aChantierCreatedByMistake_goesAway_andLeavesATrace() {
        UUID twin = UUID.fromString(JsonPath.read(ok(co.post(gerant, "/api/projects", "{\"name\":\"PRJ-B\"}")), "$.id"));
        assertThat(stops(twin)).as("folders, team, store and COMMUN come alone").isEmpty();
        assertThat(co.delete(gerant, "/api/projects/" + twin).statusCode()).isEqualTo(204);
        assertThat(jdbc.queryForObject("select count(*) from project where id = ?", Long.class, twin)).isZero();
        assertThat(co.events(twin)).contains("PROJECT_DELETED");
        assertThat(co.text("select details::text from event_log where entity_id = ? and action = 'PROJECT_DELETED'", twin)).contains("PRJ-B");
    }

    /** Seen in the real application: opening the page of the chantier makes its box, and the chantier could never be deleted again. */
    @Test
    void theBoxThatHydraMakesAlone_doesNotStopTheDeletion_aBoxThatSomebodyHoldsDoes() {
        UUID twin = UUID.fromString(JsonPath.read(ok(co.post(gerant, "/api/projects", "{\"name\":\"PRJ-B\"}")), "$.id"));
        UUID box = co.id("insert into cash_pot (org_id, type, project_id, name) values (?, 'PROJECT', ?, 'Caisse PRJ-B') returning id", co.org, twin);
        jdbc.update("update cash_pot set holder_id = ? where id = ?", co.gerant, box);
        assertThat(stops(twin)).containsExactly("1 caisse");
        jdbc.update("update cash_pot set holder_id = null where id = ?", box);
        assertThat(stops(twin)).isEmpty();
        assertThat(co.delete(gerant, "/api/projects/" + twin).statusCode()).isEqualTo(204);
        assertThat(jdbc.queryForObject("select count(*) from cash_pot where id = ?", Long.class, box)).isZero();
    }

    @Test
    void aChantierWithWork_isNotDeleted_andSaysWhatStopsIt() {
        order("DRAFT");
        co.id("insert into ticket (org_id, project_id, title, type, status, created_by) values (?, ?, 'Fuite', 'PROBLEME', 'OPEN', ?) returning id", co.org, co.site, co.gerant);
        assertThat(stops(co.site)).contains("1 commande", "1 signalement");
        var answer = co.delete(gerant, "/api/projects/" + co.site);
        refused(answer, 409, "SITE_NOT_EMPTY");
        assertThat(answer.body()).contains("1 commande").contains("1 signalement");
    }

    @Test
    void onlyWhoManagesTheChantiers_deletesAndOpensAgain() {
        String chef = co.signIn(co.member("CHEF_PROJET"));
        refused(co.delete(chef, site("")), 403, "FORBIDDEN");
        ok(co.post(chef, site("/close"), "{}"));
        refused(co.post(chef, site("/reopen"), "{}"), 403, "FORBIDDEN");
        refused(co.put(chef, site(""), "{\"name\":\"PRJ-A\",\"status\":\"ACTIF\"}"), 409, "SITE_CLOSED");
        ok(co.post(gerant, site("/reopen"), "{}"));
        assertThat(co.events(co.site)).contains("PROJECT_CLOSED", "PROJECT_REOPENED");
        ok(co.post(gerant, site("/members"), "{\"userId\":\"" + co.stranger() + "\",\"projectRole\":\"VIEWER\"}"));
    }

    @Test
    void aClosedChantier_refusesNewWork_withOneSentence() {
        UUID draft = order("DRAFT");
        String open = ok(co.get(gerant, site("/end")));
        assertThat(JsonPath.<List<String>>read(open, "$.open")).containsExactly("1 commande pas terminée");
        ok(co.post(gerant, site("/close"), "{}"));

        var member = co.post(gerant, site("/members"), "{\"userId\":\"" + co.stranger() + "\",\"projectRole\":\"VIEWER\"}");
        refused(member, 409, "SITE_CLOSED");
        assertThat(member.body()).contains("PRJ-A").contains("clôturé").contains("rouvrir").doesNotContain("Where");
        refused(co.post(gerant, site("/ouvrages"), "{\"type\":\"RESERVOIR\",\"name\":\"R-1\",\"characteristics\":{}}"), 409, "SITE_CLOSED");
        assertThatThrownBy(() -> order("DRAFT")).isInstanceOf(DataAccessException.class).hasMessageContaining("HYDRA:SITE_CLOSED");
        assertThatThrownBy(() -> jdbc.update("update purchase_order set status = 'PENDING_APPROVAL' where id = ?", draft)).hasMessageContaining("HYDRA:SITE_CLOSED");
        assertThat(jdbc.update("update purchase_order set status = 'CANCELLED' where id = ?", draft)).as("what was open can be ended").isEqualTo(1);
    }

    @Test
    void documents_areRefused_butThePapersOfTheMoneyAreNot() {
        UUID plans = folder("02_TEC", "Technique"), finance = folder("06_FIN", "Finance");
        ok(co.postFile(gerant, site("/folders/" + plans + "/documents/upload"), "Plan 1", "PLAN"));
        ok(co.post(gerant, site("/close"), "{}"));
        refused(co.postFile(gerant, site("/folders/" + plans + "/documents/upload"), "Plan 2", "PLAN"), 409, "SITE_CLOSED");
        ok(co.postFile(gerant, site("/folders/" + finance + "/documents/upload"), "Facture 1", "FACTURE"));
    }

    /** FC3: letters and deliveries go on after the closing, so their papers do too. */
    @Test
    void thePapersOfWhatGoesOn_areKept() {
        UUID letters = folder("01_ADMIN.COURRIER", "Courrier"), slips = folder("05_ACHAT.BL", "Bons de livraison"), photos = folder("03_EXEC.PHOTOS", "Photos");
        ok(co.post(gerant, site("/close"), "{}"));
        ok(co.postFile(gerant, site("/folders/" + letters + "/documents/upload"), "Lettre 1", "AUTRE"));
        ok(co.postFile(gerant, site("/folders/" + slips + "/documents/upload"), "BL 1", "AUTRE"));
        refused(co.postFile(gerant, site("/folders/" + photos + "/documents/upload"), "Photo 1", "PHOTO"), 409, "SITE_CLOSED");
    }

    @Test
    void moneyStillDue_isPaidAndReceived() {
        ok(co.post(gerant, site("/close"), "{}"));
        assertThat(JsonPath.<List<Boolean>>read(ok(co.get(gerant, "/api/projects/options")), "$[?(@.name == 'PRJ-A')].closed")).containsExactly(true);
        assertThat(co.payment("120")).as("the payment is for the chantier").contains(co.site.toString());
        UUID paid = co.sendPayment(gerant, "120");
        assertThat(co.text("select project_id::text from cash_movement where id = ?", paid)).isEqualTo(co.site.toString());
        co.id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, project_id, status, created_by) values (?, 'IN', 10, 'TND', current_date, ?, ?, 'POSTED', ?) returning id",
                co.org, co.bank, co.site, co.gerant);
    }

    @Test
    void aFactNotedBeforeTheClosing_andSentAfter_isKept() {
        ok(co.post(gerant, site("/close"), "{}"));
        entry("now() - interval '1 hour'");
        assertThatThrownBy(() -> entry("now() + interval '1 second'")).hasMessageContaining("HYDRA:SITE_CLOSED");
    }

    @Test
    void eachTableOfAChantier_hasItsWords() {
        List<String> alone = List.of("project_member", "project_role_assignee", "project_start_skip", "doc_folder", "stock_location", "ouvrage");
        List<String> all = jdbc.queryForList("select conrelid::regclass::text from pg_constraint where contype = 'f' and confrelid = 'project'::regclass", String.class);
        assertThat(all.stream().distinct().filter(t -> !alone.contains(t))).as("add the table to SiteEndQuery.WRITTEN").containsExactlyInAnyOrderElementsOf(SiteEndQuery.WRITTEN.keySet());
    }

    private void entry(String when) {
        jdbc.update("insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, note) values (gen_random_uuid(), ?, ?, 'WORK', 'mobile', ?, " + when + ", 'Pose')", co.org, co.site, co.gerant);
    }

    private UUID order(String status) {
        return co.id("insert into purchase_order (org_id, project_id, status, created_by) values (?, ?, ?, ?) returning id",
                co.org, co.site, status, co.gerant);
    }

    private UUID folder(String code, String name) {
        return co.id("insert into doc_folder (project_id, code, name) values (?, ?, ?) returning id", co.site, code, name);
    }

    private List<String> stops(UUID site) { return JsonPath.read(ok(co.get(gerant, "/api/projects/" + site + "/end")), "$.stops"); }

    private String site(String more) { return "/api/projects/" + co.site + more; }
}
