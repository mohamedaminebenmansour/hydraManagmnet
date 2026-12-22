package tn.hydra.cash.source;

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
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static tn.hydra.support.TestCompany.ok;

/** T57 (docs/modules/cash/source-du-paiement.md, PS1 to PS8): what each payment pays, or why no document says it. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class PaymentSourceTest {

    private static final String API = "/api/cash/movements/", LINES = "/api/cash/insight/lines?branch=OUT", BOARD = "/api/cash/insight/dashboard";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis"));
    private TestCompany c;
    private String owner;
    private UUID st;

    @BeforeEach
    void company() {
        c = new TestCompany(jdbc, encoder, port);
        owner = c.signIn(c.gerant);
        st = c.id("insert into party (org_id, type, name) values (?, 'SUB', 'ST-1') returning id", c.org);
    }

    /** §5 of the spec: 10 000 paid, 7 000 with a document, 2 000 with a reason, 1 000 with nothing. */
    @Test
    void theMonthOfTheSpec_hasTheTotalOfPaidThisMonth() {
        invoiced(pay("5000", c.supplier, null), "4000");                                    // 4 000 on the invoice, 1 000 left alone
        contract();
        pay("3000", st, null);
        pay("2000", null, "Salaires de la semaine");
        String b = board();
        assertThat(num(b, "$.month.out")).isEqualByComparingTo("10000");
        assertThat(num(b, "$.sources.sourced")).isEqualByComparingTo("7000");
        assertThat(num(b, "$.sources.explained")).isEqualByComparingTo("2000");
        assertThat(num(b, "$.sources.missing")).isEqualByComparingTo("1000");
        assertThat(JsonPath.<Integer>read(b, "$.sources.percent")).isEqualTo(70);
        assertThat(JsonPath.<Integer>read(b, "$.sources.count")).isEqualTo(1);
        assertThat(num(ok(c.get(owner, LINES + "&todo=source")), "$.out")).isEqualByComparingTo("1000");
        assertThat(num(ok(c.get(owner, LINES + "&todo=unsourced")), "$.out")).isEqualByComparingTo("3000");
        assertThat(JsonPath.<List<String>>read(ok(c.get(owner, LINES + "&todo=unsourced")), "$.items[*].reason")).contains("Salaires de la semaine");
        assertThat(c.get(owner, "/api/cash/insight/export?branch=OUT").statusCode()).isEqualTo(200);
        assertThat(c.get(owner, BOARD + "/monday.pdf").statusCode()).isEqualTo(200);
    }

    /** PS7: rounded down, nothing paid is not 0 %, and what is cancelled asks for nothing. */
    @Test
    void theShare_neverLies() {
        assertThat(JsonPath.<Integer>read(board(), "$.sources.percent")).isNull();
        contract();
        pay("9999", st, null);
        UUID bad = pay("1", null, null);
        assertThat(JsonPath.<Integer>read(board(), "$.sources.percent")).isEqualTo(99);
        jdbc.update("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, to_pot_id, project_id, money_kind, label, status, reverses_id, created_by)
                values (?, 'IN', 1, current_date, ?, ?, 'REAL', 'Contre-passation', 'POSTED', ?, ?)
                """, c.org, c.bank, c.site, bad, c.gerant);
        assertThat(JsonPath.<Integer>read(board(), "$.sources.percent")).isEqualTo(100);
        assertThat(num(board(), "$.month.out")).isEqualByComparingTo("9999");
        assertThat(source(bad)).isNull();
        assertThat(reason(owner, bad, "Trop tard").statusCode()).isEqualTo(409);
    }

    /** PS2: every kind of source; the money that must come back asks for none. */
    @Test
    void eachSource_isFoundByItself() {
        UUID delivery = pay("10", c.supplier, null), order = pay("10", c.supplier, null), gap = pay("10", null, null), ticket = pay("10", null, null), advance = pay("10", st, null);
        jdbc.update("alter table cash_movement disable trigger user");
        try {
            jdbc.update("update cash_movement set delivery_refs = array['BL 12'] where id = ?", delivery);
            jdbc.update("update cash_movement set nature = 'ECART_CAISSE' where id = ?", gap);
            jdbc.update("update cash_movement set money_kind = 'ADVANCE' where id = ?", advance);
            jdbc.update("update cash_movement set bc_id = ? where id = ?", c.id("""
                    insert into purchase_order (org_id, project_id, supplier_party_id, reference, status, created_by) values (?, ?, ?, 'BC-1', 'CONFIRMED', ?) returning id
                    """, c.org, c.site, c.supplier, c.gerant), order);
        } finally {
            jdbc.update("alter table cash_movement enable trigger user");
        }
        assertThat(source(delivery)).isEqualTo("DELIVERY");
        assertThat(source(order)).isEqualTo("ORDER");
        assertThat(source(gap)).isEqualTo("GAP");
        assertThat(source(advance)).isNull();
        assertThat(source(ticket)).isEqualTo("NONE");
        UUID forHim = pay("10", null, null);
        contract();
        jdbc.update("alter table cash_movement disable trigger user");
        try {
            jdbc.update("update cash_movement set for_party_id = ? where id = ?", st, forHim);
        } finally {
            jdbc.update("alter table cash_movement enable trigger user");
        }
        assertThat(source(forHim)).isEqualTo("SUBCONTRACT");
    }

    /** PS4: a reason, then the document; the payment itself does not move, and the history keeps the older reason. */
    @Test
    void whatIsMissing_isAddedAfterThePayment() {
        UUID id = pay("300", null, null);
        assertThat(reason(owner, id, " a ").statusCode()).isEqualTo(400);
        ok(reason(owner, id, "Petit achat sans ticket"));
        String v = ok(reason(owner, id, "Document à venir"));
        assertThat(JsonPath.<String>read(v, "$.source")).isEqualTo("REASON");
        assertThat(JsonPath.<String>read(v, "$.reason")).isEqualTo("Document à venir");
        assertThat(JsonPath.<Boolean>read(v, "$.canFix")).isTrue();
        assertThat(c.events(id)).contains("PAYMENT_REASON_WRITTEN");
        v = ok(c.postFile(owner, API + id + "/source/document", "x", "AUTRE"));
        assertThat(JsonPath.<String>read(v, "$.source")).isEqualTo("PAPER");
        assertThat(JsonPath.<Boolean>read(v, "$.canFix")).isFalse();
        assertThat(JsonPath.<String>read(v, "$.reason")).isNull();
        assertThat(reason(owner, id, "Encore une raison").statusCode()).isEqualTo(409);
        assertThatThrownBy(() -> jdbc.update("update cash_movement set no_invoice_reason = 'x' where id = ?", id)).isInstanceOf(Exception.class);
    }

    /** Rights: read with CASH_READ, write with CASH_DRAFT, and nothing of another company. */
    @Test
    void onlyWhoPays_mayExplain_andOnlyInTheCompany() {
        UUID id = pay("300", null, null);
        assertThat(c.get(c.signIn(c.stranger()), API + id + "/source").statusCode()).isEqualTo(403);
        assertThat(reason(c.signIn(c.stranger()), id, "Une raison").statusCode()).isEqualTo(403);
        String finance = c.signIn(c.member("FINANCE"));
        assertThat(JsonPath.<Boolean>read(ok(c.get(finance, API + id + "/source")), "$.canFix")).isTrue();
        ok(reason(finance, id, "Frais de banque"));
        TestCompany other = new TestCompany(jdbc, encoder, port);
        String them = other.signIn(other.gerant);
        assertThat(other.get(them, API + id + "/source").statusCode()).isEqualTo(404);
        assertThat(reason(them, id, "Une raison").statusCode()).isEqualTo(404);
        assertThat(other.postFile(them, API + id + "/source/document", "x", "AUTRE").statusCode()).isEqualTo(404);
        assertThat(JsonPath.<Integer>read(ok(other.get(them, BOARD)), "$.sources.count")).isZero();
    }

    /** PS5, PS6: said before sending, never a refusal; the reason is kept on a draft and on a payment, and the approver reads it. */
    @Test
    void theForm_warnsAndNeverBlocks() {
        String check = "/api/cash/operations/check?kind=OUT&amount=100&fromPotId=" + c.bank + "&projectId=" + c.site + "&paymentMode=CHEQUE";
        String p = ok(c.get(owner, check));
        assertThat(JsonPath.<Boolean>read(p, "$.noSource")).isTrue();
        assertThat(warnings(p)).anyMatch(t -> t.startsWith("Aucun document lié"));
        assertThat(JsonPath.<Boolean>read(p, "$.canSend")).isTrue();
        p = ok(c.get(owner, check + "&explained=true"));
        assertThat(JsonPath.<Boolean>read(p, "$.noSource")).isTrue();
        assertThat(warnings(p)).noneMatch(t -> t.startsWith("Aucun document lié"));
        assertThat(JsonPath.<Boolean>read(ok(c.get(owner, check + "&paper=true")), "$.noSource")).isFalse();
        assertThat(JsonPath.<Boolean>read(ok(c.get(owner, check + "&deliveryRefs=BL1&partyId=" + c.supplier)), "$.noSource")).isFalse();
        assertThat(JsonPath.<Boolean>read(ok(c.get(owner, check + "&moneyKind=ADVANCE&partyId=" + st)), "$.noSource")).isFalse();
        contract();
        assertThat(JsonPath.<Boolean>read(ok(c.get(owner, check + "&partyId=" + st)), "$.noSource")).isFalse();
        String supplier = ok(c.get(owner, check + "&partyId=" + c.supplier));
        assertThat(warnings(supplier)).filteredOn(t -> t.contains("sans facture") || t.startsWith("Aucun document")).hasSize(1);

        UUID draft = send(false, "Salaire ou journée");
        assertThat(c.text("select no_invoice_reason from cash_movement where id = ?", draft)).isEqualTo("Salaire ou journée");
        UUID sent = send(true, null);
        assertThat(JsonPath.<List<String>>read(ok(c.get(owner, API + sent + "/deliveries")), "$.warnings")).contains("Aucun document lié, et aucune raison écrite.");
        assertThat(JsonPath.<Boolean>read(ok(c.get(owner, API + sent + "/source")), "$.canFix")).isFalse();              // still a draft: its form says it
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private UUID send(boolean send, String reason) {
        return UUID.fromString(JsonPath.read(ok(c.post(owner, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":" + send + ",\"amount\":50,\"date\":\"" + today
                + "\",\"fromPotId\":\"" + c.bank + "\",\"projectId\":\"" + c.site + "\",\"label\":\"Divers\",\"paymentMode\":\"CHEQUE\",\"paymentRef\":\"0001\",\"noInvoiceReason\":"
                + (reason == null ? "null" : "\"" + reason + "\"") + "}")), "$.id"));
    }

    private UUID pay(String amount, UUID party, String reason) {
        return c.id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, party_id, money_kind, label, status, no_invoice_reason, created_by)
                values (?, 'OUT', ?::numeric, ?::date, ?, ?, ?, 'REAL', 'Paiement', 'POSTED', ?, ?) returning id
                """, c.org, amount, today.toString(), c.bank, c.site, party, reason, c.gerant);
    }

    private void invoiced(UUID payment, String amount) {
        UUID f = c.id("""
                insert into facture (org_id, project_id, supplier_party_id, reference, invoice_date, due_date, amount_ht, amount_ttc, status, created_by)
                values (?, ?, ?, 'FA-1', current_date, current_date, 4000, 4000, 'VALIDATED', ?) returning id
                """, c.org, c.site, c.supplier, c.gerant);
        jdbc.update("insert into payment_allocation (org_id, movement_id, facture_id, amount, created_by) values (?, ?, ?, ?::numeric, ?)", c.org, payment, f, amount, c.gerant);
    }

    private void contract() {
        jdbc.update("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, 'CT-1', 'Pose', ?, ?, ?)", c.org, c.site, st, c.gerant);
    }

    private java.net.http.HttpResponse<String> reason(String session, UUID id, String words) {
        return c.put(session, API + id + "/source/reason", "{\"reason\":\"" + words + "\"}");
    }

    private String source(UUID id) { return JsonPath.read(ok(c.get(owner, API + id + "/source")), "$.source"); }

    private String board() { return ok(c.get(owner, BOARD)); }

    private static List<String> warnings(String preview) { return JsonPath.read(preview, "$.lines[?(@.level=='WARN')].text"); }

    private static BigDecimal num(String body, String path) { return new BigDecimal(JsonPath.read(body, path).toString()); }
}
