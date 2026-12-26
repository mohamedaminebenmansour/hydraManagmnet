package tn.hydra.guard;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T97 (docs/modules/subcontract/contrat-signe.md SG1 to SG5). */
class SignedContractTest extends ServerTest {

    private static final String API = "/api/subcontracts/";
    private final LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis"));
    private UUID st;
    private UUID article;
    private String contract;
    private List<String> lines;

    @BeforeEach
    void contract() {
        company("SOC-A");
        bordereau();
        st = id("insert into party (org_id, type, name) values (?, 'SUB', 'ST-1') returning id", org);
        article = id("select article_key::uuid from bordereau_article where org_id = ? and article_label like '%PEHD%'", org);
        contract = JsonPath.read(ok(post(owner, "/api/subcontracts", body("HT", "12", "null", "null"))), "$.id");
        lines = JsonPath.read(ok(get(owner, API + contract)), "$.lines[*].id");
    }

    /** SG1: the prices are locked, by the service and by the database; an avenant is possible at once. */
    @Test
    void aSignedContract_changesOnlyByAnAvenant() {
        assertThat(codes()).contains("SUB_NOT_SIGNED");
        ok(put(owner, API + contract, body("HT", "13", "\"" + lines.getFirst() + "\"", "0")));
        ok(sign(owner));
        refused(sign(owner), 409, "SUBCONTRACT_ALREADY_SIGNED");
        assertThat(codes()).doesNotContain("SUB_NOT_SIGNED");
        int v = JsonPath.read(ok(get(owner, API + contract)), "$.contract.version");
        refused(put(owner, API + contract, body("HT", "15", "\"" + lines.getFirst() + "\"", "" + v)), 409, "SUBCONTRACT_USE_AMENDMENT");
        assertThatThrownBy(() -> jdbc.update("update sub_contract_line set unit_price = 99 where contract_id = ?::uuid", contract)).hasMessageContaining("SUBCONTRACT_SIGNED");
        assertThatThrownBy(() -> jdbc.update("insert into sub_contract_line (org_id, contract_id, position, designation, unit, quantity, unit_price) values (?, ?::uuid, 9, 'Autre', 'U', 1, 1)", org, contract))
                .hasMessageContaining("SUBCONTRACT_SIGNED");
        assertThatThrownBy(() -> jdbc.update("update sub_contract set price_basis = 'TTC' where id = ?::uuid", contract)).hasMessageContaining("SUBCONTRACT_SIGNED");
        ok(post(owner, API + contract + "/amendments", "{\"signedOn\":\"" + today + "\",\"object\":\"Plus de conduite\",\"deltas\":[{\"contractLineId\":\"" + lines.getFirst()
                + "\",\"quantity\":100}],\"version\":" + v + "}"));

        // Marked by mistake: taken back with a reason, until work is validated.
        refused(post(owner, API + contract + "/proofs/unsign", "{\"reason\":\"\"}"), 400, "REASON_REQUIRED");
        ok(post(owner, API + contract + "/proofs/unsign", "{\"reason\":\"Mauvais contrat\"}"));
        ok(sign(owner));
        ok(validate(owner, attachment(owner), null));
        refused(post(owner, API + contract + "/proofs/unsign", "{\"reason\":\"Trop tard\"}"), 409, "SUBCONTRACT_SIGNED_USED");
    }

    /** SG2, SG3: the approval and the clauses; the attachement is refused when the company blocks. */
    @Test
    void approval_andClauses() {
        assertThat(codes()).contains("SUB_APPROVAL", "SUB_CLAUSES");
        rule(Control.SUB_APPROVAL, "BLOCK", "0", null);
        String att = attachment(owner);
        refused(validate(owner, att, null), 409, "CONTROL_BLOCKED");
        List<String> clauses = JsonPath.read(ok(get(owner, API + contract + "/proofs")), "$.clauses[*].id");
        change("NEEDED", null, null, null, clauses);
        assertThat(codes()).contains("SUB_APPROVAL").doesNotContain("SUB_CLAUSES");
        refused(put(owner, API + contract + "/proofs", "{\"approval\":\"NEEDED\",\"approvedOn\":\"" + today.plusDays(2) + "\",\"clauses\":[]}"), 400, "SUBCONTRACT_APPROVAL_DATE");
        change("NEEDED", today, null, null, clauses);
        assertThat(codes()).doesNotContain("SUB_APPROVAL");
        ok(validate(owner, att, null));
        ok(file(owner, API + contract + "/proofs/file?paper=APPROVAL", "accord.pdf"));
        assertThat(JsonPath.<String>read(ok(get(owner, API + contract + "/proofs")), "$.approvalDocumentId")).isNotNull();
        refused(put(owner, API + contract + "/proofs", "{\"clauses\":[],\"version\":0}"), 409, "SUBCONTRACT_CHANGED");
    }

