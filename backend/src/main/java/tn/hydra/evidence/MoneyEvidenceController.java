package tn.hydra.evidence;

import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.evidence.MoneyEvidence.Kind;
import tn.hydra.subcontract.LineEvidence.Evidence;

import java.util.List;
import java.util.UUID;

/**
 * T452. For each kind of line, its own address and its own right; then each line asks again (MoneyEvidence): a line that this person does not read is not in the answer.
 *   GET /api/evidence/invoices?ids=      GET /api/evidence/invoices/{factureId}/{documentId}
 *   GET /api/evidence/operations?ids=    GET /api/evidence/operations/{movementId}/{documentId}
 *   GET /api/evidence/bills?ids=         GET /api/evidence/bills/{decompteId}/{documentId}
 */
@RestController
@RequestMapping("/api/evidence")
public class MoneyEvidenceController {

    private static final String INVOICES = "hasAnyAuthority('PERM_INVOICE_READ', 'PERM_CASH_SUBMIT')", OPERATIONS = "hasAuthority('PERM_CASH_READ')", BILLS = "hasAuthority('PERM_MARKET_READ')";

    private final MoneyEvidence evidence;

    public MoneyEvidenceController(MoneyEvidence evidence) {
        this.evidence = evidence;
    }

    @GetMapping("/invoices")
    @PreAuthorize(INVOICES)
    public List<Evidence> invoices(@RequestParam List<UUID> ids, Authentication auth) { return evidence.of(auth, Kind.INVOICE, ids); }

    @GetMapping("/operations")
    @PreAuthorize(OPERATIONS)
    public List<Evidence> operations(@RequestParam List<UUID> ids, Authentication auth) { return evidence.of(auth, Kind.OPERATION, ids); }

    @GetMapping("/bills")
    @PreAuthorize(BILLS)
    public List<Evidence> bills(@RequestParam List<UUID> ids, Authentication auth) { return evidence.of(auth, Kind.BILL, ids); }

    @GetMapping("/invoices/{factureId}/{documentId}")
    @PreAuthorize(INVOICES)
    public ResponseEntity<Resource> invoice(@PathVariable UUID factureId, @PathVariable UUID documentId, Authentication auth) { return file(auth, Kind.INVOICE, factureId, documentId); }

    @GetMapping("/operations/{movementId}/{documentId}")
    @PreAuthorize(OPERATIONS)
    public ResponseEntity<Resource> operation(@PathVariable UUID movementId, @PathVariable UUID documentId, Authentication auth) { return file(auth, Kind.OPERATION, movementId, documentId); }

    @GetMapping("/bills/{decompteId}/{documentId}")
    @PreAuthorize(BILLS)
    public ResponseEntity<Resource> bill(@PathVariable UUID decompteId, @PathVariable UUID documentId, Authentication auth) { return file(auth, Kind.BILL, decompteId, documentId); }

    private ResponseEntity<Resource> file(Authentication auth, Kind kind, UUID line, UUID document) {
        DownloadFile f = evidence.file(auth, kind, line, document);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.contentType())).cacheControl(CacheControl.noStore()).header("Content-Disposition", "inline").body(f.resource());
    }
}
