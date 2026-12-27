package tn.hydra.cash.payable;

import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T291 (docs/product/SECOND-OPINION-2026-12-27.md): the draft that pays an invoice stays money that leaves. Invented data only. */
class PaymentStaysAPaymentTest extends WebCompany {

    @Test
    void aDraftLinkedToAnInvoice_neverBecomesMoneyIn() {
        UUID supplier = party("SUPPLIER", "FRN-A");
        UUID invoice = id("""
                insert into facture (org_id, project_id, supplier_party_id, status, reference, invoice_date, amount_ht, amount_tva, amount_ttc, created_by)
                values (?, ?, ?, 'VALIDATED', 'F-1', current_date, 700, 0, 700, ?) returning id
                """, org, site, supplier, gerantId);
        String draft = at(post(gerant, "/api/cash/movements", "{\"movementType\":\"OUT\",\"factureId\":\"" + invoice + "\"," + rest("from", supplier) + "}"), "$.id");

        refused(change(draft, "IN", "to", supplier), 409, "PAYMENT_OF_INVOICE");
        assertThat(jdbc.queryForObject("select movement_type::text from cash_movement where id = ?::uuid", String.class, draft)).isEqualTo("OUT");
        assertThat(change(draft, "OUT", "from", supplier).statusCode()).as("the same payment, corrected").isEqualTo(200);

        String free = at(post(gerant, "/api/cash/movements", "{\"movementType\":\"OUT\"," + rest("from", null) + "}"), "$.id");
        assertThat(change(free, "IN", "to", null).statusCode()).as("a draft that pays no invoice may turn").isEqualTo(200);
    }

    private HttpResponse<String> change(String draft, String type, String side, UUID party) {
        return put(gerant, "/api/cash/movements/" + draft, "{\"movementType\":\"" + type + "\"," + rest(side, party) + "}");
    }

    private String rest(String side, UUID party) {
        return "\"amount\":700,\"movementDate\":\"" + today + "\",\"" + side + "PotId\":\"" + bank + "\",\"projectId\":\"" + site + "\",\"label\":\"Essai\"" + (party == null ? "" : ",\"partyId\":\"" + party + "\"");
    }
}
