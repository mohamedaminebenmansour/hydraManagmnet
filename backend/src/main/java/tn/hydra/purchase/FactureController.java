package tn.hydra.purchase;

import tn.hydra.history.Editions;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * Facture (supplier invoice) REST API — Part 3.1.
 *
 * <p>Endpoints:
 * <pre>
 *   POST   /api/factures                     create DRAFT facture + initial lines (INVOICE_WRITE)
 *   GET    /api/factures?projectId=&status=  list with lineCount (INVOICE_READ)
 *   GET    /api/factures/export              Excel of the filtered rows (INVOICE_READ)
 *   GET    /api/factures/{id}               detail with embedded lines (INVOICE_READ)
 *   PATCH  /api/factures/{id}               update DRAFT only (INVOICE_WRITE)
 *   POST   /api/factures/{id}/lines         add line to DRAFT (INVOICE_WRITE)
 *   PATCH  /api/factures/{id}/lines/{lineId} update line in DRAFT (INVOICE_WRITE)
 *   DELETE /api/factures/{id}/lines/{lineId} remove line in DRAFT (INVOICE_WRITE)
 *   POST   /api/factures/{id}/validate      DRAFT→VALIDATED (INVOICE_WRITE)
 *   POST   /api/factures/{id}/cancel        DRAFT/VALIDATED→CANCELLED (INVOICE_WRITE)
 *   POST   /api/factures/{id}/documents     link facture PDF (INVOICE_WRITE)
 * </pre>
 */
@RestController
@RequestMapping("/api/factures")
public class FactureController {

    /** reason: why an invoice that does not agree with the delivery or the order is validated (T23). */
    public record ValidateRequest(String reason) {}

    private final FactureService service;
    private final Editions editions;
    private final InvoicePaper papers;
    private final CreditNotes credits;
    private final InvoiceCorrection corrections;

    public FactureController(FactureService service, Editions editions, InvoicePaper papers, CreditNotes credits, InvoiceCorrection corrections) {
        this.corrections = corrections;
        this.credits = credits;
        this.papers = papers;
        this.editions = editions;
        this.service = service;
    }

    @PostMapping
    @PreAuthorize("hasAuthority('PERM_INVOICE_WRITE')")
    public FactureService.FactureResponse create(@RequestBody FactureService.CreateFactureRequest body,
                                                  Authentication auth) {
        return service.create(auth, body);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_INVOICE_READ')")
    public FactureQuery.FacturePage list(
            @RequestParam(required = false) UUID projectId, @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) String status, @RequestParam(required = false) String due,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q,
            @RequestParam(required = false, defaultValue = "0") int page,
            @RequestParam(required = false, defaultValue = "50") int size,
            Authentication auth) {
        return service.list(auth, new FactureQuery.Filter(projectId, supplierId, status, due, from, to, q, false),
                page, size);
    }

    @GetMapping("/export")
    @PreAuthorize("hasAuthority('PERM_INVOICE_READ')")
    public ResponseEntity<byte[]> export(
            @RequestParam(required = false) UUID projectId, @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) String status, @RequestParam(required = false) String due,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, Authentication auth) {
        byte[] file = service.export(auth,
                new FactureQuery.Filter(projectId, supplierId, status, due, from, to, q, false));
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"factures.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(file);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_INVOICE_READ')")
    public FactureService.FactureResponse detail(@PathVariable UUID id, Authentication auth) {
        return editions.read(Editions.Kind.INVOICE, id, () -> service.detail(auth, id));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_INVOICE_WRITE')")
    public FactureService.FactureResponse update(@PathVariable UUID id,
                                                  @RequestBody FactureService.UpdateFactureRequest body,
                                                  Authentication auth) {
        return editions.save(Editions.Kind.INVOICE, id, () -> service.update(auth, id, body));
    }

    @PostMapping("/{id}/lines")
    @PreAuthorize("hasAuthority('PERM_INVOICE_WRITE')")
    public FactureService.FactureLineResponse addLine(@PathVariable UUID id,
                                                       @RequestBody FactureService.CreateFactureLineRequest body,
                                                       Authentication auth) {
        return service.addLine(auth, id, body);
    }

    @PatchMapping("/{id}/lines/{lineId}")
    @PreAuthorize("hasAuthority('PERM_INVOICE_WRITE')")
    public FactureService.FactureLineResponse updateLine(@PathVariable UUID id,
                                                          @PathVariable UUID lineId,
                                                          @RequestBody FactureService.UpdateFactureLineRequest body,
                                                          Authentication auth) {
        return editions.save(Editions.Kind.INVOICE, id, () -> service.updateLine(auth, id, lineId, body));
    }

    @DeleteMapping("/{id}/lines/{lineId}")
    @PreAuthorize("hasAuthority('PERM_INVOICE_WRITE')")
    public Map<String, Object> removeLine(@PathVariable UUID id, @PathVariable UUID lineId,
                                            Authentication auth) {
        service.removeLine(auth, id, lineId);
        return Map.of("deleted", true);
    }

    @PostMapping("/{id}/validate")
    @PreAuthorize("hasAuthority('PERM_INVOICE_WRITE')")
    public FactureService.FactureResponse validate(@PathVariable UUID id, @RequestBody(required = false) ValidateRequest body, Authentication auth) {
        try {
            return editions.save(Editions.Kind.INVOICE, id, () -> service.validate(auth, id, body == null ? null : body.reason()));
        } catch (OrderPrices.ToApprove price) {
            service.askPrice(auth, price);
            throw price;
        }
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('PERM_INVOICE_WRITE')")
    public FactureService.FactureResponse cancel(@PathVariable UUID id,
                                                  @RequestBody(required = false) FactureService.CancelRequest body,
                                                  Authentication auth) {
        return editions.save(Editions.Kind.INVOICE, id, () -> service.cancel(auth, id, body));
    }

    /** T451 (CF3): the credit note of the supplier, written from the invoice it lowers. */
    @PostMapping("/{id}/credits")
    @PreAuthorize("hasAuthority('PERM_INVOICE_WRITE')")
    public FactureService.FactureResponse credit(@PathVariable UUID id, @RequestBody CreditNotes.Request body, Authentication auth) {
        service.detail(auth, id);
        return service.detail(auth, credits.write(auth, id, body));
    }

    /** T459: a wrong invoice, replaced by the right one. The answer is the right one, to validate. */
    @PostMapping("/{id}/correct")
    @PreAuthorize("hasAuthority('PERM_INVOICE_WRITE')")
    public FactureService.FactureResponse correct(@PathVariable UUID id, @RequestBody InvoiceCorrection.Request body, Authentication auth) {
        return service.detail(auth, corrections.correct(auth, id, body));
    }

    /** T362: the PDF or the photo of the invoice, from its page. */
    @PostMapping(value = "/{id}/file", consumes = "multipart/form-data")
    @PreAuthorize("hasAuthority('PERM_INVOICE_WRITE')")
    public Object joinPaper(@PathVariable UUID id, @RequestParam("file") org.springframework.web.multipart.MultipartFile file, Authentication auth) {
        return editions.save(Editions.Kind.INVOICE, id, () -> papers.join(auth, id, file));
    }

    @PostMapping("/{id}/documents")
    @PreAuthorize("hasAuthority('PERM_INVOICE_WRITE')")
    public Map<String, Object> linkDocument(@PathVariable UUID id,
                                              @RequestBody FactureService.LinkDocumentRequest body,
                                              Authentication auth) {
        return editions.save(Editions.Kind.INVOICE, id, () -> service.linkDocument(auth, id, body));
    }
}
