package tn.hydra.subcontract;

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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static tn.hydra.support.TestCompany.ok;

/** T55 (docs/modules/subcontract/situation-de-depart.md, SD1 to SD12): a subcontract and a client market already running before HYDRA. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class StartingPositionTest {

    private static final String SUB = "/api/subcontracts", MARKET = "/api/markets";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final LocalDate today = LocalDate.now(SubcontractAccess.TUNIS);
    private final LocalDate day = today.minusDays(20);

    private TestCompany c;
    private String owner;
    private UUID st;
    private UUID client;

    @BeforeEach
    void company() {
        c = new TestCompany(jdbc, encoder, port);
        owner = c.signIn(c.gerant);
        st = c.id("insert into party (org_id, type, name) values (?, 'SUB', 'ST-1') returning id", c.org);
        client = c.id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", c.org);
    }

    /** §5, first example: 8 300 left at the day, 10 900 after one attachement and one payment; every page says the same. */
    @Test
    void theSubcontractorOfTheSpec_toTheMillime() {
        String id = contract();
        List<String> lines = JsonPath.read(page(SUB, id), "$.lines[*].id");
        assertThat(JsonPath.<Boolean>read(page(SUB, id), "$.canOpen")).isTrue();
        String before = ok(c.post(owner, SUB + "/" + id + "/opening/preview", sub(lines, "2000", "1500", "20000", null, null)));
        assertThat(num(before, "$.account.left")).isEqualByComparingTo("8300");
        assertThat(JsonPath.<List<String>>read(before, "$.errors")).isEmpty();
        done(c.put(owner, SUB + "/" + id + "/opening", sub(lines, "2000", "1500", "20000", null, null)));

        String d = page(SUB, id);
        assertThat(num(d, "$.account.worksTtc")).isEqualByComparingTo("34000");
        assertThat(num(d, "$.account.retention")).isEqualByComparingTo("1700");
        assertThat(num(d, "$.account.supplied")).isEqualByComparingTo("3000");
        assertThat(num(d, "$.account.paidForHim")).isEqualByComparingTo("1000");
        assertThat(num(d, "$.account.due")).isEqualByComparingTo("28300");
        assertThat(num(d, "$.account.left")).isEqualByComparingTo("8300");
        assertThat(JsonPath.<String>read(d, "$.bon.label")).startsWith("Situation n°4");
        assertThat(JsonPath.<Boolean>read(d, "$.canOpen")).isFalse();
        assertThat(JsonPath.<List<String>>read(d, "$.sentence").get(1)).startsWith("Situation de départ au ");

        // The paper count goes on: n°5; a payment of after the day is counted on top.
        String att = JsonPath.read(ok(c.post(owner, SUB + "/" + id + "/attachments", att(lines, today, "1000", "0"))), "$.id");
        ok(c.post(owner, SUB + "/attachments/" + att + "/validate?version=0", ""));
        move("OUT", st, "5000", today);
        d = page(SUB, id);
        assertThat(JsonPath.<List<Integer>>read(d, "$.attachments[*].number")).containsExactly(4, 5);
        assertThat(num(d, "$.account.due")).isEqualByComparingTo("35900");
        assertThat(num(d, "$.account.paid")).isEqualByComparingTo("25000");
        assertThat(num(d, "$.account.left")).isEqualByComparingTo("10900");
        assertThat(num(ok(c.get(owner, SUB)), "$.rows[0].left")).isEqualByComparingTo("10900");
        assertThat(c.get(owner, SUB + "/" + id + "/statement.pdf").statusCode()).isEqualTo(200);
        // « Deux preuves »: the proofs of each side add up to the side.
        String check = ok(c.get(owner, "/api/checks/ST_PAID/line?key=" + id));
        assertThat(sum(check, "$.proofsB[*].amount")).isEqualByComparingTo("25000");
        assertThat(sum(check, "$.proofsA[*].amount")).isEqualByComparingTo("45900");                                    // due 35 900 + advance cap 10 000
        assertThat(jdbc.queryForObject("select count(*) from cash_movement where org_id = ? and movement_type = 'OUT'", Integer.class, c.org)).isEqualTo(1);   // SD12
    }

    /** SD3 to SD5: what HYDRA already has is inside, the total cannot be below it; what is typed later with an older date is counted and said. */
    @Test
    void oneDayCutsTheMoneyInTwo() {
        String id = contract();
        List<String> lines = JsonPath.read(page(SUB, id), "$.lines[*].id");
        UUID first = move("OUT", st, "15000", day.minusDays(3));
        move("OUT", st, "2000", day.plusDays(1));
        UUID mine = given("4", day.minusDays(1));
        String p = ok(c.post(owner, SUB + "/" + id + "/opening/preview", sub(lines, "2000", "1500", "14000", null, null)));
        assertThat(JsonPath.<Integer>read(p, "$.knownCount")).isEqualTo(1);
        assertThat(JsonPath.<List<String>>read(p, "$.errors")).hasSize(1).first().asString().contains("HYDRA connaît déjà 1 paiement");
        assertThat(c.put(owner, SUB + "/" + id + "/opening", sub(lines, "2000", "1500", "14000", null, null)).statusCode()).isEqualTo(400);
        assertThat(JsonPath.<Integer>read(page(SUB, id), "$.account.handed")).isEqualTo(1);
        done(c.put(owner, SUB + "/" + id + "/opening", sub(lines, "2000", "1500", "20000", null, null)));
        String d = page(SUB, id);
        assertThat(num(d, "$.account.paid")).isEqualByComparingTo("22000");                                             // 20 000 with the 15 000 inside, + 2 000
        assertThat(JsonPath.<List<String>>read(d, "$.payments[*].state")).containsExactlyInAnyOrder("OPENING", "COVERED", "PAID");
        assertThat(JsonPath.<Integer>read(d, "$.account.handed")).isZero();                                             // the sand given before is inside
        assertThat(c.post(owner, SUB + "/" + id + "/charges", "{\"source\":\"STOCK\",\"refId\":\"" + mine + "\",\"unitPrice\":300}").statusCode()).isEqualTo(409);
        assertThat(JsonPath.<List<String>>read(d, "$.openingNotices")).isEmpty();
        assertThat(num(ok(c.get(owner, SUB)), "$.rows[0].left")).isEqualByComparingTo(num(d, "$.account.left"));

        move("OUT", st, "500", day.minusDays(2));                                                                      // an old bon found later
        d = page(SUB, id);
        assertThat(num(d, "$.account.paid")).isEqualByComparingTo("22500");
        assertThat(JsonPath.<List<String>>read(d, "$.openingNotices")).hasSize(1).first().asString().contains("1 paiement daté");
        jdbc.update("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, to_pot_id, project_id, party_id, money_kind, label, status, reverses_id, created_by)
                values (?, 'IN', 15000, current_date, ?, ?, ?, 'REAL', 'Contre-passation', 'POSTED', ?, ?)
                """, c.org, c.bank, c.site, st, first, c.gerant);
        assertThat(JsonPath.<List<String>>read(page(SUB, id), "$.openingNotices")).hasSize(2);
    }

    /** SD1, SD6: free until the next attachement, then only the amounts, with a reason; the database holds it too. */
    @Test
    void correctedFreely_thenOnlyTheAmountsWithAReason() {
        String id = contract();
        List<String> lines = JsonPath.read(page(SUB, id), "$.lines[*].id");
        String first = sub(lines, "2000", "1500", "20000", null, null);
        done(c.put(owner, SUB + "/" + id + "/opening", first));
        assertThat(c.put(owner, SUB + "/" + id + "/opening", first).statusCode()).isEqualTo(409);                       // sent twice: one position
        done(c.put(owner, SUB + "/" + id + "/opening", sub(lines, "2100", "1500", "20000", null, version(SUB, id))));
        assertThat(num(page(SUB, id), "$.lines[0].done")).isEqualByComparingTo("2100");
        done(c.delete(owner, SUB + "/" + id + "/opening?version=" + version(SUB, id)));
        assertThat(num(page(SUB, id), "$.account.left")).isEqualByComparingTo("0");
        assertThat(JsonPath.<Boolean>read(page(SUB, id), "$.canOpen")).isTrue();
        done(c.put(owner, SUB + "/" + id + "/opening", first));

        String att = JsonPath.read(ok(c.post(owner, SUB + "/" + id + "/attachments", att(lines, today, "10", "0"))), "$.id");
        ok(c.post(owner, SUB + "/attachments/" + att + "/validate?version=0", ""));
        int v = version(SUB, id);
        assertThat(c.put(owner, SUB + "/" + id + "/opening", sub(lines, "2200", "1500", "20000", "Erreur de saisie", v)).body()).contains("SUB_OPENING_USED");
        assertThat(c.put(owner, SUB + "/" + id + "/opening", sub(lines, "2000", "1500", "21000", null, v)).body()).contains("SUB_OPENING_REASON");
        assertThat(c.delete(owner, SUB + "/" + id + "/opening?version=" + v).body()).contains("SUB_OPENING_USED");
        done(c.put(owner, SUB + "/" + id + "/opening", sub(lines, "2000", "1500", "21000", "Un bon retrouvé", v)));
        assertThat(num(page(SUB, id), "$.account.paid")).isEqualByComparingTo("21000");
        String row = JsonPath.read(page(SUB, id), "$.opening.id");
        assertThatThrownBy(() -> jdbc.update("update sub_attachment set period_end = period_end - 1 where id = ?::uuid", row)).hasMessageContaining("SUB_ATTACHMENT_LOCKED");
        assertThatThrownBy(() -> jdbc.update("update sub_attachment_line set quantity = 1 where attachment_id = ?::uuid", row)).hasMessageContaining("SUB_ATTACHMENT_LOCKED");
        assertThatThrownBy(() -> jdbc.update("update sub_attachment set status = 'DRAFT', validated_by = null, validated_at = null, archived_at = now() where id = ?::uuid", row))
                .hasMessageContaining("SUB_OPENING_USED");
    }

    /** SD1, SD7: not after an attachement, not in the future, not with a deduction that would count twice. */
    @Test
    void refusedWhenItWouldBeFalse() {
        String id = contract();
        List<String> lines = JsonPath.read(page(SUB, id), "$.lines[*].id");
        UUID mine = given("4", day.minusDays(1));
        String link = JsonPath.read(ok(c.post(owner, SUB + "/" + id + "/charges", "{\"source\":\"STOCK\",\"refId\":\"" + mine + "\",\"unitPrice\":300}")), "$.id");
        assertThat(c.put(owner, SUB + "/" + id + "/opening", sub(lines, "1", "0", "0", null, null)).body()).contains("SUB_OPENING_INVALID").contains("deux fois");
        done(c.delete(owner, SUB + "/charges/" + link + "?version=0"));
        assertThat(c.put(owner, SUB + "/" + id + "/opening", sub(lines, "1", "0", "0", null, null).replace(day.toString(), today.plusDays(1).toString())).body()).contains("futur");
        ok(c.post(owner, SUB + "/" + id + "/attachments", att(lines, today, "10", "0")));
        assertThat(JsonPath.<Boolean>read(page(SUB, id), "$.canOpen")).isFalse();
        assertThat(c.put(owner, SUB + "/" + id + "/opening", sub(lines, "1", "0", "0", null, null)).body()).contains("SUB_OPENING_TOO_LATE");
    }

    /** §5, second example: 1 650,850 left at the day, then the décompte n°4 gives exactly the n°2 of the market spec (MK2). */
    @Test
    void theMarketOfTheSpec_toTheMillime() {
        String id = market();
        List<String> keys = JsonPath.read(page(MARKET, id), "$.lines[*].key");
        String p = ok(c.post(owner, MARKET + "/" + id + "/opening/preview", mkt(keys, "400", "2", null, "9000", null, null)));
        assertThat(num(p, "$.proposed.net")).isEqualByComparingTo("8150.850");
        assertThat(num(p, "$.account.left")).isEqualByComparingTo("1650.850");
        move("IN", client, "9000", day);
        assertThat(c.put(owner, MARKET + "/" + id + "/opening", mkt(keys, "400", "2", null, "8000", null, null)).body()).contains("1 encaissement");
        done(c.put(owner, MARKET + "/" + id + "/opening", mkt(keys, "400", "2", null, "9000", null, null)));
        String d = page(MARKET, id);
        assertThat(num(d, "$.account.received")).isEqualByComparingTo("9000");
        assertThat(num(d, "$.account.left")).isEqualByComparingTo("1650.850");
        String start = JsonPath.read(d, "$.decomptes[0].id");
        assertThat(c.get(owner, MARKET + "/decomptes/" + start + "/excel").statusCode()).isEqualTo(404);                  // SD11

        String next = JsonPath.read(ok(c.post(owner, MARKET + "/" + id + "/decomptes", dec(keys, today, "600", "8"))), "$.id");
        ok(c.post(owner, MARKET + "/decomptes/" + next + "/issue", "{\"version\":0}"));
        d = page(MARKET, id);
        assertThat(JsonPath.<List<Integer>>read(d, "$.decomptes[*].number")).containsExactly(3, 4);
        assertThat(num(d, "$.decomptes[1].figures.net")).isEqualByComparingTo("14490.400");
        assertThat(num(d, "$.account.left")).isEqualByComparingTo("16141.250");

        // SD6: after it, only the money received, with a reason.
        int v = version(MARKET, id);
        assertThat(c.put(owner, MARKET + "/" + id + "/opening", mkt(keys, "401", "2", null, "9000", "Erreur de saisie", v)).body()).contains("MKT_OPENING_USED");
        assertThat(c.put(owner, MARKET + "/" + id + "/opening", mkt(keys, "400", "2", "1000", "9000", "Erreur de saisie", v)).body()).contains("MKT_OPENING_USED");
        assertThat(c.put(owner, MARKET + "/" + id + "/opening", mkt(keys, "400", "2", null, "9500", null, v)).body()).contains("MKT_OPENING_REASON");
        done(c.put(owner, MARKET + "/" + id + "/opening", mkt(keys, "400", "2", null, "9500", "Un virement oublié", v)));
        assertThat(num(page(MARKET, id), "$.account.left")).isEqualByComparingTo("15641.250");
        assertThatThrownBy(() -> jdbc.update("update mkt_decompte set net = 1 where id = ?::uuid", start)).hasMessageContaining("MKT_DECOMPTE_LOCKED");
    }

    /** SD6, SD8: the amounts of the last paper win over the rates; taken back, the rates of the market are free again. */
    @Test
    void theLastPaperWins_andCanBeTakenBack() {
        String id = market();
        List<String> keys = JsonPath.read(page(MARKET, id), "$.lines[*].key");
        done(c.put(owner, MARKET + "/" + id + "/opening", mkt(keys, "400", "2", "1000", "9000", null, null)));                    // guarantee 1 000, not 1 071
        assertThat(num(page(MARKET, id), "$.decomptes[0].figures.net")).isEqualByComparingTo("8221.850");
        assertThat(num(page(MARKET, id), "$.account.retentionKept")).isEqualByComparingTo("1000");
        assertThatThrownBy(() -> jdbc.update("update mkt_market set vat_rate = 7 where id = ?::uuid", id)).hasMessageContaining("MKT_MARKET_LOCKED");
        done(c.delete(owner, MARKET + "/" + id + "/opening?version=" + version(MARKET, id)));
        assertThat(JsonPath.<List<Object>>read(page(MARKET, id), "$.decomptes")).isEmpty();
        assertThat(jdbc.update("update mkt_market set vat_rate = 7 where id = ?::uuid", id)).isEqualTo(1);
        assertThat(c.put(owner, MARKET + "/" + id + "/opening", mkt(keys, "1", "0", null, "0", null, null).replace("\"advanceRepaid\":null", "\"advanceRepaid\":2600")).body())
                .contains("dépasse l'avance");
    }

    /** SD9, SD10: the margin and the site check begin after the day. */
    @Test
    void theMarginAndTheSite_beginAfterTheDay() {
        String id = market();
        List<String> keys = JsonPath.read(page(MARKET, id), "$.lines[*].key");
        done(c.put(owner, MARKET + "/" + id + "/opening", mkt(keys, "400", "2", null, "9000", null, null)));
        String board = "/api/cash/insight/dashboard/projects/" + c.site;
        assertThat(JsonPath.<Object>read(ok(c.get(owner, board)), "$.account.margin")).isNull();                         // nothing billed in HYDRA yet
        cost("700", day.minusDays(1));
        cost("300", today);
        String next = JsonPath.read(ok(c.post(owner, MARKET + "/" + id + "/decomptes", dec(keys, today, "100", "0"))), "$.id");
        ok(c.post(owner, MARKET + "/decomptes/" + next + "/issue", "{\"version\":0}"));
        String b = ok(c.get(owner, board));
        assertThat(num(b, "$.account.position.worksHt")).isEqualByComparingTo("11000");
        assertThat(num(b, "$.account.margin.amount")).isEqualByComparingTo("1700");                                        // 100 × 20 − 300, not 11 000 − 1 000
        assertThat(JsonPath.<String>read(b, "$.account.margin.since")).isEqualTo(day.plusDays(1).toString());
        assertThat(JsonPath.<List<String>>read(b, "$.sentence")).anyMatch(s -> s.startsWith("Marge du "));

        laid("Pose PEHD DN110", "100", today);
        laid("Pose PEHD DN110", "50", day.minusDays(2));                                                                  // before the day: already in the 400
        String page = page(MARKET, id);
        assertThat(num(page, "$.site['" + keys.get(0) + "']")).isEqualByComparingTo("500");
        assertThat(JsonPath.<List<Object>>read(page, "$.checks")).isEmpty();
    }

    /** §2: who validates types it; the conducteur does not; another company sees nothing. */
    @Test
    void rights() {
        String contract = contract(), market = market();
        List<String> lines = JsonPath.read(page(SUB, contract), "$.lines[*].id"), keys = JsonPath.read(page(MARKET, market), "$.lines[*].key");
        String conducteur = c.signIn(c.member("CONDUCTEUR")), lead = c.signIn(c.member("CHEF_PROJET"));
        String s = sub(lines, "10", "0", "0", null, null), m = mkt(keys, "10", "0", null, "0", null, null);
        for (String who : List.of(conducteur, c.signIn(c.member("FINANCE")))) {
            assertThat(c.put(who, SUB + "/" + contract + "/opening", s).statusCode()).isEqualTo(403);
            assertThat(c.post(who, SUB + "/" + contract + "/opening/preview", s).statusCode()).isEqualTo(403);
            assertThat(c.delete(who, SUB + "/" + contract + "/opening?version=0").statusCode()).isEqualTo(403);
            assertThat(c.put(who, MARKET + "/" + market + "/opening", m).statusCode()).isEqualTo(403);
            assertThat(c.post(who, MARKET + "/" + market + "/opening/preview", m).statusCode()).isEqualTo(403);
            assertThat(c.delete(who, MARKET + "/" + market + "/opening?version=0").statusCode()).isEqualTo(403);
            assertThat(JsonPath.<Boolean>read(ok(c.get(who, SUB + "/" + contract)), "$.canOpen")).isFalse();
        }
        TestCompany other = new TestCompany(jdbc, encoder, port);
        String stranger = other.signIn(other.gerant);
        assertThat(other.put(stranger, SUB + "/" + contract + "/opening", s).statusCode()).isEqualTo(404);
        assertThat(other.put(stranger, MARKET + "/" + market + "/opening", m).statusCode()).isEqualTo(404);
        done(c.put(lead, SUB + "/" + contract + "/opening", s));
        done(c.put(lead, MARKET + "/" + market + "/opening", m));
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private String contract() {
        return JsonPath.read(ok(c.post(owner, SUB, """
                {"reference":"ST-C-1","title":"Pose du réseau","projectId":"%s","partyId":"%s","signedOn":null,"priceBasis":"TTC","vatRate":19,"retentionRate":5,
                 "advanceCapRate":10,"supplyRule":"ASK","note":null,"version":null,"lines":[
                 {"code":"1.1","designation":"Terrassement en tranchée","unit":"m³","quantity":5000,"unitPrice":8},
                 {"code":"2.1","designation":"Pose PEHD DN110","unit":"ml","quantity":5000,"unitPrice":12}]}""".formatted(c.site, st))), "$.id");
    }

    private String market() {
        UUID version = c.id("insert into bordereau_version (org_id, project_id, version_no, label, status, created_by) values (?, ?, 1, 'Initial', 'ACTIVE', ?) returning id", c.org, c.site, c.gerant);
        Object[][] rows = {{"1", "Pose PEHD DN110", "ML", "1000", "20", 1}, {"2", "Regard", "U", "10", "500", 2}};
        for (Object[] r : rows) {
            jdbc.update("""
                    insert into bordereau_line (org_id, version_id, section_path, article_no, designation, unit, quantity, unit_price, sort_order)
                    values (?, ?, array['A'], ?, ?, ?, ?::numeric, ?::numeric, ?)
                    """, c.org, version, r[0], r[1], r[2], r[3], r[4], r[5]);
        }
        return JsonPath.read(ok(c.post(owner, MARKET, """
                {"projectId":"%s","partyId":"%s","reference":"M-1","signedOn":null,"vatRate":19,"retentionRate":10,"retentionBase":"TTC","rsRate":1.5,
                 "vatWithholdingRate":25,"advanceAmount":2500,"advanceRecoveryRate":10,"note":null,"version":null}""".formatted(c.site, client))), "$.id");
    }

    /** n°4 at the day, 3 000 supplied and 1 000 paid for him. */
    private String sub(List<String> lines, String q1, String q2, String paid, String reason, Integer version) {
        return "{\"asOf\":\"" + day + "\",\"number\":4,\"lines\":[{\"contractLineId\":\"" + lines.get(0) + "\",\"quantity\":" + q1 + "},{\"contractLineId\":\"" + lines.get(1)
                + "\",\"quantity\":" + q2 + "}],\"paid\":" + paid + ",\"supplied\":3000,\"paidFor\":1000,\"note\":null,\"reason\":" + quote(reason) + ",\"version\":" + version + "}";
    }

    private static String att(List<String> lines, LocalDate end, String q1, String q2) {
        return "{\"periodEnd\":\"" + end + "\",\"note\":null,\"lines\":[{\"contractLineId\":\"" + lines.get(0) + "\",\"quantity\":" + q1 + "},{\"contractLineId\":\"" + lines.get(1)
                + "\",\"quantity\":" + q2 + "}],\"version\":null}";
    }

    /** n°3 at the day. */
    private String mkt(List<String> keys, String q1, String q2, String retention, String received, String reason, Integer version) {
        return "{\"asOf\":\"" + day + "\",\"number\":3,\"lines\":" + qty(keys, q1, q2) + ",\"retention\":" + retention
                + ",\"advanceRepaid\":null,\"rs\":null,\"vatWithheld\":null,\"received\":" + received + ",\"note\":null,\"reason\":" + quote(reason) + ",\"version\":" + version + "}";
    }

    private static String dec(List<String> keys, LocalDate end, String q1, String q2) {
        return "{\"periodEnd\":\"" + end + "\",\"clientRef\":null,\"note\":null,\"lines\":" + qty(keys, q1, q2) + ",\"version\":null}";
    }

    private static String qty(List<String> keys, String q1, String q2) {
        return "[{\"key\":\"" + keys.get(0) + "\",\"quantity\":" + q1 + "},{\"key\":\"" + keys.get(1) + "\",\"quantity\":" + q2 + "}]";
    }

    private static String quote(String s) { return s == null ? "null" : "\"" + s + "\""; }

    private UUID move(String type, UUID party, String amount, LocalDate on) {
        return c.id("insert into cash_movement (org_id, movement_type, amount, movement_date, " + ("OUT".equals(type) ? "from_pot_id" : "to_pot_id")
                + ", project_id, party_id, money_kind, label, status, created_by) values (?, ?, ?::numeric, ?, ?, ?, ?, 'REAL', 'Test', 'POSTED', ?) returning id",
                c.org, type, amount, on, c.bank, c.site, party, c.gerant);
    }

    /** Sand given to ST-1. */
    private UUID given(String qty, LocalDate on) {
        UUID depot = c.id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt PRJ-A', ?) returning id", c.org, c.site, c.gerant);
        UUID sand = c.id("insert into stock_item (org_id, name, uom, created_by) values (?, 'Sable', 'voyage', ?) returning id", c.org, c.gerant);
        return c.id("""
                insert into stock_move (org_id, move_type, qty, uom, move_date, from_location_id, item_id, project_id, party_id, created_by)
                values (?, 'OUT', ?::numeric, 'voyage', ?, ?, ?, ?, ?, ?) returning id
                """, c.org, qty, on, depot, sand, c.site, st, c.gerant);
    }

    /** A payment to a supplier without invoice: a cost of the chantier. */
    private void cost(String amount, LocalDate on) {
        jdbc.update("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, party_id, money_kind, nature, label, status, created_by)
                values (?, 'OUT', ?::numeric, ?, ?, ?, ?, 'REAL', 'MATERIEL', 'Test', 'POSTED', ?)
                """, c.org, amount, on, c.bank, c.site, c.supplier, c.gerant);
    }

    /** Works accepted on site that day. */
    private void laid(String designation, String done, LocalDate on) {
        jdbc.update("""
                insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, quantity, uom, status, decided_by, decided_at,
                                        done_quantity, done_uom, article_key, article_label)
                select gen_random_uuid(), ?, ?, 'WORK', 'web', ?, ?::date + interval '12 hours', ?::numeric, 'ML', 'ACCEPTED', ?, now(), ?::numeric, 'ML', a.article_key, a.article_label
                  from bordereau_article a where a.org_id = ? and a.project_id = ? and a.article_label like '%' || ?
                """, c.org, c.site, c.gerant, on, done, c.gerant, done, c.org, c.site, designation);
    }

    // ── answers ─────────────────────────────────────────────────────────────────────────────────────────────────

    private String page(String api, String id) { return ok(c.get(owner, api + "/" + id)); }

    private int version(String api, String id) { return JsonPath.read(page(api, id), "$.opening.version"); }

    private static BigDecimal num(String json, String path) { return new BigDecimal(JsonPath.read(json, path).toString()); }

    private static BigDecimal sum(String json, String path) {
        return JsonPath.<List<Object>>read(json, path).stream().map(x -> new BigDecimal(x.toString())).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static void done(java.net.http.HttpResponse<String> r) { assertThat(r.statusCode()).as(r.body()).isEqualTo(204); }
}
