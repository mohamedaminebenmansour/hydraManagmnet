package tn.hydra.cash;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** T187: an account read one part at a time shows each operation once, also when they are all of the same day. */
class MovementPagesTest extends WebCompany {

    private List<String> ids(String more) { return JsonPath.read(getAs(gerant, "/api/cash/movements?potId=" + bank + more, "*/*").body(), "$[*].id"); }

    @Test
    void theParts_together_areTheWholeList() {
        for (int i = 0; i < 7; i++)
            jdbc.update("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, created_by) values (?, 'IN', ?, 'TND', ?, ?, 'DRAFT', ?)", org, 10 + i, today, bank, gerantId);
        List<String> whole = ids(""), parts = new ArrayList<>();
        for (int skip = 0; skip < 12; skip += 3) parts.addAll(ids("&size=3&skip=" + skip));
        assertThat(whole).hasSizeGreaterThanOrEqualTo(7);
        assertThat(parts).containsExactlyElementsOf(whole);
        assertThat(ids("&size=0&skip=-5")).containsExactly(whole.getFirst());
    }
}
