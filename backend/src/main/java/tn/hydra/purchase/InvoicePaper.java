package tn.hydra.purchase;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.FolderFilingService;
import tn.hydra.document.service.PaperFiling;
import tn.hydra.stock.StockService;

import java.util.UUID;

/** T362: the paper of an invoice, joined on its page by who writes invoices. The right is the one of the invoice, not the one of the folder: a button that is shown works. */
@Service
public class InvoicePaper {

    private final FactureService invoices;
    private final StockService folders;
    private final FolderFilingService filing;
    private final PaperFiling papers;

    public InvoicePaper(FactureService invoices, StockService folders, FolderFilingService filing, PaperFiling papers) {
        this.filing = filing;
        this.invoices = invoices;
        this.folders = folders;
        this.papers = papers;
    }

    @Transactional
    public Object join(Authentication auth, UUID invoice, MultipartFile file) {
        FactureService.FactureResponse f = invoices.detail(auth, invoice);                       // 404 for another company or another chantier, before a file is stored
        if (f.documentId() != null) throw new BusinessRuleException("FACTURE_DOCUMENT_ALREADY_LINKED", "Cette facture a déjà son papier.");
        filing.folderFor(f.projectId(), "05_ACHAT");                                              // a chantier that nobody opened yet has no folder: it is made now
        UUID folder = (UUID) folders.ensureStockFolder(auth, f.projectId(), "FACTURE").get("folderId");
        UUID document = papers.file(auth, folder, "Facture " + (f.reference() == null ? "sans numéro" : f.reference()), DocType.FACTURE, file);
        return invoices.linkDocument(auth, invoice, new FactureService.LinkDocumentRequest(document));
    }
}
