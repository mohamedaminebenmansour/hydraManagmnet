package tn.hydra.cash.operation;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** GET /api/cash/movements/{id}/chain: where the operation comes from and where the money is (T69). */
@RestController
public class MoneyChainController {

    private final MoneyChain chain;

    public MoneyChainController(MoneyChain chain) {
        this.chain = chain;
    }

    @PreAuthorize("hasAnyAuthority('PERM_CASH_READ', 'PERM_CASH_DRAFT', 'PERM_CASH_SUBMIT')")
    @GetMapping("/api/cash/movements/{id}/chain")
    public List<MoneyChain.Link> chain(@PathVariable UUID id, Authentication auth) {
        return chain.of(auth, id);
    }
}