    /** SG2: nobody answered on the contract: the contract card of the market answers (T94); a word typed on the contract wins. */
    @Test
    void theContractCardAnswersForEveryContract() {
        UUID client = id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-B') returning id", org);
        String market = JsonPath.read(ok(post(owner, "/api/markets", "{\"projectId\":\"" + site + "\",\"partyId\":\"" + client + "\",\"reference\":\"M-1\",\"vatRate\":19,\"retentionRate\":10,"
                + "\"retentionBase\":\"TTC\",\"rsRate\":1.5,\"vatWithholdingRate\":25,\"advanceAmount\":0,\"advanceRecoveryRate\":10}")), "$.id");
        String card = "{\"saved\":true,\"delayValue\":200,\"delayUnit\":\"DAY\",\"startRule\":\"DAY_AFTER\",\"penaltyRate\":1,\"penaltyCap\":5,\"requestDays\":15,\"answerDays\":10,\"reserveDays\":15,"
                + "\"subApproval\":%s,\"journalRequired\":true,\"version\":%d}";
        ok(put(owner, "/api/markets/" + market + "/card", card.formatted("false", 0)));
        assertThat(codes()).doesNotContain("SUB_APPROVAL");
        ok(put(owner, "/api/markets/" + market + "/card", card.formatted("true", 0 + 1)));
        assertThat(ok(get(owner, API + contract + "/proofs"))).contains("Le contrat du marché demande l'accord écrit");
        change("NOT_NEEDED", null, null, null, List.of());
        assertThat(codes()).doesNotContain("SUB_APPROVAL");
    }

    /** SG4: who is paid by the contract neither types nor validates the work, whatever the screen used. */
    @Test
    void whoIsPaid_doesNotCertify() {
        UUID chef = user("CHEF_PROJET");
        String session = signIn(chef);
        change("NOT_NEEDED", null, chef, null, List.of());
        String typedByHim = attachment(session);
        refused(validate(session, typedByHim, "J'ai mesuré"), 409, "est payé par ce contrat");
        refused(validate(owner, typedByHim, null), 409, "CONTROL_BLOCKED");
        refused(put(session, API + contract + "/proofs", "{\"clauses\":[]}"), 409, "SUBCONTRACT_PAYEE_SELF");
        ok(write(owner, API + "attachments/" + typedByHim + "?version=0", "DELETE", ""));
        ok(validate(owner, attachment(owner), null));
    }

