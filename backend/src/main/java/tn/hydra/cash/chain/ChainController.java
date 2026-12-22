package tn.hydra.cash.chain;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** T71: the chain of a payment, of an invoice, of an order. The right of the page of the record; each step by its own right. */
@RestController
@RequestMapping("/api/chain")
public class ChainController {

    private final ChainQuery query;

    public ChainController(ChainQuery query) {
        this.query = query;
    }

    @GetMapping("/payments/{id}")
    @PreAuthorize("hasAnyAuthority('PERM_CASH_READ', 'PERM_CASH_DRAFT')")
    public ChainQuery.Chain payment(@PathVariable UUID id, Authentication auth) { return query.ofPayment(auth, id); }

    @GetMapping("/invoices/{id}")
    @PreAuthorize("hasAuthority('PERM_INVOICE_READ')")
    public ChainQuery.Chain invoice(@PathVariable UUID id, Authentication auth) { return query.ofInvoice(auth, id); }

    @GetMapping("/orders/{id}")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_READ')")
    public ChainQuery.Chain order(@PathVariable UUID id, Authentication auth) { return query.ofOrder(auth, id); }
}
