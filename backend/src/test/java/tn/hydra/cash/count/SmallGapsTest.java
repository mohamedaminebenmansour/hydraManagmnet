package tn.hydra.cash.count;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T350 (docs/modules/cash/README.md): small missing amounts are accepted alone up to a total of the company, then somebody decides. Invented data only. */
class SmallGapsTest extends WebCompany {

    private UUID box, second, holder;

    @BeforeEach
    void boxes() {
        jdbc.update("insert into company_profile (org_id, raison_sociale, cash_gap_tolerance, cash_small_gap_total) values (?, 'SOC-A', 1, 2) on conflict (org_id) do update set cash_gap_tolerance = 1, cash_small_gap_total = 2", org);
        holder = user("CHEF_PROJET", false);
        box = box("Caisse 1", site);
        second = box("Caisse 2", otherSite);
    }

    @Test
    void theTotalOfABox_waitsForADecision_thenCountsAgain() {
        assertThat(count(box, "99.2")).isEqualTo("DECIDED");                               // 0,800
        assertThat(count(box, "98.3")).isEqualTo("DECIDED");                               // 1,700
        String third = counted(box, "97.8");                                               // 2,200
        assertThat(JsonPath.<String>read(third, "$.gapStatus")).isEqualTo("OPEN");
        String page = ok(get(gerant, "/api/cash/gaps/small"));
        assertThat(num(page, "$.total")).isEqualByComparingTo("1.7");
        assertThat(num(page, "$.limit")).isEqualByComparingTo("2");
        assertThat(JsonPath.<Integer>read(page, "$.items[0].counts")).isEqualTo(2);

        ok(post(gerant, "/api/cash/gaps/" + JsonPath.read(third, "$.gapId") + "/decide", "{\"decision\":\"COMPANY\"}"));
        assertThat(count(box, "97.1")).as("the gérant saw them: the count starts again").isEqualTo("DECIDED");
    }

    @Test
    void theTotalOfAPerson_isOneTotal_forAllTheirBoxes() {
        assertThat(count(box, "99.1")).isEqualTo("DECIDED");
        assertThat(count(second, "99.1")).isEqualTo("DECIDED");
        assertThat(count(second, "98.4")).isEqualTo("OPEN");
    }

    /** Money in excess is not a loss, and it hides none. An old one no longer counts. */
    @Test
    void excess_andOldOnes_doNotCount() {
        assertThat(List.of(count(box, "99.1"), count(box, "99.9"), count(box, "99.0"))).containsExactly("DECIDED", "DECIDED", "DECIDED");
        assertThat(count(box, "98.5")).isEqualTo("OPEN");
        jdbc.update("alter table cash_gap disable trigger user");
        jdbc.update("update cash_gap set created_at = now() - interval '31 days' where org_id = ?", org);
        jdbc.update("alter table cash_gap enable trigger user");
        assertThat(count(box, "98.5")).isEqualTo("DECIDED");
    }

    @Test
    void theCompanyChoosesTheTotal_andOthersSeeNothing() {
        ok(put(gerant, "/api/cash/settings", "{\"selfPostLimit\":1000,\"bankCreateControl\":\"REVIEW\",\"gapTolerance\":5,\"smallGapTotal\":3}"));
        assertThat(num(ok(get(gerant, "/api/cash/settings")), "$.smallGapTotal")).as("never less than one accepted gap").isEqualByComparingTo("5");
        ok(put(gerant, "/api/cash/settings", "{\"selfPostLimit\":1000,\"bankCreateControl\":\"REVIEW\",\"smallGapTotal\":50}"));
        for (String left : List.of("96", "92", "88")) assertThat(count(box, left)).isEqualTo("DECIDED");
        assertThat(JsonPath.<List<Object>>read(ok(get(stranger(), "/api/cash/gaps/small")), "$.items")).isEmpty();
        assertThat(get(signIn(user("METREUR", false)), "/api/cash/gaps/small").statusCode()).isEqualTo(403);
    }

    private UUID box(String name, UUID project) {
        UUID id = id("insert into cash_pot (org_id, type, name, project_id, holder_id) values (?, 'PROJECT', ?, ?, ?) returning id", org, name, project, holder);
        id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, project_id, status, created_by) values (?, 'IN', 100, 'TND', ?, ?, ?, 'POSTED', ?) returning id",
                org, today, id, project, gerantId);
        return id;
    }

    /** The gérant counts, so that one request is enough; the person who holds the box stays the holder. */
    private String counted(UUID pot, String amount) { return ok(post(gerant, "/api/cash/pots/" + pot + "/counts", "{\"countedAmount\":" + amount + "}")); }

    private String count(UUID pot, String amount) { return JsonPath.read(counted(pot, amount), "$.gapStatus"); }
}
