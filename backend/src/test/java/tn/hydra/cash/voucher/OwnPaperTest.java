package tn.hydra.cash.voucher;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

/** T432 (docs/modules/cash/bon-a-la-main.md, OP1 to OP7): a company that writes its own bon has one number for one payment, its own. Invented data only. */
class OwnPaperTest extends WebCompany {

    private UUID mason;

    @BeforeEach
    void people() { mason = party("OTHER", "MACON-1"); }

    private void choose(boolean own) {
        String s = ok(get(gerant, "/api/cash/payment-settings"));
        ok(put(gerant, "/api/cash/payment-settings", s.replaceAll("\"own\":(true|false)", "\"own\":" + own)));
    }

    private String asks(int amount, String paper, String more) {
        return ok(post(gerant, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":" + amount + ",\"date\":\"" + today + "\",\"fromPotId\":\"" + bank + "\",\"projectId\":\"" + site
                + "\",\"partyId\":\"" + mason + "\",\"paymentMode\":\"ESPECE\",\"noInvoiceReason\":\"Journalier\"" + (paper == null ? "" : ",\"voucherNo\":\"" + paper + "\"") + more + "}"));
    }

    private String card(String sent) { return ok(get(gerant, "/api/cash/vouchers/" + JsonPath.<String>read(sent, "$.id"))); }

    private static List<String> said(String sent) { return JsonPath.read(sent, "$.warnings"); }

    /** OP1: who never chose keeps the bon of HYDRA, even with a paper number typed beside it. */
    @Test
    void nothingChangesBeforeTheChoice() {
        String bon = card(asks(120, "118", ""));
        assertThat(JsonPath.<String>read(bon, "$.number")).startsWith("BP-");
        assertThat(JsonPath.<Boolean>read(bon, "$.ownPaper")).isFalse();
    }

    /** OP2: 118 is the number, in the list and in the search too; the sequence of HYDRA has no hole. */
    @Test
    void theNumberOfThePaperIsTheNumberOfTheBon() {
        String before = JsonPath.read(card(asks(110, null, "")), "$.number");
        choose(true);
        String sent = asks(120, " 118 ", ",\"paper\":true");
        assertThat(JsonPath.<String>read(card(sent), "$.number")).isEqualTo("118");
        assertThat(JsonPath.<String>read(card(sent), "$.proof")).as("a paper signed by hand, whatever the way of paying").isEqualTo("SIGNED");
        assertThat(ok(get(gerant, "/api/cash/vouchers?tab=ALL"))).contains("\"number\":\"118\"");
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, "/api/find?q=118")), "$[*].detail")).anyMatch(d -> d.contains("bon n° 118"));
        String after = JsonPath.read(card(asks(130, null, "")), "$.number");
        assertThat(Integer.parseInt(after.substring(8))).as("no number without a paper: HYDRA makes its bon, the next one").isEqualTo(Integer.parseInt(before.substring(8)) + 1);
    }

    /** OP3: without its photo it is said before and after; with it, nothing. */
    @Test
    void thePhotoIsAsked() {
        choose(true);
        String check = "/api/cash/operations/check?kind=OUT&fromPotId=" + bank + "&projectId=" + site + "&partyId=" + mason + "&amount=70&paymentMode=ESPECE&voucherNo=119";
        assertThat(ok(get(gerant, check))).contains("Le bon n° 119 est écrit à la main : joignez sa photo ou son PDF.");
        assertThat(ok(get(gerant, check + "&paper=true"))).doesNotContain("écrit à la main");
        assertThat(said(asks(70, "119", ""))).anyMatch(w -> w.contains("joignez sa photo"));
        assertThat(said(asks(75, "120", ",\"paper\":true"))).noneMatch(w -> w.contains("joignez sa photo"));
    }

    /** OP1: a page opened before this version saves its settings without the new question: the choice stays. */
    @Test
    void anOlderPageChangesNothing() {
        choose(true);
        String s = ok(get(gerant, "/api/cash/payment-settings"));
        ok(put(gerant, "/api/cash/payment-settings", s.replaceAll(",?\"own\":true", "")));
        assertThat(JsonPath.<Boolean>read(ok(get(gerant, "/api/cash/payment-settings")), "$.own")).isTrue();
    }

    /** A number with a quote in it is a number like another. */
    @Test
    void anOddNumber_isKeptAsWritten() {
        choose(true);
        assertThat(JsonPath.<String>read(card(asks(90, "12\\\"B", "")), "$.number")).isEqualTo("12\"B");
    }
}