    /** SG5: the price beside the client's, HT with HT. 12 HT for 20 at the client: « moins 40 % » allows exactly 12. */
    @Test
    void thePriceRule_comparesWithoutTax() {
        assertThat(codes()).doesNotContain("SUB_PRICE_RULE");
        change(null, null, null, "40", List.of());
        assertThat(codes()).doesNotContain("SUB_PRICE_RULE");
        change(null, null, null, "41", List.of());
        assertThat(codes()).contains("SUB_PRICE_RULE");
        assertThat(num(ok(get(owner, API + contract + "/proofs")), "$.gaps[0].max")).isEqualByComparingTo("11.8");
        rule(Control.SUB_PRICE_RULE, "WARN", "0", "2");
        assertThat(codes()).as("12 is inside 11.8 + 2 %").doesNotContain("SUB_PRICE_RULE");
        // 23.80 TTC is 20 HT: not above the client's price; 23.81 is.
        change(null, null, null, null, List.of());
        rule(Control.SUB_PRICE_RULE, "WARN", "0", "0");
        ok(put(owner, API + contract, body("TTC", "23.8", "\"" + lines.getFirst() + "\"", "0")));
        assertThat(codes()).doesNotContain("SUB_PRICE_RULE");
        ok(put(owner, API + contract, body("TTC", "23.81", "\"" + lines.getFirst() + "\"", "1")));
        assertThat(codes()).contains("SUB_PRICE_RULE");
        // T39: said before the signature. After it, a price changes only by an avenant.
        rule(Control.SUB_PRICE_RULE, "BLOCK", "0", "0");
        assertThat(sign(owner).body()).contains("CONTROL_BLOCKED").contains("Prix plus haut que celui du client");
        rule(Control.SUB_PRICE_RULE, "WARN", "0", "0");
        ok(sign(owner));
        assertThat(jdbc.queryForObject("select count(*) from control_pass where subject_id = ? and code = 'SUB_PRICE_RULE'", Integer.class, UUID.fromString(contract.toString()))).isEqualTo(1);
    }

    @Test
    void rights_andTheOtherCompany() {
        String achats = signIn(user("ACHAT")), hse = signIn(user("HSE"));
        String page = ok(get(achats, API + contract + "/proofs"));
        assertThat(JsonPath.<Boolean>read(page, "$.canWrite")).isTrue();
        assertThat(JsonPath.<Boolean>read(page, "$.canSign")).isFalse();
        assertThat(sign(achats).statusCode()).isEqualTo(403);
        ok(put(achats, API + contract + "/proofs", "{\"approval\":\"NOT_NEEDED\",\"clauses\":[]}"));
        assertThat(get(hse, API + contract + "/proofs").statusCode()).isEqualTo(403);
        company("SOC-B");
        assertThat(get(owner, API + contract + "/proofs").statusCode()).isEqualTo(404);
        assertThat(sign(owner).statusCode()).isEqualTo(404);
        assertThat(put(owner, API + contract + "/proofs", "{\"clauses\":[]}").statusCode()).isEqualTo(404);
    }

    private String body(String basis, String price, String line, String version) {
        return "{\"reference\":\"ST-A-1\",\"title\":\"Pose du réseau\",\"projectId\":\"" + site + "\",\"partyId\":\"" + st + "\",\"signedOn\":null,\"priceBasis\":\"" + basis
                + "\",\"vatRate\":19,\"retentionRate\":5,\"advanceCapRate\":10,\"supplyRule\":\"ASK\",\"lines\":[{\"id\":" + line
                + ",\"designation\":\"Pose PEHD\",\"unit\":\"ml\",\"quantity\":1000,\"unitPrice\":" + price + ",\"articleId\":\"" + article + "\"}],\"version\":" + version + "}";
    }

    private void change(String approval, LocalDate approvedOn, UUID payee, String below, List<String> clauses) {
        ok(put(owner, API + contract + "/proofs", "{\"approval\":" + quoted(approval) + ",\"approvedOn\":" + quoted(approvedOn) + ",\"payeeId\":" + quoted(payee) + ",\"belowClientPct\":" + below
                + ",\"clauses\":[" + String.join(",", clauses.stream().map(SignedContractTest::quoted).toList()) + "]}"));
    }

    private static String quoted(Object o) { return o == null ? "null" : "\"" + o + "\""; }

    private List<String> codes() { return JsonPath.read(ok(get(owner, API + contract + "/proofs")), "$.points[*].code"); }

    private HttpResponse<String> sign(String session) { return post(session, API + contract + "/proofs/sign", "{\"signedOn\":\"" + today + "\"}"); }

    private String attachment(String session) {
        return JsonPath.read(ok(post(session, API + contract + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\"" + lines.getFirst() + "\",\"quantity\":100}]}")), "$.id");
    }

    private HttpResponse<String> validate(String session, String attachment, String reason) {
        return post(session, API + "attachments/" + attachment + "/validate?version=0", reason == null ? "" : "{\"reason\":\"" + reason + "\"}");
    }
}
