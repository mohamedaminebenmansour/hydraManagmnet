package tn.hydra.voice;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import tn.hydra.answer.SoundStore;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.service.FileStorage;
import tn.hydra.document.service.LocalFileStorage;
import tn.hydra.document.service.StorageStatusService;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** T186 (docs/modules/field/sons-gardes.md): SK5, SK6 and SK8, without a server. */
class SoundStoreTest {

    private static final byte[] SOUND = "OggS une voix".getBytes();
    private static final String SHA = SoundStore.sha256(SOUND);
    private final UUID org = UUID.randomUUID(), id = UUID.randomUUID();

    @TempDir
    Path folder;

    @Test
    void aSoundIsReadAsItWasSaid_andAChangedFileIsNeverPlayed() throws Exception {
        SoundStore store = store(new LocalFileStorage(folder.toString()), true);
        String key = store.put(org, id, SOUND, "audio/ogg", SHA);
        assertThat(key).isEqualTo("org/" + org + "/voix/" + id);
        assertThat(store.read(null, key, SHA)).isEqualTo(SOUND);
        Files.write(folder.resolve(key), "OggS une autre".getBytes());
        assertThatThrownBy(() -> store.read(null, key, SHA)).isInstanceOf(BusinessRuleException.class).hasMessageContaining("perdu ou abîmé");
        assertThat(store.delete(key)).isTrue();
        assertThatThrownBy(() -> store.read(null, key, SHA)).isInstanceOf(BusinessRuleException.class);
        assertThat(store.read(SOUND, null, SHA)).isEqualTo(SOUND);
    }

    @Test
    void onAStorageThatDoesNotLast_theSoundStaysInTheDatabase() {
        assertThat(store(new LocalFileStorage(folder.toString()), false).put(org, id, SOUND, "audio/ogg", SHA)).isNull();
        assertThat(folder).isEmptyDirectory();
    }

    @Test
    void aStorageThatRefuses_orGivesSomethingElse_isNotTrusted() {
        FileStorage full = mock(FileStorage.class), liar = mock(FileStorage.class);
        doThrow(new IllegalStateException("disk full")).when(full).save(any(), any(), any());
        when(liar.load(any())).thenReturn("OggS".getBytes());
        for (FileStorage s : new FileStorage[] {full, liar}) assertThat(store(s, true).put(org, id, SOUND, "audio/ogg", SHA)).isNull();
    }

    private static SoundStore store(FileStorage storage, boolean lasts) {
        return new SoundStore(storage, new StorageStatusService(new MockEnvironment().withProperty("hydra.storage.persistent", String.valueOf(lasts)), null));
    }
}
