package tn.hydra.cash.atend;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.ServerTest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T413 (docs/modules/cost/cout-a-la-fin.md): the example to the millime, what is not said is never 0, and the orders in the 13 weeks. Invented data only. */
class FinalCostTest extends ServerTest {

    private final LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis")), end = today.minusDays(3);
    private UUID gerant, site, bank, article, supplier, item, market;
    private String owner;

    @BeforeEach
    void data() {
        gerant = company("SOC-A");
        site = project("PRJ-A", gerant);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        UUID version = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'V1', 'ACTIVE') returning id", org, site);
        article = id("insert into project_article (org_id, project_id) values (?, ?) returning id", org, site);
        jdbc.update("insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit_raw, unit, quantity, unit_price, article_id) values (?, ?, array['Lot 1'], '101', 1, 'Pose', 'ML', 'ML', 5000, 100, ?)",
                org, version, article);
        UUID client = id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", org);
        market = id("insert into mkt_market (org_id, project_id, party_id, reference, vat_rate, retention_rate, retention_base, rs_rate, vat_withholding_rate, advance_amount, advance_recovery_rate, created_by)"
                + " values (?, ?, ?, 'M-1', 19, 10, 'TTC', 1, 25, 0, 0, ?) returning id", org, site, client, gerant);
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'FR-A') returning id", org);
        item = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'TUBE', 'Tube DN 200', 'ML', ?) returning id", org, gerant);
        owner = signIn(gerant);
    }

    private UUID order(String reference, String quantity, String price, LocalDate expected) {
        UUID o = id("insert into purchase_order (org_id, project_id, supplier_party_id, reference, ordered_at, expected_at, created_by) values (?, ?, ?, ?, ?, ?, ?) returning id", org, site, supplier, reference, end, expected, gerant);
        jdbc.update("insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by) values (?, ?, ?, ?::numeric, 'ML', ?::numeric, ?)", org, o, item, quantity, price, gerant);
        jdbc.update("update purchase_order set status = 'PENDING_APPROVAL' where id = ?", o);
        jdbc.update("update purchase_order set status = 'CONFIRMED' where id = ?", o);
        return o;
    }

    private void invoice(UUID order, String ht) {
        jdbc.update("insert into facture (org_id, project_id, supplier_party_id, bc_id, status, reference, invoice_date, due_date, amount_ht, amount_tva, amount_ttc, created_by) values (?, ?, ?, ?, 'VALIDATED', ?, ?, ?, ?::numeric, 0, ?::numeric, ?)",
                org, site, supplier, order, "FA-" + ht, end, end, ht, ht, gerant);
    }

    private UUID contract(String reference, String basis, LocalDate signed, String quantity, String price) {
        UUID st = id("insert into party (org_id, type, name) values (?, 'SUB', ?) returning id", org, "ST " + reference);
        UUID c = id("insert into sub_contract (org_id, reference, title, project_id, party_id, price_basis, signed_on, created_by) values (?, ?, 'Pose', ?, ?, ?, ?, ?) returning id", org, reference, site, st, basis, signed, gerant);
        jdbc.update("insert into sub_contract_line (org_id, contract_id, position, designation, unit, quantity, unit_price, created_by) values (?, ?, 1, 'Travail', 'ML', ?::numeric, ?::numeric, ?)", org, c, quantity, price, gerant);
        return c;
    }

    private void accepted(UUID contract, String quantity) {
        UUID a = id("insert into sub_attachment (org_id, contract_id, number, period_end, created_by) values (?, ?, 1, ?, ?) returning id", org, contract, end, gerant);
        jdbc.update("insert into sub_attachment_line (org_id, attachment_id, contract_line_id, quantity) select ?, ?, id, ?::numeric from sub_contract_line where contract_id = ?", org, a, quantity, contract);
        jdbc.update("update sub_attachment set status = 'VALIDATED', validated_by = ?, validated_at = now() where id = ?", gerant, a);
    }

    private UUID extra(String quantity, String price) {
        UUID cause = id("insert into company_list_item (org_id, list, label, created_by) values (?, 'EXTRA_CAUSE', ?, ?) returning id", org, "Cause " + UUID.randomUUID(), gerant);
        return id("insert into extra_work (id, org_id, project_id, day, cause_id, what, quantity, unit, price, created_by) values (gen_random_uuid(), ?, ?, ?, ?, 'Casser un regard', ?::numeric, 'U', ?::numeric, ?) returning id",
                org, site, end, cause, quantity, price, gerant);
    }

    private void bill(String quantity) {
        String made = JsonPath.read(ok(post(owner, "/api/markets/" + market + "/decomptes", "{\"periodEnd\":\"" + end + "\",\"lines\":[{\"key\":\"" + article + "\",\"quantity\":" + quantity + "}]}")), "$.id");
        ok(post(owner, "/api/markets/decomptes/" + made + "/issue", "{\"version\":0,\"reason\":\"Quantités mesurées avec le client\"}"));
    }

    private String url() { return "/api/projects/" + site + "/final-cost"; }
    private String page() { return ok(get(owner, url())); }
    private String say(String body) { return ok(post(owner, url() + "/word", body)); }
    private static BigDecimal n(String json, String path) { Object v = JsonPath.read(json, path); return v == null ? null : new BigDecimal(v.toString()); }

    /** The example of the spec: 180 000 + 120 000 + 190 000 + 15 000 = 505 000, a loss of 5 000, where the rule of three says 50 000 left. */
    @Test
    void theFourParts_andTheRuleOfThreeBeside_toTheMillime() {
        UUID pipes = order("BC-1", "2400", "100", today.plusDays(10));
        invoice(pipes, "170000");
        accepted(contract("CT-1", "HT", end, "600", "100"), "100");
        extra("3", "5000");
        bill("2000");

        String before = page();
        assertThat(n(before, "$.spent")).isEqualByComparingTo("180000");
        assertThat(n(before, "$.ordered")).isEqualByComparingTo("120000");
        assertThat(n(before, "$.extra")).isEqualByComparingTo("15000");
        assertThat(n(before, "$.left")).as("not said is not 0").isNull();
        assertThat(n(before, "$.margin")).isNull();
        assertThat(n(before, "$.total")).as("at least").isEqualByComparingTo("315000");

        String said = say("{\"amount\":190000,\"note\":\"Gasoil, salaires et sable\"}");
        assertThat(n(said, "$.total")).isEqualByComparingTo("505000");
        assertThat(n(said, "$.works")).isEqualByComparingTo("500000");
        assertThat(n(said, "$.margin")).isEqualByComparingTo("-5000");
        assertThat(n(said, "$.rule.cost")).isEqualByComparingTo("450000");
        assertThat(n(said, "$.rule.amount")).isEqualByComparingTo("50000");
        // Each part opens its papers, and the papers add up to the part.
        assertThat(JsonPath.<List<String>>read(said, "$.orders[*].kind")).containsExactly("ORDER", "CONTRACT");
        assertThat(JsonPath.<List<Number>>read(said, "$.orders[*].amount").stream().map(Number::intValue).toList()).containsExactly(70000, 50000);
        assertThat(JsonPath.<List<String>>read(said, "$.extras[*].reference")).containsExactly("Casser un regard");
        assertThat(n(ok(get(owner, "/api/cash/insight/dashboard/projects/" + site)), "$.cost")).isEqualByComparingTo(n(said, "$.spent"));
        assertThat(get(owner, url() + "/export").statusCode()).isEqualTo(200);
    }

    @Test
    void whatCannotBeCounted_isSaid_andNothingIsCountedTwice() {
        UUID paid = order("BC-1", "10", "100", null);                         // 1 000, 300 of it paid before any invoice
        jdbc.update("insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, party_id, bc_id, money_kind, label, status, created_by) values (?, 'OUT', 300, ?, ?, ?, ?, ?, 'REAL', 'Acompte', 'POSTED', ?)",
                org, end, bank, site, supplier, paid, gerant);
        order("BC-2", "5", null, null);                                       // no price
        UUID dear = order("BC-3", "1", "100", null);
        invoice(dear, "150");                                                 // dearer than the order: never under 0
        UUID closed = order("BC-4", "7", "1000", null);
        jdbc.update("update purchase_order set status = 'CLOSED' where id = ?", closed);   // nothing received: nothing to come
        contract("CT-TTC", "TTC", end, "10", "119");                          // 1 190 TTC = 1 000 HT
        contract("CT-DRAFT", "HT", null, "10", "500");
        extra("2", null);

        String p = page();
        assertThat(n(p, "$.spent")).isEqualByComparingTo("450");
        assertThat(n(p, "$.ordered")).isEqualByComparingTo("1700");
        assertThat(JsonPath.<List<String>>read(p, "$.orders[?(@.why == 'NO_PRICE')].reference")).containsExactly("BC-2");
        assertThat(JsonPath.<List<String>>read(p, "$.orders[?(@.why == 'NOT_SIGNED')].reference")).containsExactly("CT-DRAFT");
        assertThat(JsonPath.<List<Object>>read(p, "$.orders[?(@.why == 'NOT_SIGNED')].amount")).containsOnlyNulls();
        assertThat(JsonPath.<List<String>>read(p, "$.orders[*].reference")).doesNotContain("BC-3", "BC-4");
        assertThat(JsonPath.<List<String>>read(p, "$.extras[*].why")).containsExactly("NO_PRICE");
        assertThat(n(p, "$.extra")).isEqualByComparingTo("0");
    }

    @Test
    void oneWordAMonth_itsCopyDoesNotMove_andAChangeSaysWhy() {
        order("BC-1", "100", "10", null);                                     // 1 000
        LocalDate before = today.withDayOfMonth(1).minusMonths(1);
        jdbc.update("insert into final_cost_word (org_id, project_id, month, left_to_buy, spent, ordered, extra, created_by, created_at) values (?, ?, ?, 4000, 500, 500, 0, ?, now() - interval '31 days')", org, site, before, gerant);
        String old = page();
        assertThat(JsonPath.<Boolean>read(old, "$.toSayAgain")).isTrue();
        assertThat(n(old, "$.total")).isEqualByComparingTo("5000");

        refused(post(owner, url() + "/word", "{\"amount\":6000}"), 409, "WHY_NEEDED");
        refused(post(owner, url() + "/word", "{\"amount\":-1}"), 409, "LEFT_TO_BUY_INVALID");
        say("{\"amount\":6000,\"why\":\"Le sable a doublé\"}");
        say("{\"amount\":6000,\"why\":\"Le sable a doublé\"}");                // pressed twice
        assertThat(jdbc.queryForObject("select count(*) from final_cost_word where project_id = ?", Integer.class, site)).isEqualTo(2);
        String said = say("{\"amount\":6500,\"why\":\"Le sable a doublé\"}");
        assertThat(JsonPath.<List<String>>read(said, "$.months[*].month")).hasSize(2);
        assertThat(n(said, "$.months[0].total")).isEqualByComparingTo("7500");
        assertThat(n(said, "$.months[1].total")).isEqualByComparingTo("5000");

        order("BC-2", "10", "10", null);
        String after = page();
        assertThat(n(after, "$.months[0].total")).as("the copy").isEqualByComparingTo("7500");
        assertThat(n(after, "$.total")).isEqualByComparingTo("7600");
        assertThat(n(after, "$.since")).isEqualByComparingTo("100");
    }

    @Test
    void anOrderWithoutInvoice_isInThe13Weeks_withTva_andLeavesWithItsInvoice() {
        jdbc.update("update party set payment_days = 10, usual_tva = 7 where id = ?", supplier);
        UUID o = order("BC-1", "10", "100", today.plusDays(20));
        String f = ok(get(owner, "/api/cash/insight/forecast"));
        String line = "$.plan.lines[?(@.source == 'ORDER')]";
        assertThat(JsonPath.<List<String>>read(f, line + ".date")).containsExactly(today.plusDays(30).toString());
        assertThat(new BigDecimal(JsonPath.<List<Number>>read(f, line + ".out").getFirst().toString())).isEqualByComparingTo("1070");
        assertThat(JsonPath.<List<Boolean>>read(f, line + ".assumed")).containsExactly(true);
        assertThat(n(f, "$.plan.toPay")).as("not owed yet").isEqualByComparingTo("0");
        assertThat(String.join(" ", JsonPath.<List<String>>read(f, "$.sentence"))).contains("1 commande signée sans facture").doesNotContain("sans échéance");
        invoice(o, "1000");
        assertThat(JsonPath.<List<Object>>read(ok(get(owner, "/api/cash/insight/forecast")), line)).isEmpty();
    }

    @Test
    void whoMayRead_andWhoMaySay() {
        String chef = member("CHEF_PROJET", site), director = member("DIRECTION", site), foreman = member("CHEF_CHANTIER", site);
        ok(post(chef, url() + "/word", "{\"amount\":10}"));
        assertThat(JsonPath.<Boolean>read(ok(get(chef, url())), "$.canSay")).isTrue();
        assertThat(JsonPath.<Boolean>read(ok(get(director, url())), "$.canSay")).isFalse();
        assertThat(post(director, url() + "/word", "{\"amount\":10}").statusCode()).isEqualTo(403);
        assertThat(get(foreman, url()).statusCode()).isEqualTo(403);
        assertThat(get(member("CHEF_PROJET", project("PRJ-B", gerant)), url()).statusCode()).isEqualTo(404);
        String other = signIn(company("SOC-B"));
        assertThat(get(other, url()).statusCode()).isEqualTo(404);
        assertThat(post(other, url() + "/word", "{\"amount\":10}").statusCode()).isEqualTo(404);
    }
}
