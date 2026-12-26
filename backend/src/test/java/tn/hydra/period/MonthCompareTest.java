package tn.hydra.period;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

/** T160 (docs/modules/period/vrai-mois.md VM1 to VM5, D288): the same month in HYDRA and in the Excel; each difference has a name. Invented data only. */
class MonthCompareTest extends WebCompany {

    private UUID bank;
    private String month;

    @BeforeEach
    void money() {
        month = LocalDate.now(java.time.ZoneId.of("Africa/Tunis")).toString().substring(0, 7);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        move("IN", 1000, null, bank);
        move("OUT", 300, bank, null);
    }

    @Test
    void eachDifference_needsAName_andKeepsItOnlyWhileItIsTheSame() {
        assertThat(num(page(), "$.typed")).isEqualByComparingTo("0");
        assertThat(line("POT_END", "hydra")).isEqualTo(700.0);
        assertThat(line("SITE_OUT", "hydra")).as("paid for the chantier").isEqualTo(300.0);
        assertThat(review()).as("nothing typed, nothing said").doesNotContain("MONTH_EXCEL");

        ok(save("POT_IN", bank, "1000", null));
        ok(save("POT_OUT", bank, "350", null));
        assertThat(state("POT_IN")).isEqualTo("SAME");
        assertThat(state("POT_OUT")).isEqualTo("OPEN");
        assertThat(line("POT_OUT", "gap")).isEqualTo(50.0);
        assertThat(review()).contains("MONTH_EXCEL");

        ok(save("POT_OUT", bank, "350", "Oublié dans HYDRA"));
        assertThat(state("POT_OUT")).isEqualTo("NAMED");
        assertThat(text(page(), "$.causes[0].cause")).isEqualTo("Oublié dans HYDRA");
        assertThat(review()).doesNotContain("MONTH_EXCEL");

        move("OUT", 20, bank, null);
        assertThat(state("POT_OUT")).as("the name was for another difference").isEqualTo("OPEN");
        move("OUT", 30, bank, null);
        assertThat(state("POT_OUT")).as("the forgotten payment is now typed").isEqualTo("SAME");
        assertThat(get(gerant, "/api/periods/review/export?month=" + month).statusCode()).isEqualTo(200);

        ok(save("POT_OUT", bank, null, null));
        assertThat(state("POT_OUT")).isEqualTo("EMPTY");
    }

    /** Typing the Excel moves no money. A line of another company, or a person who sees one chantier only, gets nothing. */
    @Test
    void itMovesNothing_andStaysWithWhoSeesTheWholeCompany() {
        int before = jdbc.queryForObject("select count(*) from cash_movement where org_id = ?", Integer.class, org);
        ok(save("POT_END", bank, "-12.500", "Erreur de frappe"));
        assertThat(jdbc.queryForObject("select count(*) from cash_movement where org_id = ?", Integer.class, org)).isEqualTo(before);
        refused(save("POT_END", UUID.randomUUID(), "1", null), 404, "COMPARE_LINE");
        refused(save("POT_END", bank, "1.2345", null), 400, "COMPARE_AMOUNT");
        refused(put(stranger(), "/api/periods/compare", body("POT_END", bank, "1", null)), 404, "COMPARE_LINE");
        refused(get(member("MAGASINIER", site), "/api/periods/compare?month=" + month), 403, "");
        refused(put(member("CHEF_PROJET", site), "/api/periods/compare", body("POT_END", bank, "1", null)), 403, "");
    }

    private void move(String type, int amount, UUID from, UUID to) {
        id("insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, to_pot_id, project_id, label, status, posted_at, created_by) values (?, ?, ?, ?::date, ?, ?, ?, 'Essai', 'POSTED', now(), ?) returning id",
                org, type, amount, today.toString(), from, to, site, gerantId);
    }

    private java.net.http.HttpResponse<String> save(String kind, UUID ref, String excel, String cause) { return put(gerant, "/api/periods/compare", body(kind, ref, excel, cause)); }

    private String body(String kind, UUID ref, String excel, String cause) {
        return "{\"month\":\"" + month + "\",\"lines\":[{\"kind\":\"" + kind + "\",\"refId\":\"" + ref + "\",\"excel\":" + excel + ",\"cause\":" + (cause == null ? "null" : "\"" + cause + "\"") + "}]}";
    }

    private String page() { return ok(get(gerant, "/api/periods/compare?month=" + month)); }

    private String review() { return ok(get(gerant, "/api/periods/review?month=" + month)); }

    private String at(String kind) { return "$.lines[?(@.kind == '" + kind + "' && @.refId == '" + ("SITE_OUT".equals(kind) ? site : bank) + "')]."; }

    private double line(String kind, String field) { return JsonPath.<List<Number>>read(page(), at(kind) + field).getFirst().doubleValue(); }

    private String state(String kind) { return JsonPath.<List<String>>read(page(), at(kind) + "state").getFirst(); }
}
