package tn.hydra.common;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PluralTest {

    @Test
    void theWordsFollowTheirCount() {
        assertThat(Plural.say("1 paiement(s) de fournisseur sans facture (1 200,000 TND).")).isEqualTo("1 paiement de fournisseur sans facture (1 200,000 TND).");
        assertThat(Plural.say("6 facture(s) du mois non validée(s) (12,500 TND).")).isEqualTo("6 factures du mois non validées (12,500 TND).");
        assertThat(Plural.say("Deux preuves : 3 écart(s) ouvert(s) ; Caisse 1 écart(s), 40,000 TND")).isEqualTo("Deux preuves : 3 écarts ouverts ; Caisse 1 écart, 40,000 TND");
        assertThat(Plural.say("11 ligne(s)")).isEqualTo("11 lignes");
    }

    @Test
    void withoutACount_nothingChanges() {
        assertThat(Plural.say("Motif(s) du refus")).isEqualTo("Motif(s) du refus");
        assertThat(Plural.say("Rien à dire.")).isEqualTo("Rien à dire.");
        assertThat(Plural.say(null)).isNull();
    }
}
