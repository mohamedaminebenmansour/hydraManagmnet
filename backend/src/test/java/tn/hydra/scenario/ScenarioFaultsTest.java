package tn.hydra.scenario;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import tn.hydra.support.TestCompany;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** The faults found by playing real days of work on 23/12/2026 (D220 to D223): each one stays corrected. Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class ScenarioFaultsTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private String gerant;
    private final YearMonth last = YearMonth.now().minusMonths(1), before = YearMonth.now().minusMonths(2), older = YearMonth.now().minusMonths(3);

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        gerant = co.signIn(co.gerant);
    }

    // ── D220: a closed month closes everything before it ────────────────────────────────────────────────────────

    @Test
    void closingAMonth_closesTheOlderOnes_soItsBalancesCannotMove() {
        UUID old = money(older, "700");
        money(last, "300");
        String review = ok(co.get(gerant, "/api/periods/review?month=" + last));
        assertThat(JsonPath.<List<Object>>read(review, "$.blocks")).isEmpty();
        assertThat(JsonPath.<List<String>>read(review, "$.warnings[?(@.code == 'PREVIOUS_OPEN')].message").getFirst()).contains("encore ouvert").contains("le fermera aussi");
        ok(close(last));

        assertThat(co.post(gerant, "/api/cash/movements/" + old + "/void", "{\"reason\":\"Erreur\"}").statusCode()).as("an older payment").isBetween(400, 409);
        assertThat(jdbc.queryForObject("select status from cash_movement where id = ?", String.class, old)).isEqualTo("POSTED");
        assertThat(check("date=" + before.atDay(5))).anyMatch(t -> t.contains("clôturé"));
        assertThat(check("date=" + LocalDate.now())).noneMatch(t -> t.contains("clôturé"));

        List<String> with = JsonPath.read(ok(co.get(gerant, "/api/periods?year=" + older.getYear())), "$[?(@.month == '" + older + "')].closedWith");
        assertThat(with).as("the page says why the month is frozen").hasSize(1).doesNotContainNull();
        refused(close(older), 409, "ALREADY_CLOSED");
    }

    @Test
    void anOlderMonthWithSomethingToSettle_blocksToo_andMonthsReopenFromTheLatest() {
        UUID box = co.id("insert into cash_pot (org_id, type, project_id, name) values (?, 'PROJECT', ?, 'Caisse PRJ-A') returning id", co.org, co.site);
        co.id("""
                insert into cash_movement (org_id, movement_type, money_kind, amount, currency, movement_date, from_pot_id, to_pot_id, status, created_by)
                values (?, 'TRANSFER', 'INTERNAL', 200, 'TND', ?, ?, ?, 'IN_TRANSIT', ?) returning id
                """, co.org, before.atDay(3), co.bank, box, co.gerant);
        money(last, "300");
        refused(close(last), 409, "PREVIOUS_BLOCKED");
        jdbc.update("update cash_movement set status = 'POSTED' where org_id = ? and status = 'IN_TRANSIT'", co.org);

        ok(close(before));
        ok(close(last));
        String reopen = "{\"month\":\"%s\",\"reason\":\"Facture oubliée\"}";
        refused(co.post(gerant, "/api/periods/reopen", reopen.formatted(before)), 409, "LATER_MONTH_CLOSED");
        ok(co.post(gerant, "/api/periods/reopen", reopen.formatted(last)));
        ok(co.post(gerant, "/api/periods/reopen", reopen.formatted(before)));
        assertThat(check("date=" + before.atDay(5))).noneMatch(t -> t.contains("clôturé"));
    }

    // ── D221: a subcontractor costs the work accepted, without VAT ──────────────────────────────────────────────

    @Test
    void aSubcontractorCostsHisAcceptedWork_notHisPayments() {
        UUID st = sub("ST-1");
        String contract = contract(st, "HT");
        pay(st, "5000", "Avance");
        assertThat(cost("cost")).as("an advance is not work").isEqualTo(0);
        work(contract, 100);                                                              // 100 × 20 = 2 000 HT, 2 380 TTC
        assertThat(cost("cost")).isEqualTo(2000);
        assertThat(cost("committed")).isEqualTo(2000);
        assertThat(cost("paid")).as("all of it is paid by the advance").isEqualTo(2000);
        work(contract, 200);                                                              // 6 000 HT, 7 140 TTC for 5 000 paid
        assertThat(cost("cost")).isEqualTo(6000);
        assertThat(cost("paid")).isBetween(4201.0, 4202.0);                               // 6 000 × 5 000 / 7 140
        assertThat(JsonPath.<List<String>>read(ok(co.get(gerant, "/api/costs/parts?projectId=" + co.site)), "$.items[*].kind")).containsOnly("SUBCONTRACT");

        // A payment made for him and taken off his account is counted once: 300 for the crane, 300 less for him.
        UUID crane = co.id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'Location X') returning id", co.org);
        UUID paid = pay(crane, "300", "Grue pour ST-1");
        assertThat(cost("cost")).isEqualTo(6300);
        co.id("insert into sub_charge (org_id, contract_id, source, movement_id, decision, created_by) values (?, ?::uuid, 'PAYMENT', ?, 'DEDUCT', ?) returning id", co.org, contract, paid, co.gerant);
        assertThat(cost("cost")).isEqualTo(6000);
    }

    @Test
    void pricesWithVat_areCountedWithoutIt_andTheArticleGivesTheLot() {
        String contract = contract(sub("ST-2"), "TTC");
        work(contract, 119);                                                              // 119 × 20 = 2 380 TTC
        assertThat(cost("cost")).isEqualTo(2000);
        assertThat(JsonPath.<List<String>>read(ok(co.get(gerant, "/api/costs/parts?projectId=" + co.site)), "$.items[*].place")).containsOnly("OUT");
        TestCompany other = new TestCompany(jdbc, encoder, port);
        assertThat(jdbc.queryForObject("select count(*) from cost_part where org_id = ?", Integer.class, other.org)).isZero();
    }

    // ── D222: the same delivery note is not received twice ──────────────────────────────────────────────────────

    @Test
    void theSameDeliveryNote_isRefused_unlessItIsTheOtherHalf() {
        UUID pipe = item("Tube"), sand = item("Sable");
        UUID store = co.id("insert into stock_location (org_id, project_id, name, type, created_by) values (?, ?, 'Dépôt PRJ-A', 'SITE', ?) returning id", co.org, co.site, co.gerant);
        String first = JsonPath.read(ok(receive(store, co.supplier, "BL-77", pipe)), "$.id");
        ok(co.post(gerant, "/api/bons-livraison/" + first + "/post", ""));
        var twice = receive(store, co.supplier, "bl 77", pipe);
        refused(twice, 409, "BL_DUPLICATE");
        assertThat(JsonPath.<String>read(twice.body(), "$.existingId")).isEqualTo(first);
        ok(receive(store, co.supplier, "BL-77", sand));
        ok(receive(store, sub("ST-3"), "BL-77", pipe));
        ok(receive(store, co.supplier, "BL-78", pipe));
        ok(receive(store, co.supplier, "", pipe));
        ok(receive(store, co.supplier, "", pipe));
        assertThat(jdbc.queryForObject("select count(*) from stock_move where org_id = ?", Integer.class, co.org)).isEqualTo(1);
    }

    // ── D223: what is due is said before paying ─────────────────────────────────────────────────────────────────

    @Test
    void payingASubcontractor_saysWhatIsDue() {
        UUID st = sub("ST-4");
        String contract = contract(st, "TTC");
        assertThat(check(to(st, "1000"))).anyMatch(t -> t.startsWith("Rien n'est dû"));
        work(contract, 100);                                                              // 2 000 TTC
        assertThat(check(to(st, "500"))).anyMatch(t -> t.contains("Reste dû") && t.contains("2 000,000") && t.contains("1 500,000"));
        assertThat(check(to(st, "2500"))).anyMatch(t -> t.startsWith("Seulement 2 000,000") && t.contains("500,000 TND d'avance") && !t.contains("plus que l'avance"));
        assertThat(check(to(st, "20000"))).anyMatch(t -> t.contains("plus que l'avance permise"));
        assertThat(check(to(co.supplier, "500"))).noneMatch(t -> t.contains("sous-traitant"));
    }

    @Test
    void aDateFarAway_isSaid_andAHugeAmountIsExplained() {
        assertThat(check("date=" + LocalDate.now().plusYears(2))).anyMatch(t -> t.contains("vérifiez l'année"));
        assertThat(check("date=" + LocalDate.now().minusYears(10))).anyMatch(t -> t.contains("vérifiez l'année"));
        assertThat(check("date=" + LocalDate.now().minusDays(20))).noneMatch(t -> t.contains("vérifiez l'année"));
        var huge = co.post(gerant, "/api/cash/movements/submit-payment", co.payment("99999999999999999999"));
        assertThat(huge.statusCode()).isBetween(400, 409);
        assertThat(huge.body()).doesNotContain("contrainte");
    }

    /** T71: the order shows the good payment, not the cancelled one. */
    @Test
    void theOrder_forgetsACancelledPayment() {
        UUID order = co.id("insert into purchase_order (org_id, project_id, supplier_party_id, reference, ordered_at, status, created_by) values (?, ?, ?, 'BC-9', current_date, 'CONFIRMED', ?) returning id",
                co.org, co.site, co.supplier, co.gerant);
        UUID good = onOrder(order, "3000"), wrong = onOrder(order, "1000");
        ok(co.post(gerant, "/api/cash/movements/" + wrong + "/reverse", "{\"reason\":\"Mauvais montant\"}"));
        String chain = ok(co.get(gerant, "/api/chain/orders/" + order));
        assertThat(JsonPath.<List<String>>read(chain, "$.steps[?(@.code == 'PAYMENT')].id")).containsExactly(good.toString());
        assertThat(JsonPath.<List<String>>read(chain, "$.steps[?(@.code == 'PAYMENT')].state")).containsExactly("DONE");
    }

    // ── helpers ─────────────────────────────────────────────────────────────────────────────────────────────────

    private UUID money(YearMonth month, String amount) {
        return co.id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, created_by) values (?, 'IN', ?::numeric, 'TND', ?, ?, 'POSTED', ?) returning id",
                co.org, amount, month.atDay(10), co.bank, co.gerant);
    }

    private java.net.http.HttpResponse<String> close(YearMonth month) { return co.post(gerant, "/api/periods/close", "{\"month\":\"" + month + "\"}"); }

    private UUID sub(String name) { return co.id("insert into party (org_id, type, name) values (?, 'SUB', ?) returning id", co.org, name); }

    private UUID item(String name) { return co.id("insert into stock_item (org_id, name, uom, created_by) values (?, ?, 'ml', ?) returning id", co.org, name, co.gerant); }

    /** 1 000 ml at 20, retention 0 %, advance allowed 10 %. */
    private String contract(UUID st, String basis) {
        return JsonPath.read(ok(co.post(gerant, "/api/subcontracts", "{\"reference\":\"C-" + st.toString().substring(0, 8) + "\",\"title\":\"Pose du réseau\",\"projectId\":\"" + co.site
                + "\",\"partyId\":\"" + st + "\",\"signedOn\":null,\"priceBasis\":\"" + basis + "\",\"vatRate\":19,\"retentionRate\":0,\"advanceCapRate\":10,\"supplyRule\":\"ASK\",\"note\":null,\"version\":null,"
                + "\"lines\":[{\"code\":\"1\",\"designation\":\"Pose\",\"unit\":\"ml\",\"quantity\":1000,\"unitPrice\":20}]}")), "$.id");
    }

    private void work(String contract, int quantity) {
        String line = JsonPath.read(ok(co.get(gerant, "/api/subcontracts/" + contract)), "$.lines[0].id");
        String id = JsonPath.read(ok(co.post(gerant, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + LocalDate.now()
                + "\",\"note\":null,\"version\":null,\"lines\":[{\"contractLineId\":\"" + line + "\",\"quantity\":" + quantity + "}]}")), "$.id");
        ok(co.post(gerant, "/api/subcontracts/attachments/" + id + "/validate?version=0", ""));
    }

    private UUID pay(UUID party, String amount, String label) {
        return co.id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, party_id, money_kind, label, status, created_by)
                values (?, 'OUT', ?::numeric, current_date, ?, ?, ?, 'REAL', ?, 'POSTED', ?) returning id
                """, co.org, amount, co.bank, co.site, party, label, co.gerant);
    }

    private UUID onOrder(UUID order, String amount) {
        return co.id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, party_id, bc_id, money_kind, label, status, created_by)
                values (?, 'OUT', ?::numeric, current_date, ?, ?, ?, ?, 'REAL', 'Commande', 'POSTED', ?) returning id
                """, co.org, amount, co.bank, co.site, co.supplier, order, co.gerant);
    }

    private double cost(String field) {
        return JsonPath.<Number>read(ok(co.get(gerant, "/api/costs/summary?projectId=" + co.site)), "$.total." + field).doubleValue();
    }

    private java.net.http.HttpResponse<String> receive(UUID store, UUID supplier, String number, UUID item) {
        return co.post(gerant, "/api/bons-livraison", "{\"projectId\":\"" + co.site + "\",\"supplierPartyId\":\"" + supplier + "\",\"reference\":\"" + number + "\",\"locationId\":\"" + store
                + "\",\"lines\":[{\"itemId\":\"" + item + "\",\"qtyReceived\":40,\"uom\":\"ml\"}]}");
    }

    private String to(UUID party, String amount) { return "partyId=" + party + "&amount=" + amount; }

    private List<String> check(String more) {
        return JsonPath.read(ok(co.get(gerant, "/api/cash/operations/check?kind=OUT&fromPotId=" + co.bank + "&projectId=" + co.site + "&paymentMode=CHEQUE&" + more)), "$.lines[*].text");
    }
}
