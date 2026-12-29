package tn.hydra.guard;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** T394 (grands-ouvrages.md GO6): « Tranchée » and « Pose » never look the same. */
class StepPicturesTest {

    @ParameterizedTest
    @CsvSource({"Tranchée, dig", "Pose, layPipe", "Essai, test", "Remblai, backfill", "Béton coulé, concrete", "Ferraillage, mason", "Pompes et équipement, pump", "Tuyauterie, layPipe", "Électricité, work", "Essai d'étanchéité, test"})
    void theBeginningOfTheName_choosesThePicture(String step, String picture) { assertThat(StepPictures.of(step)).isEqualTo(picture); }

    @Test
    void eachPicture_hasItsFileOnTheWebsite() {
        for (String p : StepPictures.KNOWN) assertThat(Files.exists(Path.of("../frontend/public/pictures/" + p + ".svg"))).as(p).isTrue();
    }
}
