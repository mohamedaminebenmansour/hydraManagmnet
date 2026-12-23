package tn.hydra.cash;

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
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.history.Editions;

import java.util.UUID;

/** T92: roles, usual terms and blocking of a third party (PARTY_MANAGE); what an order or an invoice completes (PartyCreationRight). */
@RestController
@RequestMapping("/api/parties")
public class PartyTermsController {

    public record Block(String reason) {}

    private static final String ORDERS_TOO = "hasAnyAuthority('PERM_PARTY_MANAGE', 'PERM_PURCHASE_WRITE', 'PERM_INVOICE_WRITE')";

    private final PartyTermsService svc;
    private final Editions editions;

    public PartyTermsController(PartyTermsService svc, Editions editions) {
        this.svc = svc;
        this.editions = editions;
    }

    @GetMapping("/rights")
    @PreAuthorize("isAuthenticated()")
    public PartyTermsService.Rights rights(Authentication auth) {
        return svc.rights(auth);
    }

    @GetMapping("/{id}/terms")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public ResponseEntity<PartyTermsService.Terms> read(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(editions.read(Editions.Kind.PARTY, id, () -> svc.read(auth, id)));
    }

    @PutMapping("/{id}/terms")
    @PreAuthorize("hasAuthority('PERM_PARTY_MANAGE')")
    public ResponseEntity<PartyTermsService.Terms> save(@PathVariable UUID id, @RequestBody PartyTermsService.Request req, Authentication auth) {
        return ResponseEntity.ok(editions.save(Editions.Kind.PARTY, id, () -> svc.save(auth, id, req)));
    }

    @PostMapping("/{id}/block")
    @PreAuthorize("hasAuthority('PERM_PARTY_MANAGE')")
    public PartyTermsService.Terms block(@PathVariable UUID id, @RequestBody Block req, Authentication auth) {
        return svc.block(auth, id, req.reason());
    }

    @DeleteMapping("/{id}/block")
    @PreAuthorize("hasAuthority('PERM_PARTY_MANAGE')")
    public PartyTermsService.Terms unblock(@PathVariable UUID id, Authentication auth) {
        return svc.unblock(auth, id);
    }

    @PostMapping("/{id}/complete")
    @PreAuthorize(ORDERS_TOO)
    public PartyService.PartyResponse complete(@PathVariable UUID id, @RequestBody PartyTermsService.Missing req, Authentication auth) {
        return svc.complete(auth, id, req);
    }
}
