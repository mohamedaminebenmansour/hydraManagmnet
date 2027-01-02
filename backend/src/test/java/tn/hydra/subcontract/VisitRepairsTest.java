package tn.hydra.subcontract;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tn.hydra.auth.LoginRateLimiter;
import tn.hydra.support.TrenchCompany;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T431 (docs/product/FINANCE-FAULTS.md): what the visit of a subcontractor found, one test for each repair. Invented data only. */
class VisitRepairsTest extends TrenchCompany {

    @Autowired private LoginRateLimiter limiter;
    private UUID firm;
    private String token;

    @BeforeEach
    void enter() {
        limiter.recordSuccess("sub-code 127.0.0.1");
        jdbc.update("update sub_contract set price_basis = 'TTC', retention_rate = 0 where id = ?", contract);
        firm = id("select party_id from sub_contract where id = ?", contract);
        ok(put(gerant, "/api/sub-accounts/door", "{\"open\":true}"));
        token = phone(firm);
    }

    private String phone(UUID who) {
        String code = at(post(gerant, "/api/sub-accounts", "{\"partyId\":\"" + who + "\",\"name\":\"MO-S\"}"), "$.code");
        return at(app(null, "POST", "/api/sub/sign-in", "{\"code\":\"" + code + "\",\"phoneName\":\"T\"}"), "$.token");
    }

    private String his() { return ok(app(token, "GET", "/api/sub/work", null)); }

    private String office() { return ok(get(gerant, "/api/subcontracts/" + contract)).replace('\u00a0', ' '); }

    private String first() { return JsonPath.<List<String>>read(office(), "$.sentence").getFirst(); }

