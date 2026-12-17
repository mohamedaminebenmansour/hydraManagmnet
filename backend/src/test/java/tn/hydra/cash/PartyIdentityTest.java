package tn.hydra.cash;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** F4 (CEN-01): which third-party names are the same company. Pure Java, no database. */
class PartyIdentityTest {

    @Test
    void legalFormsAccentsAndCase_doNotMatter() {
        assertThat(PartyIdentity.nameKey("STE BEN SALAH SARL")).isEqualTo("ben salah");
        assertThat(PartyIdentity.nameKey("Sté Ben Salah")).isEqualTo("ben salah");
        assertThat(PartyIdentity.nameKey("Société  Ben-Salah & Fils")).isEqualTo("ben salah");
        assertThat(PartyIdentity.nameKey("ÉTS Hydro Sud SA")).isEqualTo("hydro sud");
        assertThat(PartyIdentity.nameKey("SARL")).isEqualTo("sarl");   // only a legal form: kept as is
        assertThat(PartyIdentity.similarity(PartyIdentity.nameKey("STE BEN SALAH SARL"),
                PartyIdentity.nameKey("Sté Ben Salah"))).isEqualTo("Même nom");
    }

    @Test
    void closeNames_areProposed_unrelatedOnesAreNot() {
        assertThat(PartyIdentity.similarity("ben salah", "ben salah travaux")).isEqualTo("Nom proche");
        assertThat(PartyIdentity.similarity("hydro mediterranee", "hydro mediteranee")).isEqualTo("Nom proche");
        assertThat(PartyIdentity.similarity("ben salah", "ben ali")).isNull();
        assertThat(PartyIdentity.similarity("sud", "travaux sud")).as("one short word is not enough").isNull();
        assertThat(PartyIdentity.similarity("", "ben salah")).isNull();
    }
}
