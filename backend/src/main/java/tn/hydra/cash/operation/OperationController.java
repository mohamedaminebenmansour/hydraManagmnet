package tn.hydra.cash.operation;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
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
import tn.hydra.withholding.PaymentWithholding;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T21 (D156): the one form for all money, Payer · Encaisser · Transférer.
 *   GET  /api/cash/operations/who          payees by name, tax number or invoice number; the recent ones without text
 *   GET  /api/cash/operations/prepare      the values HYDRA is sure of, each with its origin
 *   GET  /api/cash/operations/{id}           what a draft keeps and the usual sheet does not show (invoice, order, refusal)
 *   GET  /api/cash/operations/labels       wordings already used, to click
 *   GET  /api/cash/operations/check        « Ce qui va se passer », before sending
 *   POST /api/cash/operations              draft or send, through the existing services
 *   POST /api/cash/operations/{id}/cancel  give up a draft or a refused request
 */
@RestController
@RequestMapping("/api/cash/operations")
@PreAuthorize("hasAnyAuthority('PERM_CASH_DRAFT', 'PERM_CASH_SUBMIT')")
public class OperationController {

    private final OperationQuery query;
    private final OperationPreview preview;
    private final OperationService service;

    public OperationController(OperationQuery query, OperationPreview preview, OperationService service) {
        this.query = query;
        this.preview = preview;
        this.service = service;
    }

    @GetMapping("/who")
    public List<OperationQuery.Who> who(@RequestParam(required = false) String q, Authentication auth) {
        return query.who(auth, q);
    }

    @GetMapping("/prepare")
    public OperationQuery.Prepared prepare(@RequestParam String kind, @RequestParam(required = false) UUID partyId,
                                           @RequestParam(required = false) UUID factureId, Authentication auth) {
        return query.prepare(auth, kind, partyId, factureId);
    }

    @GetMapping("/{id}")
    public OperationQuery.Draft draft(@PathVariable UUID id, Authentication auth) {
        return query.draft(auth, id);
    }

    @GetMapping("/labels")
    public List<String> labels(@RequestParam String kind, @RequestParam(required = false) String q,
                               @RequestParam(required = false) UUID partyId, @RequestParam(required = false) UUID projectId,
                               Authentication auth) {
        return query.labels(auth, kind, q, partyId, projectId);
    }

    @GetMapping("/check")
    public OperationPreview.Preview check(
            @RequestParam String kind, @RequestParam(required = false) BigDecimal amount,
            @RequestParam(required = false) UUID fromPotId, @RequestParam(required = false) UUID toPotId,
            @RequestParam(required = false) UUID projectId, @RequestParam(required = false) UUID partyId,
            @RequestParam(required = false) UUID factureId, @RequestParam(required = false) String nature,
            @RequestParam(required = false) String paymentMode, @RequestParam(required = false) UUID replaces,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) UUID forPartyId, @RequestParam(required = false) String deliveryRefs,
            @RequestParam(required = false) String moneyKind, @RequestParam(required = false) UUID bcId,
            @RequestParam(defaultValue = "false") boolean paper, @RequestParam(defaultValue = "false") boolean explained,
            @RequestParam(required = false) UUID withholdingRule, @RequestParam(defaultValue = "false") boolean withholdingNone,
            @RequestParam(required = false) BigDecimal withholdingAmount, @RequestParam(required = false) String paymentRef,
            @RequestParam(required = false) String voucherNo, Authentication auth) {
        return preview.check(auth, new OperationPreview.Ask(kind, amount, fromPotId, toPotId, projectId, partyId, factureId,
                nature, paymentMode, replaces, date == null ? LocalDate.now() : date, forPartyId, deliveryRefs, moneyKind,
                bcId != null, paper, explained, new PaymentWithholding.Choice(withholdingRule, withholdingNone, withholdingAmount, null), paymentRef, voucherNo));
    }

    @PostMapping
    public ResponseEntity<OperationService.Result> save(@RequestBody OperationService.Request req, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.save(auth, req));
    }

    @PostMapping("/{id}/cancel")
    public OperationService.Result cancel(@PathVariable UUID id, @RequestBody OperationService.CancelRequest req, Authentication auth) {
        return service.cancel(auth, id, req == null ? null : req.reason());
    }
}
