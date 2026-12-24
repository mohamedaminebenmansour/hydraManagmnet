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

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;

/**
 * The mistakes a company makes when it keeps its money in Excel files, told again with invented names and amounts and played on
 * HYDRA: what it stops, what it only says, what it does not see. The list and the other tests: docs/core/EXCEL-PROBLEMS.md.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class ExcelProblemsTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private String gerant;
    private UUID box;
    private final LocalDate today = LocalDate.now();

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        gerant = co.signIn(co.gerant);
        box = co.id("insert into cash_pot (org_id, type, project_id, name, holder_id) values (?, 'PROJECT', ?, 'Caisse PRJ-A', ?) returning id", co.org, co.site, co.member("CHEF_CHANTIER"));
    }

    // ── HYDRA answers well ──────────────────────────────────────────────────────────────────────────────────────

    /** The same diesel written once on the box and once on the bank: said before the second payment leaves. */
    @Test
    void sameExpense_onTheBoxAndOnTheBank_isSaid() {
        fill(box, "2000");
        posted("OUT", "480", today, box, null, co.supplier, "Gasoil", "REAL");
        assertThat(texts(pay("480", co.supplier, co.bank))).anyMatch(t -> t.startsWith("Même bénéficiaire et même montant"));
        // The same money under another name is not seen: only the name and the amount are compared.
        assertThat(texts(pay("480", party("SUB", "ST-2"), co.bank))).noneMatch(t -> t.startsWith("Même bénéficiaire"));
    }

    /** The bank sends a transfer back: the payment is reversed, both bank lines are explained, nobody is counted as paid. */
    @Test
    void transferRefusedByTheBank_leavesNothingPaid() {
        UUID paid = posted("OUT", "5000", today.minusDays(4), co.bank, null, co.supplier, "Virement", "REAL");
        bankFile(l(4, "VIR EMIS", "5000,000", ""), l(2, "VIR REJETE", "", "5000,000"));
        ok(co.post(gerant, "/api/cash/movements/" + paid + "/reverse", "{\"reason\":\"Virement rejeté\"}"));
        UUID back = line("REJETE");
        String proposed = JsonPath.read(ok(co.get(gerant, "/api/bank/lines/" + back + "/proposals")), "$[0].movementId");
        ok(co.post(gerant, "/api/bank/lines/" + back + "/match", "{\"movementId\":\"" + proposed + "\"}"));
        assertThat(co.bankBalance()).isEqualByComparingTo("50000");
        assertThat(num(ok(co.get(gerant, "/api/parties/" + co.supplier + "/cash-summary")), "$.totalPaid")).isZero();
    }

    /** 803,400 at the bank = 800 taken + 3,400 of fee: found once both are written, never before. */
    @Test
    void cashMachineFee_isFoundOnlyWhenTheFeeIsWritten() {
        UUID cash = posted("TRANSFER", "800", today.minusDays(3), co.bank, box, null, "Retrait", "INTERNAL");
        bankFile(l(1, "RETRAIT AUTRE BANQUE", "803,400", ""));
        UUID line = line("RETRAIT");
        assertThat(entered(line)).isEmpty();
        UUID fee = posted("OUT", "3.400", today.minusDays(1), co.bank, null, null, "Frais", "REAL");
        assertThat(entered(line)).containsExactlyInAnyOrder(cash.toString(), fee.toString());
        ok(co.post(gerant, "/api/bank/lines/" + line + "/match-group", "{\"movementIds\":[\"" + cash + "\",\"" + fee + "\"]}"));
    }

    /** One transfer of the client for two sites = two receipts. */
    @Test
    void oneReceiptForTwoSites_isOneBankLine() {
        UUID client = party("OTHER", "Client A");
        UUID a = posted("IN", "6000", today.minusDays(2), null, co.bank, client, "PRJ-A", "REAL");
        UUID b = posted("IN", "3000", today.minusDays(2), null, co.bank, client, "PRJ-B", "REAL");
        bankFile(l(2, "VIR RECU CLIENT", "", "9000,000"));
        assertThat(entered(line("RECU"))).containsExactlyInAnyOrder(a.toString(), b.toString());
    }

    /** Money sent to a box waits for its holder; an office box nobody holds receives at once. */
    @Test
    void moneySentToABox_waitsForItsHolder() {
        UUID office = co.id("insert into cash_pot (org_id, type, name) values (?, 'COMPANY', 'Caisse bureau') returning id", co.org);
        assertThat(state(send("TRANSFER", "2000", today, co.bank, box, null, ""))).isEqualTo("IN_TRANSIT");
        assertThat(state(send("TRANSFER", "2000", today, co.bank, office, null, ""))).isEqualTo("DONE");
    }

    /** « ETS » and « Etablissement » are the same name. */
    @Test
    void sameThirdParty_writtenTwoWays_isSeen() {
        party("SUB", "Etablissement Exemple Travaux");
        assertThat(co.post(gerant, "/api/parties", "{\"type\":\"SUB\",\"name\":\"ETS Exemple Travaux\"}").body()).contains("PARTY_DUPLICATE");
    }

    /** What the owner takes for himself is no cost of the site, and no expense of the month. */
    @Test
    void personalExpense_isNotACostOfTheSite() {
        posted("OUT", "600", today, co.bank, null, null, "Personnel", "ASSOCIATE");
        assertThat(num(ok(co.get(gerant, "/api/costs/summary?projectId=" + co.site)), "$.total.cost")).isZero();
        String board = ok(co.get(gerant, "/api/cash/insight/dashboard"));
        assertThat(num(board, "$.month.out")).isZero();
        assertThat(num(board, "$.money.available")).isEqualByComparingTo("49400");
    }

    /** Was gap 1 (T133): a cheque already written, seen late, on another account or with another amount, is not written a second time in silence. */
    @Test
    void theBankLineOfAWrittenPayment_isSaid_beforeASecondOne() {
        UUID other = co.id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-2', 'Banque Y') returning id", co.org);
        fill(other, "9000");
        UUID late = posted("OUT", "2700", today.minusDays(80), co.bank, null, co.supplier, "Matériel", "REAL");
        UUID elsewhere = posted("OUT", "3100", today.minusDays(3), other, null, co.supplier, "Matériel", "REAL");
        UUID wrong = cheque("3000", 3, "453");
        bankFile(l(90, "FRAIS", "1,000", ""), l(2, "CHEQUE 0000454", "2700,000", ""), l(2, "CHEQUE 0000452", "3100,000", ""), l(2, "Chèque 0000453", "3326,250", ""));
        assertThat(create(line("0000454"), false).body()).contains("MAYBE_ENTERED", "Ce montant est déjà saisi", "Rapprochez la ligne");
        assertThat(create(line("0000452"), false).body()).contains("MAYBE_ENTERED", "BQ-2", "corrigez cette opération");
        assertThat(create(line("0000453"), false).body()).contains("MAYBE_ENTERED", "Ce chèque est déjà saisi", "000,000 TND");
        assertThat(twins(line("0000454"), "movementId")).containsExactly(late.toString());
        assertThat(twins(line("0000452"), "movementId")).containsExactly(elsewhere.toString());
        assertThat(twins(line("0000453"), "movementId")).containsExactly(wrong.toString());
        assertThat(outs()).isEqualTo(3);                                                    // nothing written twice

        // The late one is linked as it is; the bank has then shown it, so it is proposed no more.
        ok(co.post(gerant, "/api/bank/lines/" + line("0000454") + "/match", "{\"movementId\":\"" + late + "\"}"));
        // It is other money: the person says it, HYDRA writes it and keeps the trace.
        ok(create(line("0000452"), true));
        assertThat(outs()).isEqualTo(4);
        assertThat(co.text("select details::text from event_log where org_id = ? and action = 'BANK_LINE_NOT_ENTERED_CONFIRMED'", co.org)).contains(elsewhere.toString());
    }

    /** What must stay quiet: a real new line, a payment the bank has shown, a number that is not a cheque, another company. */
    @Test
    void aNewLineOfTheBank_isCreatedWithoutAQuestion() {
        posted("OUT", "250", today.minusDays(5), co.bank, null, co.supplier, "Loyer", "REAL");
        cheque("900", 3, "2026");
        posted("OUT", "77", today.minusDays(500), co.bank, null, co.supplier, "Ancien", "REAL");
        bankFile(l(5, "LOYER A", "250,000", ""), l(4, "LOYER B", "250,000", ""), l(2, "VIREMENT 2026", "12,000", ""), l(2, "FRAIS", "77,000", ""));
        // The import cannot choose between two equal rents: one is linked by hand, the other is then really new.
        String paid = entered(line("LOYER A")).get(0);
        ok(co.post(gerant, "/api/bank/lines/" + line("LOYER A") + "/match", "{\"movementId\":\"" + paid + "\"}"));
        for (String label : List.of("LOYER B", "VIREMENT 2026", "FRAIS")) ok(create(line(label), false));

        TestCompany stranger = new TestCompany(jdbc, encoder, port);
        assertThat(JsonPath.<List<Object>>read(ok(stranger.get(stranger.signIn(stranger.gerant), "/api/bank/lines/" + line("FRAIS") + "/twins")), "$")).isEmpty();
        assertThat(co.get(co.signIn(co.member("CONDUCTEUR")), "/api/bank/lines/" + line("FRAIS") + "/twins").statusCode()).isEqualTo(403);
    }

    // ── Gaps: what HYDRA does today. A test that turns red here says that its gap was closed: change it then. ───

    /** GAP 2: three withdrawals written as one entry: no line can be linked to it. */
    @Test
    void gap_severalBankLinesForOneEntry_cannotBeLinked() {
        UUID all = posted("TRANSFER", "1200", today.minusDays(3), co.bank, box, null, "Retraits carte", "INTERNAL");
        bankFile(l(3, "RETRAIT A", "400,000", ""), l(3, "RETRAIT B", "400,000", ""), l(2, "RETRAIT C", "400,000", ""));
        assertThat(entered(line("RETRAIT A"))).isEmpty();
        assertThat(co.post(gerant, "/api/bank/lines/" + line("RETRAIT A") + "/match", "{\"movementId\":\"" + all + "\"}").body()).contains("AMOUNT_DIFFERENT");
    }

    /** GAP 3: a receipt with a wrong year is only said; it is in today's balance. */
    @Test
    void gap_aReceiptOfAnotherYear_countsToday() {
        LocalDate wrong = today.plusYears(3);
        assertThat(texts("kind=IN&amount=900&toPotId=" + co.bank + "&date=" + wrong)).anyMatch(t -> t.contains("vérifiez l'année"));
        assertThat(state(send("IN", "900", wrong, null, co.bank, null, ""))).isEqualTo("DONE");
        assertThat(co.bankBalance()).isEqualByComparingTo("50900");
        // Seven months back is not said at all: the day and the month exchanged look normal.
        assertThat(texts("kind=IN&amount=900&toPotId=" + co.bank + "&date=" + today.minusMonths(7))).noneMatch(t -> t.contains("vérifiez"));
    }

    /** GAP 4: cash enters a box from nowhere: no giver, no paper, no warning. */
    @Test
    void gap_cashFromNowhere_entersABox() {
        assertThat(JsonPath.<List<String>>read(check("kind=IN&amount=7000&toPotId=" + box), "$.lines[?(@.level!='INFO')].text")).isEmpty();
        assertThat(state(send("IN", "7000", today, null, box, null, ""))).isEqualTo("DONE");
    }

    /** GAP 5: a loan of 6 000 given back for 5 000: both sides are written, nobody says that 1 000 is left. */
    @Test
    void gap_aLoan_hasNoBalance() {
        UUID friend = party("OTHER", "MO-B");
        posted("OUT", "6000", today.minusDays(9), co.bank, null, friend, "Prêt", "LOAN");
        assertThat(state(send("IN", "5000", today, null, box, friend, ",\"moneyKind\":\"LOAN\""))).isEqualTo("DONE");
        String his = ok(co.get(gerant, "/api/parties/" + friend + "/cash-summary"));
        assertThat(num(his, "$.totalPaid")).isEqualByComparingTo("6000");
        assertThat(num(his, "$.received")).isEqualByComparingTo("5000");
        assertThat(texts(pay("4000", friend, co.bank) + "&moneyKind=LOAN")).noneMatch(t -> t.toLowerCase().contains("prêt"));
    }

    /** GAP 6: the holder adds his own money: the box refuses, rightly, but nothing tells where to write it. */
    @Test
    void gap_paidFromHisOwnPocket_isOnlyRefused() {
        fill(box, "100");
        String said = check(pay("300", co.supplier, box).replace("CHEQUE", "CASH"));
        assertThat(JsonPath.<Boolean>read(said, "$.canSend")).isFalse();
        assertThat(JsonPath.<List<String>>read(said, "$.lines[?(@.level=='BLOCK')].text")).singleElement().asString().startsWith("Solde insuffisant").doesNotContain("poche");
    }

    /** GAP 7: no screen closes an account, and the server still writes on one that is not active. */
    @Test
    void gap_aClosedAccount_stillReceivesMoney() {
        UUID old = co.id("insert into cash_pot (org_id, type, name, bank_name, active) values (?, 'BANK', 'BQ-OLD', 'Banque Z', false) returning id", co.org);
        assertThat(state(send("IN", "300", today, null, old, null, ""))).isEqualTo("DONE");
    }

    private HttpResponse<String> create(UUID line, boolean otherMoney) {
        return co.post(gerant, "/api/bank/lines/" + line + "/create-movement", "{\"partyId\":\"" + co.supplier + "\",\"notEntered\":" + otherMoney + "}");
    }

    private List<String> twins(UUID line, String field) { return JsonPath.read(ok(co.get(gerant, "/api/bank/lines/" + line + "/twins")), "$[*]." + field); }

    private int outs() { return jdbc.queryForObject("select count(*) from cash_movement where org_id = ? and movement_type = 'OUT'", Integer.class, co.org); }

    private UUID cheque(String amount, int ago, String number) {
        return co.id("""
                insert into cash_movement (org_id, movement_type, money_kind, amount, currency, movement_date, from_pot_id, project_id, party_id, label, payment_mode, payment_ref, status, created_by)
                values (?, 'OUT', 'REAL', ?::numeric, 'TND', ?, ?, ?, ?, 'Matériel', 'CHEQUE', ?, 'POSTED', ?) returning id
                """, co.org, amount, today.minusDays(ago), co.bank, co.site, co.supplier, number, co.gerant);
    }

    // ── helpers ─────────────────────────────────────────────────────────────────────────────────────────────────

    private String pay(String amount, UUID party, UUID from) {
        return "kind=OUT&amount=" + amount + "&paymentMode=CHEQUE&paymentRef=77&partyId=" + party + "&projectId=" + co.site + "&fromPotId=" + from;
    }

    private String check(String question) { return ok(co.get(gerant, "/api/cash/operations/check?" + question)); }

    private List<String> texts(String question) { return JsonPath.read(check(question), "$.lines[*].text"); }

    private List<String> entered(UUID line) { return JsonPath.read(ok(co.get(gerant, "/api/bank/lines/" + line + "/already-entered")), "$[*].movementId"); }

    private static String state(HttpResponse<String> r) { return JsonPath.read(ok(r), "$.state"); }

    private static BigDecimal num(String body, String path) { return new BigDecimal(JsonPath.read(body, path).toString()); }

    private HttpResponse<String> send(String kind, String amount, LocalDate day, UUID from, UUID to, UUID party, String more) {
        return co.post(gerant, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"" + kind + "\",\"send\":true,\"amount\":" + amount + ",\"label\":\"Essai\",\"date\":\"" + day + "\""
                + (from == null ? "" : ",\"fromPotId\":\"" + from + "\"") + (to == null ? "" : ",\"toPotId\":\"" + to + "\"") + (party == null ? "" : ",\"partyId\":\"" + party + "\"") + more + "}");
    }

    private UUID party(String type, String name) { return co.id("insert into party (org_id, type, name) values (?, ?, ?) returning id", co.org, type, name); }

    private void fill(UUID pot, String amount) { posted("IN", amount, today.minusDays(20), null, pot, null, "Départ", "REAL"); }

    private UUID posted(String type, String amount, LocalDate day, UUID from, UUID to, UUID party, String label, String kind) {
        return co.id("""
                insert into cash_movement (org_id, movement_type, money_kind, amount, currency, movement_date, from_pot_id, to_pot_id, project_id, party_id, label, status, created_by)
                values (?, ?, ?, ?::numeric, 'TND', ?, ?, ?, ?, ?, ?, 'POSTED', ?) returning id
                """, co.org, type, kind, amount, day, from, to, "OUT".equals(type) ? co.site : null, party, label, co.gerant);
    }

    private String[] l(int ago, String label, String debit, String credit) { return new String[] {today.minusDays(ago).format(DateTimeFormatter.ofPattern("dd/MM/yyyy")), label, debit, credit}; }

    private void bankFile(String[]... lines) {
        StringBuilder b = new StringBuilder("Date;Libellé;Débit;Crédit;Solde\n");
        BigDecimal s = new BigDecimal("50000");
        for (String[] l : lines) {
            if (!l[2].isEmpty()) s = s.subtract(new BigDecimal(l[2].replace(',', '.')));
            if (!l[3].isEmpty()) s = s.add(new BigDecimal(l[3].replace(',', '.')));
            b.append(String.join(";", l)).append(';').append(s.setScale(3).toString().replace('.', ',')).append('\n');
        }
        ok(co.postBytes(gerant, "/api/bank/accounts/" + co.bank + "/import", b.toString().getBytes(StandardCharsets.UTF_8), "releve.csv"));
    }

    private UUID line(String like) { return co.id("select id from bank_line where org_id = ? and label like ? limit 1", co.org, "%" + like + "%"); }
}
