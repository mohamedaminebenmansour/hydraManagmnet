package tn.hydra.dossier;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** T350 (docs/modules/cash/dossier.md DO8): « À regarder ce mois » names every change of a circuit. Invented data only. */
class CircuitChangesTest extends WebCompany {

    private static final String MODELS = "/api/processes/templates";

    @BeforeEach
    void profile() { jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A') on conflict do nothing", org); }

    @Test
    void aCircuit_fromItsBirthToItsEnd() {
        String id = JsonPath.read(ok(post(gerant, MODELS, "{\"key\":\"ESSAI\",\"name\":\"Gros achats\",\"subjectType\":\"CASH_PAYMENT\",\"conditions\":{\"amount_min\":5000}}")), "$.id");
        assertThat(said()).containsExactly("Circuit « Gros achats » | Nouveau circuit");
        ok(post(gerant, MODELS + "/" + id + "/steps", "{\"stepOrder\":1,\"stepKey\":\"APPROVE\",\"name\":\"Visa finance\",\"assigneeRole\":\"FINANCE\",\"requiresAttachment\":false}"));
        assertThat(said().getFirst()).contains("Étape ajoutée : Visa finance (");

        ok(put(gerant, MODELS + "/" + id, "{\"name\":\"Gros achats\",\"conditions\":{\"amount_min\":50000}}"));
        assertThat(said()).anySatisfy(t -> assertThat(t).contains("S'applique : à partir de 5 000,000 TND → à partir de 50 000,000 TND"));
        String step = jdbc.queryForObject("select id::text from process_template_step where template_id = ?::uuid", String.class, id);
        ok(put(gerant, MODELS + "/" + id + "/steps/" + step, "{\"name\":\"Visa finance\",\"assigneeRole\":\"DIRECTION\",\"requiresAttachment\":false}"));
        assertThat(said()).anySatisfy(t -> assertThat(t).contains("Qui décide : Finance"));
        ok(put(gerant, MODELS + "/" + id, "{\"active\":false}"));
        assertThat(said()).anySatisfy(t -> assertThat(t).endsWith("Arrêté"));
        assertThat(delete(gerant, MODELS + "/" + id).statusCode()).isBetween(200, 204);
        assertThat(said()).anySatisfy(t -> assertThat(t).startsWith("Circuit « Gros achats »").contains("Circuit supprimé"));
    }

    /** The size of the company writes its steps again: only what is really different is said, in one line. */
    @Test
    void theSizeOfTheCompany_andTheSwitchOfAChantier() {
        size("10000");
        int before = said().size();
        size("10000");
        assertThat(said()).as("the same choice again").hasSize(before);
        size("20000");
        List<String> after = said();
        assertThat(after).hasSize(before + 1);
        assertThat(after.getFirst()).contains("Décide jusqu'à : 10").contains("→ 20").doesNotContain("Étape enlevée");

        ok(put(gerant, "/api/projects/" + site + "/process-templates", "{\"templateKey\":\"SIZE_ORDER\",\"enabled\":false}"));
        assertThat(said().getFirst()).contains("Arrêté sur le chantier « PRJ-A »");
        assertThat(JsonPath.<List<Object>>read(ok(get(stranger(), address())), "$.lines")).isEmpty();
    }

    private void size(String upTo) {
        ok(put(gerant, "/api/size-circuit", "{\"size\":\"MOYENNE\",\"way\":\"HYBRID\",\"freeUpTo\":1000,\"levels\":[{\"role\":\"CHEF_PROJET\",\"upTo\":" + upTo + "},{\"role\":\"OWNER\",\"upTo\":null}]}"));
    }

    private String address() { return "/api/dossiers/month?month=" + LocalDateTime.now(ZoneId.of("Africa/Tunis")).toLocalDate().toString().substring(0, 7); }

    /** « title | detail » of each rule changed, the last one first. */
    private List<String> said() {
        String page = ok(get(gerant, address()));
        List<String> titles = JsonPath.read(page, "$.lines[?(@.group == 'LIMIT')].title"), details = JsonPath.read(page, "$.lines[?(@.group == 'LIMIT')].detail");
        return java.util.stream.IntStream.range(0, titles.size()).mapToObj(i -> titles.get(i) + " | " + details.get(i).replaceAll("[\\u00a0\\u202f]", " ")).toList();
    }
}
