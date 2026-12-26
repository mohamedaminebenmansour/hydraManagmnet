package tn.hydra.letter;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T238 (docs/modules/letter/papiers.md): what ends soon is said, a renewed paper is quiet again, and each chantier keeps its papers. Invented data only. */
class DatedPaperTest extends WebCompany {

    private static final String URL = "/api/dated-papers";
    private final LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis"));

    private String paper(UUID id, UUID project, LocalDate end, int version) {
        return "{\"id\":\"" + id + "\",\"projectId\":" + (project == null ? null : "\"" + project + "\"") + ",\"kind\":\"INSURANCE\",\"who\":\"SOC-A\",\"endsOn\":\"" + end + "\",\"version\":" + version + "}";
    }

    @Test
    void whatEndsSoon_isSaid_andARenewedPaperIsQuiet() {
        UUID id = UUID.randomUUID();
        String body = paper(id, null, today.plusDays(20), 0);
        ok(post(gerant, URL, body));
        ok(post(gerant, URL, body));
        ok(post(gerant, URL, paper(UUID.randomUUID(), null, today.minusDays(1), 0)));
        ok(post(gerant, URL, paper(UUID.randomUUID(), null, today.plusDays(31), 0)));
        String p = ok(get(gerant, URL));
        assertThat(JsonPath.<List<String>>read(p, "$.items[*].state")).as("pressed twice, one paper").containsExactly("ENDED", "SOON", "FINE");
        assertThat(JsonPath.<Integer>read(ok(get(gerant, URL + "?state=SOON")), "$.total")).isOne();
        String home = ok(get(gerant, "/api/home"));
        assertThat(JsonPath.<List<Integer>>read(home, "$.lines[?(@.code == 'PAPER_ENDS')].count")).containsExactly(2);
        assertThat(JsonPath.<List<Integer>>read(home, "$.lines[?(@.code == 'PAPER_ENDS')].late")).containsExactly(1);
        ok(put(gerant, URL + "/" + id, paper(id, null, today.plusYears(1), 0)));
        refused(put(gerant, URL + "/" + id, paper(id, null, today, 0)), 409, "PAPER_CHANGED");
        assertThat(JsonPath.<List<Integer>>read(ok(get(gerant, "/api/home")), "$.lines[?(@.code == 'PAPER_ENDS')].count")).containsExactly(1);
        ok(post(gerant, URL + "/" + id + "/close?version=1", ""));
        assertThat(JsonPath.<Integer>read(ok(get(gerant, URL)), "$.total")).isEqualTo(2);
        assertThat(get(gerant, URL + "/export").statusCode()).isEqualTo(200);
        refused(post(gerant, URL, paper(UUID.randomUUID(), null, today, 0).replace("INSURANCE", "CAUTION")), 400, "PAPER_KIND");
    }

    @Test
    void eachChantierKeepsItsPapers_andTheCautionsAreReadFromTheMarket() {
        UUID id = UUID.randomUUID();
        ok(post(gerant, URL, paper(id, site, today, 0)));
        String elsewhere = member("CONDUCTEUR", otherSite), here = member("CONDUCTEUR", site);
        assertThat(JsonPath.<Integer>read(ok(get(elsewhere, URL)), "$.total")).isZero();
        assertThat(JsonPath.<Integer>read(ok(get(here, URL)), "$.total")).isOne();
        refused(put(elsewhere, URL + "/" + id, paper(id, null, today, 0)), 404, "PAPER_NOT_FOUND");
        assertThat(get(elsewhere, "/api/history/DATED_PAPER?id=" + id).statusCode()).isEqualTo(404);
        assertThat(get(here, "/api/history/DATED_PAPER?id=" + id).statusCode()).isEqualTo(200);
        UUID market = id("insert into mkt_market (org_id, project_id, party_id, reference, created_by) values (?, ?, ?, 'AO-1', ?) returning id", org, site, party("OTHER", "MO-A"), gerantId);
        jdbc.update("insert into mkt_caution (org_id, market_id, kind, amount, bank, expected_on, created_by) values (?, ?, 'FINAL', 1000, 'BQ-1', ?, ?)", org, market, today.plusDays(5), gerantId);
        String all = ok(get(gerant, URL + "?kind=CAUTION"));
        assertThat(JsonPath.<Boolean>read(all, "$.items[0].canWrite")).as("changed on its market only").isFalse();
        assertThat(JsonPath.<String>read(all, "$.items[0].targetId")).isEqualTo(market.toString());
        assertThat(JsonPath.<Integer>read(ok(get(elsewhere, URL)), "$.total")).isZero();
        assertThat(get(member("CHEF_CHANTIER", site), URL).statusCode()).isEqualTo(403);
        assertThat(post(member("DIRECTION", site), URL, paper(UUID.randomUUID(), site, today, 0)).statusCode()).isEqualTo(403);
    }
}
