package tn.hydra.cash.operation;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tn.hydra.support.WebCompany;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T410 (docs/modules/letter/papiers.md DP9, DP10): a paper that ended is said before the money goes, and the company alone asks for more than a warning. Invented data only. */
class EndedPaperTest extends WebCompany {

    private void paper(UUID project, String kind, String who, LocalDate end) {
        ok(post(gerant, "/api/dated-papers", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":" + (project == null ? null : "\"" + project + "\"") + ",\"kind\":\"" + kind + "\",\"who\":\"" + who + "\",\"endsOn\":\"" + end + "\",\"version\":0}"));
    }

    private String check(UUID party, UUID project, LocalDate date) {
        return ok(get(gerant, "/api/cash/operations/check?kind=OUT&fromPotId=" + bank + "&projectId=" + project + "&partyId=" + party + "&amount=100&paymentMode=ESPECE&date=" + date));
    }

    private List<String> said(UUID party, UUID project, LocalDate date) {
        return JsonPath.<List<String>>read(check(party, project, date), "$.lines[*].text").stream().filter(t -> t.startsWith("Papier fini")).toList();
    }

    private String pay(UUID party, String reason) {
        return "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":100,\"date\":\"" + today + "\",\"fromPotId\":\"" + bank + "\",\"projectId\":\"" + site + "\",\"partyId\":\"" + party
                + "\",\"paymentMode\":\"ESPECE\",\"noInvoiceReason\":\"Journalier\"" + (reason == null ? "" : ",\"controlReason\":\"" + reason + "\"") + "}";
    }

    private void mode(String mode) { ok(put(gerant, "/api/controls/PAY_ENDED_PAPER", "{\"mode\":\"" + mode + "\",\"fromAmount\":0}")); }

    @ParameterizedTest
    @ValueSource(strings = {"SUB", "SUPPLIER"})
    void anEndedPaper_isSaidBeforeThePayment_andThePaymentGoes(String type) {
        UUID his = party(type, "ENT-PAPIER"), other = party(type, "ENT-AUTRE");
        paper(null, "INSURANCE", "ent-papier ", today.minusDays(3));
        paper(site, "SOCIAL", "ENT-PAPIER", today);
        assertThat(said(his, site, today)).singleElement().asString().contains("son assurance").doesNotContain("CNSS");
        assertThat(said(his, site, today.plusDays(1))).as("good on its last day, ended the day after").singleElement().asString().contains("son assurance").contains("son attestation CNSS");
        assertThat(said(his, otherSite, today.plusDays(1))).as("the paper of another chantier says nothing here").singleElement().asString().doesNotContain("CNSS");
        assertThat(said(his, site, today.minusDays(3))).isEmpty();
        assertThat(said(other, site, today)).isEmpty();
        ok(post(gerant, "/api/cash/operations", pay(his, null)));
        jdbc.update("update party set name = 'NOUVEAU NOM' where id = ?", his);
        assertThat(said(his, site, today)).as("the link follows the party, not its name").hasSize(1);
        jdbc.update("update dated_paper set closed_at = now() where org_id = ?", org);
        assertThat(said(his, site, today)).isEmpty();
    }

    @Test
    void theCompanyChooses_nothing_aWarning_orAReason_neverABlock() {
        UUID his = party("SUB", "ENT-PAPIER");
        paper(null, "TAX", "ENT-PAPIER", today.minusDays(1));
        assertThat(ok(get(gerant, "/api/controls"))).contains("PAY_ENDED_PAPER");
        refused(put(gerant, "/api/controls/PAY_ENDED_PAPER", "{\"mode\":\"BLOCK\",\"fromAmount\":0}"), 400, "CONTROL_NEVER_BLOCKS");
        mode("REASON");
        assertThat(post(gerant, "/api/cash/operations", pay(his, null)).statusCode()).as("the reason is asked").isBetween(400, 409);
        assertThat(jdbc.queryForObject("select count(*) from cash_movement where org_id = ? and party_id = ?", Integer.class, org, his)).isZero();
        ok(post(gerant, "/api/cash/operations", pay(his, "Le nouveau papier arrive demain")));
        mode("OFF");
        assertThat(said(his, site, today)).isEmpty();
    }

    /** Two parties have the same name: HYDRA does not choose which one owns the paper, so both payments are warned. Another company never is. */
    @Test
    void twoWithTheSameName_areBothWarned_andAnotherCompanyNever() {
        UUID one = party("SUPPLIER", "MEME NOM"), two = party("SUB", "MEME NOM");
        paper(null, "INSURANCE", "MEME NOM", today.minusDays(1));
        assertThat(jdbc.queryForObject("select count(party_id) from dated_paper where org_id = ?", Integer.class, org)).isZero();
        assertThat(said(one, site, today)).hasSize(1);
        assertThat(said(two, site, today)).hasSize(1);
        UUID far = id("insert into organization (name) values ('Autre société') returning id");
        UUID foreign = id("insert into party (org_id, type, name) values (?, 'SUB', 'ENT-LOIN') returning id", far);
        paper(null, "INSURANCE", "ENT-LOIN", today.minusDays(1));
        assertThat(jdbc.queryForObject("select count(*) from dated_paper where org_id = ? and party_id = ?", Integer.class, org, foreign)).isZero();
    }
}
