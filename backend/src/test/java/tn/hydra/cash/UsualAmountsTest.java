package tn.hydra.cash;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T338 (docs/modules/cash/dinars-ou-millimes.md, MI1 to MI5). Invented data only. */
class UsualAmountsTest extends WebCompany {

    private UUID chef, box;
    private String phoneless;

    @BeforeEach
    void theBoxOfTheChantier() {
        phoneless = member("CHEF_CHANTIER", site);
        chef = jdbc.queryForObject("select u.id from app_user u join project_member m on m.user_id = u.id where m.project_id = ? and u.id <> ?", UUID.class, site, gerantId);
        jdbc.update("update project_member set can_upload = true where user_id = ?", chef);
        box = id("insert into cash_pot (org_id, type, project_id, name, holder_id) values (?, 'PROJECT', ?, 'Caisse A', ?) returning id", org, site, chef);
    }

    @Test
    void theArithmetic() {
        BigDecimal five = new BigDecimal(5);
        assertThat(meant("20000", "60", five)).isEqualTo("20");
        assertThat(meant("45500", "60", five)).isEqualTo("45.5");
        assertThat(meant("300", "60", five)).as("five times exactly is still usual").isNull();
        assertThat(meant("90000", "60", five)).as("90 is not usual either: a real large amount").isNull();
        assertThat(meant("400", "60", five)).as("less than half a dinar is not an expense").isNull();
        assertThat(meant("20000", null, five)).as("no example, no question").isNull();
    }

    @Test
    void anExpenseOfTheChantier_isAskedWhileTyped_andAtTheOffice() {
        assertThat(typed(phoneless, "20000")).as("nothing is usual yet").isEqualTo("[]");
        for (int i = 0; i < 5; i++) entry("ACCEPTED", 20 + 10 * i);
        String asked = typed(phoneless, "20000");
        assertThat(JsonPath.<String>read(asked, "$[0].text")).isEqualTo("20 000 TND : c'est bien plus que d'habitude. Vouliez-vous dire 20 TND ?");
        assertThat(num(asked, "$[0].instead")).isEqualByComparingTo("20");
        assertThat(typed(phoneless, "250")).isEqualTo("[]");
        assertThat(typed(phoneless, "500000")).as("500 is not usual: a real large expense").isEqualTo("[]");

        UUID waiting = entry("PENDING", 20000);
        String body = "{\"cash\":{\"potId\":\"" + box + "\",\"amount\":%s,\"date\":\"" + today + "\"}}";
        String check = ok(post(gerant, "/api/field-entries/" + waiting + "/check", body.formatted("20000")));
        assertThat(JsonPath.<List<String>>read(check, "$[*].code")).containsExactly("THOUSAND");
        assertThat(ok(post(gerant, "/api/field-entries/" + waiting + "/check", body.formatted("25")))).isEqualTo("[]");

        // MI4: the company turns it off; it can never make it stop somebody.
        assertThat(put(gerant, "/api/controls/THOUSAND", "{\"mode\":\"BLOCK\",\"fromAmount\":0,\"limit\":5}").statusCode()).isBetween(400, 499);
        assertThat(put(gerant, "/api/controls/THOUSAND", "{\"mode\":\"OFF\",\"fromAmount\":0,\"limit\":5}").statusCode()).isBetween(200, 204);
        assertThat(typed(phoneless, "20000")).isEqualTo("[]");
    }

    @Test
    void anotherChantier_orAnotherCompany_learnsNothing() {
        for (int i = 0; i < 5; i++) entry("ACCEPTED", 40);
        assertThat(typed(member("CHEF_CHANTIER", otherSite), "20000")).isEqualTo("[]");
        assertThat(typed(stranger(), "20000")).isEqualTo("[]");
        assertThat(get(member("QUALITE", site), "/api/field-entries/amount?projectId=" + site + "&amount=20000").statusCode()).isEqualTo(403);
    }

