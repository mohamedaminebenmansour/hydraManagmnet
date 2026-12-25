package tn.hydra.cash.circuit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T174, DP-N: « le travail est fait » is not asked twice when a validated attachement or a clean delivery already says it. Invented data only. */
class WorkProofTest extends WebCompany {

    private String chef, finance, contract, line;
    private UUID st;

    @BeforeEach
    void people() {
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A')", org);
        chef = member("CHEF_PROJET", site);
        finance = signIn(user("FINANCE", false));
        choose("EQUILIBREE");
        st = party("SUB", "ST-1");
        contract = text(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"ST-A-1\",\"title\":\"Tranchée\",\"projectId\":\"" + site + "\",\"partyId\":\"" + st
                + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":0,\"advanceCapRate\":10,\"supplyRule\":\"ASK\",\"note\":null,"
                + "\"lines\":[{\"designation\":\"Tranchée\",\"unit\":\"m³\",\"quantity\":5000,\"unitPrice\":10}]}")), "$.id");
        line = text(ok(get(gerant, "/api/subcontracts/" + contract)), "$.lines[0].id");
    }

    /** 400 m3 at 10 = 4 000 validated by the chef de projet. */
    @Test
    void validatedWork_saysIt_onceForItsAmountOnly() {
        String draft = text(ok(post(chef, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\"" + line + "\",\"quantity\":400}]}")), "$.id");
        assertThat(steps(ask(st, 1500, null, false))).as("not validated yet").containsExactly("SERVICE PENDING");
        jdbc.update("update process_instance set status = 'CANCELLED' where org_id = ?", org);
        ok(post(chef, "/api/subcontracts/attachments/" + draft + "/validate?version=0", "{}"));

        assertThat(ok(get(finance, "/api/cash/operations/check?kind=OUT&amount=3000&date=" + today + "&fromPotId=" + bank + "&projectId=" + site + "&partyId=" + st + "&paymentMode=VIREMENT")))
                .contains("déjà dit : Attachement n° 1 validé par");
        String p = ask(st, 3000, null, false);
        assertThat(steps(p)).containsExactly("SERVICE DONE", "POST PENDING");
        assertThat(jdbc.queryForObject("select s.comment from process_step_instance s join process_instance i on i.id = s.instance_id where i.subject_id = ?::uuid and s.step_key = 'SERVICE'", String.class, p))
                .startsWith("Attachement n° 1 validé par");
        assertThat(steps(ask(st, 1000.001, null, false))).as("3 000 already asked: 1 000 of work is left").containsExactly("SERVICE PENDING");
    }

    /** An advance has no work behind it; « Stricte » always asks; another person is not covered by this work. */
    @Test
    void anAdvance_theStrictCircuit_andSomebodyElse_areAlwaysAsked() {
        String a = text(ok(post(chef, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\"" + line + "\",\"quantity\":900}]}")), "$.id");
        ok(post(chef, "/api/subcontracts/attachments/" + a + "/validate?version=0", "{}"));
        assertThat(steps(ask(st, 1200, null, true))).containsExactly("SERVICE PENDING");
        assertThat(steps(ask(party("SUB", "ST-2"), 1200, null, false))).containsExactly("SERVICE PENDING");
        choose("STRICTE");
        assertThat(steps(ask(st, 1300, null, false))).containsExactly("SERVICE PENDING");
    }

    /** Goods received and invoiced without a difference; with a difference, the chantier is asked. */
    @Test
    void aCleanDelivery_saysIt_aDifferenceDoesNot() {
        UUID supplier = party("SUPPLIER", "F-1"), boss = jdbc.queryForObject("select id from app_user where org_id = ? and is_owner limit 1", UUID.class, org), store = UUID.randomUUID(), bl = UUID.randomUUID();
        jdbc.update("insert into stock_location (id, org_id, type, code, name, created_by) values (?, ?, 'CENTRAL', 'DEP', 'Dépôt', ?)", store, org, boss);
        jdbc.update("insert into bon_livraison (id, org_id, project_id, supplier_party_id, status, reference, received_at, location_id, created_by) values (?, ?, ?, ?, 'POSTED', 'BL-7', now(), ?, ?)", bl, org, site, supplier, store, boss);
        assertThat(steps(ask(supplier, 3000, invoice(supplier, bl, boss, null), false))).containsExactly("SERVICE DONE", "POST PENDING");
        assertThat(steps(ask(supplier, 3000, invoice(supplier, bl, boss, "Prix accepté au téléphone"), false))).containsExactly("SERVICE PENDING");
    }

    private UUID invoice(UUID supplier, UUID bl, UUID by, String gap) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into facture (id, org_id, project_id, supplier_party_id, bl_id, status, reference, amount_ht, amount_tva, amount_ttc, match_reason, created_by) values (?, ?, ?, ?, ?, 'VALIDATED', ?, 3000, 0, 3000, ?, ?)",
                id, org, site, supplier, bl, "FA-" + id, gap, by);
        return id;
    }

    private void choose(String model) { ok(put(gerant, "/api/cash/pay-circuit", "{\"model\":\"" + model + "\"}")); }

    private String ask(UUID who, double amount, UUID invoice, boolean advance) {
        return text(ok(post(finance, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":" + String.format(java.util.Locale.ROOT, "%.3f", amount) + ",\"date\":\"" + today
                + "\",\"fromPotId\":\"" + bank + "\",\"projectId\":\"" + site + "\",\"partyId\":\"" + who + "\",\"label\":\"Travail\",\"paymentMode\":\"VIREMENT\",\"paymentRef\":\"V-" + UUID.randomUUID() + "\""
                + (invoice == null ? ",\"noInvoiceReason\":\"Facture à venir\"" : ",\"factureId\":\"" + invoice + "\"") + (advance ? ",\"moneyKind\":\"ADVANCE\"" : "") + "}")), "$.id");
    }

    private List<String> steps(String payment) {
        return jdbc.queryForList("select s.step_key || ' ' || s.status from process_instance i join process_step_instance s on s.instance_id = i.id where i.subject_id = ?::uuid order by s.step_order", String.class, payment);
    }
}
