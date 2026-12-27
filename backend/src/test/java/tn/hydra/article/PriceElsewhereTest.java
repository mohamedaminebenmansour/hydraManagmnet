package tn.hydra.article;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T240 (docs/modules/project/prix-ailleurs.md): the same words and the same unit on the other chantiers, for who sees them. Invented data only. */
class PriceElsewhereTest extends WebCompany {

    private UUID article;

    @BeforeEach
    void chantiers() {
        article = line(site, "Pose de tuyaux PEHD DE 110", "ML", "20");
        line(otherSite, "POSE DE TUYAUX  PEHD, DÉ 110", "ml", "23");
        line(otherSite, "Pose de tuyaux PEHD DE 160", "ML", "31");
        line(otherSite, "Pose de tuyaux PEHD DE 110", "U", "99");
        contract(otherSite, "ST-A", "12");
        contract(site, "ST-B", "77");
    }

    private UUID line(UUID project, String name, String unit, String price) {
        UUID a = id("insert into project_article (org_id, project_id) values (?, ?) returning id", org, project);
        List<UUID> made = jdbc.queryForList("select id from bordereau_version where project_id = ?", UUID.class, project);
        UUID v = made.isEmpty() ? id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'V1', 'ACTIVE') returning id", org, project) : made.getFirst();
        jdbc.update("insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit_raw, unit, quantity, unit_price, article_id) values (?, ?, array['Lot 1'], '1', (select count(*)::int from bordereau_line), ?, ?, ?, 500, ?::numeric, ?)",
                org, v, name, unit, unit, price, a);
        return a;
    }

    private void contract(UUID project, String who, String price) {
        UUID c = id("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, ?, 'Pose', ?, ?, ?) returning id", org, "CT-" + who, project, party("SUB", who), gerantId);
        jdbc.update("insert into sub_contract_line (org_id, contract_id, position, designation, unit, quantity, unit_price, created_by) values (?, ?, 1, 'Pose de tuyaux PEHD DE 110', 'ml', 400, ?::numeric, ?)", org, c, price, gerantId);
    }

    private String read(String who) { return ok(get(who, "/api/projects/" + site + "/articles/" + article + "/prices-elsewhere")); }

    @Test
    void theSameWords_andTheSameUnit() {
        String p = read(gerant);
        assertThat(JsonPath.<List<Double>>read(p, "$.rows[?(@.side == 'SOLD')].price")).as("capitals, accents and points do not count; the diameter and the unit do").containsExactly(23.0);
        assertThat(JsonPath.<List<Double>>read(p, "$.rows[?(@.side == 'BOUGHT')].price")).as("never this chantier").containsExactly(12.0);
    }

    @Test
    void onlyWhatThePersonMayRead() {
        assertThat(JsonPath.<List<Object>>read(read(member("CONDUCTEUR", site)), "$.rows")).as("the other chantier is not theirs").isEmpty();
        assertThat(read(member("CHEF_CHANTIER", site))).as("no price for the chief of site").contains("\"rows\":[]");
        assertThat(get(member("CONDUCTEUR", otherSite), "/api/projects/" + site + "/articles/" + article + "/prices-elsewhere").statusCode()).isEqualTo(404);
        assertThat(get(stranger(), "/api/projects/" + site + "/articles/" + article + "/prices-elsewhere").statusCode()).isEqualTo(404);
    }
}
