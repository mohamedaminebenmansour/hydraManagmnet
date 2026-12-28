package tn.hydra.cash.circuit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** D354: the total that says who approves counts every payment to come, however far its date is. */
class PayTotalAheadTest extends WebCompany {

    private String finance;
    private UUID supplier;

    @BeforeEach
    void souple() {
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A')", org);
        finance = member("FINANCE", site);
        supplier = party("SUPPLIER", "F-1");
        ok(put(gerant, "/api/cash/pay-circuit", "{\"model\":\"SOUPLE\"}"));      // the gérant decides above 5 000
    }

    @Test
    void aPaymentToCome_isInTheTotalOfToday() {
        assertThat(gerantDecides(ask(4000, today.plusDays(80), site))).isFalse();
        assertThat(gerantDecides(ask(4000, today, site))).isTrue();
    }

    @Test
    void theTotalOfAPaymentToCome_countsTheOnesOfTodayAndTheOthersToCome() {
        assertThat(gerantDecides(ask(2000, today, site))).isFalse();
        assertThat(gerantDecides(ask(2000, today.plusDays(50), site))).isFalse();
        assertThat(gerantDecides(ask(2000, today.plusDays(120), site))).isTrue();
    }

    @Test
    void theScreen_saysIt_beforeSending() {
        ask(4000, today.plusDays(80), site);
        String said = ok(get(finance, "/api/cash/operations/check?kind=OUT&amount=4000&fromPotId=" + bank + "&projectId=" + site + "&partyId=" + supplier + "&date=" + today));
        assertThat(said).contains("8 000,000 TND : c'est ce total qui dit qui valide");
    }

    @Test
    void anOldPayment_anotherChantier_orAnotherCompany_staysOut() {
        assertThat(gerantDecides(ask(4000, today.minusDays(45), site))).isFalse();
        assertThat(gerantDecides(ask(4000, today.plusDays(80), otherSite))).isFalse();
        UUID mine = org, myBank = bank, mySite = site;
        openOther();
        org = mine; bank = myBank; site = mySite;
        assertThat(gerantDecides(ask(4000, today, site))).isFalse();
    }

    /** Another company with a payment to come of the same amount. */
    private void openOther() {
        UUID boss = company("SOC-B");
        UUID project = project("PRJ-A", boss);
        UUID pot = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, party_id, status, created_by) values (?, 'OUT', 4000, 'TND', current_date + 80, ?, ?, ?, 'POSTED', ?) returning id",
                org, pot, project, party("SUPPLIER", "F-1"), boss);
    }

    private String ask(int amount, LocalDate day, UUID project) {
        return text(ok(post(finance, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":" + amount + ",\"date\":\"" + day + "\",\"fromPotId\":\"" + bank
                + "\",\"projectId\":\"" + project + "\",\"partyId\":\"" + supplier + "\",\"label\":\"Tuyaux " + UUID.randomUUID() + "\",\"paymentMode\":\"VIREMENT\",\"paymentRef\":\"V-" + UUID.randomUUID()
                + "\",\"noInvoiceReason\":\"Facture à venir\",\"controlReason\":\"Deux achats différents\"}")), "$.id");
    }

    private boolean gerantDecides(String payment) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from process_instance i join process_version_step s on s.version_id = i.version_id where i.subject_id = ?::uuid and s.assignee_role = 'OWNER')",
                Boolean.class, payment));
    }
}