    /** 96 m³ × 6,000 = 576,000 on a validated attachement. */
    private void worked() {
        dug(500, 600);
        String paper = text(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\"" + hisDig + "\",\"quantity\":96}]}")), "$.id");
        ok(post(gerant, "/api/subcontracts/attachments/" + paper + "/validate?version=0", "{\"reason\":\"Mesuré avec lui\"}"));
    }

    private UUID paid(String amount, UUID to, UUID forWhom, String nature) {
        return id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, party_id, for_party_id, project_id, status, label, nature, payment_mode, payment_ref, created_by)
                values (?, 'OUT', ?::numeric, 'TND', current_date, ?, ?, ?, ?, 'POSTED', 'Mot du bureau', ?, 'VIREMENT', 'V-77', ?) returning id
                """, org, amount, bank, to, forWhom, site, nature, gerantId);
    }

    private UUID deducted(String amount) {
        UUID payment = paid(amount, party("SUPPLIER", "FOURNISSEUR-Z"), firm, "LOCATION");
        String link = text(ok(post(gerant, "/api/subcontracts/" + contract + "/charges", "{\"source\":\"PAYMENT\",\"refId\":\"" + payment + "\"}")), "$.id");
        ok(put(gerant, "/api/subcontracts/charges/" + link, "{\"decision\":\"DEDUCT\",\"version\":0}"));
        return UUID.fromString(link);
    }

    private String check(String amount, UUID to, String more) { return ok(get(gerant, "/api/cash/operations/check?kind=OUT&fromPotId=" + bank + "&projectId=" + site + "&partyId=" + to + "&amount=" + amount + "&paymentMode=VIREMENT" + more)); }

    private static List<String> lines(String check) { return JsonPath.read(check, "$.lines[*].text"); }

    private HttpResponse<String> send(String amount, UUID to, String more) {
        return post(gerant, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":" + amount + ",\"date\":\"" + today + "\",\"fromPotId\":\"" + bank + "\",\"projectId\":\"" + site
                + "\",\"partyId\":\"" + to + "\",\"paymentMode\":\"VIREMENT\",\"paymentRef\":\"V-" + amount + "\",\"label\":\"Essai\"" + more + "}");
    }

    private void rule(String code, String mode) { ok(put(gerant, "/api/controls/" + code, "{\"mode\":\"" + mode + "\",\"fromAmount\":null,\"limit\":null}")); }

    private List<String> kept(String code) { return jdbc.queryForList("select message from control_pass where org_id = ? and code = ?", String.class, org, code); }

    /** FF1: 20 m³ more accepted on site than on paper: 20 × 6 = 120, said before the money. */
    @Test
    void workWithoutAPaper_isSaidFirst_notTooMuchPaid() {
        dug(500, 600);
        assertThat(first()).contains("96 m3").contains("576,000 TND").contains("sans attachement");
        paid("50", firm, null, "SOUS_TRAITANCE");
        assertThat(String.join(" ", JsonPath.<List<String>>read(office(), "$.sentence"))).doesNotContain("Pas de nouveau bon").doesNotContain("de plus que son dû");
    }

    /** FF2, FF4, FF5, FF15, FF8: one payment from the question to his phone. */
    @Test
    void aPayment_fromTheFormToHisPhone() {
        worked();
        assertThat(lines(check("576", firm, ""))).as("the exact amount: nothing to say about his account").noneMatch(t -> t.contains("dus à ce sous-traitant"));
        assertThat(lines(check("600", firm, ""))).anyMatch(t -> t.contains("Seulement 576,000 TND"));
        rule("PAY_OVER_DUE", "REASON");
        refused(send("600", firm, ""), 409, "CONTROL_REASON_NEEDED");
        rule("PAY_OVER_DUE", "BLOCK");
        refused(send("600", firm, ",\"controlReason\":\"Avance dite\""), 409, "CONTROL_BLOCKED");
        assertThat(JsonPath.<Boolean>read(check("600", firm, "&moneyKind=ADVANCE"), "$.canSend")).as("an advance says so, and has its own sentence").isTrue();

        UUID bon = UUID.fromString(text(ok(send("576", firm, "")), "$.id"));
        String waiting = first();
        assertThat(waiting).contains("576,000 TND").contains("attend sa validation");
        assertThat(String.join(" ", JsonPath.<List<String>>read(office(), "$.sentence"))).doesNotContain("payé de tout son dû");
        String card = ok(get(gerant, "/api/cash/vouchers/" + bon));
        assertThat(JsonPath.<List<String>>read(card, "$.reckoning[*].label")).containsExactly("Travaux sur ses attachements", "Ce qui lui est dû", "Reste dû avant ce paiement", "Ce paiement règle");
        assertThat(JsonPath.<List<Number>>read(card, "$.reckoning[*].amount")).allSatisfy(n -> assertThat(n.doubleValue()).isEqualTo(576.0));
        assertThat(bytes(gerant, "/api/cash/vouchers/" + bon + "/pdf")).startsWith("%PDF".getBytes());

        UUID other = id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, party_id, project_id, status, label, payment_mode, payment_ref, created_by)
                values (?, 'OUT', 10, 'TND', current_date, ?, ?, ?, 'DRAFT', 'Mot du bureau', 'VIREMENT', 'V-77', ?) returning id
                """, org, bank, firm, site, gerantId);
        id("insert into payment_withholding (org_id, movement_id, name, base, settled, rate, amount, expected, created_by) values (?, ?, 'Retenue', 10.5, 10.5, 4.762, 0.5, 0.5, ?) returning movement_id", org, other, gerantId);
        jdbc.update("update cash_movement set status = 'POSTED' where id = ?", other);
        String line = office();
        assertThat(JsonPath.<List<String>>read(line, "$.payments[?(@.id == '" + other + "')].mode")).containsExactly("Virement");
        assertThat(JsonPath.<List<String>>read(line, "$.payments[?(@.id == '" + other + "')].reference")).containsExactly("V-77");
        String phone = his();
        assertThat(JsonPath.<List<Number>>read(phone, "$.contracts[0].paid[?(@.id == '" + other + "')].withheld").getFirst().doubleValue()).isEqualTo(0.5);
        assertThat(JsonPath.<List<Number>>read(phone, "$.contracts[0].paid[?(@.id == '" + other + "')].received").getFirst().doubleValue()).isEqualTo(10);
        assertThat(JsonPath.<List<String>>read(phone, "$.contracts[0].paid[?(@.id == '" + other + "')].how")).containsExactly("Virement");
    }

    /** FF3, FF6: what it was for, never who was paid; his no stays on his phone with our answer. */
    @Test
    void hisNo_fromHisPhone() {
        worked();
        UUID link = deducted("50");
        assertThat(JsonPath.<List<String>>read(his(), "$.contracts[0].taken[*].what")).containsExactly("Location");
        assertThat(his()).doesNotContain("FOURNISSEUR-Z", "Mot du bureau");
        String address = "/api/sub/contracts/" + contract + "/answer";
        UUID key = UUID.randomUUID();
        String no = "{\"id\":\"" + key + "\",\"kind\":\"CHARGE\",\"refId\":\"" + link + "\",\"reason\":\"Je n'ai pas loué cette pelle\"}";
        ok(app(token, "POST", address, no));
        ok(app(token, "POST", address, no));                                                     // twice the same press is once
        String phone = his();
        assertThat(JsonPath.<List<Boolean>>read(phone, "$.contracts[0].taken[*].counted")).containsExactly(false);
        assertThat(JsonPath.<List<String>>read(phone, "$.contracts[0].taken[*].said.state")).containsExactly("OPEN");
        assertThat(num(phone, "$.contracts[0].left")).as("not deducted until a person decides (AS4)").isEqualByComparingTo("576");
        String page = ok(get(gerant, "/api/subcontracts/" + contract + "/answer"));
        assertThat(JsonPath.<String>read(page, "$.disputes[0].by")).contains("MO-S");
        ok(post(gerant, "/api/subcontracts/disputes/" + text(page, "$.disputes[0].id") + "/decide", "{\"decision\":\"KEPT\",\"answer\":\"Le bon porte votre nom\"}"));
        phone = his();
        assertThat(JsonPath.<List<String>>read(phone, "$.contracts[0].taken[*].said.answer")).containsExactly("Le bon porte votre nom");
        assertThat(num(phone, "$.contracts[0].left")).isEqualByComparingTo("526");

        // never the line of somebody else, never « Autre chose »
        UUID second = party("SUB", "ST-B"), his2 = id("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, 'CT-B', 'Autre', ?, ?, ?) returning id", org, site, second, gerantId);
        String stranger = phone(second);
        assertThat(app(stranger, "POST", address, no).statusCode()).isEqualTo(404);
        assertThat(app(stranger, "POST", "/api/sub/contracts/" + his2 + "/answer", no.replace(key.toString(), UUID.randomUUID().toString())).statusCode()).isEqualTo(404);
        assertThat(app(token, "POST", address, "{\"id\":\"" + UUID.randomUUID() + "\",\"kind\":\"OTHER\",\"reason\":\"Autre\"}").statusCode()).isEqualTo(400);
    }

    /** What he contests is said before any payment, also when everything validated is already paid. */
    @Test
    void aContestedLine_isSaid_evenWhenNothingIsDue() {
        worked();
        UUID line = deducted("100");
        paid("576", firm, null, "SOUS_TRAITANCE");
        assertThat(lines(check("20", firm, ""))).noneMatch(t -> t.contains("il conteste"));
        ok(app(token, "POST", "/api/sub/contracts/" + contract + "/answer", "{\"id\":\"" + UUID.randomUUID() + "\",\"kind\":\"CHARGE\",\"refId\":\"" + line + "\",\"reason\":\"Pas notre pompe\"}"));
        assertThat(lines(check("20", firm, ""))).anyMatch(t -> t.contains("il conteste"));
    }

    /** FF9: the comma one place too far, with one press to correct it. FF10: nothing is due and no paper. FF11: somebody else receives it. */
    @Test
    void theOddPayments_areSaidAndKept() {
        worked();
        String ten = check("5760", firm, "");
        assertThat(JsonPath.<List<Number>>read(ten, "$.points[?(@.code == 'THOUSAND')].instead").getFirst().doubleValue()).isEqualTo(576.0);
        assertThat(JsonPath.<List<Object>>read(check("5761", firm, ""), "$.points[?(@.code == 'THOUSAND')]")).isEmpty();

        ok(send("576", firm, ""));
        assertThat(lines(check("5760", firm, "")).toString() + JsonPath.<List<String>>read(check("5760", firm, ""), "$.points[?(@.code == 'THOUSAND')].text")).as("paid already: the same amount with its comma elsewhere")
                .contains("10 fois un paiement déjà fait");
        assertThat(kept("PAY_NO_PAPER")).as("his work is the proof").isEmpty();
        assertThat(lines(check("40", firm, ""))).anyMatch(t -> t.startsWith("Aucun document lié"));
        ok(send("40", firm, ""));
        assertThat(kept("PAY_NO_PAPER")).hasSize(1);
        ok(send("41", firm, ",\"noInvoiceReason\":\"Aide de transport\""));
        ok(send("42", firm, ",\"paper\":true"));
        assertThat(kept("PAY_NO_PAPER")).as("a reason or a paper is an answer").hasSize(1);

        UUID second = party("SUB", "ST-B");
        assertThat(lines(check("20", second, "&forPartyId=" + firm))).anyMatch(t -> t.contains("L'argent part chez ST-B") && t.contains("accord écrit"));
        assertThat(lines(check("20", party("SUPPLIER", "FR-1"), "&forPartyId=" + firm))).as("a supplier paid for him is usual").noneMatch(t -> t.contains("L'argent part chez"));
    }

    /** FF12: one person from the beginning to the end. The circuit of this company has no other person. */
    @Test
    void onePersonAlone_isSaid_orStopped_asTheCompanyChose() {
        worked();
        UUID first = UUID.fromString(text(ok(send("100", firm, "")), "$.id"));
        approve(first, null, true);
        assertThat(kept("PAY_ALONE")).hasSize(1);
        rule("PAY_ALONE", "REASON");
        UUID second = UUID.fromString(text(ok(send("101", firm, "")), "$.id"));
        approve(second, null, false);
        approve(second, "Le gérant est seul au bureau", true);
        rule("PAY_ALONE", "BLOCK");
        UUID third = UUID.fromString(text(ok(send("102", firm, "")), "$.id"));
        approve(third, "Je suis seul", false);
    }

    private void approve(UUID payment, String comment, boolean paid) {
        for (int i = 0; i < 6; i++) {
            List<List<UUID>> step = jdbc.query("""
                    select i.id, s.id from process_instance i join process_step_instance s on s.instance_id = i.id
                     where i.subject_id = ? and i.status = 'RUNNING' and s.status not in ('DONE', 'SKIPPED', 'REJECTED') order by s.step_order limit 1""", (rs, n) -> List.of(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)), payment);
            if (step.isEmpty()) break;
            HttpResponse<String> r = post(gerant, "/api/processes/" + step.getFirst().getFirst() + "/steps/" + step.getFirst().get(1) + "/complete", "{\"comment\":" + (comment == null ? "null" : "\"" + comment + "\"") + "}");
            if (r.statusCode() >= 300) {
                assertThat(paid).as(r.body()).isFalse();
                assertThat(r.body()).contains("CONTROL_").contains("Une autre personne");
                break;
            }
        }
        assertThat(jdbc.queryForObject("select status from cash_movement where id = ?", String.class, payment)).isEqualTo(paid ? "POSTED" : "DRAFT");
    }

    /** FF13: 2 m³ above the 96 accepted: said, though far under the limit of 20 %. FF14: the retention without the number of the PV. */
    @Test
    void metresNobodySaw_andTheRetentionWithoutAPaper() {
        dug(500, 600);
        String lines = "[{\"contractLineId\":\"" + hisDig + "\",\"quantity\":98}]", ask = "/api/subcontracts/" + contract + "/attachments/preview?end=" + today;
        assertThat(JsonPath.<List<String>>read(ok(post(gerant, ask, lines)), "$.warnings")).anyMatch(t -> t.contains("2 m3 de plus que le chantier"));
        assertThat(JsonPath.<List<String>>read(ok(post(gerant, ask, lines.replace("98", "96"))), "$.warnings")).noneMatch(t -> t.contains("de plus que le chantier"));

        String paper = text(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":" + lines.replace("98", "96") + "}")), "$.id");
        ok(post(gerant, "/api/subcontracts/attachments/" + paper + "/validate?version=0", "{\"reason\":\"Mesuré avec lui\"}"));
        rule("SUB_RETENTION_FREE", "REASON");
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, "/api/subcontracts/" + contract + "/reception/points")), "$[*].text").getFirst()).contains("PV de réception");
        int version = jdbc.queryForObject("select version from sub_contract where id = ?", Integer.class, contract);
        String free = "{\"receivedOn\":\"" + today + "\",\"version\":" + version + ",\"reference\":%s,\"reason\":%s}";
        refused(put(gerant, "/api/subcontracts/" + contract + "/reception", free.formatted("null", "null")), 409, "CONTROL_REASON_NEEDED");
        ok(put(gerant, "/api/subcontracts/" + contract + "/reception", free.formatted("null", "\"Le PV arrive lundi\"")));
        assertThat(jdbc.queryForList("select reason from control_pass where org_id = ? and code = 'SUB_RETENTION_FREE'", String.class, org)).containsExactly("Le PV arrive lundi");
    }
}
