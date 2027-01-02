package tn.hydra.cash.rib;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** V1.5 (D145): RIB of a third party. The number is complete only for who prepares, approves or posts payments. */
@RestController
public class PartyRibController {

    private final PartyRibService ribs;

    public PartyRibController(PartyRibService ribs) {
        this.ribs = ribs;
    }

    @GetMapping("/api/parties/{id}/rib")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public PartyRibService.RibState state(@PathVariable UUID id, Authentication auth) {
        return ribs.state(auth, id);
    }

    @PostMapping("/api/parties/{id}/rib")
    @PreAuthorize("hasAnyAuthority('PERM_PARTY_MANAGE', 'PERM_CASH_POST')")   // a proposal pays nobody: T19 needs a second person
    public PartyRibService.RibState propose(@PathVariable UUID id, @RequestBody PartyRibService.ProposeRequest req,
                                            Authentication auth) {
        return ribs.propose(auth, id, req);
    }

    @PostMapping("/api/party-ribs/{ribId}/decide")
    @PreAuthorize("hasAuthority('PERM_RIB_APPROVE')")
    public PartyRibService.RibState decide(@PathVariable UUID ribId, @RequestBody PartyRibService.DecideRequest req,
                                           Authentication auth) {
        return ribs.decide(auth, ribId, req);
    }

    @PostMapping("/api/party-ribs/{ribId}/cancel")
    @PreAuthorize("hasAnyAuthority('PERM_PARTY_MANAGE', 'PERM_CASH_POST')")   // a proposal pays nobody: T19 needs a second person
    public PartyRibService.RibState cancel(@PathVariable UUID ribId, Authentication auth) {
        return ribs.cancel(auth, ribId);
    }

    @GetMapping("/api/cash/movements/{id}/rib")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public PartyRibService.PaymentRib forMovement(@PathVariable UUID id, Authentication auth) {
        return ribs.forMovement(auth, id);
    }

    /** T461: the account of a transfer that waits was checked. */
    @PostMapping("/api/cash/movements/{id}/account-check")
    @PreAuthorize("hasAnyAuthority('PERM_RIB_APPROVE', 'PERM_CASH_POST')")
    public PartyRibService.PaymentRib answer(@PathVariable UUID id, @RequestBody PartyRibService.AccountAnswer req, Authentication auth) {
        return ribs.answer(auth, id, req);
    }
}
