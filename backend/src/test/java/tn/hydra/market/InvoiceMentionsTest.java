package tn.hydra.market;

import org.junit.jupiter.api.Test;
import tn.hydra.market.InvoiceMentions.Client;
import tn.hydra.market.InvoiceMentions.Company;
import tn.hydra.market.InvoiceMentions.Missing;

import static org.assertj.core.api.Assertions.assertThat;

/** T35 S1 (IF7): the list names each missing field and where to complete it. No database. */
class InvoiceMentionsTest {

    private static final Company FULL = new Company("SOC-A", "0000000AAM000", "RNE-1", "1 rue A", "Ville A", "Banque X", "0".repeat(20));

    @Test
    void nothingMissing_emptyList() {
        assertThat(InvoiceMentions.missing(FULL, new Client("2 rue B", "Ville B", "1111111BBM000"))).isEmpty();
    }

    @Test
    void anEmptyClientAndNoRib_areSaid_clientFirst() {
        Company noRib = new Company("SOC-A", "0000000AAM000", "RNE-1", "1 rue A", "Ville A", "Banque X", "  ");
        assertThat(InvoiceMentions.missing(noRib, new Client(null, "", null))).containsExactly(
                new Missing("CLIENT", "adresse"), new Missing("CLIENT", "ville"), new Missing("CLIENT", "matricule fiscal"), new Missing("COMPANY", "RIB"));
    }

    @Test
    void aCompanyWithNoRecordYet_hasEverythingToFill() {
        assertThat(InvoiceMentions.missing(new Company(null, null, null, null, null, null, null), new Client("a", "b", "c")))
                .hasSize(7).allMatch(m -> m.where().equals("COMPANY"));
    }
}
