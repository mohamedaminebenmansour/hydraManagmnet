package tn.hydra.process;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tn.hydra.support.ServerTest;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T301: the tab « Règles » of a chantier says what the engine does, for a request, an order and a payment. Invented data only. */
class RulesTabTest extends ServerTest {

    private static final List<String> HYDRA = List.of("SITE_REQUEST_APPROVAL", "PURCHASE_ORDER_APPROVAL", "PAYMENT_APPROVAL");

    @Autowired private ApprovalRuleService engine;

    private UUID site;
    private String gerant;

    @BeforeEach
    void data() {
        UUID g = company("SOC-A");
        site = project("PRJ-A", g);
        gerant = signIn(g);
    }

    @Test
    void aNewChantier_showsOn_whatTheEngineUses() {
        for (String key : HYDRA) {
            assertThat(engineUses(key)).as("engine " + key).isTrue();
            assertThat(shown(key, "enabled")).as("page " + key).isEqualTo(true);
            assertThat(shown(key, "chosenHere")).as("nobody touched it here: " + key).isEqualTo(false);
        }
    }

    @Test
    void switchedOffHere_isOffForBoth_andTheOthersStayOn() {
        for (String key : List.of("SITE_REQUEST_APPROVAL", "PURCHASE_ORDER_APPROVAL")) {
            turn(key, false);
            assertThat(engineUses(key)).as("engine " + key).isFalse();
            assertThat(shown(key, "enabled")).as("page " + key).isEqualTo(false);
        }
        assertThat(engineUses("PAYMENT_APPROVAL")).isTrue();
        assertThat(shown("PAYMENT_APPROVAL", "enabled")).as("a choice for one circuit does not switch off another").isEqualTo(true);
        turn("SITE_REQUEST_APPROVAL", true);
        assertThat(engineUses("SITE_REQUEST_APPROVAL")).isTrue();
        assertThat(shown("SITE_REQUEST_APPROVAL", "enabled")).isEqualTo(true);
        assertThat(shown("SITE_REQUEST_APPROVAL", "chosenHere")).isEqualTo(true);
    }

    @Test
    void theCircuitOfTheCompany_replacesTheOneOfHydra_andThePageSaysIt() {
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A')", org);
        ok(put(gerant, "/api/size-circuit", "{\"size\":\"PETITE\"}"));
        assertThat(engineUses("PURCHASE_ORDER_APPROVAL")).isFalse();
        assertThat(shown("PURCHASE_ORDER_APPROVAL", "enabled")).isEqualTo(false);
        assertThat(shown("PURCHASE_ORDER_APPROVAL", "replacedBy")).isEqualTo("Commande, entreprise petite");
        assertThat(engineUses("SIZE_ORDER")).isTrue();
        assertThat(shown("SIZE_ORDER", "enabled")).isEqualTo(true);

        turn("SIZE_ORDER", false);                                                        // here the one of HYDRA comes back
        assertThat(engineUses("PURCHASE_ORDER_APPROVAL")).isTrue();
        assertThat(shown("PURCHASE_ORDER_APPROVAL", "enabled")).isEqualTo(true);
        assertThat(shown("PURCHASE_ORDER_APPROVAL", "replacedBy")).isNull();
    }

    @Test
    void oneChoice_doesNotHideTheRolesOfTheOtherCircuits() {
        List<String> before = roles();
        assertThat(before).contains("CHEF_CHANTIER", "FINANCE");
        turn("SITE_REQUEST_APPROVAL", false);
        assertThat(roles()).as("CHEF_CHANTIER only decides requests").doesNotContain("CHEF_CHANTIER").contains("FINANCE");
        List<String> start = JsonPath.read(ok(get(gerant, "/api/projects/" + site + "/start")), "$.missing[?(@.code == 'VISAS')].names[*]");
        assertThat(start).as("payments and orders still wait for somebody").contains("Finance");
    }

    private boolean engineUses(String key) {
        String subject = jdbc.queryForObject("select subject_type from process_template where key = ? and (org_id = ? or org_id is null)", String.class, key, org);
        UUID id = id("select id from process_template where key = ? and (org_id = ? or org_id is null)", key, org);
        return engine.explainRule(org, subject, new RuleMatcher.PaymentFacts(site, new BigDecimal("90000"), null, null)).candidates().stream()
                .anyMatch(c -> c.templateId().equals(id) && c.matched());
    }

    private Object shown(String key, String field) {
        List<Object> found = JsonPath.read(ok(get(gerant, "/api/projects/" + site + "/process-templates")), "$[?(@.templateKey == '" + key + "')]." + field);
        return found.getFirst();
    }

    private void turn(String key, boolean on) {
        ok(put(gerant, "/api/projects/" + site + "/process-templates", "{\"templateKey\":\"" + key + "\",\"enabled\":" + on + "}"));
    }

    private List<String> roles() { return JsonPath.read(ok(get(gerant, "/api/projects/" + site + "/process-roles-needed")), "$[*].roleCode"); }
}
