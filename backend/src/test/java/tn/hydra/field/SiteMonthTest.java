package tn.hydra.field;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T245 (docs/modules/field/rapport-du-mois.md): the month adds what the days say, once, and only what is accepted. Invented data only. */
class SiteMonthTest extends WebCompany {

    private static final LocalDate DAY = LocalDate.of(2026, 3, 10);

    private String url(UUID project) { return "/api/site-days/month?projectId=" + project + "&month=2026-03"; }

    private UUID work(LocalDate day, int quantity, String status, UUID corrects) {
        return id("""
                insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, article_label, quantity, uom, done_quantity, status, corrects_id, decided_by, decided_at)
                values (gen_random_uuid(), ?, ?, 'WORK', 'web', ?, ?::date + time '10:00', 'Pose DN 110', ?, 'ml', case when ? = 'ACCEPTED' then ? end, ?, ?, case when ? <> 'PENDING' then ?::uuid end, case when ? <> 'PENDING' then now() end) returning id""",
                org, site, gerantId, day, quantity, status, quantity, status, corrects, status, gerantId, status);
    }

    private void stop(UUID cause, LocalDate from, LocalDate to) {
        jdbc.update("insert into mkt_stop (id, org_id, project_id, cause_id, started_on, ended_on, created_by) values (gen_random_uuid(), ?, ?, ?, ?, ?, ?)", org, site, cause, from, to, gerantId);
    }

    @Test
    void theMonth_addsTheDays_andCountsALostDayOnce() {
        work(DAY.minusMonths(1), 100, "ACCEPTED", null);
        UUID wrong = work(DAY, 500, "ACCEPTED", null);
        work(DAY, 50, "ACCEPTED", wrong);
        work(DAY.plusDays(1), 30, "ACCEPTED", null);
        work(DAY.plusDays(2), 70, "PENDING", null);
        work(DAY.plusMonths(1), 999, "ACCEPTED", null);
        UUID rain = id("insert into mkt_stop_cause (org_id, label, created_by) values (?, 'Pluie A', ?) returning id", org, gerantId);
        stop(rain, LocalDate.of(2026, 2, 27), LocalDate.of(2026, 3, 2));
        stop(rain, LocalDate.of(2026, 3, 2), LocalDate.of(2026, 3, 3));
        String p = ok(get(gerant, url(site)));
        assertThat(JsonPath.<List<String>>read(p, "$.works[*].article")).containsExactly("Pose DN 110");
        assertThat(num(p, "$.works[0].month")).as("corrected: 50, not 550").isEqualByComparingTo("80");
        assertThat(num(p, "$.works[0].since")).isEqualByComparingTo("180");
        assertThat(JsonPath.<Integer>read(p, "$.waiting")).isOne();
        assertThat(JsonPath.<List<Integer>>read(p, "$.stops[*].days")).as("only the days of March").containsExactly(2, 2);
        assertThat(JsonPath.<Integer>read(p, "$.daysStopped")).as("2 March is lost once").isEqualTo(3);
        assertThat(p).doesNotContain("amount", "price");
    }

    @Test
    void whoSeesTheChantier_seesItsMonth() {
        assertThat(get(member("CONDUCTEUR", site), url(site)).statusCode()).isEqualTo(200);
        assertThat(get(member("CONDUCTEUR", otherSite), url(site)).statusCode()).isEqualTo(404);
        assertThat(get(stranger(), url(site)).statusCode()).isEqualTo(404);
        assertThat(get(gerant, "/api/site-days/month?projectId=" + site + "&month=mars").statusCode()).isEqualTo(400);
    }
}
