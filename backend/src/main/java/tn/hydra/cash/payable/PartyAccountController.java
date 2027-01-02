package tn.hydra.cash.payable;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.UUID;

/** T451: the account of a supplier. His invoices and what was paid: both rights are needed. */
@RestController
@RequestMapping("/api/parties/{id}/account")
public class PartyAccountController {

    private final PartyAccountQuery accounts;

    public PartyAccountController(PartyAccountQuery accounts) {
        this.accounts = accounts;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_INVOICE_READ') and hasAuthority('PERM_CASH_READ')")
    public PartyAccountQuery.Account read(@PathVariable UUID id, Authentication auth) { return accounts.read(auth, id); }

    @GetMapping("/compare")
    @PreAuthorize("hasAuthority('PERM_INVOICE_READ') and hasAuthority('PERM_CASH_READ')")
    public PartyAccountQuery.Compared compare(@PathVariable UUID id, @RequestParam BigDecimal balance, Authentication auth) { return accounts.compare(auth, id, balance); }
}
