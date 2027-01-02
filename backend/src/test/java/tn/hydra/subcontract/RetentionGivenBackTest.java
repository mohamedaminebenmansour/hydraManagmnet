package tn.hydra.subcontract;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.TrenchCompany;

import java.net.http.HttpResponse;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T443 (docs/modules/subcontract/retenue-rendue.md RR1 to RR7). Contract TTC: 900 m³ at 6,000 + 900 at 20,250 = 23 625,000; done 600 m³ = 3 600,000 (15,2 %); retention 10 % = 360,000;
 * due before 3 240,000, after 3 600,000. Invented data only.
 */
class RetentionGivenBackTest extends TrenchCompany {

    private static final String API = "/api/subcontracts/";

    @BeforeEach
    void work() {
        jdbc.update("update sub_contract set price_basis = 'TTC', retention_rate = 10 where id = ?", contract);
        rule("SUB_ABOVE_SITE", "OFF");
        String paper = text(ok(post(gerant, API + contract + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\"" + hisDig + "\",\"quantity\":600}]}")), "$.id");
        ok(post(gerant, API + "attachments/" + paper + "/validate?version=0", "{}"));
    }

    private void rule(String code, String mode) { ok(put(gerant, "/api/controls/" + code, "{\"mode\":\"" + mode + "\",\"fromAmount\":0,\"limit\":null}")); }

    private int version() { return jdbc.queryForObject("select version from sub_contract where id = ?", Integer.class, contract); }

    private String body(String basis, String ref) { return "{\"receivedOn\":\"" + today + "\",\"version\":" + version() + ",\"basis\":\"" + basis + "\",\"reference\":" + (ref == null ? "null" : "\"" + ref + "\"") + "}"; }

    private HttpResponse<String> withPaper(String who, String ref) { return form(who, API + contract + "/reception/paper", "release", body("RECEPTION_DEFINITIVE", ref), "paper", "application/pdf", 1); }

    private HttpResponse<String> plain(String who, String basis, String ref) { return put(who, API + contract + "/reception", body(basis, ref)); }

    private HttpResponse<String> back(String who) { return put(who, API + contract + "/reception", "{\"receivedOn\":null,\"version\":" + version() + "}"); }

    private String page(String who) { return ok(get(who, API + contract)).replace('\u00a0', ' '); }

    private void left(String amount) { assertThat(num(page(gerant), "$.account.left")).isEqualByComparingTo(amount); }

    private List<String> waits(String who) { return JsonPath.read(ok(get(who, "/api/my-actions?size=100&type=SUB_RETENTION")), "$.items[*].subjectLabel"); }

    private String ask() { return text(page(gerant), "$.retention.last.id"); }

    /** RR1: the number alone, the file alone, a sentence: no. The guarantee by its number: yes. */
    @Test
    void thePaper_orTheGuarantee() {
        refused(plain(gerant, "RECEPTION_DEFINITIVE", "PV 12"), 409, "CONTROL_BLOCKED");
        refused(withPaper(gerant, null), 409, "CONTROL_BLOCKED");
        refused(plain(other, "RECEPTION_DEFINITIVE", "PV 12"), 409, "CONTROL_BLOCKED");
        refused(plain(gerant, "CAUTION", null), 400, "SUBCONTRACT_RELEASE_REF");
        left("3240");
        ok(plain(gerant, "CAUTION", "CB-7"));
        left("3600");
    }

