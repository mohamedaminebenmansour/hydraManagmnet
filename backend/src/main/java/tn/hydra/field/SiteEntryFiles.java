package tn.hydra.field;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.dto.DocumentResponse;
import tn.hydra.document.service.DocumentService;
import tn.hydra.document.service.FileStorage;
import tn.hydra.document.service.FolderFilingService;
import tn.hydra.user.AppUser;

import java.util.Map;
import java.util.UUID;

/** The photos and the voice of an entry: each one is a document of the chantier, in the folder of its kind. */
@Service
public class SiteEntryFiles {

    /** A file kept in the documents, with its print. */
    public record Kept(UUID documentId, String sha256) {}

    private final JdbcTemplate jdbc;
    private final SiteEntryQuery query;
    private final DocumentService documents;
    private final FolderFilingService folders;
    private final FileStorage storage;
    private final EntryPapers follow;

    @PersistenceContext
    private EntityManager em;

    public SiteEntryFiles(JdbcTemplate jdbc, SiteEntryQuery query, DocumentService documents, FolderFilingService folders, FileStorage storage, EntryPapers follow) {
        this.follow = follow;
        this.jdbc = jdbc;
        this.query = query;
        this.documents = documents;
        this.folders = folders;
        this.storage = storage;
    }

    /** One file of the phone, for an entry already received, decided or not. False: this file is already here. */
    @Transactional
    public boolean receive(Authentication auth, UUID entryId, UUID mediaId, boolean voice, MultipartFile f) {
        AppUser me = query.me(auth);
        if (!jdbc.queryForList("select 1 from site_media where id = ? and entry_id = ? and org_id = ?", mediaId, entryId, me.getOrgId()).isEmpty()) return false;
        add(auth, me, entryId, mediaId, false, voice, f);
        return true;
    }

    /** imported: true when the office sends it; never shown as « Prise sur place » (CAP-06). */
    void add(Authentication auth, AppUser me, UUID entryId, UUID mediaId, boolean imported, boolean voice, MultipartFile f) {
        Map<String, Object> e = jdbc.queryForMap("select project_id, kind, paper_kind, paper_ref from site_entry where id = ? and org_id = ? for no key update", entryId, me.getOrgId());
        String kind = (String) e.get("kind"), ref = (String) e.get("paper_ref");
        String title = (voice ? "Message vocal — " : "Saisie de terrain — ") + SiteEntryQuery.kindLabel(kind) + (ref == null ? "" : " — " + ref);
        String paper = (String) e.get("paper_kind"), folder = folder(kind, paper, voice);
        UUID project = (UUID) e.get("project_id");
        // T148: who may hand in a paper need not have the right to add documents; the entry was checked before it was written.
        Kept kept = "PAPER".equals(kind) ? kept(documents.fileSentPaper(auth, folders.folderFor(project, folder), title, type(kind, paper, voice), f))
                : keep(auth, project, folder, title, type(kind, paper, voice), null, f);
        jdbc.update("insert into site_media (id, org_id, entry_id, document_id, imported, kind, sha256) values (?, ?, ?, ?, ?, ?, ?)",
                mediaId, me.getOrgId(), entryId, kept.documentId(), imported, voice ? "VOICE" : "PHOTO", kept.sha256());
        if (!voice) follow.follow(me.getOrgId(), entryId);      // decided before its photo arrived: the photo follows
    }

    /** The caller has checked the right on the entry or the problem. */
    @Transactional
    public Kept keep(Authentication auth, UUID projectId, String folder, String title, DocType type, UUID ticketId, MultipartFile f) {
        return kept(documents.uploadSystemFiled(auth, folders.folderFor(projectId, folder), title, type, ticketId, f));
    }

    private Kept kept(DocumentResponse doc) {
        em.flush();
        Map<String, Object> rev = jdbc.queryForMap("select storage_key, checksum_sha256 from document_revision where document_id = ? limit 1", doc.id());
        deleteOnRollback((String) rev.get("storage_key"));
        return new Kept(doc.id(), (String) rev.get("checksum_sha256"));
    }

    private static String folder(String kind, String paper, boolean voice) {
        if (voice) return "03_EXEC.PHOTOS";
        return switch (kind) {
            case "RECEPTION" -> "05_ACHAT.BL";
            case "CASH" -> "06_FIN.PAIEMENTS";
            case "PAPER" -> "INVOICE".equals(paper) ? "06_FIN.FACTURES" : "DELIVERY".equals(paper) ? "05_ACHAT.BL" : "01_ADMIN";
            default -> "03_EXEC.PHOTOS";
        };
    }

    private static DocType type(String kind, String paper, boolean voice) {
        if (voice || "CASH".equals(kind) || "OTHER".equals(paper)) return DocType.AUTRE;
        if ("INVOICE".equals(paper)) return DocType.FACTURE;
        return "RECEPTION".equals(kind) || "DELIVERY".equals(paper) ? DocType.BON_LIVRAISON : DocType.PHOTO;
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
