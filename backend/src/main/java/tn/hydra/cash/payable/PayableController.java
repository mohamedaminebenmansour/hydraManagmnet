package tn.hydra.cash.payable;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.cash.PaymentFacade;
import tn.hydra.purchase.FactureQuery;

import java.util.UUID;

/**
 * V1.3 (D143) « À payer ». Everything needs {@code CASH_SUBMIT}.
 *   GET  /api/payables?(filters)&page&size                validated invoices with something left, oldest due date first
 *   GET  /api/payables/export?(filters)                   Excel of the filtered rows
 *   POST /api/payables/{factureId}/pay                    payment request (visa) for an invoice
 *   GET  /api/payables/without-invoice(/export)           suppliers paid without an invoice
 *   POST /api/payables/without-invoice/{movementId}/link  link the payment to the invoice that has arrived
 */
@RestController
@RequestMapping("/api/payables")
public class PayableController {

    private final PayableService service;

    public PayableController(PayableService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_CASH_SUBMIT')")
    public FactureQuery.FacturePage list(
            @RequestParam(required = false) UUID projectId, @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) String due, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return service.toPay(auth, filter(projectId, supplierId, due, q), page, size);
    }

    @GetMapping("/export")
    @PreAuthorize("hasAuthority('PERM_CASH_SUBMIT')")
    public ResponseEntity<byte[]> export(
            @RequestParam(required = false) UUID projectId, @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) String due, @RequestParam(required = false) String q, Authentication auth) {
        return excel(service.exportToPay(auth, filter(projectId, supplierId, due, q)), "factures-a-payer.xlsx");
    }

    @PostMapping("/{factureId}/pay")
    @PreAuthorize("hasAuthority('PERM_CASH_SUBMIT')")
    public ResponseEntity<PaymentFacade.SubmitPaymentResponse> pay(
            @PathVariable UUID factureId, @RequestBody PayableService.PayRequest req, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.pay(auth, factureId, req));
    }

    @GetMapping("/without-invoice")
    @PreAuthorize("hasAuthority('PERM_CASH_SUBMIT')")
    public PayableService.UninvoicedPage withoutInvoice(
            @RequestParam(required = false) UUID projectId, @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return service.withoutInvoice(auth, projectId, supplierId, q, page, size);
    }

    @GetMapping("/without-invoice/export")
    @PreAuthorize("hasAuthority('PERM_CASH_SUBMIT')")
    public ResponseEntity<byte[]> exportWithoutInvoice(
            @RequestParam(required = false) UUID projectId, @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) String q, Authentication auth) {
        return excel(service.exportWithoutInvoice(auth, projectId, supplierId, q), "paiements-sans-facture.xlsx");
    }

    @PostMapping("/without-invoice/{movementId}/link")
    @PreAuthorize("hasAuthority('PERM_CASH_SUBMIT')")
    public PayableService.LinkResult link(@PathVariable UUID movementId, @RequestBody PayableService.LinkRequest req,
                                          Authentication auth) {
        return service.link(auth, movementId, req);
    }

    private static FactureQuery.Filter filter(UUID projectId, UUID supplierId, String due, String q) {
        return new FactureQuery.Filter(projectId, supplierId, null, due, null, null, q, true);
    }

    private static ResponseEntity<byte[]> excel(byte[] file, String name) {
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + name + "\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(file);
    }
}