    /** RR2, RR3, RR4: the chef de projet asks; nothing is owed; the gérant reads the amount, 15,2 %, the paper, and says yes. */
    @Test
    void oneAsks_theGerantConfirms() {
        assertThat(JsonPath.<Boolean>read(page(other), "$.retention.needsGerant")).isTrue();
        assertThat(JsonPath.<Boolean>read(ok(withPaper(other, "PV 12")), "$.waiting")).isTrue();
        left("3240");
        assertThat(ok(get(gerant, "/api/payables"))).doesNotContain("3600");
        String d = page(gerant);
        assertThat(num(d, "$.retention.last.amount")).isEqualByComparingTo("360");
        assertThat(num(d, "$.retention.donePercent")).isEqualByComparingTo("15.2");
        assertThat(JsonPath.<String>read(d, "$.retention.notFinished")).contains("15,2 % est fait (3 600,000 TND sur 23 625,000 TND)");
        assertThat(JsonPath.<String>read(d, "$.retention.last.documentId")).isNotNull();
        assertThat(waits(gerant)).hasSize(1).first().asString().contains("ST-A").contains("15,2 % du contrat fait");
        assertThat(waits(other)).isEmpty();
        refused(post(other, API + "reception/" + ask() + "/confirm", "{}"), 409, "SUBCONTRACT_RETENTION_GERANT");
        refused(withPaper(member("CHEF_PROJET", site), "PV 13"), 409, "SUBCONTRACT_RETENTION_ASKED");
        refused(post(boss, API + "reception/" + ask() + "/confirm", "{}"), 403, "");
        refused(post(stranger(), API + "reception/" + ask() + "/confirm", "{}"), 404, "SUBCONTRACT_NOT_FOUND");
        String id = ask();
        ok(post(gerant, API + "reception/" + id + "/confirm", "{}"));
        left("3600");
        assertThat(waits(gerant)).isEmpty();
        refused(post(gerant, API + "reception/" + id + "/confirm", "{}"), 409, "SUBCONTRACT_RETENTION_ANSWERED");
        assertThat(JsonPath.<String>read(page(other), "$.contract.releaseRef")).isEqualTo("PV 12");
    }

    /** RR3: no, with a reason; who asked may also take the question back. */
    @Test
    void refused_orWithdrawn() {
        ok(withPaper(other, "PV 12"));
        refused(post(gerant, API + "reception/" + ask() + "/refuse", "{\"reason\":\" \"}"), 400, "REASON_REQUIRED");
        ok(post(gerant, API + "reception/" + ask() + "/refuse", "{\"reason\":\"Il reste une fuite\"}"));
        assertThat(JsonPath.<String>read(page(other), "$.retention.last.answer")).isEqualTo("Il reste une fuite");
        ok(withPaper(other, "PV 12"));
        refused(post(member("CHEF_PROJET", site), API + "reception/" + ask() + "/withdraw", "{}"), 409, "SUBCONTRACT_RETENTION_OTHER");
        ok(post(other, API + "reception/" + ask() + "/withdraw", "{}"));
        left("3240");
        assertThat(waits(gerant)).isEmpty();
    }

    /** RR2: the company takes the setting away: who may validate gives it back alone, and it is written. */
    @Test
    void theSetting() {
        rule("SUB_RETENTION_GERANT", "WARN");
        assertThat(JsonPath.<Boolean>read(ok(withPaper(other, "PV 12")), "$.waiting")).isFalse();
        left("3600");
        assertThat(jdbc.queryForObject("select count(*) from control_pass where org_id = ? and code = 'SUB_RETENTION_GERANT'", Integer.class, org)).isEqualTo(1);
    }

    /** RR5: taken back while nothing of it was paid. 3 240,000 paid leaves the 360,000 whole; one more millime does not. */
    @Test
    void takenBack_whileNothingIsPaid() {
        ok(withPaper(gerant, "PV 12"));
        paid("3240.000");
        ok(back(gerant));
        left("0");
        ok(withPaper(gerant, "PV 12"));
        paid("0.001");
        refused(back(gerant), 409, "SUBCONTRACT_RETENTION_PAID");
        left("359.999");
    }

    private void paid(String amount) {
        jdbc.update("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, label, status, party_id, project_id, created_by, from_pot_id, posted_at)
                select ?, 'OUT', ?::numeric, current_date, 'Paiement', 'POSTED', c.party_id, c.project_id, ?, ?, now() from sub_contract c where c.id = ?
                """, org, amount, gerantId, pot(), contract);
    }

    private java.util.UUID pot() {
        return jdbc.queryForList("select id from cash_pot where org_id = ? limit 1", java.util.UUID.class, org).stream().findFirst()
                .orElseGet(() -> id("insert into cash_pot (org_id, type, project_id, name, holder_id) values (?, 'PROJECT', ?, 'Caisse', ?) returning id", org, site, gerantId));
    }

    /** RR6: the contract says 120 days after the réception. */
    @Test
    void theDayToGiveItBack() {
        jdbc.update("update sub_contract set retention_back_days = 120 where id = ?", contract);
        assertThat(JsonPath.<Object>read(page(gerant), "$.retention.backOn")).isNull();
        ok(withPaper(other, "PV 12"));
        assertThat(JsonPath.<String>read(page(gerant), "$.retention.backOn")).isEqualTo(today.plusDays(120).toString());
    }
}
