package tn.hydra.field;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.guard.Control;
import tn.hydra.guard.ServerTest;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T350 (docs/modules/saisies-terrain.md R13): who sent an entry is not who accepts it, and it waits for somebody who may. Invented data only. */
class OwnEntryTest extends ServerTest {

    private UUID runs;
    private String asRuns, body;

    @BeforeEach
    void people() {
        company("SOC-A");
        bordereau();
        runs = user("CONDUCTEUR");
        asRuns = signIn(runs);
        body = "{\"reason\":\"Compté avec le chef\",\"work\":{\"articleKey\":\"" + jdbc.queryForObject("select article_key from bordereau_article where org_id = ? and unit = 'ML'", String.class, org) + "\",\"quantity\":5,\"uom\":\"ML\"}}";
    }

    @Test
    void anotherPerson_acceptsWhatISent() {
        String measures = signIn(user("METREUR"));
        UUID mine = laid(runs), his = laid(user("CHEF_CHANTIER"));
        assertThat(waits(asRuns)).as("what somebody else sent").isEqualTo(1);
        assertThat(waits(measures)).as("what the usual checker sent").isEqualTo(1);
        String page = ok(get(asRuns, "/api/field-entries/" + mine));
        assertThat(JsonPath.<Boolean>read(page, "$.entry.canCheck")).isFalse();
        assertThat(JsonPath.<String>read(page, "$.checker.name")).isEqualTo("METREUR");
        refused(accept(asRuns, mine), 409, "CONTROL_BLOCKED");
        ok(accept(measures, mine));
        ok(accept(asRuns, his));
    }

    /** Nobody else may: it waits for the gérant, who may always, even for what he sent himself. It is written. */
    @Test
    void nobodyElse_theGerantAccepts() {
        UUID mine = laid(runs), his = laid(gerant);
        assertThat(JsonPath.<String>read(ok(get(asRuns, "/api/field-entries/" + mine)), "$.checker.name")).isEqualTo("GERANT");
        refused(accept(asRuns, mine), 409, "CONTROL_BLOCKED");
        ok(accept(owner, mine));
        ok(accept(owner, his));
        assertThat(jdbc.queryForObject("select details ->> 'ownCheck' from event_log where action = 'SITE_ENTRY_ACCEPTED' and entity_id = ?", String.class, his)).isEqualTo("true");
    }

    /** A company of one or two people chooses to go on, and it is written. */
    @Test
    void theCompanyMayLetIt() {
        rule(Control.SITE_SELF, "WARN", "0", null);
        UUID mine = laid(runs);
        assertThat(waits(asRuns)).isEqualTo(1);
        assertThat(JsonPath.<Boolean>read(ok(get(asRuns, "/api/field-entries/" + mine)), "$.entry.canCheck")).isTrue();
        ok(accept(asRuns, mine));
        assertThat(jdbc.queryForObject("select count(*) from control_pass where subject_id = ? and code = 'SITE_SELF' and passed_by = ?", Integer.class, mine, runs)).isEqualTo(1);
    }

    @Test
    void iMayStillTakeBackWhatISent() {
        ok(post(asRuns, "/api/field-entries/" + laid(runs) + "/refuse", "{\"reason\":\"Envoyé deux fois\"}"));
    }

    private UUID laid(UUID who) {
        return id("insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, quantity, uom, status) values (gen_random_uuid(), ?, ?, 'WORK', 'web', ?, now(), 5, 'ML', 'PENDING') returning id", org, site, who);
    }

    private java.net.http.HttpResponse<String> accept(String who, UUID entry) { return post(who, "/api/field-entries/" + entry + "/accept", body); }

    private int waits(String who) { return JsonPath.read(ok(get(who, "/api/my-actions?family=ENTRY")), "$.todo"); }
}
