package tn.hydra.answer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.service.FileStorage;
import tn.hydra.document.service.StorageStatusService;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/**
 * T186 (docs/modules/field/sons-gardes.md): the only place that knows where a sound is. In a file when the storage lasts (SK6), in the database when it does not,
 * or when the storage does not answer: a voice is never refused, and never lost, because a disk is full.
 */
@Component
public class SoundStore {

    private static final Logger log = LoggerFactory.getLogger(SoundStore.class);

    private final FileStorage storage;
    private final StorageStatusService status;

    public SoundStore(FileStorage storage, StorageStatusService status) {
        this.storage = storage;
        this.status = status;
    }

    public boolean lasts() { return status.lasts(); }

    /** Written, read again and compared (SK5). The key; null when the sound must stay in the database. A refused act leaves no file. */
    public String put(UUID org, UUID id, byte[] sound, String type, String sha256) {
        if (!lasts()) return null;
        String key = "org/" + org + "/voix/" + id;
        try {
            storage.save(key, sound, type);
            if (!sha256.equals(sha256(storage.load(key)))) throw new IllegalStateException("the file is not the sound");
        } catch (RuntimeException e) {
            log.error("[VOICE] sound {} not kept as a file, it stays in the database: {}", id, e.toString());
            return null;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int done) { if (done == STATUS_ROLLED_BACK) delete(key); }
            });
        }
        return key;
    }

    /** SK8: a file that is lost, or changed outside HYDRA, is said, never played as the original. */
    public byte[] read(byte[] content, String key, String sha256) {
        if (content != null) return content;
        byte[] file = null;
        try { file = storage.load(key); } catch (RuntimeException e) { log.error("[VOICE] file {} cannot be read", key, e); }
        if (file == null || !sha256.equals(sha256(file))) {
            throw new BusinessRuleException("SOUND_UNREADABLE", "Ce son ne peut pas être lu : son fichier est perdu ou abîmé sur le serveur. Prévenez le gérant, la sauvegarde l'a peut-être encore.");
        }
        return file;
    }

    /** True when the file is gone. */
    public boolean delete(String key) {
        try { storage.delete(key); return true; } catch (RuntimeException e) { log.warn("[VOICE] file {} not deleted, tried again later", key, e); return false; }
    }

    public static String sha256(byte[] b) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b)); } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
