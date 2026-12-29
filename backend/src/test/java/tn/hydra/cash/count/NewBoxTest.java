package tn.hydra.cash.count;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

/** T325 (docs/modules/cash/caisse-vide.md, CV1 to CV5): a new box is asked what it held, a box without enough money whether an entry is missing. The refusal stays. Invented data only. */
class NewBoxTest extends WebCompany {

    private UUID box() {
        return id("insert into cash_pot (org_id, type, name, project_id, holder_id) values (?, 'PROJECT', 'Caisse neuve', ?, null) returning id", org, site);
    }

    private String check(UUID from, int amount) {
        return ok(get(gerant, "/api/cash/operations/check?kind=OUT&fromPotId=" + from + "&projectId=" + site + "&amount=" + amount + "&paymentMode=ESPECE"));
    }

    private BigDecimal balance(UUID pot) {
        return jdbc.queryForObject("select coalesce(sum(signed_amount), 0) from cash_pot_leg where pot_id = ?", BigDecimal.class, pot);
    }

    /** The first count says the money of the start, even a small one under the tolerance: it is never a gain of today. */
    @Test
    void newBox_firstCountIsTheStart_andThePaymentPasses() {
        UUID box = box();
        jdbc.update("insert into company_profile (org_id, raison_sociale, cash_gap_tolerance) values (?, 'SOC-A', 10) on conflict (org_id) do update set cash_gap_tolerance = 10", org);
        String before = check(box, 5);
        assertThat(JsonPath.<Boolean>read(before, "$.canSend")).isFalse();
        assertThat(JsonPath.<Boolean>read(before, "$.missing.start")).isTrue();
        assertThat(JsonPath.<Boolean>read(before, "$.missing.mayCount")).isTrue();
        assertThat(JsonPath.<Boolean>read(ok(get(gerant, "/api/cash/pots/" + box + "/box")), "$.untouched")).isTrue();

        String counted = ok(post(gerant, "/api/cash/pots/" + box + "/counts", "{\"countedAmount\":8.500}"));
        assertThat(JsonPath.<Boolean>read(counted, "$.start")).isTrue();
        assertThat(JsonPath.<Boolean>read(counted, "$.mayKeepStart")).isTrue();
        assertThat(JsonPath.<String>read(counted, "$.gapStatus")).isEqualTo("OPEN");
        assertThat(balance(box)).isEqualByComparingTo("0");

        ok(post(gerant, "/api/cash/gaps/" + JsonPath.read(counted, "$.gapId") + "/decide", "{\"decision\":\"OPENING\"}"));
        assertThat(balance(box)).isEqualByComparingTo("8.500");
        assertThat(jdbc.queryForObject("select count(*) from cash_movement where to_pot_id = ? and money_kind = 'REAL'", Integer.class, box)).isZero();
        assertThat(JsonPath.<Object>read(check(box, 5), "$.missing")).isNull();
    }

    /** A box that already moved is not asked about its start: an entry is missing. The refusal is the same. */
    @Test
    void usedBox_anEntryIsMissing() {
        UUID box = box();
        id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, project_id, status, created_by) values (?, 'IN', 100, 'TND', ?, ?, ?, 'POSTED', ?) returning id",
                org, java.sql.Date.valueOf(today), box, site, gerantId);
        String said = check(box, 150);
        assertThat(JsonPath.<Boolean>read(said, "$.canSend")).isFalse();
        assertThat(JsonPath.<Boolean>read(said, "$.missing.start")).isFalse();
        assertThat(JsonPath.<String>read(said, "$.missing.name")).isEqualTo("Caisse neuve");
        assertThat(JsonPath.<Object>read(check(box, 60), "$.missing")).isNull();
        assertThat(JsonPath.<Boolean>read(ok(post(gerant, "/api/cash/pots/" + box + "/counts", "{\"countedAmount\":90}")), "$.start")).isFalse();
    }

    /** A bank account says its balance with its statement; an empty box counted empty is normal. */
    @Test
    void bankAndEmptyBox_areNotAsked() {
        assertThat(JsonPath.<Object>read(check(bank, 90_000_000), "$.missing")).isNull();
        UUID box = box();
        assertThat(JsonPath.<Boolean>read(ok(post(gerant, "/api/cash/pots/" + box + "/counts", "{\"countedAmount\":0}")), "$.start")).isFalse();
        assertThat(JsonPath.<Boolean>read(check(box, 5), "$.missing.start")).isFalse();
    }
}
