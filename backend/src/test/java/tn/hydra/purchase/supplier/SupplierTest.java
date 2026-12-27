package tn.hydra.purchase.supplier;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T247 (docs/modules/purchase/fournisseurs.md): on time, refused, dearer: facts of the period, on the chantiers of the person. Invented data only. */
class SupplierTest extends WebCompany {

    private static final String URL = "/api/purchase-orders/suppliers";
    private final LocalDate today = LocalDate.now();
    private UUID pipe;
    private UUID store;
    private UUID supplier;

    @BeforeEach
    void chantier() {
        pipe = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'TPE-1', 'Tube PEHD DE 110', 'ML', ?) returning id", org, gerantId);
        store = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt PRJ-A', ?) returning id", org, site, gerantId);
        supplier = party("SUPPLIER", "FRN-1");
    }

    /** An order of 100 ML; delivered: how many came on that day (null = nothing came). */
    private void order(UUID who, UUID project, String price, LocalDate day, LocalDate promised, Integer delivered, LocalDate came, Integer refused) {
        UUID o = id("insert into purchase_order (org_id, project_id, supplier_party_id, status, ordered_at, expected_at, created_by) values (?, ?, ?, 'DRAFT', ?, ?, ?) returning id", org, project, who, day, promised, gerantId);
        UUID line = id("insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by) values (?, ?, ?, 100, 'ML', ?::numeric, ?) returning id", org, o, pipe, price, gerantId);
        jdbc.update("update purchase_order set status = 'CONFIRMED' where id = ?", o);
        if (delivered == null) return;
        UUID b = id("insert into bon_livraison (org_id, project_id, bc_id, supplier_party_id, status, reference, received_at, delivered_on, location_id, created_by) values (?, ?, ?, ?, 'DRAFT', 'BL', now(), ?, ?, ?) returning id",
                org, project, o, who, came, store, gerantId);
        jdbc.update("insert into bon_livraison_line (org_id, bon_livraison_id, bc_line_id, item_id, qty_received, uom, refused, refuse_reason, created_by) values (?, ?, ?, ?, ?, 'ML', ?, ?, ?)",
                org, b, line, pipe, delivered, refused == null ? 0 : refused, refused == null ? null : "Cassé", gerantId);
        jdbc.update("update bon_livraison set status = 'POSTED' where id = ?", b);
    }

    @Test
    void whatASupplierDid_overThePeriod() {
        order(supplier, site, "10", today.minusYears(2), null, null, null, null);
        order(supplier, site, "11", today.minusDays(60), today.minusDays(50), 100, today.minusDays(50), null);
        order(supplier, site, "12", today.minusDays(40), today.minusDays(30), 60, today.minusDays(30), 5);
        order(supplier, site, "12", today.minusDays(5), today.plusDays(10), null, null, null);
        String p = ok(get(gerant, URL));
        assertThat(JsonPath.<List<String>>read(p, "$.items[*].supplier")).containsExactly("FRN-1");
        assertThat(JsonPath.<Integer>read(p, "$.items[0].orders")).as("the one of two years ago is out").isEqualTo(3);
        assertThat(num(p, "$.items[0].ordered")).isEqualByComparingTo("3500");
        assertThat(JsonPath.<Integer>read(p, "$.items[0].judged")).as("the one still to come is not judged").isEqualTo(2);
        assertThat(JsonPath.<Integer>read(p, "$.items[0].late")).as("60 of 100 on the promised day is late").isOne();
        assertThat(JsonPath.<Integer>read(p, "$.items[0].refused")).isOne();
        assertThat(num(p, "$.items[0].most")).as("12 today, 10 before the period").isEqualByComparingTo("20");
    }

    @Test
    void dearer_isTheLastPriceBesideTheLastOneBeforeThePeriod() {
        order(supplier, site, "10", today.minusDays(100), null, null, null, null);
        order(supplier, site, "12", today.minusDays(40), null, null, null, null);
        order(supplier, site, "12.500", today.minusDays(5), null, null, null, null);
        String from = "?from=" + today.minusDays(60);
        String p = ok(get(gerant, URL + from));
        assertThat(num(p, "$.items[0].most")).as("from 10 to 12,5").isEqualByComparingTo("25");
        assertThat(text(p, "$.items[0].mostItem")).isEqualTo("Tube PEHD DE 110");
        assertThat(JsonPath.<Integer>read(ok(get(gerant, URL + from + "&fact=DEARER")), "$.total")).isOne();
        assertThat(JsonPath.<Integer>read(ok(get(gerant, URL + from + "&fact=LATE")), "$.total")).isZero();
        assertThat(JsonPath.<Integer>read(ok(get(gerant, URL + from + "&q=autre")), "$.total")).isZero();
        assertThat(get(gerant, URL + "/export" + from).statusCode()).isEqualTo(200);
    }

    @Test
    void onlyTheChantiersOfThePerson() {
        order(supplier, site, "10", today.minusDays(9), null, null, null, null);
        assertThat(JsonPath.<Integer>read(ok(get(member("CONDUCTEUR", site), URL)), "$.total")).isOne();
        assertThat(JsonPath.<Integer>read(ok(get(member("CONDUCTEUR", otherSite), URL)), "$.total")).isZero();
        assertThat(JsonPath.<Integer>read(ok(get(gerant, URL + "?projectId=" + otherSite)), "$.total")).isZero();
        assertThat(get(member("MAGASIN", site), URL).statusCode()).isEqualTo(403);
        assertThat(get(stranger(), URL).body()).doesNotContain("FRN-1");
    }
}
