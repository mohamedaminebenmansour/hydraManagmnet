package tn.hydra.subcontract;

import java.util.List;
import java.util.UUID;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.document.service.DownloadFile;

/**
 * T434: « Voir la preuve » on each line of the account of a subcontractor. HTTP only.
 *   GET /api/subcontracts/{id}/evidence          what is behind each line
 *   GET /api/subcontracts/{id}/evidence/{documentId}   one of these files
 */
@RestController
@RequestMapping("/api/subcontracts/{id}/evidence")
@PreAuthorize("hasAuthority('PERM_SUBCONTRACT_READ')")
public class LineEvidenceController {

    private final SubcontractAccess access;
    private final LineEvidence evidence;

    public LineEvidenceController(SubcontractAccess access, LineEvidence evidence) {
        this.access = access;
        this.evidence = evidence;
    }

    @GetMapping
    public List<LineEvidence.Evidence> all(@PathVariable UUID id, Authentication auth) { return evidence.of(access.me(auth), id); }

    @GetMapping("/{documentId}")
    public ResponseEntity<Resource> file(@PathVariable UUID id, @PathVariable("documentId") UUID file, Authentication auth) {
        DownloadFile f = evidence.file(access.me(auth), id, file);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.contentType())).cacheControl(CacheControl.noStore()).header("Content-Disposition", "inline").body(f.resource());
    }
}
