package tn.hydra.subcontract;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** T178 (docs/modules/subcontract/horloge-du-materiel.md §5): who waits for whom. HTTP only. */
@RestController
@RequestMapping("/api/subcontracts/{id}/waits")
public class WaitController {

    private final WaitService waits;
    private final SubcontractAccess access;

    public WaitController(WaitService waits, SubcontractAccess access) {
        this.waits = waits;
        this.access = access;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_SUBCONTRACT_READ')")
    public WaitService.Page page(@PathVariable UUID id, Authentication auth) { return waits.page(access.me(auth), id); }

    @PostMapping("/{request}/decide")
    @PreAuthorize("hasAuthority('PERM_SUBCONTRACT_VALIDATE')")
    public ResponseEntity<Void> decide(@PathVariable UUID id, @PathVariable UUID request, @RequestBody WaitService.DecideRequest body, Authentication auth) {
        waits.decide(access.me(auth), id, request, body);
        return ResponseEntity.noContent().build();
    }
}
