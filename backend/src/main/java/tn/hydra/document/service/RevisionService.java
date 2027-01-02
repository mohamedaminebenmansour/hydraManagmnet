package tn.hydra.document.service;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.document.domain.DocFolder;
import tn.hydra.document.domain.DocStatus;
import tn.hydra.document.domain.Document;
import tn.hydra.document.domain.DocumentRevision;
import tn.hydra.document.dto.DocumentMapper;
import tn.hydra.document.dto.RevisionResponse;
import tn.hydra.document.repository.DocumentRepository;
import tn.hydra.document.repository.DocumentRevisionRepository;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@Service
public class RevisionService {

    private final DocumentRepository documents;
    private final DocumentRevisionRepository revisions;
    private final AppUserRepository users;
    private final DocumentMapper mapper;
    private final FileStorage storage;
    private final FilenameBuilder filenameBuilder;
    private final EventLogService audit;
    private final DocumentService documentService;
    private final tn.hydra.security.FolderAccessService folderAccess;

    /** Field-injected (constructor unchanged for the unit tests that build this service by hand);
     *  null only there, so no event is published in those tests. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private tn.hydra.event.DomainEventService domainEvents;

    public RevisionService(DocumentRepository documents, DocumentRevisionRepository revisions,
                           AppUserRepository users, DocumentMapper mapper, FileStorage storage,
                           FilenameBuilder filenameBuilder, EventLogService audit,
                           DocumentService documentService,
                           tn.hydra.security.FolderAccessService folderAccess) {
        this.documents = documents; this.revisions = revisions; this.users = users;
        this.mapper = mapper; this.storage = storage; this.filenameBuilder = filenameBuilder; this.audit = audit;
        this.documentService = documentService; this.folderAccess = folderAccess;
    }

    public List<RevisionResponse> list(Authentication auth, UUID documentId) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        Document doc = assertReadable(documentId, me.getOrgId());
        folderAccess.assertAccess(me.getId(), doc.getFolder().getId(),
                tn.hydra.security.FolderAccessService.FolderAction.READ);
        return revisions.findByDocument_IdOrderByCreatedAtAsc(documentId).stream()
                .map(mapper::toRevisionResponse).toList();
    }

    @Transactional
    public RevisionResponse uploadNewRevision(Authentication auth, UUID documentId,
                                              MultipartFile file, String changeNote, String revision) {
        return add(auth, documentId, file, changeNote, revision, false);
    }

    /** T362: the next file of an import. The CALLER has checked the right to import. */
    @Transactional
    public RevisionResponse fileForImport(Authentication auth, UUID documentId, MultipartFile file, String changeNote) { return add(auth, documentId, file, changeNote, null, true); }

    private RevisionResponse add(Authentication auth, UUID documentId, MultipartFile file, String changeNote, String revision, boolean checked) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        documents.lock(documentId, me.getOrgId()); // T302: before the read, so the second person sees the revision of the first
        Document doc = documents.findByIdAndOrgId(documentId, me.getOrgId())
                .orElseThrow(() -> new ResourceNotFoundException("DOCUMENT_NOT_FOUND", "Document introuvable"));
        if (!checked) folderAccess.assertAccess(me.getId(), doc.getFolder().getId(),
                tn.hydra.security.FolderAccessService.FolderAction.UPLOAD);
        if (!checked) documentService.assertCanUpload(auth, me, doc.getFolder().getProject().getId());
        documentService.assertTakesPapers(doc.getFolder().getId());
        if (file == null || file.isEmpty())
            throw new BadRequestException("FILE_REQUIRED", "Un fichier est requis");
        FileTypes.check(file.getOriginalFilename());

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BadRequestException("FILE_UNREADABLE", "Fichier illisible");
        }

        FileContent.check(file.getOriginalFilename(), bytes);
        String revLabel = resolveRevLabel(documentId, revision);
        DocFolder folder = doc.getFolder();
        String projectCode = folder.getProject().getCode();
        String fileName = filenameBuilder.build(projectCode, doc.getDocType(),
                doc.getTitle(), revLabel, file.getOriginalFilename());
        String key = "org/" + me.getOrgId() + "/project/" + folder.getProject().getId()
                + "/" + folder.getCode() + "/doc/" + doc.getId() + "/"
                + revLabel.replace(' ', '_') + "__" + fileName;

        StoredFile stored = storage.save(key, bytes, FileTypes.of(fileName));

        DocumentRevision rev = new DocumentRevision();
        rev.setRevLabel(revLabel);
        rev.setFileName(fileName);
        rev.setStorageKey(stored.key());
        rev.setMimeType(FileTypes.of(fileName));
        rev.setSizeBytes(stored.size());
        rev.setChecksumSha256(stored.checksumSha256());
        rev.setChangeNote(changeNote);
        doc.addRevision(rev); // also updates document.currentRev
        boolean visaEnds = doc.getStatus() == DocStatus.APPROVED; // T302: the visa was for the file before
        if (visaEnds) doc.setStatus(DocStatus.DRAFT);

        documents.save(doc); // cascade persists the new revision
        audit.log("DOCUMENT_REVISION_UPLOADED", "document", doc.getId(),
                "{\"rev\":\"" + revLabel + "\"}");
        if (visaEnds) audit.log("DOCUMENT_BACK_TO_DRAFT", "document", doc.getId(), "{\"rev\":\"" + revLabel + "\"}");
        if (domainEvents != null) {
            // publish() flushes JPA first, so the new revision row (and its id) exists.
            domainEvents.publish(me.getOrgId(), tn.hydra.event.EventType.DOCUMENT_UPLOADED, "document", doc.getId(),
                    folder.getProject().getId(), tn.hydra.event.DomainEventService.payload("documentId", doc.getId(),
                            "revLabel", revLabel, "folderId", folder.getId(), "newRevision", "true"));
        }
        return mapper.toRevisionResponse(rev);
    }

    public DownloadFile download(Authentication auth, UUID documentId, UUID revisionId) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        Document doc = assertReadable(documentId, me.getOrgId());
        folderAccess.assertAccess(me.getId(), doc.getFolder().getId(),
                tn.hydra.security.FolderAccessService.FolderAction.DOWNLOAD);
        DocumentRevision rev = revisions.findById(revisionId)
                .filter(r -> r.getDocument().getId().equals(documentId))
                .orElseThrow(() -> new ResourceNotFoundException("REVISION_NOT_FOUND", "Révision introuvable"));
        return new DownloadFile(storage.loadAsResource(rev.getStorageKey()),
                rev.getFileName());
    }

    // helpers
    private Document assertReadable(UUID documentId, UUID orgId) {
        return documents.findByIdAndOrgId(documentId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("DOCUMENT_NOT_FOUND", "Document introuvable"));
    }

    /** The mark that was typed, or the next one. The caller holds the lock of the document, so nobody takes it meanwhile. */
    private String resolveRevLabel(UUID documentId, String revision) {
        List<String> used = new java.util.ArrayList<>(revisions.findByDocument_IdOrderByCreatedAtAsc(documentId).stream().map(DocumentRevision::getRevLabel).toList());
        revisions.findTopByDocument_IdOrderByCreatedAtDesc(documentId).ifPresent(last -> used.add(last.getRevLabel()));
        if (revision == null || revision.isBlank()) return RevisionNumbers.next(used);
        String label = FilenameBuilder.revision(revision);
        if (RevisionNumbers.taken(used, label)) throw new BadRequestException("REV_EXISTS", "Cette révision existe déjà");
        return label;
    }
}
