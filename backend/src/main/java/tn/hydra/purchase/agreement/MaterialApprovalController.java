package tn.hydra.purchase.agreement;

import org.springframework.http.HttpStatus;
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
import tn.hydra.common.ExcelTable;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.UUID;

/** « Agréments » (docs/modules/purchase/agrements.md). HTTP only: who reads the orders reads them, who prepares the orders writes them. */
@RestController
@RequestMapping("/api/material-approvals")
@PreAuthorize("hasAuthority('PERM_PURCHASE_READ')")
public class MaterialApprovalController {

    private final MaterialApprovals approvals;
    private final AppUserRepository users;

    public MaterialApprovalController(MaterialApprovals approvals, AppUserRepository users) {
        this.approvals = approvals;
        this.users = users;
    }

    @GetMapping
    public MaterialApprovals.Page page(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String state, @RequestParam(required = false) String q,
                                       @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return approvals.page(me(auth), new MaterialApprovals.Filter(projectId, state, q), page, size);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String state, @RequestParam(required = false) String q, Authentication auth) {
        return ExcelTable.file("agrements.xlsx", approvals.excel(me(auth), new MaterialApprovals.Filter(projectId, state, q)));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@RequestBody MaterialApprovals.NewLine body, Authentication auth) {
        approvals.add(me(auth), body);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void change(@PathVariable UUID id, @RequestBody MaterialApprovals.Change body, Authentication auth) {
        approvals.change(me(auth), id, body);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID id, @RequestParam int version, Authentication auth) {
        approvals.remove(me(auth), id, version);
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
    }
}
