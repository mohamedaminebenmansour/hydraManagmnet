package tn.hydra.cash;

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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** T451 (docs/product/CASH-FAULTS.md CF1 to CF11): each fault of the cash box, the supplier and the client, as it was found. Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class CashRepairsTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final LocalDate today = LocalDate.now();
    private TestCompany c;
    private String gerant;
    private UUID chef;
    private UUID box;

    @BeforeEach
    void company() {
        c = new TestCompany(jdbc, encoder, port);
        gerant = c.signIn(c.gerant);
        chef = c.member("CHEF_CHANTIER");
        box = c.id("insert into cash_pot (org_id, type, project_id, name, holder_id) values (?, 'PROJECT', ?, 'Caisse PRJ-A', ?) returning id", c.org, c.site, chef);
        c.id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, to_pot_id, money_kind, label, status, created_by) values (?, 'TRANSFER', 600, 'TND', current_date, ?, ?, 'INTERNAL', 'Fonds', 'POSTED', ?) returning id",
                c.org, c.bank, box, c.gerant);
    }

    // ── CF1, CF2: the drawer ────────────────────────────────────────────────────────────────────────────

    @Test
    void theDrawerIsTheBalanceLessTheTicketsSent_andTheCountKnowsIt() {
        ticket("489.800");
        String his = c.signIn(chef);
        String boxes = ok(c.get(his, "/api/my-cash-boxes"));
        assertThat(num(boxes, "$[0].left")).isEqualByComparingTo("600");
        assertThat(num(boxes, "$[0].inDrawer")).as("what he can touch").isEqualByComparingTo("110.2");
        assertThat(num(ok(c.get(his, "/api/home")), "$.tickets.boxes[0].inDrawer")).isEqualByComparingTo("110.2");

        String right = ok(c.post(his, "/api/my-cash-boxes/" + box + "/counts", "{\"countedAmount\":110.2}"));
        assertThat(num(right, "$.expected")).isEqualByComparingTo("110.2");
        assertThat(num(right, "$.waiting")).isEqualByComparingTo("489.8");
        assertThat(num(right, "$.gap")).isEqualByComparingTo("0");
        assertThat(num(ok(c.post(his, "/api/my-cash-boxes/" + box + "/counts", "{\"countedAmount\":98.2}")), "$.gap")).as("only what is missing").isEqualByComparingTo("-12");
        assertThat(num(ok(c.get(gerant, "/api/cash/counts?potId=" + box)), "$.items[0].waiting")).as("the office reads why").isEqualByComparingTo("489.8");
    }

    /** He paid 50 of his own money: the drawer is empty, never below zero. */
    @Test
    void moreTicketsThanMoney_theDrawerIsEmpty_andHydraOwesHim() {
        ticket("650.000");
        String his = c.signIn(chef), boxes = ok(c.get(his, "/api/my-cash-boxes"));
        assertThat(num(boxes, "$[0].inDrawer")).isEqualByComparingTo("0");
        assertThat(num(boxes, "$[0].ownMoney")).isEqualByComparingTo("50");
        assertThat(num(ok(c.post(his, "/api/my-cash-boxes/" + box + "/counts", "{\"countedAmount\":0}")), "$.gap")).isEqualByComparingTo("0");
    }

    // ── CF3, CF4: the credit note ───────────────────────────────────────────────────────────────────────

    @Test
    void aCreditNote_isTakenFromItsInvoice_andItsCancelGivesItBack() {
        UUID invoice = invoice("FA-77", "5382.000", "1022.580", "6404.580");
        refused(c.post(gerant, "/api/factures/" + invoice + "/credits", credit("AV-1", "6000", "1140")), 409, "CREDIT_TOO_HIGH");
        refused(c.post(gerant, "/api/factures/" + invoice + "/credits", "{\"reference\":\"AV-1\",\"amountHt\":0}"), 400, "CREDIT_AMOUNT");
        String made = ok(c.post(gerant, "/api/factures/" + invoice + "/credits", credit("AV-12", "544.750", "103.503")));
        String id = JsonPath.read(made, "$.id");
        assertThat(num(ok(c.get(gerant, "/api/factures/" + invoice)), "$.balance.leftToPay")).isEqualByComparingTo("5756.327");
        assertThat(num(ok(c.get(gerant, "/api/factures/" + invoice)), "$.credits[0].amount")).isEqualByComparingTo("648.253");
        assertThat(num(ok(c.get(gerant, "/api/payables")), "$.totalLeft")).as("« À payer »").isEqualByComparingTo("5756.327");
        assertThat(num(ok(c.get(gerant, "/api/factures")), "$.totalLeft")).as("« Factures »").isEqualByComparingTo("5756.327");
        assertThat(JsonPath.<String>read(ok(c.get(gerant, "/api/factures/" + id)), "$.creditOf")).isEqualTo(invoice.toString());
        assertThat(jdbc.queryForObject("select sum(cost) from cost_document where org_id = ? and kind = 'FACTURE'", BigDecimal.class, c.org)).as("the chantier costs less").isEqualByComparingTo("4837.250");

        refused(c.post(gerant, "/api/factures/" + invoice + "/cancel", "{}"), 409, "FACTURE_HAS_CREDIT");
        String finance = c.signIn(c.member("FINANCE"));
        refused(c.post(finance, "/api/cash/operations", pay(invoice, "6404.580")), 409, "FACTURE_OVERPAID");
        ok(c.post(finance, "/api/cash/operations", pay(invoice, "5756.327")));
        refused(c.post(gerant, "/api/factures/" + id + "/credits", credit("AV-13", "1", "0")), 409, "CREDIT_OF_CREDIT");
        ok(c.post(gerant, "/api/factures/" + id + "/cancel", "{\"reason\":\"Erreur\"}"));
        assertThat(num(ok(c.get(gerant, "/api/factures/" + invoice)), "$.balance.leftToPay")).isEqualByComparingTo("648.253");
        assertThat(c.get(c.signIn(c.member("CHEF_CHANTIER")), "/api/factures/" + invoice).statusCode()).isEqualTo(403);
        assertThat(c.post(c.signIn(c.member("MAGASINIER")), "/api/factures/" + invoice + "/credits", credit("AV-9", "1", "0")).statusCode()).isEqualTo(403);
        TestCompany stranger = new TestCompany(jdbc, encoder, port);
        assertThat(stranger.post(stranger.signIn(stranger.gerant), "/api/factures/" + invoice + "/credits", credit("AV-9", "1", "0")).statusCode()).isEqualTo(404);
    }

    @Test
    void aCreditNoteTypedAsAnInvoice_saysWhereToWriteIt_andAPaymentSaysItIsForgotten() {
        UUID draft = c.id("insert into facture (org_id, project_id, supplier_party_id, reference, amount_ht, amount_tva, amount_ttc, created_by) values (?, ?, ?, 'AV-3', -100, -19, -119, ?) returning id", c.org, c.site, c.supplier, c.gerant);
        jdbc.update("insert into facture_line (org_id, facture_id, description, qty, unit_price, line_ht, created_by) values (?, ?, 'Avoir', 1, -100, -100, ?)", c.org, draft, c.gerant);
        refused(c.post(gerant, "/api/factures/" + draft + "/validate", "{}"), 409, "CREDIT_FROM_INVOICE");
        assertThat(said("&kind=OUT&fromPotId=" + c.bank + "&partyId=" + c.supplier + "&amount=500")).anyMatch(t -> t.contains("AV-3") && t.contains("119,000"));
    }

    // ── CF6 to CF9: the money of the client ─────────────────────────────────────────────────────────────

    @Test
    void theMoneyOfTheClient_saysWhatItPays_whatIsMissing_andWhatIsTwice() {
        UUID client = client(), market = market(client, c.site);
        UUID one = bill(market, 1, "10442.250", 60), two = bill(market, 2, "5221.125", 30);
        String in = "&kind=IN&toPotId=" + c.bank + "&partyId=" + client;
        assertThat(said(in + "&amount=10000")).anyMatch(t -> t.contains("décompte n°1") && t.contains("442,250") && t.contains("Écrivez pourquoi"));
        assertThat(said(in + "&amount=12000")).as("one transfer, two papers").anyMatch(t -> t.contains("n°1 : 10 442,250") && t.contains("n°2 : 1 557,750"));
        assertThat(said(in + "&amount=15663.375")).anyMatch(t -> t.contains("C'est tout ce que ce client doit")).noneMatch(t -> t.contains("Écrivez pourquoi"));

        receive(client, c.site, "10000");
        assertThat(said(in + "&amount=10000")).anyMatch(t -> t.startsWith("Même client et même montant"));
        refused(c.post(gerant, "/api/markets/decomptes/" + two + "/steps", step("SHORT", "Pénalité")), 409, "MKT_STEP_ORDER");
        refused(c.post(gerant, "/api/markets/decomptes/" + one + "/steps", step("SHORT", "")), 400, "MKT_STEP_REASON");
        ok(c.post(gerant, "/api/markets/decomptes/" + one + "/steps", step("SHORT", "Pénalité de retard")));
        String page = ok(c.get(gerant, "/api/markets/" + market));
        assertThat(JsonPath.<List<String>>read(page, "$.life.bills[?(@.number == 1)].steps[*].note")).containsExactly("Pénalité de retard");
        assertThat(JsonPath.<List<String>>read(page, "$.life.bills[?(@.number == 1)].state.code")).containsExactly("PART_PAID");

        UUID other = c.id("insert into project (org_id, name, created_by) values (?, 'PRJ-B', ?) returning id", c.org, c.gerant);
        assertThat(ok(c.get(gerant, "/api/cash/operations/check?date=" + today + in + "&amount=700&projectId=" + other))).contains("ne doit rien sur ce chantier").contains("PRJ-A");
    }

    // ── CF5, CF10, CF11: the account of a supplier, and the chantier ─────────────────────────────────────

    @Test
    void hisStatementIsComparedWithOurs_andHisPageSaysWhatIsLeft() {
        UUID a = invoice("FA-1", "1000", "190", "1190");
        invoice("FA-2", "200", "38", "238");
        c.id("insert into facture (org_id, project_id, supplier_party_id, reference, amount_ht, amount_tva, amount_ttc, created_by) values (?, ?, ?, 'FA-3', 300, 57, 357, ?) returning id", c.org, c.site, c.supplier, c.gerant);
        String his = ok(c.get(gerant, "/api/parties/" + c.supplier + "/account"));
        assertThat(num(his, "$.left")).isEqualByComparingTo("1428");
        assertThat(JsonPath.<List<String>>read(his, "$.invoices[*].reference")).containsExactlyInAnyOrder("FA-1", "FA-2", "FA-3");
        String same = ok(c.get(gerant, "/api/parties/" + c.supplier + "/account/compare?balance=1428"));
        assertThat(num(same, "$.difference")).isEqualByComparingTo("0");
        String more = ok(c.get(gerant, "/api/parties/" + c.supplier + "/account/compare?balance=1785"));
        assertThat(num(more, "$.difference")).isEqualByComparingTo("357");
        assertThat(JsonPath.<List<String>>read(more, "$.why[*]")).as("the draft is the difference").first().asString().contains("FA-3");
        assertThat(c.get(c.signIn(c.member("MAGASINIER")), "/api/parties/" + c.supplier + "/account").statusCode()).isEqualTo(403);
        TestCompany stranger = new TestCompany(jdbc, encoder, port);
        assertThat(stranger.get(stranger.signIn(stranger.gerant), "/api/parties/" + c.supplier + "/account").statusCode()).isEqualTo(404);

        UUID client = client();
        bill(market(client, c.site), 1, "10442.250", 30);
        assertThat(ok(c.get(gerant, "/api/cash/insight/dashboard/projects/" + c.site))).contains("Vous devez").contains("1\u00a0428,000");
        assertThat(a).isNotNull();
    }

    // ── helpers ─────────────────────────────────────────────────────────────────────────────────────────

    private void ticket(String amount) {
        jdbc.update("insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, amount, note) values (gen_random_uuid(), ?, ?, 'CASH', 'web', ?, now(), ?::numeric, 'Achats')", c.org, c.site, chef, amount);
    }

    private UUID invoice(String number, String ht, String vat, String ttc) {
        UUID id = c.id("insert into facture (org_id, project_id, supplier_party_id, reference, amount_ht, amount_tva, amount_ttc, created_by) values (?, ?, ?, ?, ?::numeric, ?::numeric, ?::numeric, ?) returning id",
                c.org, c.site, c.supplier, number, ht, vat, ttc, c.gerant);
        jdbc.update("insert into facture_line (org_id, facture_id, description, qty, unit_price, line_ht, created_by) values (?, ?, 'Tube', 1, ?::numeric, ?::numeric, ?)", c.org, id, ht, ht, c.gerant);
        jdbc.update("update facture set status = 'VALIDATED' where id = ?", id);
        return id;
    }

    private static String credit(String number, String ht, String vat) {
        return "{\"reference\":\"" + number + "\",\"amountHt\":" + ht + ",\"amountTva\":" + vat + ",\"reason\":\"1 tube manquant\"}";
    }

    private String pay(UUID invoice, String amount) {
        return "{\"key\":\"" + UUID.randomUUID() + "\",\"send\":true,\"kind\":\"OUT\",\"amount\":" + amount + ",\"date\":\"" + today + "\",\"fromPotId\":\"" + c.bank + "\",\"projectId\":\"" + c.site
                + "\",\"partyId\":\"" + c.supplier + "\",\"factureId\":\"" + invoice + "\",\"paymentMode\":\"VIREMENT\",\"paymentRef\":\"V-1\",\"label\":\"FA-77\",\"controlReason\":\"Essai\"}";
    }

    private UUID client() { return c.id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", c.org); }

    private UUID market(UUID client, UUID site) {
        return c.id("insert into mkt_market (org_id, project_id, party_id, reference, signed_on, created_by) values (?, ?, ?, 'M-1', current_date - 90, ?) returning id", c.org, site, client, c.gerant);
    }

    private UUID bill(UUID market, int number, String net, int daysAgo) {
        return c.id("insert into mkt_decompte (org_id, market_id, number, period_end, status, works_ht, previous_ht, period_ht, vat, retention, advance_repaid, rs, vat_withheld, net, issued_by, issued_at, created_by) "
                + "values (?, ?, ?, current_date - ?, 'ISSUED', ?::numeric, 0, ?::numeric, 0, 0, 0, 0, 0, ?::numeric, ?, now(), ?) returning id", c.org, market, number, daysAgo, net, net, net, c.gerant, c.gerant);
    }

    private void receive(UUID from, UUID site, String amount) {
        c.id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, project_id, party_id, label, status, created_by) values (?, 'IN', ?::numeric, 'TND', current_date, ?, ?, ?, 'Virement', 'POSTED', ?) returning id",
                c.org, amount, c.bank, site, from, c.gerant);
    }

    private String step(String kind, String note) { return "{\"kind\":\"" + kind + "\",\"day\":\"" + today + "\",\"note\":\"" + note + "\"}"; }

    private List<String> said(String more) { return JsonPath.read(ok(c.get(gerant, "/api/cash/operations/check?date=" + today + "&projectId=" + c.site + more)), "$.lines[*].text"); }

    private static BigDecimal num(String json, String path) { return new BigDecimal(JsonPath.read(json, path).toString()); }
}
