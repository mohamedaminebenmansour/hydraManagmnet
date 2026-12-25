package tn.hydra.subcontract;

import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.stock.holder.HandsQuery;

/** T144 (EM7): GET /api/subcontracts/{id}/hands, the material he has not explained, on his account. The one who pays him has not always the right to see the stock. */
@RestController
public class ContractHandsController {

    private final HandsQuery hands;
    private final SubcontractAccess access;

    public ContractHandsController(HandsQuery hands, SubcontractAccess access) {
        this.hands = hands;
        this.access = access;
    }

    @GetMapping("/api/subcontracts/{id}/hands")
    @PreAuthorize("hasAuthority('PERM_SUBCONTRACT_READ')")
    public HandsQuery.Summary hands(@PathVariable UUID id, Authentication auth) {
        SubcontractAccess.Header h = access.header(access.me(auth), id, SubcontractAccess.READ);
        return hands.of(access.me(auth).getOrgId(), h.projectId(), h.partyId());
    }
}
