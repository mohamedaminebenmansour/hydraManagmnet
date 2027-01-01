package tn.hydra.subaccess;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tn.hydra.auth.LoginRateLimiter;
import tn.hydra.support.TrenchCompany;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T383 (docs/modules/subcontract/compte-du-sous-traitant.md CS9 to CS13) « Mon travail, mon argent »: his total equals the page of the office, to the millime. Invented data only. */
class HisAccountTest extends TrenchCompany {

    @Autowired private LoginRateLimiter limiter;
    private UUID firm;
    private String token;

    @BeforeEach
    void enter() {
        limiter.recordSuccess("sub-code 127.0.0.1");
        jdbc.update("update sub_contract set price_basis = 'HT', vat_rate = 19, retention_rate = 5 where id = ?", contract);
        firm = id("select party_id from sub_contract where id = ?", contract);
        ok(put(gerant, "/api/sub-accounts/door", "{\"open\":true}"));
        String code = at(post(gerant, "/api/sub-accounts", "{\"partyId\":\"" + firm + "\",\"name\":\"MO-S\"}"), "$.code");
        token = at(app(null, "POST", "/api/sub/sign-in", "{\"code\":\"" + code + "\",\"phoneName\":\"T\"}"), "$.token");
    }

    private String his() { return ok(app(token, "GET", "/api/sub/work", null)); }

    private String office() { return ok(get(gerant, "/api/subcontracts/" + contract)); }

    private static BigDecimal row(String his, String code) {
        List<Object> v = JsonPath.read(his, "$.contracts[0].rows[?(@.code == '" + code + "')].amount");
        return v.isEmpty() ? BigDecimal.ZERO : new BigDecimal(v.getFirst().toString());
    }

    private BigDecimal work(UUID line, String field) {
        Object v = JsonPath.<List<Object>>read(his(), "$.contracts[0].works[?(@.id == '" + line + "')]." + field).getFirst();
        return v == null ? null : new BigDecimal(v.toString());
    }

    /** Each line of his account against the page of the office, and the lines give the total. */
    private void same() {
        String his = his(), office = office();
        Map.ofEntries(Map.entry("WORKS", "works"), Map.entry("VAT", "vat"), Map.entry("WORKS_TTC", "worksTtc"), Map.entry("RETENTION", "retention"), Map.entry("SUPPLIED", "supplied"), Map.entry("PAID_FOR_HIM", "paidForHim"), Map.entry("LATE", "late"),
                Map.entry("DUE", "due"), Map.entry("PAID", "paid"), Map.entry("IN_PROGRESS", "inCircuit"), Map.entry("ADVANCE_OPEN", "advanceOpen"), Map.entry("LEFT", "left"))
                .forEach((code, name) -> assertThat(row(his, code)).as(code).isEqualByComparingTo(num(office, "$.account." + name)));
        assertThat(num(his, "$.contracts[0].left")).isEqualByComparingTo(num(office, "$.account.left"));
        List<Map<String, Object>> rows = JsonPath.read(his, "$.contracts[0].rows");
        BigDecimal sum = rows.stream().map(r -> new BigDecimal(r.get("amount").toString()).multiply(new BigDecimal(r.get("sign").toString()))).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(sum).as("the lines he reads make his total").isEqualByComparingTo(num(his, "$.contracts[0].left"));
    }

