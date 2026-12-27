package tn.hydra.field.crew;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T219 (docs/modules/field/pointage.md PT-17): « Hier sur vos chantiers ». Invented data only. */
class CrewYesterdayTest extends WebCompany {

    private final LocalDate day = CrewYesterday.lastWorked(LocalDate.now(ZoneId.of("Africa/Tunis")));

    private void sheet(UUID project, LocalDate on) {
        ok(form(gerant, "/api/site-days", "sheet", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + project + "\",\"day\":\"" + on + "\",\"version\":null,\"works\":[],\"lines\":[{\"kind\":\"PEOPLE\",\"name\":\"Poseur\",\"quantity\":4,\"hours\":8}]}",
                "files", "image/png", 0));
    }

    @Test
    void theChantierWithoutASheet_comesFirst_andEachPersonSeesTheirOwn() {
        assertThat(num(ok(get(gerant, "/api/crew/yesterday")), "$.total")).as("no sheet yet: nothing is asked").isEqualByComparingTo("0");
        sheet(site, day);
        sheet(otherSite, day.minusDays(3));

        String y = ok(get(gerant, "/api/crew/yesterday"));
        assertThat(JsonPath.<List<Boolean>>read(y, "$.sites[*].written")).containsExactly(false, true);
        assertThat(JsonPath.<String>read(y, "$.sites[0].projectId")).isEqualTo(otherSite.toString());
        assertThat(num(y, "$.missing")).isEqualByComparingTo("1");
        assertThat(num(y, "$.sites[1].people")).isEqualByComparingTo("4");
        assertThat(num(y, "$.sites[1].hours")).isEqualByComparingTo("32");
        assertThat(JsonPath.<List<String>>read(ok(get(member("CHEF_PROJET", site), "/api/crew/yesterday")), "$.sites[*].projectId")).containsExactly(site.toString());
        assertThat(JsonPath.<List<Object>>read(ok(get(stranger(), "/api/crew/yesterday")), "$.sites")).isEmpty();
    }

    @Test
    void onMonday_yesterdayIsSaturday() {
        assertThat(CrewYesterday.lastWorked(LocalDate.of(2026, 12, 28))).isEqualTo(LocalDate.of(2026, 12, 26));
        assertThat(CrewYesterday.lastWorked(LocalDate.of(2026, 12, 26))).isEqualTo(LocalDate.of(2026, 12, 25));
    }
}
