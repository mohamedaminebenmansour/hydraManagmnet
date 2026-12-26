package tn.hydra.voice;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.exception.BadRequestException;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T176: the limits of a message, before anything is written. */
class VoicePartsTest {

    private final VoiceParts parts = new VoiceParts(null, null, null);

    private static MultipartFile ogg(int size) {
        byte[] b = Arrays.copyOf(new byte[] {'O', 'g', 'g', 'S'}, size);
        return new MockMultipartFile("files", "voix.opus", null, b);
    }

    @Test
    void twoMegabytes_isTheMost() {
        assertThat(parts.read(List.of(ogg(2 * 1024 * 1024))).getFirst().type()).isEqualTo("audio/ogg");
        assertThatThrownBy(() -> parts.read(List.of(ogg(2 * 1024 * 1024 + 1)))).isInstanceOf(BadRequestException.class).hasMessageContaining("2 Mo");
    }

    @Test
    void tenFiles_andNoneEmpty() {
        assertThat(parts.read(Collections.nCopies(10, ogg(20)))).hasSize(10);
        assertThatThrownBy(() -> parts.read(Collections.nCopies(11, ogg(20)))).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> parts.read(List.of(ogg(0)))).isInstanceOf(BadRequestException.class);
    }
}
