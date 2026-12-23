package tn.hydra.document.service;

import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.document.domain.DocType;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;

import java.util.Set;
import java.util.UUID;

/**
 * T94: the paper of a record (a stamped letter, a service order, a photo of a stop): kept in the folder of the chantier, and read back through the right of the record.
 * The CALLER checks that right, for writing and for reading. A photo or a PDF only, never read by a machine (D160).
 */
@Component
public class PaperFiles {

    private static final long MAX_BYTES = 10L * 1024 * 1024;
    private static final Set<String> TYPES = Set.of("image/jpeg", "image/png", "image/webp", "application/pdf");

    private final DocumentService documents;
    private final FolderFilingService folders;
    private final FileStorage storage;
    private final JdbcTemplate jdbc;
    private final EntityManager em;

    public PaperFiles(DocumentService documents, FolderFilingService folders, FileStorage storage, JdbcTemplate jdbc, EntityManager em) {
        this.documents = documents;
        this.folders = folders;
        this.storage = storage;
        this.jdbc = jdbc;
        this.em = em;
    }

    /** folder: a stable code (V46), such as 01_ADMIN.OS. Gives the document. */
    @Transactional
    public UUID keep(Authentication auth, UUID projectId, String folder, String title, DocType type, MultipartFile file) {
        if (file == null || file.isEmpty()) throw new BadRequestException("FILE_REQUIRED", "Choisissez un fichier.");
        if (file.getContentType() == null || !TYPES.contains(file.getContentType())) throw new BadRequestException("INVALID_PHOTO_TYPE", "Seuls les fichiers JPEG, PNG, WebP et PDF sont acceptés.");
        if (file.getSize() > MAX_BYTES) throw new BadRequestException("PHOTO_TOO_LARGE", "Fichier trop lourd (10 Mo au maximum).");
        UUID id = documents.uploadSystemFiled(auth, folders.folderFor(projectId, folder), title, type, null, file).id();
        em.flush();
        jdbc.queryForList("select storage_key from document_revision where document_id = ?", String.class, id).forEach(this::deleteOnRollback);
        return id;
    }

    /** The file of a document of this company; the caller has checked the right on the record that holds it. */
    public DownloadFile open(UUID org, UUID documentId) {
        return jdbc.query("""
                select r.storage_key, r.file_name, r.mime_type from document_revision r join document d on d.id = r.document_id
                 where d.id = ? and d.org_id = ? and d.deleted_at is null order by r.id limit 1
                """, (rs, n) -> new DownloadFile(storage.loadAsResource(rs.getString(1)), rs.getString(2), rs.getString(3)), documentId, org)
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("FILE_NOT_FOUND", "Fichier introuvable."));
    }

    /** The storage has no transaction: a file of a refused upload must not stay. */
    private void deleteOnRollback(String key) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_ROLLED_BACK) return;
                try { storage.delete(key); } catch (RuntimeException ignored) { /* best effort */ }
            }
        });
    }
}
