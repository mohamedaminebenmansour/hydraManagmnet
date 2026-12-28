package tn.hydra.field;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

/** T353 (docs/modules/subcontract/sur-le-chantier.md SC5): « Ce soir » and « Hier » say ours and his apart, and « prévu, personne vu ». Invented data only. */
class OtherTeamsTest extends WebCompany {

    private String came, planned, idle;
    private LocalDate day;

    @BeforeEach
    void contracts() {
        came = contract("CT-1", "ST-A");
        planned = contract("CT-2", "ST-B");
        idle = contract("CT-3", "ST-C");
        day = today.minusDays(1).getDayOfWeek().getValue() == 7 ? today.minusDays(2) : today.minusDays(1);
    }

    @Test
    void oursAndHis_areNeverOneTotal() {
        sheet(people("Poseur", 4, null) + "," + people("Poseur", 6, came) + "," + people("Maçon", 2, came));
        String evening = evening();
        assertThat(num(evening, "$.sites[0].people")).as("ours alone").isEqualByComparingTo("4");
        assertThat(num(evening, "$.sites[0].hours")).isEqualByComparingTo("32");
        assertThat(JsonPath.<List<String>>read(evening, "$.sites[0].teams[*].name")).as("one line per subcontractor").containsExactly("ST-A");
        assertThat(num(evening, "$.sites[0].teams[0].people")).isEqualByComparingTo("8");
        assertThat(num(evening, "$.sites[0].teams[0].hours")).isEqualByComparingTo("64");
        String yesterday = ok(get(gerant, "/api/crew/yesterday"));
        assertThat(num(yesterday, "$.sites[0].people")).isEqualByComparingTo("4");
        assertThat(num(yesterday, "$.sites[0].teams[0].people")).isEqualByComparingTo("8");
    }

    /** Only when the plan names him that day and a sheet exists: without a sheet nobody looked. */
    @Test
    void plannedAndNobodySeen_isSaidOnlyWhenSomebodyLooked() {
        plan(planned, 1 << day.getDayOfWeek().getValue() - 1);
        plan(idle, 127 & ~(1 << day.getDayOfWeek().getValue() - 1));
        assertThat(JsonPath.<List<Object>>read(evening(), "$.sites[0].teams")).as("no sheet: nothing is said").isEmpty();
        sheet(people("Poseur", 4, null));
        String read = evening();
        assertThat(JsonPath.<List<String>>read(read, "$.sites[0].teams[*].name")).as("ST-C is planned another day").containsExactly("ST-B");
        assertThat(JsonPath.<Boolean>read(read, "$.sites[0].teams[0].unseen")).isTrue();
        jdbc.update("insert into site_entry (id, org_id, project_id, kind, source, status, captured_at, author_id, decided_by, decided_at, quantity, uom, article_key, article_label, done_quantity, done_uom, contract_id) "
                + "values (gen_random_uuid(), ?, ?, 'WORK', 'web', 'ACCEPTED', (?::date + time '10:00') at time zone 'Africa/Tunis', ?, ?, now(), 5, 'ML', 'k', 'Pose', 5, 'ML', ?::uuid)", org, site, day.toString(), gerantId, gerantId, planned);
        assertThat(JsonPath.<List<Object>>read(evening(), "$.sites[0].teams")).as("his work was written: he came").isEmpty();
    }

    /** Another chantier and another company read nothing of it. */
    @Test
    void whoSeesOneChantier_readsOnlyItsSubcontractors() {
        sheet(people("Poseur", 6, came));
        String chef = ok(get(member("CHEF_PROJET", site), "/api/places/evening?day=" + day));
        assertThat(JsonPath.<List<String>>read(chef, "$.sites[*].teams[*].name")).containsExactly("ST-A");
        assertThat(num(chef, "$.sites[0].teams[0].people")).isEqualByComparingTo("6");
        assertThat(ok(get(member("CHEF_PROJET", otherSite), "/api/places/evening?day=" + day))).doesNotContain("ST-A");
        assertThat(ok(get(stranger(), "/api/places/evening?day=" + day))).doesNotContain("ST-A");
    }

    private String evening() {
        String all = ok(get(member("CHEF_PROJET", site), "/api/places/evening?day=" + day));
        assertThat(JsonPath.<List<Object>>read(all, "$.sites")).hasSize(1);
        return all;
    }

    private void plan(String contract, int days) {
        jdbc.update("insert into site_week_task (id, org_id, project_id, week, what, contract_id, days, created_by) values (gen_random_uuid(), ?, ?, ?::date, 'Pose', ?::uuid, ?, ?)",
                org, site, day.minusDays(day.getDayOfWeek().getValue() - 1L).toString(), contract, days, gerantId);
    }

    private String contract(String reference, String name) {
        return text(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"" + reference + "\",\"title\":\"Pose\",\"projectId\":\"" + site + "\",\"partyId\":\"" + party("SUB", name)
                + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":0,\"advanceCapRate\":10,\"supplyRule\":\"DEDUCT\",\"note\":null,"
                + "\"lines\":[{\"designation\":\"Pose\",\"unit\":\"ML\",\"quantity\":1000,\"unitPrice\":10}]}")), "$.id");
    }

    private static String people(String trade, int n, String contract) {
        return "{\"kind\":\"PEOPLE\",\"name\":\"" + trade + "\",\"quantity\":" + n + ",\"hours\":8" + (contract == null ? "" : ",\"contractId\":\"" + contract + "\"") + "}";
    }

    private void sheet(String lines) {
        ok(form(gerant, "/api/site-days", "sheet", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"day\":\"" + day + "\",\"version\":null,\"works\":[],\"lines\":[" + lines + "]}", "files", "image/png", 0));
    }
}
