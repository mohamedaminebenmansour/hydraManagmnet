package tn.hydra.purchase.agreement;

import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.common.ExcelTable;
import tn.hydra.document.service.DownloadFile;

import java.util.UUID;

/** « Agréments » (docs/modules/purchase/agrements.md). HTTP only: who reads the orders reads them, who prepares the orders writes them. */
@RestController
@RequestMapping("/api/material-approvals")
@PreAuthorize("hasAuthority('PERM_PURCHASE_READ')")
public class MaterialApprovalController {

    private final MaterialApprovals approvals;

    public MaterialApprovalController(MaterialApprovals approvals) {
        this.approvals = approvals;
    }

    @GetMapping
    public MaterialApprovals.Page page(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String state, @RequestParam(required = false) String q,
                                       @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return approvals.page(approvals.me(auth), new MaterialApprovals.Filter(projectId, state, q), page, size);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String state, @RequestParam(required = false) String q, Authentication auth) {
        return ExcelTable.file("agrements.xlsx", approvals.excel(approvals.me(auth), new MaterialApprovals.Filter(projectId, state, q)));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@RequestBody MaterialApprovals.NewLine body, Authentication auth) {
        approvals.add(approvals.me(auth), body);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void change(@PathVariable UUID id, @RequestBody MaterialApprovals.Change body, Authentication auth) {
        approvals.change(approvals.me(auth), id, body);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID id, @RequestParam int version, Authentication auth) {
        approvals.remove(approvals.me(auth), id, version);
    }

    @PostMapping(value = "/{id}/paper", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void keepPaper(@PathVariable UUID id, @RequestParam MultipartFile file, Authentication auth) {
        approvals.keepPaper(auth, id, file);
    }

    @GetMapping("/{id}/paper")
    public ResponseEntity<Resource> paper(@PathVariable UUID id, Authentication auth) {
        DownloadFile f = approvals.paper(auth, id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.contentType())).cacheControl(CacheControl.noStore()).header("Content-Disposition", "inline").body(f.resource());
    }
}
