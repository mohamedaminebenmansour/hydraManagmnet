package tn.hydra.common;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** T392: one sentence, the same everywhere. The phone has the same words in its French file (`proof*`). */
class PhotoProofTest {

    private static final Timestamp SAID = at("2026-12-24T07:42:00Z"), GOT = at("2026-12-24T07:45:00Z");

    private static Timestamp at(String s) { return Timestamp.from(Instant.parse(s)); }

    @Test
    void takenInHydra_withItsTwoHoursAndItsPosition() {
        assertThat(PhotoProof.words(false, SAID, GOT, true, new BigDecimal("8.2"), false, 3)).isEqualTo("Prise dans HYDRA le 24/12/2026 à 08:42, reçue à 08:45. Position à 9 m près.");
        assertThat(PhotoProof.words(false, SAID, at("2026-12-26T06:00:00Z"), true, null, false, null)).isEqualTo("Prise dans HYDRA le 24/12/2026 à 08:42, reçue le 26/12/2026 à 07:00. Position sans précision connue.");
    }

    @Test
    void withoutPosition_orAFalseOne_itIsSaid_neverRefused() {
        assertThat(PhotoProof.words(false, SAID, GOT, false, null, false, null)).endsWith("Sans position.");
        assertThat(PhotoProof.words(false, SAID, GOT, true, BigDecimal.ONE, true, null)).endsWith("Position simulée, à vérifier.");
        assertThat(PhotoProof.words(false, SAID, GOT, false, null, false, -7200)).endsWith("Heure du téléphone à vérifier.");
    }

    @Test
    void aFileOfTheOffice_neverPassesForAPhotoTakenOnSite() {
        assertThat(PhotoProof.words(true, SAID, GOT, true, BigDecimal.ONE, false, null)).isEqualTo("Fichier ajouté au bureau le 24/12/2026 à 08:45.");
        assertThat(PhotoProof.words(true, SAID, null, false, null, false, null)).isEqualTo("Fichier ajouté au bureau.");
    }
}
