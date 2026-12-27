package tn.hydra.find;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T242 (docs/modules/platform/chercher-partout.md): one box finds the record, and never names what its own page would refuse. Invented data only. */
class RecordFinderTest extends WebCompany {

    private List<String> find(String who, String q) {
        return JsonPath.read(ok(get(who, "/api/find?q=" + URLEncoder.encode(q, StandardCharsets.UTF_8))), "$[*].kind");
    }

    private String one(String who, String q, String field) {
        return JsonPath.<List<String>>read(ok(get(who, "/api/find?q=" + URLEncoder.encode(q, StandardCharsets.UTF_8))), "$[*]." + field).getFirst();
    }

    private UUID paid(UUID project, String cheque, String amount, UUID party) {
        return id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, party_id, payment_mode, payment_ref, label, status, created_by)
                values (?, 'OUT', ?::numeric, 'TND', current_date, ?, ?, ?, 'CHEQUE', ?, 'Gasoil', 'POSTED', ?) returning id""", org, amount, bank, project, party, cheque, gerantId);
    }

    @Test
    void aNumber_aName_orAnAmount_findsTheRecord() {
        UUID supplier = party("SUPPLIER", "Établissements Élan");
        UUID movement = paid(site, "CHQ-7788", "1234.500", supplier);
        id("insert into facture (org_id, project_id, supplier_party_id, status, reference, invoice_date, amount_ht, amount_tva, amount_ttc, created_by) values (?, ?, ?, 'DRAFT', 'FA_100%', current_date, 1037.395, 197.105, 1234.5, ?) returning id",
                org, site, supplier, gerantId);
        assertThat(one(gerant, "7788", "path")).isEqualTo("/tresorerie/operations/" + movement);
        assertThat(one(gerant, "7788", "detail")).contains("Établissements Élan", "réf. CHQ-7788");
        assertThat(find(gerant, "1 234,5")).as("the exact amount").containsExactly("Opération", "Facture");
        assertThat(find(gerant, "elan")).as("without the accents").containsExactly("Tiers");
        assertThat(find(gerant, "FA_100%")).containsExactly("Facture");
        assertThat(find(gerant, "FAx100")).as("« _ » is a letter, not a joker").isEmpty();
        assertThat(find(gerant, "7")).as("one letter says nothing").isEmpty();
        assertThat(find(gerant, "' or 1=1")).isEmpty();
    }

    @Test
    void nobodyFindsWhatThePageRefuses() {
        paid(otherSite, "CHQ-9911", "50", party("SUPPLIER", "FRN-9911"));
        String here = member("CONDUCTEUR", site), chief = member("CHEF_CHANTIER", site);
        assertThat(find(gerant, "9911")).containsExactly("Opération", "Tiers");
        assertThat(find(here, "9911")).as("a chantier that is not theirs").doesNotContain("Opération");
        assertThat(find(chief, "9911")).doesNotContain("Opération", "Facture", "Commande");
        assertThat(find(stranger(), "9911")).isEmpty();
    }
}
