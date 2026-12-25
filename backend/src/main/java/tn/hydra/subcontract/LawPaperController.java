package tn.hydra.subcontract;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

/**
 * T166 (docs/modules/subcontract/papiers-du-sous-traitant.md).
 *   GET  /api/subcontracts/{id}/papers                         the guarantee and, for each situation, « ses ouvriers sont payés »
 *   PUT  /api/subcontracts/{id}/papers/guarantee               POST …/guarantee/file its paper
 *   PUT  /api/subcontracts/attachments/{id}/workers-paid       POST …/workers-paid/file its paper
 */
@RestController
@RequestMapping("/api/subcontracts")
public class LawPaperController {

    private static final String WRITE = "hasAuthority('PERM_SUBCONTRACT_WRITE')";

    private final LawPaperService papers;
    private final SubcontractAccess access;

    public LawPaperController(LawPaperService papers, SubcontractAccess access) {
        this.papers = papers;
        this.access = access;
    }

    @GetMapping("/{id}/papers")
    @PreAuthorize("hasAuthority('PERM_SUBCONTRACT_READ')")
    public LawPaperService.Page page(@PathVariable UUID id, Authentication auth) {
        return papers.page(access.me(auth), id);
    }

    @PutMapping("/{id}/papers/guarantee")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> guarantee(@PathVariable UUID id, @RequestBody LawPaperService.GuaranteeChange body, Authentication auth) {
        papers.guarantee(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/papers/guarantee/file")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> guaranteePaper(@PathVariable UUID id, @RequestParam MultipartFile file, Authentication auth) {
        papers.guaranteePaper(auth, access.me(auth), id, file);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/attachments/{id}/workers-paid")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> workers(@PathVariable UUID id, @RequestBody LawPaperService.WageChange body, Authentication auth) {
        papers.workers(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/attachments/{id}/workers-paid/file")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> workersPaper(@PathVariable UUID id, @RequestParam MultipartFile file, Authentication auth) {
        papers.workersPaper(auth, access.me(auth), id, file);
        return ResponseEntity.noContent().build();
    }
}
