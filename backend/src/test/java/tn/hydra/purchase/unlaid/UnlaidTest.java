package tn.hydra.purchase.unlaid;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T145 (docs/modules/stock/non-pose.md): what is bought and not laid on one day, per chantier, with its value for who sees the costs. Invented data only. */
class UnlaidTest extends WebCompany {

    private static final String URL = "/api/stock/unlaid";
    private final LocalDate end = LocalDate.now().minusDays(10);
    private UUID tube, store, hands, st, article;

    @BeforeEach
    void material() {
        tube = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'TPE-1', 'Tube PEHD DE 110', 'ML', ?) returning id", org, gerantId);
        store = place("SITE", site, null, "Dépôt PRJ-A");
        st = party("SUB", "ST-A");
        hands = place("HOLDER", site, st, "ST-A");
        order("10.500", end.minusDays(20));
        order("12", end.plusDays(1));
        move("IN", 1000, null, store, end.minusDays(9));
        move("TRANSFER", 600, store, hands, end.minusDays(8));
        move("OUT", 100, store, null, end.plusDays(1));
    }

    @Test
    void onADay_whatIsInOurStores_plusWhatHeDidNotLay() {
        String p = ok(get(gerant, URL + "?on=" + end));
        assertThat(num(p, "$.items[0].inStore")).as("the exit of the next day is not there yet").isEqualByComparingTo("400");
        assertThat(num(p, "$.items[0].quantity")).as("nobody said how much a metre needs: everything he holds is counted").isEqualByComparingTo("1000");
        assertThat(text(p, "$.items[0].state")).isEqualTo("LAID_UNKNOWN");
        laid(540, end);
        laid(20, end.plusDays(1));
        p = ok(get(gerant, URL + "?on=" + end));
        assertThat(num(p, "$.items[0].withOthers")).isEqualByComparingTo("60");
        assertThat(num(p, "$.items[0].price")).as("the last price of that day").isEqualByComparingTo("10.5");
        assertThat(num(p, "$.value")).isEqualByComparingTo("4830");
        p = ok(get(gerant, URL));
        assertThat(num(p, "$.items[0].quantity")).as("today: 300 and 40").isEqualByComparingTo("340");
        assertThat(num(p, "$.value")).isEqualByComparingTo("4080");
        assertThat(ok(get(gerant, URL + "?on=2999-01-01"))).as("a day to come is today").contains("\"on\":\"" + LocalDate.now() + "\"");
        assertThat(get(gerant, URL + "/export?on=" + end).statusCode()).isEqualTo(200);
    }

    @Test
    void aCancelledMove_countsOnNoDay_andWhatIsWrongIsSaid() {
        UUID wrong = move("IN", 50, null, store, end.minusDays(1));
        id("insert into stock_move (org_id, move_type, qty, uom, item_id, from_location_id, project_id, move_date, reverses_id, created_by) values (?, 'OUT', 50, 'ML', ?, ?, ?, ?, ?, ?) returning id", org, tube, store, site, end.plusDays(3), wrong, gerantId);
        assertThat(num(ok(get(gerant, URL + "?on=" + end)), "$.items[0].inStore")).isEqualByComparingTo("400");
        UUID bolt = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'BOU-1', 'Boulon M16', 'U', ?) returning id", org, gerantId);
        UUID central = place("CENTRAL", null, null, "Dépôt central");
        id("insert into stock_move (org_id, move_type, qty, uom, item_id, to_location_id, move_date, created_by) values (?, 'IN', 30, 'U', ?, ?, ?, ?) returning id", org, bolt, central, end, gerantId);
        String p = ok(get(gerant, URL + "?on=" + end + "&projectId=CENTRAL"));
        assertThat(JsonPath.<List<String>>read(p, "$.items[*].state")).containsExactly("NO_PRICE");
        assertThat(JsonPath.<Integer>read(p, "$.noPrice")).isOne();
        assertThat(JsonPath.<Integer>read(ok(get(gerant, URL + "?on=" + end + "&state=NO_PRICE")), "$.total")).isOne();
        assertThat(JsonPath.<Integer>read(ok(get(gerant, URL + "?on=" + end + "&q=tube")), "$.total")).isOne();
    }

    @Test
    void everyoneSeesTheirChantiers_andTheValueNeedsTheCosts() {
        String keeper = member("MAGASIN", site), elsewhere = member("CONDUCTEUR", otherSite);
        String p = ok(get(keeper, URL));
        assertThat(JsonPath.<Integer>read(p, "$.total")).isOne();
        assertThat(JsonPath.<Boolean>read(p, "$.seesValue")).isFalse();
        assertThat(JsonPath.<Object>read(p, "$.items[0].price")).isNull();
        assertThat(JsonPath.<Object>read(p, "$.value")).isNull();
        assertThat(get(keeper, URL + "/export").statusCode()).isEqualTo(200);
        assertThat(JsonPath.<Integer>read(ok(get(elsewhere, URL)), "$.total")).isZero();
        assertThat(JsonPath.<Integer>read(ok(get(stranger(), URL)), "$.total")).isZero();
    }

    private UUID place(String type, UUID project, UUID party, String name) {
        return id("insert into stock_location (org_id, type, project_id, party_id, name, created_by) values (?, ?, ?, ?, ?, ?) returning id", org, type, project, party, name, gerantId);
    }

    private UUID move(String type, int qty, UUID from, UUID to, LocalDate day) {
        return id("insert into stock_move (org_id, move_type, qty, uom, item_id, from_location_id, to_location_id, project_id, move_date, created_by) values (?, ?, ?, 'ML', ?, ?, ?, ?, ?, ?) returning id",
                org, type, qty, tube, from, to, site, day, gerantId);
    }

    private void order(String price, LocalDate day) {
        UUID o = id("insert into purchase_order (org_id, project_id, supplier_party_id, status, ordered_at, created_by) values (?, ?, ?, 'DRAFT', ?, ?) returning id", org, site, party("SUPPLIER", "FRN-" + price), day, gerantId);
        jdbc.update("insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by) values (?, ?, ?, 1000, 'ML', ?::numeric, ?)", org, o, tube, price, gerantId);
        jdbc.update("update purchase_order set status = 'CONFIRMED' where id = ?", o);
    }

    private UUID contractLine;
    private UUID contract;

    /** Validated works of ST-A: one metre of the article needs one metre of pipe. */
    private void laid(int metres, LocalDate day) {
        if (article == null) {
            article = id("insert into project_article (org_id, project_id) values (?, ?) returning id", org, site);
            jdbc.update("insert into item_need (org_id, project_id, item_id, article_id, per_unit, created_by) values (?, ?, ?, ?, 1, ?)", org, site, tube, article, gerantId);
            contract = id("insert into sub_contract (org_id, project_id, party_id, reference, title, created_by) values (?, ?, ?, 'CT-1', 'Pose', ?) returning id", org, site, st, gerantId);
            contractLine = id("insert into sub_contract_line (org_id, contract_id, position, article_id, designation, unit, quantity, unit_price, created_by) values (?, ?, 1, ?, 'Pose', 'ML', 1000, 5, ?) returning id", org, contract, article, gerantId);
        }
        UUID a = id("insert into sub_attachment (org_id, contract_id, number, period_end, status, created_by) values (?, ?, (select count(*) + 1 from sub_attachment where contract_id = ?), ?, 'DRAFT', ?) returning id", org, contract, contract, day, gerantId);
        jdbc.update("insert into sub_attachment_line (org_id, attachment_id, contract_line_id, quantity) values (?, ?, ?, ?)", org, a, contractLine, metres);
        jdbc.update("update sub_attachment set status = 'VALIDATED', validated_by = ?, validated_at = now() where id = ?", gerantId, a);
    }
}