    private UUID pay(String amount, UUID to, UUID forWhom, String label) {
        return id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, party_id, for_party_id, project_id, status, label, created_by)
                values (?, 'OUT', ?::numeric, 'TND', current_date, ?, ?, ?, ?, 'POSTED', ?, ?) returning id
                """, org, amount, bank, to, forWhom, site, label, gerantId);
    }

    private void deduct(UUID payment) {
        String link = text(ok(post(gerant, "/api/subcontracts/" + contract + "/charges", "{\"source\":\"PAYMENT\",\"refId\":\"" + payment + "\"}")), "$.id");
        assertThat(JsonPath.<List<Object>>read(his(), "$.contracts[0].taken")).as("not decided yet: not said").hasSize(jdbc.queryForObject("select count(*) from sub_charge where contract_id = ? and decision = 'DEDUCT'", Integer.class, contract));
        ok(put(gerant, "/api/subcontracts/charges/" + link, "{\"decision\":\"DEDUCT\",\"version\":0}"));
    }

    @Test
    void hisTotal_equalsThePageOfTheOffice_toTheMillime() {
        same();                                                                                                     // nothing yet
        ok(put(gerant, PRICES, say(site, contract, hard, null, "SUPPLEMENT")));
        dug(500, 600);
        answer(true);
        assertThat(work(hisDig, "accepted")).isEqualByComparingTo("96");
        assertThat(work(hisRock, "accepted")).isEqualByComparingTo("19.3");
        assertThat(num(his(), "$.contracts[0].left")).as("accepted on site is not money yet").isEqualByComparingTo("0");

        String paper = text(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\"" + hisDig + "\",\"quantity\":96},{\"contractLineId\":\"" + hisRock + "\",\"quantity\":19.3}]}")), "$.id");
        ok(post(gerant, "/api/subcontracts/attachments/" + paper + "/validate?version=0", "{\"reason\":\"Mesuré avec lui\"}"));
        pay("100.123", firm, null, "Note du bureau : il insiste");
        UUID elsewhere = pay("50.005", party("SUPPLIER", "FOURNISSEUR-Z"), firm, "Gasoil pour lui");
        deduct(elsewhere);
        same();
        // by hand: 96 × 6,000 + 19,30 × 20,250 = 966,825; TVA 19 % 183,697; 1 150,522 − 57,526 (5 %) − 50,005 = 1 042,991; − 100,123 = 942,868
        assertThat(num(his(), "$.contracts[0].left")).isEqualByComparingTo("942.868");
        assertThat(work(hisDig, "accepted")).isNull();
        assertThat(work(hisRock, "amount")).isEqualByComparingTo("390.825");
        assertThat(num(his(), "$.contracts[0].rock.accepted")).isEqualByComparingTo("20");
    }

    /** CS7, CS11: what the office wrote for itself, who was paid, the price of the client, another subcontractor. */
    @Test
    void whatIsOurs_isNeverShown() {
        client(hard, "FULL");
        dug(500, 600);
        pay("100", firm, null, "Note du bureau");
        UUID elsewhere = pay("50", party("SUPPLIER", "FOURNISSEUR-Z"), firm, "Secret");
        deduct(elsewhere);
        UUID second = party("SUB", "ST-B");
        id("insert into sub_contract (org_id, reference, title, project_id, party_id, note, created_by) values (?, 'CT-B', 'Autre', ?, ?, 'Note', ?) returning id", org, site, second, gerantId);
        String his = his();
        assertThat(his).doesNotContain("Note", "Secret", "FOURNISSEUR-Z", "ST-B", "CT-B", "45.5", "MO-1", "M-1", gerantId.toString());
        assertThat(JsonPath.<List<Object>>read(his, "$.contracts")).hasSize(1);
        assertThat(JsonPath.<Boolean>read(his, "$.contracts[0].rock.priced")).as("nothing said in his contract").isFalse();
        assertThat(num(his, "$.contracts[0].rock.waiting")).isEqualByComparingTo("20");
        answer(false);
        assertThat(num(his(), "$.contracts[0].rock.refused")).isEqualByComparingTo("20");
    }

    /** What was before HYDRA, and a payment that waits for its visa: in his account as in ours, and no word of the office. */
    @Test
    void beforeHydra_andThePaymentOnItsWay() {
        ok(put(gerant, "/api/subcontracts/" + contract + "/opening", "{\"asOf\":\"" + today.minusDays(5) + "\",\"number\":4,\"lines\":[{\"contractLineId\":\"" + hisDig + "\",\"quantity\":300}],\"paid\":500.5,\"supplied\":100.1,\"paidFor\":50.05,\"note\":\"Note du bureau\",\"reason\":\"Compte du cahier\"}"));
        UUID payment = id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, party_id, money_kind, label, status, created_by)
                values (?, 'OUT', 200.2, current_date, ?, ?, ?, 'REAL', 'Note du bureau', 'DRAFT', ?) returning id
                """, org, bank, site, firm, gerantId);
        UUID template = id("insert into process_template (org_id, key, name) values (?, ?, 'Visa') returning id", org, "T-" + UUID.randomUUID());
        jdbc.update("update cash_movement set process_instance_id = ? where id = ?", id("""
                insert into process_instance (org_id, project_id, template_id, status, subject_type, subject_id, created_by) values (?, ?, ?, 'RUNNING', 'CASH_MOVEMENT', ?, ?) returning id
                """, org, site, template, payment, gerantId), payment);
        same();
        String his = his();
        assertThat(his).doesNotContain("Note", "cahier", "situation de départ");
        assertThat(JsonPath.<List<String>>read(his, "$.contracts[0].paid[*].state")).containsExactly("OPENING", "IN_PROGRESS");
        assertThat(JsonPath.<List<String>>read(his, "$.contracts[0].taken[*].kind")).containsExactly("BEFORE", "BEFORE");
        assertThat(JsonPath.<String>read(his, "$.contracts[0].papers[0].state")).isEqualTo("BEFORE");
        assertThat(next()).isEqualTo("PAYMENT OFFICE");
    }

    /** CS12: one next step, the nearest to his money, and who holds it. An attachement being made counts nothing and says no amount. */
    @Test
    void theNextStep_saysWhoHoldsIt() {
        assertThat(next()).isEqualTo("WORK HIM");
        ok(put(gerant, PRICES, say(site, contract, hard, null, "SUPPLEMENT")));
        dug(500, 600);
        assertThat(next()).isEqualTo("MAKE_PAPER OFFICE");
        String paper = text(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\"" + hisDig + "\",\"quantity\":96}]}")), "$.id");
        assertThat(next()).isEqualTo("CHECK_PAPER OFFICE");
        String his = his();
        assertThat(JsonPath.<String>read(his, "$.contracts[0].papers[0].state")).isEqualTo("CHECKING");
        assertThat(JsonPath.<Object>read(his, "$.contracts[0].papers[0].amount")).isNull();
        assertThat(num(his, "$.contracts[0].left")).isEqualByComparingTo("0");
        ok(post(gerant, "/api/subcontracts/attachments/" + paper + "/validate?version=0", "{\"reason\":\"Mesuré avec lui\"}"));
        assertThat(next()).isEqualTo("PAY OFFICE");
        assertThat(num(his(), "$.contracts[0].papers[0].amount")).isEqualByComparingTo("576");
        // by hand: 576 + 109,440 of TVA − 34,272 (5 %) = 651,168
        pay("651.168", firm, null, null);
        assertThat(next()).as("the client has not said if it is rock").isEqualTo("ROCK CLIENT");
        same();
    }

    private String next() {
        String his = his();
        return JsonPath.<String>read(his, "$.contracts[0].next.code") + " " + JsonPath.<String>read(his, "$.contracts[0].next.holder");
    }

    /** The same file is in hydra_v0. */
    @Test
    void theExample_isWhatTheServerSays() throws Exception {
        dug(500, 600);
        pay("100", firm, null, null);
        UUID elsewhere = pay("50", party("SUPPLIER", "FR-1"), firm, null);
        deduct(elsewhere);
        String given = Files.readString(Path.of("../contract/mobile/examples/sub-work-response.json")), said = his();
        for (String at : List.of("$.contracts[0]", "$.contracts[0].works[0]", "$.contracts[0].rock", "$.contracts[0].rows[0]", "$.contracts[0].taken[0]", "$.contracts[0].paid[0]", "$.contracts[0].next"))
            assertThat(JsonPath.<Map<String, Object>>read(said, at).keySet()).as(at).isEqualTo(JsonPath.<Map<String, Object>>read(given, at).keySet());
    }
}
