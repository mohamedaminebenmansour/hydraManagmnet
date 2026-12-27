package tn.hydra.project;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.ServerTest;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/** T305: the mistakes of a new chantier are refused with a sentence, and nothing is written. Fake data only. */
class SiteMistakesTest extends ServerTest {

    private UUID owner;
    private String gerant;

    @BeforeEach
    void data() {
        owner = company("SOC-A");
        gerant = signIn(owner);
    }

    @Test
    void twoClicksAtOnce_makeOneChantier() throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        List<Integer> answers = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(2)) {
            List<Future<HttpResponse<String>>> sent = new ArrayList<>();
            for (int i = 0; i < 2; i++) sent.add(pool.submit(() -> { go.await(); return create("PRJ-A", ""); }));
            go.countDown();
            for (var r : sent) answers.add(r.get().statusCode());
        }
        assertThat(answers).containsExactlyInAnyOrder(200, 409);
        assertThat(sites()).isEqualTo(1);
        refused(create(" prj-a ", ""), 409, "SITE_JUST_CREATED");
        jdbc.update("update project set created_at = now() - interval '2 minutes' where org_id = ?", org);
        ok(create("PRJ-A", ""));                                                          // later it is a choice: two chantiers may have one name
    }

    @Test
    void theEndBeforeTheStart_isRefused_whenCreatedAndWhenChanged() {
        refused(create("PRJ-A", ",\"startDate\":\"2027-03-02\",\"endDate\":\"2027-03-01\""), 409, "La date de fin est avant la date de début.");
        assertThat(sites()).isZero();
        String id = at(create("PRJ-A", ",\"startDate\":\"2027-03-02\",\"endDate\":\"2027-03-02\""), "$.id");
        refused(change(id, "PRJ-A", ",\"startDate\":\"2027-03-02\",\"endDate\":\"2027-01-01\""), 409, "SITE_END_BEFORE_START");
        ok(change(id, "PRJ-A", ",\"startDate\":\"2027-03-02\""));
    }

    @Test
    void aNegativeAmount_isRefused_whenCreatedAndWhenChanged() {
        refused(create("PRJ-A", ",\"contractValue\":-1"), 409, "La valeur du contrat ne peut pas être négative.");
        assertThat(sites()).isZero();
        String id = at(create("PRJ-A", ",\"contractValue\":0"), "$.id");
        refused(change(id, "PRJ-A", ",\"contractValue\":-0.001"), 409, "SITE_AMOUNT_NEGATIVE");
    }

    @Test
    void aCode_belongsToOneChantierOfTheCompany() {
        String a = at(create("PRJ-A", ",\"code\":\"CH-1\""), "$.id");
        refused(create("PRJ-B", ",\"code\":\" ch-1 \""), 409, "SITE_CODE_TAKEN");
        String b = at(create("PRJ-B", ",\"code\":\"CH-2\""), "$.id");
        refused(change(b, "PRJ-B", ",\"code\":\"CH-1\""), 409, "SITE_CODE_TAKEN");
        ok(change(a, "PRJ-A2", ",\"code\":\"CH-1\""));                                    // its own code

        jdbc.update("update project set code = 'CH-1' where id = ?::uuid", b);            // double since before: it stays until somebody changes it
        ok(change(b, "PRJ-B2", ",\"code\":\"CH-1\""));

        gerant = signIn(company("SOC-B"));
        ok(create("PRJ-A", ",\"code\":\"CH-1\""));                                        // another company
    }

    private HttpResponse<String> create(String name, String more) { return post(gerant, "/api/projects", "{\"name\":\"" + name + "\"" + more + "}"); }

    private HttpResponse<String> change(String id, String name, String more) {
        return put(gerant, "/api/projects/" + id, "{\"name\":\"" + name + "\",\"status\":\"ACTIF\"" + more + "}");
    }

    private int sites() { return jdbc.queryForObject("select count(*) from project where org_id = ? and kind = 'CHANTIER'", Integer.class, org); }
}
