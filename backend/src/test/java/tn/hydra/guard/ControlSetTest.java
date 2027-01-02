package tn.hydra.guard;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

/** T433 (docs/modules/platform/controles.md CT8 to CT10): three ready sets, their effect read on the last 30 days, and nothing before the press. Invented data only. */
class ControlSetTest extends WebCompany {

    private static final String SETS = "/api/controls/sets";

    private void passed(Control c, String reason, int daysAgo) {
        jdbc.update("insert into control_pass (org_id, code, mode, subject_type, subject_id, message, reason, passed_by, passed_at) values (?, ?, 'WARN', 'cash_movement', ?, 'Essai', ?, ?, now() - make_interval(days => ?))",
                org, c.name(), UUID.randomUUID(), reason, gerantId, daysAgo);
    }

    private String mode(Control c) { return JsonPath.<List<String>>read(ok(get(gerant, "/api/controls")), "$.controls[?(@.code == '" + c + "')].mode").get(0); }

    private int of(String set, String what) { return JsonPath.<List<Integer>>read(ok(get(gerant, SETS)), "$[?(@.code == '" + set + "')]." + what).get(0); }

    /** Looking changes nothing; the count is the one of 30 days, without what already had a reason. */
    @Test
    void theEffectIsReadBeforeTheChoice() {
        passed(Control.PAY_SAME, null, 2);
        passed(Control.PAY_SAME, null, 20);
        passed(Control.PAY_SAME, "Deux semaines de grue", 5);
        passed(Control.PAY_SAME, null, 31);
        passed(Control.PAY_CHEQUE, "Même chèque, deux factures", 3);
        assertThat(of("PETITE", "asked")).isEqualTo(2);
        assertThat(of("PETITE", "stopped")).isZero();
        assertThat(of("GRANDE", "stopped")).as("the same cheque is refused, also with a reason").isEqualTo(1);
        assertThat(JsonPath.<List<Integer>>read(ok(get(gerant, SETS)), "$[0].changes[?(@.code == 'PAY_SAME')].times")).containsExactly(3);
        assertThat(mode(Control.PAY_SAME)).isEqualTo("WARN");
    }

    /** One press writes the set; the limits stay, and a check is then changed alone. */
    @Test
    void oneChoice_thenEachAlone() {
        ok(put(gerant, "/api/controls/PAY_SAME", "{\"mode\":\"OFF\",\"fromAmount\":50,\"limit\":15}"));
        ok(post(gerant, SETS + "/GRANDE", "{}"));
        assertThat(List.of(mode(Control.PAY_SAME), mode(Control.PAY_CHEQUE), mode(Control.PAY_ALONE))).containsExactly("REASON", "BLOCK", "BLOCK");
        assertThat(JsonPath.<List<Double>>read(ok(get(gerant, "/api/controls")), "$.controls[?(@.code == 'PAY_SAME')].limit")).singleElement().extracting(Number::intValue).isEqualTo(15);
        assertThat(JsonPath.<List<Object>>read(ok(get(gerant, SETS)), "$[2].changes")).as("this set is the one in place").isEmpty();
        ok(put(gerant, "/api/controls/PAY_ALONE", "{\"mode\":\"WARN\",\"fromAmount\":0,\"limit\":null}"));
        assertThat(mode(Control.PAY_ALONE)).isEqualTo("WARN");
        assertThat(mode(Control.PAY_CHEQUE)).isEqualTo("BLOCK");
        ok(post(gerant, SETS + "/PETITE", "{}"));
        assertThat(mode(Control.PAY_CHEQUE)).as("smaller again").isEqualTo("REASON");
    }

    /** No set asks more than a check allows, none leaves a double payment with a word only, and a larger company is never softer. */
    @Test
    void theSetsAreCoherent() {
        for (ControlSet s : ControlSet.values()) {
            s.modes().forEach((c, m) -> assertThat(c.warnOnly() && m.ordinal() > Control.Mode.WARN.ordinal() || c.neverBlocks() && m == Control.Mode.BLOCK).as(s + " " + c).isFalse());
            assertThat(s.modes().get(Control.PAY_SAME)).isEqualTo(Control.Mode.REASON);
        }
        ControlSet.GRANDE.modes().forEach((c, m) -> assertThat(List.of(ControlSet.PETITE.modes().get(c).ordinal(), ControlSet.MOYENNE.modes().get(c).ordinal(), m.ordinal())).as(c.name()).isSorted());
        assertThat(ControlSet.ADVICE.keySet().iterator().next()).isEqualTo(Control.PAY_SAME);
    }

    /** The advice is beside the check until a reason is asked. */
    @Test
    void theAdviceGoesAwayOnceFollowed() {
        assertThat(ok(get(gerant, "/api/controls"))).contains("un paiement fait deux fois revient rarement.");
        ok(post(gerant, SETS + "/PETITE", "{}"));
        assertThat(ok(get(gerant, "/api/controls"))).doesNotContain("un paiement fait deux fois revient rarement.");
    }
}
