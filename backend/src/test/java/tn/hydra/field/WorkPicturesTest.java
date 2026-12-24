package tn.hydra.field;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/** T140 (docs/modules/field/images-telephone.md): the same words always give the same picture. */
class WorkPicturesTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", value = {
            "1.1 — Fourniture et pose de conduite PEHD DN 200 y compris fouille et remblai | - | layPipe",
            "Fouille en tranchée pour conduite | - | dig",
            "Remblai de tranchée | - | backfill",
            "Lit de sable | - | backfill",
            "REGARD EN BÉTON ARMÉ | - | manhole",
            "Béton pour regard | - | concrete",
            "Robinet-vanne DN 100 | - | valve",
            "Groupe électropompe | - | pump",
            "Épreuve et désinfection | - | test",
            "En terrain rocheux | Fouilles | dig",
            "Installation du chantier | Prix généraux | work",
            "- | - | work"})
    void anArticle(String label, String lot, String picture) {
        assertThat(WorkPictures.work(label, lot)).isEqualTo(picture);
        assertThat(WorkPictures.WORKS).contains(picture);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", value = {
            "Maçon | mason | Mason", "maçons | mason | Mason", "Manœuvre | labour | Labourer", "Aide maçon | mason | -", "Soudeur PEHD | pipeman | -",
            "Conducteur d'engin | digger | Machine operator", "Conducteur | driver | -", "Ferrailleur | concrete | Steel fixer", "Gardien | labour | Guard", "Équipe B | labour | -"})
    void aTrade(String name, String picture, String english) {
        WorkPictures.Trade t = WorkPictures.trade(name);
        assertThat(t.picture()).isEqualTo(picture);
        assertThat(t.en()).isEqualTo(english);
        assertThat(t.ar() == null).as("both languages or none").isEqualTo(english == null);
        assertThat(WorkPictures.TRADES).contains(picture);
    }

    @Test
    void anEmptyName_hasAPictureToo() { assertThat(WorkPictures.trade(null).picture()).isEqualTo("labour"); }
}
