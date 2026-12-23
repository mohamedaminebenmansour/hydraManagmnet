package tn.hydra.document.service;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.document.domain.DocType;
import tn.hydra.exception.BadRequestException;

import java.io.IOException;
import java.util.Set;
import java.util.UUID;

/** The scan of a paper written on a screen of HYDRA (PV d'essai, signed attachement, signed contract): filed in the chantier's folder. The caller has checked the right on the paper. */
@Component
public class PaperFiling {

    private static final Set<String> FILES = Set.of("pdf", "png", "jpg", "jpeg", "webp");

    private final DocumentService documents;
    private final FolderFilingService folders;

    public PaperFiling(DocumentService documents, FolderFilingService folders) {
        this.documents = documents;
        this.folders = folders;
    }

    public UUID file(Authentication auth, UUID projectId, String folder, String title, DocType type, MultipartFile file) {
        if (file == null || file.isEmpty() || !FILES.contains(FilenameBuilder.extension(file.getOriginalFilename()))) {
            throw new BadRequestException("FILE_TYPE_NOT_ALLOWED", "Choisissez une photo ou un PDF.");
        }
        try {
            return documents.fileForPayment(auth, folders.folderFor(projectId, folder), title, type, file.getOriginalFilename(), file.getBytes(), file.getContentType()).id();
        } catch (IOException e) {
            throw new BadRequestException("FILE_UNREADABLE", "Fichier illisible");
        }
    }
}
