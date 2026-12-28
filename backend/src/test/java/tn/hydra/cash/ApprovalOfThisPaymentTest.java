package tn.hydra.cash;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** D351: an approval belongs to the payment it was made for: same amount, same person, same chantier, used once. Its number is never taken from a screen. */
class ApprovalOfThisPaymentTest extends WebCompany {

    private String finance;
    private UUID supplier;

    @BeforeEach
    void souple() {
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A')", org);
        finance = member("FINANCE", site);
        supplier = party("SUPPLIER", "F-1");
        ok(put(gerant, "/api/cash/pay-circuit", "{\"model\":\"SOUPLE\"}"));
    }

    @Test
    void theNumberOfAnApproval_isNeverAccepted() {
        String paid = ask(800);
        complete(finance, paid);
        assertThat(status(paid)).isEqualTo("POSTED");
        String body = "{\"movementType\":\"OUT\",\"amount\":60000,\"movementDate\":\"" + today + "\",\"fromPotId\":\"" + bank + "\",\"projectId\":\"" + site + "\",\"partyId\":\"" + supplier + "\",\"label\":\"X\"";
        refused(post(finance, "/api/cash/movements", body + ",\"processInstanceId\":\"" + instance(paid) + "\"}"), 409, "APPROVAL_NOT_FROM_A_SCREEN");
        String draft = text(ok(post(finance, "/api/cash/movements", body + "}")), "$.id");
        refused(post(finance, "/api/cash/movements/" + draft + "/post", "{}"), 409, "PAYMENT_REQUIRES_APPROVAL");
        ok(put(finance, "/api/cash/movements/" + draft, body + ",\"processInstanceId\":\"" + instance(paid) + "\"}"));    // unknown to a correction: no effect
        assertThat(jdbc.queryForObject("select process_instance_id from cash_movement where id = ?::uuid", UUID.class, draft)).isNull();
    }

    /** Also when the link is written by something else than a screen. */
    @Test
    void theApprovalOfAnotherPayment_postsNothing() {
        String paid = ask(800);
        complete(finance, paid);
        UUID other = id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, party_id, status, process_instance_id, created_by) "
                + "values (?, 'OUT', 800, 'TND', current_date, ?, ?, ?, 'DRAFT', ?, ?) returning id", org, bank, site, supplier, instance(paid), gerantId);
        refused(post(finance, "/api/cash/movements/" + other + "/post", "{}"), 409, "PAYMENT_REQUIRES_APPROVAL");
        assertThat(status(other.toString())).isEqualTo("DRAFT");
    }

    @Test
    void whatWasAsked_isWhatIsPaid() {
        UUID someoneElse = party("SUPPLIER", "F-2");
        changed("update cash_movement set party_id = ? where id = ?::uuid", someoneElse);
        changed("update cash_movement set project_id = ? where id = ?::uuid", otherSite);
        changed("update process_instance set asked_amount = ? where subject_id = ?::uuid", 100);                  // 100 was asked
        String same = ask(700);
        complete(finance, same);
        assertThat(status(same)).isEqualTo("POSTED");
        refused(post(finance, "/api/cash/movements/" + same + "/post", "{}"), 409, "POSTED_IMMUTABLE");            // once
    }

    private void changed(String sql, Object value) {
        String p = ask(800 + jdbc.queryForObject("select count(*) from cash_movement where org_id = ?", Integer.class, org));
        jdbc.update(sql, value, p);
        refused(post(finance, step(p) + "/complete", "{}"), 409, "PAYMENT_CHANGED");
        assertThat(status(p)).isEqualTo("DRAFT");
        assertThat(jdbc.queryForObject("select status from process_instance where id = ?", String.class, instance(p))).isEqualTo("RUNNING");
        ok(post(gerant, "/api/processes/" + instance(p) + "/cancel", "{\"reason\":\"Changé\"}"));
    }

    private String ask(double amount) {
        return text(ok(post(finance, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":" + amount + ",\"date\":\"" + today + "\",\"fromPotId\":\"" + bank
                + "\",\"projectId\":\"" + site + "\",\"partyId\":\"" + supplier + "\",\"label\":\"Tuyaux\",\"paymentMode\":\"VIREMENT\",\"paymentRef\":\"V-" + UUID.randomUUID() + "\",\"noInvoiceReason\":\"Facture à venir\"}")), "$.id");
    }

    private void complete(String who, String payment) { ok(post(who, step(payment) + "/complete", "{}")); }

    private UUID instance(String payment) { return jdbc.queryForObject("select id from process_instance where subject_id = ?::uuid", UUID.class, payment); }

    private String step(String payment) {
        return "/api/processes/" + instance(payment) + "/steps/" + jdbc.queryForObject("select id from process_step_instance where instance_id = ? and status = 'PENDING'", UUID.class, instance(payment));
    }

    private String status(String payment) { return jdbc.queryForObject("select status from cash_movement where id = ?::uuid", String.class, payment); }
}
