package tn.hydra.subcontract;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.subcontract.SubInvoices.Answer;
import tn.hydra.subcontract.SubInvoices.Board;
import tn.hydra.subcontract.SubInvoices.Question;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * The invoice of a subcontractor (T155).
 *   GET /api/subcontracts/invoice-question?projectId&partyId&amount  before the invoice exists
 *   GET /api/subcontracts/invoices/{factureId}                       what this invoice is for
 *   PUT /api/subcontracts/invoices/{factureId}                       « Situation n° 2 », « pas encore validée », « Autre chose »
 *   GET /api/subcontracts/{id}/invoices                              the tab « Attachements »: which invoice, and what is still to receive
 */
@RestController
@RequestMapping("/api/subcontracts")
public class SubInvoiceController {

    private final SubcontractAccess access;
    private final SubInvoices invoices;

    public SubInvoiceController(SubcontractAccess access, SubInvoices invoices) {
        this.access = access;
        this.invoices = invoices;
    }

    @GetMapping("/invoice-question")
    @PreAuthorize("hasAuthority('PERM_INVOICE_WRITE')")
    public Question ask(Authentication auth, @RequestParam UUID projectId, @RequestParam UUID partyId, @RequestParam(required = false) BigDecimal amount) {
        return invoices.ask(access.me(auth), projectId, partyId, amount);
    }

    @GetMapping("/invoices/{factureId}")
    @PreAuthorize("hasAuthority('PERM_INVOICE_READ')")
    public Question of(Authentication auth, @PathVariable UUID factureId) {
        return invoices.of(access.me(auth), factureId);
    }

    @PutMapping("/invoices/{factureId}")
    @PreAuthorize("hasAuthority('PERM_INVOICE_WRITE')")
    public Question answer(Authentication auth, @PathVariable UUID factureId, @RequestBody Answer answer) {
        return invoices.answer(access.me(auth), factureId, answer);
    }

    @GetMapping("/{id}/invoices")
    @PreAuthorize("hasAuthority('PERM_SUBCONTRACT_READ')")
    public Board board(Authentication auth, @PathVariable UUID id) {
        return invoices.board(access.me(auth), id);
    }
}
