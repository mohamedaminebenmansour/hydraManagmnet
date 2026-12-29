package tn.hydra.cash.decision;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.cash.CashService;
import tn.hydra.subcontract.PaidWork;
import tn.hydra.subcontract.SubcontractAccess;

import java.util.List;
import java.util.UUID;

/** T366: GET /api/cash/movements/{id}/work, the metres that a payment to a subcontractor pays, for who may read this payment. No price. */
@RestController
public class PaidWorkController {

    private final CashService cash;
    private final PaidWork work;
    private final SubcontractAccess access;

    public PaidWorkController(CashService cash, PaidWork work, SubcontractAccess access) {
        this.cash = cash;
        this.work = work;
        this.access = access;
    }

    @GetMapping("/api/cash/movements/{id}/work")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public List<PaidWork.Paper> work(@PathVariable UUID id, Authentication auth) {
        cash.getMovement(auth, id);   // the right to see this payment
        return work.of(access.me(auth).getOrgId(), List.of(id)).getOrDefault(id, List.of());
    }
}
