package tn.hydra.subcontract;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * T167 (docs/modules/subcontract/avance-reprise.md).
 *   GET /api/subcontracts/{id}/advance               how the advance is repaid, situation by situation
 *   PUT /api/subcontracts/{id}/advance               another way (a reason once the contract is signed or used)
 *   PUT /api/subcontracts/attachments/{id}/advance   another amount for one situation, with its reason
 */
@RestController
@RequestMapping("/api/subcontracts")
public class AdvanceController {

    private static final String VALIDATE = "hasAuthority('PERM_SUBCONTRACT_VALIDATE')";

    private final AdvanceService advances;
    private final SubcontractAccess access;

    public AdvanceController(AdvanceService advances, SubcontractAccess access) {
        this.advances = advances;
        this.access = access;
    }

    @GetMapping("/{id}/advance")
    @PreAuthorize("hasAuthority('PERM_SUBCONTRACT_READ')")
    public AdvanceService.Page page(@PathVariable UUID id, Authentication auth) {
        return advances.page(access.me(auth), id);
    }

    @PutMapping("/{id}/advance")
    @PreAuthorize(VALIDATE)
    public ResponseEntity<Void> change(@PathVariable UUID id, @RequestBody AdvanceService.WayRequest body, Authentication auth) {
        advances.change(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/attachments/{id}/advance")
    @PreAuthorize(VALIDATE)
    public ResponseEntity<Void> say(@PathVariable UUID id, @RequestBody AdvanceService.StepRequest body, Authentication auth) {
        advances.say(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }
}