    /** MI5: the request of a phone, read by the office; the same question on the ordinary transfer and on a payment from the box. */
    @Test
    void moneyForTheBox_andMoneyOfTheBox() {
        id("insert into money_request (id, org_id, pot_id, amount, asked_by, captured_at) values (gen_random_uuid(), ?, ?, 300000, ?, now()) returning id", org, box, chef);
        assertThat(JsonPath.<List<Object>>read(ok(get(gerant, "/api/cash/money-requests")), "$[0].points")).isEmpty();
        jdbc.update("update cash_pot set float_amount = 400 where id = ?", box);                                 // the first days: what the box should hold
        assertThat(num(ok(get(gerant, "/api/cash/money-requests")), "$[0].points[0].instead")).isEqualByComparingTo("300");
        String transfer = ok(get(gerant, "/api/cash/operations/check?kind=TRANSFER&amount=300000&date=" + today + "&fromPotId=" + bank + "&toPotId=" + box));
        assertThat(num(transfer, "$.points[0].instead")).isEqualByComparingTo("300");
        for (int i = 0; i < 3; i++) move("TRANSFER", 300000, bank, box);
        assertThat(JsonPath.<List<Object>>read(ok(get(gerant, "/api/cash/money-requests")), "$[0].points")).as("three real transfers of this size: it is usual").isEmpty();

        String pay = "/api/cash/operations/check?kind=OUT&amount=20000&date=" + today + "&fromPotId=";
        assertThat(num(ok(get(gerant, pay + box)), "$.points[0].instead")).isEqualByComparingTo("20");
        assertThat(JsonPath.<List<Object>>read(ok(get(gerant, pay + bank)), "$.points")).as("a large payment of the bank is normal").isEmpty();
    }

    /** One mistake accepted, then cancelled, does not become the habit. */
    @Test
    void aCancelledMistake_isNotAHabit() {
        for (int i = 0; i < 5; i++) move("OUT", 40, box, null);
        UUID wrong = move("OUT", 20000, box, null);
        String pay = "/api/cash/operations/check?kind=OUT&amount=30000&date=" + today + "&fromPotId=" + box;
        assertThat(JsonPath.<List<Object>>read(ok(get(gerant, pay)), "$.points")).isEmpty();
        jdbc.update("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, project_id, label, status, created_by, posted_at, reverses_id) values (?, 'IN', 20000, 'TND', ?, ?, ?, 'Annulation', 'POSTED', ?, now(), ?)",
                org, today, box, site, gerantId, wrong);
        assertThat(num(ok(get(gerant, pay)), "$.points[0].instead")).isEqualByComparingTo("30");
    }

    // ── helpers ──

    private static String meant(String amount, String most, BigDecimal times) {
        BigDecimal m = UsualAmounts.instead(new BigDecimal(amount), most == null ? null : new BigDecimal(most), times);
        return m == null ? null : m.stripTrailingZeros().toPlainString();
    }

    private String typed(String session, String amount) { return ok(get(session, "/api/field-entries/amount?projectId=" + site + "&amount=" + amount)); }

    private UUID entry(String status, int amount) {
        boolean done = "ACCEPTED".equals(status);
        return id("insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, amount, note, status, decided_by, decided_at, movement_id) values (gen_random_uuid(), ?, ?, 'CASH', 'web', ?, now() - interval '3 days', ?, 'Achat', ?, ?, ?, ?) returning id",
                org, site, chef, amount, status, done ? gerantId : null, done ? java.sql.Timestamp.from(java.time.Instant.now()) : null, done ? move("OUT", amount, box, null) : null);
    }

    private UUID move(String type, int amount, UUID from, UUID to) {
        return id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, to_pot_id, project_id, money_kind, label, payment_mode, status, created_by, posted_at) values (?, ?, ?, 'TND', ?, ?, ?, ?, case when ? then 'INTERNAL' else 'REAL' end, 'Mouvement', case when ? then null else 'ESPECE' end, 'POSTED', ?, now()) returning id",
                org, type, amount, today.minusDays(2), from, to, "TRANSFER".equals(type) ? null : site, "TRANSFER".equals(type), "TRANSFER".equals(type), gerantId);
    }
}
